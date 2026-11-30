package io.github.alexanderkorolkov.text.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import io.github.alexanderkorolkov.text.FontManager;
import io.github.alexanderkorolkov.text.filters.TextGlow;
import io.github.alexanderkorolkov.text.filters.TextGradient;
import io.github.alexanderkorolkov.text.filters.TextOutline;
import io.github.alexanderkorolkov.text.filters.TextShadow;
import io.github.alexanderkorolkov.text.filters.TextFilters;
import io.github.humbleui.skija.BackendRenderTarget;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.ColorSpace;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FramebufferFormat;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeJoin;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.skija.TextBlob;
import io.github.humbleui.skija.shaper.Shaper;
import io.github.humbleui.types.Rect;

import java.nio.IntBuffer;
import java.util.Objects;

/** Shapes and draws text using Skija and the shared font cache. */
public final class TextRenderer implements Disposable {

    private static final float CURSOR_WIDTH = 1f;

    private final FontManager fonts;
    private final DirectContext context;
    private final Shaper shaper;
    private final FilterRenderer effectRenderer;
    private final Paint paint;
    private final IntBuffer glBuffer = BufferUtils.newIntBuffer(4);
    private final TextLayoutCache layoutCache;

    private int surfaceFramebufferId = -1;

    private BackendRenderTarget renderTarget;
    private Surface surface;
    private Canvas canvas;
    private int framebufferWidth;
    private int framebufferHeight;
    private int logicalWidth;
    private int logicalHeight;
    private float scaleX;
    private float scaleY;
    private boolean disposed;

    /**
     * Creates a renderer that uses the supplied font manager.
     *
     * @param fonts font manager whose registered typefaces and sized fonts are borrowed by this renderer.
     * @throws NullPointerException if {@code fonts} is {@code null}.
     */
    public TextRenderer(FontManager fonts) {
        this.fonts = Objects.requireNonNull(fonts, "fonts");
        DirectContext createdContext = null;
        Shaper createdShaper = null;
        FilterRenderer createdEffectRenderer = null;
        Paint createdPaint = null;
        try {
            createdContext = DirectContext.makeGL();
            createdShaper = Shaper.makeBestAvailable();
            createdEffectRenderer = new FilterRenderer();
            createdPaint = new Paint().setAntiAlias(true);
        } catch (RuntimeException exception) {
            closeAfterFailedConstruction(createdPaint, Paint::close, exception);
            closeAfterFailedConstruction(createdEffectRenderer, FilterRenderer::dispose, exception);
            closeAfterFailedConstruction(createdShaper, Shaper::close, exception);
            closeAfterFailedConstruction(createdContext, DirectContext::close, exception);
            throw exception;
        }
        context = createdContext;
        shaper = createdShaper;
        effectRenderer = createdEffectRenderer;
        paint = createdPaint;
        layoutCache = new TextLayoutCache(fonts, shaper);
    }

    private static <T> void closeAfterFailedConstruction(T resource, java.util.function.Consumer<T> closer, RuntimeException failure) {
        if (resource == null) return;
        try {
            closer.accept(resource);
        } catch (RuntimeException exception) {
            failure.addSuppressed(exception);
        }
    }

    /**
     * Updates the logical viewport dimensions used to map Scene2D coordinates to the back buffer.
     *
     * @param logicalWidth viewport width in logical units.
     * @param logicalHeight viewport height in logical units.
     */
    public void resize(int logicalWidth, int logicalHeight) {
        closeSurface();
        this.logicalWidth = Math.max(0, logicalWidth);
        this.logicalHeight = Math.max(0, logicalHeight);
        framebufferWidth = 0;
        framebufferHeight = 0;
        scaleX = 0f;
        scaleY = 0f;
        if (logicalWidth <= 0 || logicalHeight <= 0) return;
        framebufferWidth = Gdx.graphics.getBackBufferWidth();
        framebufferHeight = Gdx.graphics.getBackBufferHeight();
        if (framebufferWidth <= 0 || framebufferHeight <= 0) return;
        scaleX = framebufferWidth / (float) logicalWidth;
        scaleY = framebufferHeight / (float) logicalHeight;
    }

    /**
     * Releases cached shaped layouts without disposing the renderer or font manager.
     */
    public void clearTextLayoutCache() {
        ensureOpen();
        layoutCache.clear();
    }

    /**
     * Clears shared layout and effect-image caches after the last field has been disposed.
     */
    public void clearFieldCaches() {
        ensureOpen();
        RuntimeException failure = closeResource(null, layoutCache::clear);
        failure = closeResource(failure, effectRenderer::clear);
        if (failure != null) throw failure;
    }

    /**
     * Returns the number of currently cached shaped text layouts.
     *
     * @return the number of cached layouts.
     */
    public int getCachedTextLayoutCount() {
        ensureOpen();
        return layoutCache.size();
    }

    private void ensureOpen() {
        if (disposed) throw new IllegalStateException("TextRenderer has been disposed");
    }


    private void ensureSurfaceForCurrentFramebuffer() {
        glBuffer.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, glBuffer);
        int framebufferId = glBuffer.get(0);

        if (surface != null && surfaceFramebufferId == framebufferId) {
            return;
        }

        closeSurface();

        renderTarget = BackendRenderTarget.makeGL(
            framebufferWidth,
            framebufferHeight,
            0,
            0,
            framebufferId,
            FramebufferFormat.GR_GL_RGBA8
        );

        surface = Surface.wrapBackendRenderTarget(
            context,
            renderTarget,
            SurfaceOrigin.BOTTOM_LEFT,
            ColorType.RGBA_8888,
            ColorSpace.getSRGB()
        );

        if (surface == null) {
            closeSurface();
            throw new IllegalStateException(
                "Unable to create Skia surface for framebuffer: " + framebufferId
            );
        }

        canvas = surface.getCanvas();
        surfaceFramebufferId = framebufferId;
    }

    /**
     * Measures the typographic metrics of a font without shaping any text.
     *
     * @param fontFace registered font face to measure.
     * @param fontSize font size in logical units.
     * @return ascent, descent and leading metrics for the requested font.
     */
    public FontMetrics measureFont(FontManager.FontFace fontFace, float fontSize) {
        Font font = fonts.getFont(fontFace, fontSize);
        io.github.humbleui.skija.FontMetrics metrics = font.getMetrics();

        return new FontMetrics(
            0f,
            metrics.getAscent(),
            metrics.getDescent(),
            metrics.getLeading(),
            metrics.getAscent()
        );
    }

    /**
     * Measures the cap height from the baseline.
     *
     * @param fontFace registered font face to measure.
     * @param fontSize font size in logical units.
     * @return cap height in logical units.
     */
    public float measureCapHeight(FontManager.FontFace fontFace, float fontSize) {
        io.github.humbleui.skija.FontMetrics metrics = fonts.getFont(fontFace, fontSize).getMetrics();
        float capHeight = metrics.getCapHeight();

        if (!(capHeight > 0f) || !Float.isFinite(capHeight)) {
            capHeight = -metrics.getAscent() * 0.8f;
        }

        return Math.max(1f, capHeight);
    }

    /**
     * Measures a text run using the same shaping path as rendering.
     *
     * @param text text to measure; {@code null} or empty text returns font metrics.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @return shaped width and typographic metrics for the run.
     */
    public FontMetrics measureText(String text, FontManager.FontFace fontFace, float fontSize) {
        if (text == null || text.isEmpty()) {
            return measureFont(fontFace, fontSize);
        }

        Font font = fonts.getFont(fontFace, fontSize);
        io.github.humbleui.skija.FontMetrics metrics = font.getMetrics();
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        float width = layout != null ? layout.line.getWidth() : 0f;
        float textTop = layout != null ? layout.blob.getBounds().getTop() : metrics.getAscent();

        return new FontMetrics(
            width,
            metrics.getAscent(),
            metrics.getDescent(),
            metrics.getLeading(),
            textTop
        );
    }

    /**
     * Returns the caret X coordinate for a UTF-16 offset.
     *
     * <p>The caller must provide an offset at a grapheme boundary. This renderer does not
     * interpret Unicode editing boundaries; it only measures the shaped layout.</p>
     *
     * @param text shaped text.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param textOffset grapheme-safe UTF-16 offset.
     * @return the caret X coordinate in logical units.
     */
    public float measureTextOffset(String text, FontManager.FontFace fontFace, float fontSize, int textOffset) {
        if (text == null || text.isEmpty()) {
            return 0f;
        }
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        if (layout == null) {
            return 0f;
        }
        return layout.getCaretX(clampIndex(text, textOffset));
    }

    /**
     * Measures multiple UTF-16 offsets against one shaped layout.
     * The caller must pass grapheme-safe offsets in ascending order.
     *
     * @param text shaped text.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param offsets ascending grapheme-safe UTF-16 offsets.
     * @return caret X coordinates in logical units, in the same order as {@code offsets}.
     */
    public float[] measureTextOffsetsAtBoundaries(String text, FontManager.FontFace fontFace,
                                                  float fontSize, int[] offsets) {
        if (offsets == null || offsets.length == 0) {
            return new float[0];
        }
        float[] result = new float[offsets.length];
        if (text == null || text.isEmpty()) {
            return result;
        }
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        if (layout == null) {
            return result;
        }
        for (int i = 0; i < offsets.length; i++) {
            result[i] = layout.getCaretX(clampIndex(text, offsets[i]));
        }
        return result;
    }

    /**
     * Measures a UTF-16 offset that is already normalized to a grapheme boundary.
     *
     * @param text shaped text.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param textOffset grapheme-safe UTF-16 offset.
     * @return the caret X coordinate in logical units.
     */
    public float measureTextOffsetAtBoundary(String text, FontManager.FontFace fontFace,
                                             float fontSize, int textOffset) {
        if (text == null || text.isEmpty()) {
            return 0f;
        }
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        return layout == null ? 0f : layout.getCaretX(clampIndex(text, textOffset));
    }

    /**
     * Returns the raw UTF-16 offset reported by Skija for the supplied horizontal coordinate.
     * The document owner is responsible for snapping it to an extended grapheme boundary.
     *
     * @param text shaped text.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param x horizontal coordinate in logical units.
     * @return a UTF-16 offset in the range from zero to the text length.
     */
    public int getTextOffsetAtCoordDirect(String text, FontManager.FontFace fontFace, float fontSize, float x) {
        if (text == null || text.isEmpty()) return 0;
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        if (layout == null) return 0;
        return layout.getOffsetAtX(x);
    }

    /**
     * Returns the raw UTF-16 offset reported by Skija for the supplied horizontal coordinate.
     * The document owner is responsible for snapping it to an extended grapheme boundary.
     *
     * @param text shaped text.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param x horizontal coordinate in logical units.
     * @return a UTF-16 offset in the range from zero to the text length.
     */
    public int getTextOffsetAtCoord(String text, FontManager.FontFace fontFace, float fontSize, float x) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        if (layout == null) {
            return 0;
        }
        return layout.getOffsetAtX(x);
    }

    /**
     * Draws a text run with optional bold and underline styling.
     *
     * @param text text to draw.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param bold whether to use the bold face when available.
     * @param x left edge in logical units.
     * @param baselineY baseline in logical units.
     * @param argb text color in ARGB format.
     * @param underline whether to draw an underline.
     * @param effects prepared effects to apply.
     */
    public void drawText(String text, FontManager.FontFace fontFace, float fontSize, boolean bold,
                         float x, float baselineY,
                         int argb,
                         boolean underline,
                         TextFilters effects
    ) {
        drawText(text, fontFace, fontSize, bold, x, baselineY, argb, underline, false, effects);
    }

    /**
     * Draws a text run with optional bold, underline and strikethrough styling.
     *
     * @param text text to draw.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param bold whether to use the bold face when available.
     * @param x left edge in logical units.
     * @param baselineY baseline in logical units.
     * @param argb text color in ARGB format.
     * @param underline whether to draw an underline.
     * @param strikethrough whether to draw a strikethrough.
     * @param effects prepared effects to apply.
     */
    public void drawText(String text, FontManager.FontFace fontFace, float fontSize, boolean bold,
                         float x, float baselineY,
                         int argb,
                         boolean underline,
                         boolean strikethrough,
                         TextFilters effects
    ) {
        if (text == null || text.isEmpty() || scaleX <= 0f || scaleY <= 0f) return;
        Objects.requireNonNull(effects, "effects");
        ensureSurfaceForCurrentFramebuffer();
        glBuffer.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, glBuffer);
        int previousFramebuffer = glBuffer.get(0);
        ScissorState scissor = ScissorState.capture(glBuffer);
        context.resetGLAll();
        canvas.save();
        try {
            canvas.scale(scaleX, scaleY);
            scissor.apply(canvas, scaleX, scaleY, framebufferHeight);
            x = Math.round(x * scaleX) / scaleX;
            baselineY = Math.round(baselineY * scaleY) / scaleY;
            drawTextContent(text, fontFace, fontSize, bold, x, baselineY, argb, underline, strikethrough, effects);
        } finally {
            resetPaint();
            canvas.restore();
            try {
                context.flush(surface);
            } finally {
                Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, previousFramebuffer);
                scissor.restore();
            }
        }
    }

    /**
     * Draws text with an italic slant and decoration options.
     *
     * @param text text to draw.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param bold whether to use the bold face when available.
     * @param italic whether to apply an italic slant.
     * @param x left edge in logical units.
     * @param baselineY baseline in logical units.
     * @param argb text color in ARGB format.
     * @param underline whether to draw an underline.
     * @param strikethrough whether to draw a strikethrough.
     * @param effects prepared effects to apply.
     */
    public void drawText(String text, FontManager.FontFace fontFace, float fontSize, boolean bold,
                         boolean italic, float x, float baselineY, int argb, boolean underline,
                         boolean strikethrough, TextFilters effects) {
        drawTextWithTransform(text, fontFace, fontSize, bold, italic, 0f, null, x, baselineY,
            argb, underline, strikethrough, effects);
    }

    /**
     * Draws text with an italic slant, grapheme-based letter spacing and decoration options.
     *
     * @param text text to draw.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param bold whether to use the bold face when available.
     * @param italic whether to apply an italic slant.
     * @param letterSpacing additional spacing between grapheme clusters, in logical units.
     * @param graphemeBoundaries ascending UTF-16 boundaries including zero and {@code text.length()}.
     * @param x left edge in logical units.
     * @param baselineY baseline in logical units.
     * @param argb text color in ARGB format.
     * @param underline whether to draw an underline.
     * @param strikethrough whether to draw a strikethrough.
     * @param effects prepared effects to apply.
     */
    public void drawText(String text, FontManager.FontFace fontFace, float fontSize, boolean bold,
                         boolean italic, float letterSpacing, int[] graphemeBoundaries,
                         float x, float baselineY, int argb, boolean underline,
                         boolean strikethrough, TextFilters effects) {
        drawTextWithTransform(text, fontFace, fontSize, bold, italic, letterSpacing,
            graphemeBoundaries, x, baselineY, argb, underline, strikethrough, effects);
    }

    private void drawTextWithTransform(String text, FontManager.FontFace fontFace, float fontSize,
                                       boolean bold, boolean italic, float letterSpacing,
                                       int[] graphemeBoundaries, float x, float baselineY, int argb,
                                       boolean underline, boolean strikethrough, TextFilters effects) {
        if (text == null || text.isEmpty() || scaleX <= 0f || scaleY <= 0f) return;
        Objects.requireNonNull(effects, "effects");
        if (letterSpacing != 0f) validateGraphemeBoundaries(text, graphemeBoundaries);
        ensureSurfaceForCurrentFramebuffer();
        glBuffer.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, glBuffer);
        int previousFramebuffer = glBuffer.get(0);
        ScissorState scissor = ScissorState.capture(glBuffer);
        context.resetGLAll();
        canvas.save();
        try {
            canvas.scale(scaleX, scaleY);
            scissor.apply(canvas, scaleX, scaleY, framebufferHeight);
            x = Math.round(x * scaleX) / scaleX;
            baselineY = Math.round(baselineY * scaleY) / scaleY;

            if (italic) {
                canvas.translate(x, baselineY);
                canvas.skew(-0.22f, 0f);
                canvas.translate(-x, -baselineY);
            }

            if (letterSpacing == 0f) {
                drawTextContent(text, fontFace, fontSize, bold, x, baselineY, argb,
                    underline, strikethrough, effects);
            } else {
                float cursor = x;
                for (int i = 0; i < graphemeBoundaries.length - 1; i++) {
                    int start = graphemeBoundaries[i];
                    int end = graphemeBoundaries[i + 1];
                    String part = text.substring(start, end);
                    drawTextContent(part, fontFace, fontSize, bold, cursor, baselineY, argb,
                        underline, strikethrough, effects);
                    cursor += measureText(part, fontFace, fontSize).getWidth();
                    if (i < graphemeBoundaries.length - 2) cursor += letterSpacing;
                }
            }
        } finally {
            resetPaint();
            canvas.restore();
            try {
                context.flush(surface);
            } finally {
                Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, previousFramebuffer);
                scissor.restore();
            }
        }
    }

    private static void validateGraphemeBoundaries(String text, int[] boundaries) {
        if (boundaries == null || boundaries.length < 2 || boundaries[0] != 0
            || boundaries[boundaries.length - 1] != text.length()) {
            throw new IllegalArgumentException("Grapheme boundaries must include zero and the text length");
        }
        int previous = 0;
        for (int i = 1; i < boundaries.length; i++) {
            int boundary = boundaries[i];
            if (boundary <= previous || boundary > text.length()) {
                throw new IllegalArgumentException("Grapheme boundaries must be strictly ascending UTF-16 offsets");
            }
            previous = boundary;
        }
    }

    private static int clampIndex(String text, int index) {
        return Math.max(0, Math.min(index, text.length()));
    }

    private void drawTextContent(
        String text,
        FontManager.FontFace fontFace,
        float fontSize,
        boolean bold,
        float x,
        float baselineY,
        int argb,
        boolean underline,
        boolean strikethrough,
        TextFilters effects
    ) {
        Font font = fonts.getFont(fontFace, fontSize);
        TextLayoutCache.Layout layout = getTextLayout(text, fontFace, fontSize);
        if (layout == null) {
            return;
        }
        TextBlob blob = layout.blob;

        TextGlow glow = effects.getGlow();
        TextShadow shadow = effects.getShadow();
        TextOutline outline = effects.getOutline();
        TextGradient gradient = effects.getGradient();
        FilterRenderer.PreparedEffects preparedEffects = effectRenderer.prepare(
            text, fontFace.getKey(), fontSize, bold, blob, effects
        );

        resetPaint();
        if (!preparedEffects.drawGradientGlow(canvas, x, baselineY)) {
            drawGlow(blob, x, baselineY, argb, glow);
        }
        drawShadow(blob, x, baselineY, argb, shadow);
        drawOutline(blob, font, x, baselineY, outline, effects);
        drawMainText(layout, fontSize, bold, x, baselineY, argb, gradient, effects);
        preparedEffects.drawBevel(canvas, x, baselineY);
        drawUnderline(blob, layout.line.getWidth(), fontSize, x, baselineY, argb, underline);
        drawStrikethrough(font, layout.line.getWidth(), fontSize, x, baselineY, argb, strikethrough);
    }

    private void drawGlow(TextBlob blob, float x, float baselineY, int argb, TextGlow glow) {
        if (glow == null || !(glow.getStrength() > 0f) || !Float.isFinite(glow.getStrength())) {
            return;
        }

        paint.setImageFilter(glow.getFilter());
        try {
            float strength = glow.getStrength();
            int fullPasses = Math.min((int) strength, 8);
            float remainder = strength >= 8f ? 0f : strength - fullPasses;
            paint.setColor(argb);
            for (int i = 0; i < fullPasses; i++) {
                canvas.drawTextBlob(blob, x, baselineY, paint);
            }
            if (remainder > 0f) {
                int alpha = (argb >>> 24) & 0xFF;
                int glowArgb = (argb & 0x00FFFFFF) | (Math.round(alpha * remainder) << 24);
                paint.setColor(glowArgb);
                canvas.drawTextBlob(blob, x, baselineY, paint);
            }
        } finally {
            paint.setImageFilter(null);
        }
    }

    private void drawShadow(TextBlob blob, float x, float baselineY, int argb, TextShadow shadow) {
        if (shadow == null) {
            return;
        }
        paint.setMode(PaintMode.FILL);
        paint.setStrokeWidth(0f);
        paint.setColor(argb);
        paint.setImageFilter(shadow.getFilter());
        try {
            canvas.drawTextBlob(blob, x, baselineY, paint);
        } finally {
            paint.setImageFilter(null);
        }
    }

    private void drawOutline(TextBlob blob, Font font, float x, float baselineY, TextOutline outline, TextFilters effects) {
        if (outline == null) {
            return;
        }
        paint.setShader(null);
        paint.setImageFilter(null);
        paint.setColor(effects.getOutlineArgb());
        paint.setMode(PaintMode.STROKE);
        paint.setStrokeJoin(PaintStrokeJoin.ROUND);
        paint.setStrokeWidth(Math.max(
            2.5f / Math.max(scaleX, scaleY),
            Math.min(
                Math.abs(font.getMetrics().getCapHeight()) * outline.getThickness(),
                font.getSize() * 0.08f
            )
        ));
        canvas.drawTextBlob(blob, x, baselineY, paint);
    }

    private void drawMainText(
        TextLayoutCache.Layout layout,
        float fontSize,
        boolean bold,
        float x,
        float baselineY,
        int argb,
        TextGradient gradient,
        TextFilters effects
    ) {
        TextBlob blob = layout.blob;
        paint.setImageFilter(null);
        paint.setShader(null);
        paint.setMode(bold ? PaintMode.STROKE_AND_FILL : PaintMode.FILL);
        paint.setStrokeWidth(bold ? fontSize * 0.05f : 0f);

        if (gradient == null) {
            paint.setColor(argb);
            canvas.drawTextBlob(blob, x, baselineY, paint);
            return;
        }

        int[] colors = effects.getGradientColors();
        if (colors == null || colors.length < 2) {
            paint.setColor(argb);
            canvas.drawTextBlob(blob, x, baselineY, paint);
            return;
        }

        Rect bounds = blob.getBounds();

        float angle = (float) Math.toRadians(gradient.getAngle());
        float directionX = (float) Math.cos(angle);
        float directionY = (float) Math.sin(angle);

        float centerX = (bounds.getLeft() + bounds.getRight()) * 0.5f;
        float centerY = (bounds.getTop() + bounds.getBottom()) * 0.5f;

        float halfLength = (
            Math.abs(directionX) * bounds.getWidth()
                + Math.abs(directionY) * bounds.getHeight()
        ) * 0.5f;

        float startX = centerX - directionX * halfLength;
        float startY = centerY - directionY * halfLength;
        float endX = centerX + directionX * halfLength;
        float endY = centerY + directionY * halfLength;

        canvas.save();
        try (Shader shader = Shader.makeLinearGradient(
            startX,
            startY,
            endX,
            endY,
            colors,
            gradient.getRatios()
        )) {
            canvas.translate(x, baselineY);
            paint.setColor(0xFFFFFFFF);
            paint.setShader(shader);
            canvas.drawTextBlob(blob, 0f, 0f, paint);
        } finally {
            paint.setShader(null);
            canvas.restore();
        }
    }

    private void drawUnderline(TextBlob blob, float shapedWidth, float fontSize, float x, float baselineY, int argb, boolean underline) {
        if (!underline || !(shapedWidth > 0f)) {
            return;
        }
        Rect bounds = blob.getBounds();
        float underlineY = baselineY + bounds.getBottom() - 3f;
        drawTextDecorationLine(x, underlineY, shapedWidth, fontSize, argb);
    }

    private void drawStrikethrough(Font font, float shapedWidth, float fontSize, float x, float baselineY,
                                   int argb, boolean strikethrough) {
        if (!strikethrough || !(shapedWidth > 0f)) {
            return;
        }
        io.github.humbleui.skija.FontMetrics metrics = font.getMetrics();
        Float metricPosition = metrics.getStrikeoutPosition();
        float strokeWidth = getTextDecorationStrokeWidth(fontSize);
        float lineY;
        if (metricPosition != null && Float.isFinite(metricPosition) && Math.abs(metricPosition) > 0.0001f) {
            lineY = baselineY + metricPosition - strokeWidth * 0.5f;
        } else {
            float xHeight = metrics.getXHeight();
            if (!(xHeight < 0f) || !Float.isFinite(xHeight)) {
                xHeight = metrics.getAscent() * 0.5f;
            }
            lineY = baselineY + xHeight * 0.5f;
        }
        drawTextDecorationLine(x, lineY, shapedWidth, fontSize, argb);
    }

    private float getTextDecorationStrokeWidth(float fontSize) {
        return Math.max(1f / Math.max(scaleX, scaleY), fontSize / 14f);
    }

    private void drawTextDecorationLine(float x, float y, float width, float fontSize, int argb) {
        paint.setShader(null);
        paint.setImageFilter(null);
        paint.setColor(argb);
        paint.setMode(PaintMode.STROKE);
        paint.setStrokeWidth(getTextDecorationStrokeWidth(fontSize));
        paint.setAntiAlias(true);
        canvas.drawLine(x, y, x + width, y, paint);
    }

    private TextLayoutCache.Layout getTextLayout(String text, FontManager.FontFace fontFace, float fontSize) {
        ensureOpen();
        return layoutCache.get(text, fontFace, fontSize);
    }

    /**
     * Draws a selection rectangle using the font metrics and ink bounds of a text run.
     *
     * @param left selection left edge in logical units.
     * @param baselineY text baseline in logical units.
     * @param right selection right edge in logical units.
     * @param text text used to determine the ink top.
     * @param fontFace registered font face to use.
     * @param fontSize font size in logical units.
     * @param argb selection color in ARGB format.
     */
    public void drawSelection(float left, float baselineY, float right, String text,
                              FontManager.FontFace fontFace, float fontSize, int argb) {
        if (text == null || text.isEmpty()) {
            return;
        }
        FontMetrics metrics = measureFont(fontFace, fontSize);
        float textTop = measureText(text, fontFace, fontSize).getTextTop();
        float height = metrics.getDescent() - metrics.getAscent() + Math.max(0f, metrics.getLeading());
        drawSelection(left, baselineY + textTop, right, baselineY + textTop + height, argb);
    }

    /**
     * Draws a selection rectangle in logical coordinates.
     *
     * @param left rectangle left edge.
     * @param top rectangle top edge.
     * @param right rectangle right edge.
     * @param bottom rectangle bottom edge.
     * @param argb fill color in ARGB format.
     */
    public void drawSelection(float left, float top, float right, float bottom, int argb) {
        if (!Float.isFinite(left) || !Float.isFinite(top) || !Float.isFinite(right)
            || !Float.isFinite(bottom) || right <= left || bottom <= top
            || !(scaleX > 0f) || !(scaleY > 0f)) {
            return;
        }

        ensureSurfaceForCurrentFramebuffer();

        glBuffer.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, glBuffer);
        int previousFramebuffer = glBuffer.get(0);
        ScissorState scissor = ScissorState.capture(glBuffer);

        context.resetGLAll();
        canvas.save();

        try {
            canvas.scale(scaleX, scaleY);
            scissor.apply(canvas, scaleX, scaleY, framebufferHeight);

            float snappedLeft = Math.round(left * scaleX) / scaleX;
            float snappedTop = Math.round(top * scaleY) / scaleY;
            float snappedRight = Math.round(right * scaleX) / scaleX;
            float snappedBottom = Math.round(bottom * scaleY) / scaleY;

            if (snappedRight <= snappedLeft) {
                snappedRight = snappedLeft + 1f / scaleX;
            }
            if (snappedBottom <= snappedTop) {
                snappedBottom = snappedTop + 1f / scaleY;
            }

            resetPaint();
            paint.setColor(argb);
            canvas.drawRect(Rect.makeLTRB(snappedLeft, snappedTop, snappedRight, snappedBottom), paint);
        } finally {
            resetPaint();
            canvas.restore();

            try {
                context.flush(surface);
            } finally {
                Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, previousFramebuffer);
                scissor.restore();
            }
        }
    }

    /**
     * Draws a caret using the line's typographic metrics. Skia ascent is normally negative;
     * descent is positive. Coordinates are snapped to physical pixels before drawing.
     *
     * @param x caret X coordinate in logical units.
     * @param baselineY line baseline in logical units.
     * @param ascent font ascent, normally negative.
     * @param descent font descent, normally positive.
     * @param argb caret color in ARGB format.
     */
    public void drawCursor(float x, float baselineY, float ascent, float descent, int argb) {
        if (!Float.isFinite(x) || !Float.isFinite(baselineY)
            || !Float.isFinite(ascent) || !Float.isFinite(descent)
            || !(scaleX > 0f) || !(scaleY > 0f)) {
            return;
        }

        float ascentExtent = Math.max(1f, Math.abs(ascent));
        float descentExtent = Math.max(1f, Math.abs(descent));

        int pixelX = Math.round(x * scaleX);
        int pixelBaselineY = Math.round(baselineY * scaleY);
        int pixelTop = Math.round(pixelBaselineY - ascentExtent * scaleY);
        int pixelBottom = Math.round(pixelBaselineY + descentExtent * scaleY);
        int pixelWidth = Math.max(1, Math.round(CURSOR_WIDTH * scaleX));
        if (pixelBottom <= pixelTop) {
            pixelBottom = pixelTop + 1;
        }

        ensureSurfaceForCurrentFramebuffer();
        glBuffer.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, glBuffer);
        int previousFramebuffer = glBuffer.get(0);
        ScissorState scissor = ScissorState.capture(glBuffer);
        context.resetGLAll();
        canvas.save();
        try {
            canvas.scale(scaleX, scaleY);
            scissor.apply(canvas, scaleX, scaleY, framebufferHeight);

            resetPaint();
            paint.setAntiAlias(false);
            paint.setColor(argb);
            canvas.drawRect(Rect.makeLTRB(
                pixelX / scaleX,
                pixelTop / scaleY,
                (pixelX + pixelWidth) / scaleX,
                pixelBottom / scaleY
            ), paint);
        } finally {
            paint.setAntiAlias(true);
            resetPaint();
            canvas.restore();
            try {
                context.flush(surface);
            } finally {
                Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, previousFramebuffer);
                scissor.restore();
            }
        }
    }

    private void resetPaint() {
        paint.setShader(null);
        paint.setImageFilter(null);
        paint.setMode(PaintMode.FILL);
        paint.setStrokeWidth(0f);
    }

    private void closeSurface() {
        canvas = null;
        surfaceFramebufferId = -1;
        Surface oldSurface = surface;
        BackendRenderTarget oldRenderTarget = renderTarget;
        surface = null;
        renderTarget = null;
        RuntimeException failure = null;
        if (oldSurface != null) {
            try {
                oldSurface.close();
            } catch (RuntimeException exception) {
                failure = exception;
            }
        }
        if (oldRenderTarget != null) {
            try {
                oldRenderTarget.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }
        if (failure != null) throw failure;
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        RuntimeException failure = null;
        failure = closeResource(failure, this::closeSurface);
        failure = closeResource(failure, layoutCache::close);
        failure = closeResource(failure, effectRenderer::dispose);
        failure = closeResource(failure, paint::close);
        failure = closeResource(failure, shaper::close);
        failure = closeResource(failure, context::close);
        if (failure != null) throw failure;
    }

    private static RuntimeException closeResource(RuntimeException failure, Runnable close) {
        try {
            close.run();
        } catch (RuntimeException exception) {
            if (failure == null) return exception;
            failure.addSuppressed(exception);
        }
        return failure;
    }

    private static final class ScissorState {
        private final boolean enabled;
        private final int x;
        private final int y;
        private final int width;
        private final int height;

        private ScissorState(boolean enabled, int x, int y, int width, int height) {
            this.enabled = enabled;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        private static ScissorState capture(IntBuffer glBuffer) {
            boolean enabled = Gdx.gl.glIsEnabled(GL20.GL_SCISSOR_TEST);
            if (!enabled) {
                return new ScissorState(false, 0, 0, 0, 0);
            }
            glBuffer.clear();
            Gdx.gl.glGetIntegerv(GL20.GL_SCISSOR_BOX, glBuffer);
            return new ScissorState(true, glBuffer.get(0), glBuffer.get(1), glBuffer.get(2), glBuffer.get(3));
        }

        private void apply(Canvas canvas, float scaleX, float scaleY, int framebufferHeight) {
            if (!enabled) {
                return;
            }
            float left = x / scaleX;
            float top = (framebufferHeight - y - height) / scaleY;
            float right = (x + width) / scaleX;
            float bottom = (framebufferHeight - y) / scaleY;
            canvas.clipRect(Rect.makeLTRB(left, top, right, bottom));
        }

        private void restore() {
            if (enabled) {
                Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
                Gdx.gl.glScissor(x, y, width, height);
            } else {
                Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
            }
        }
    }

}
