package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Disposable;

/**
 * Owns the visual effects configured for a single text field.
 *
 * <p>Filters are copied when added. The collection owns those copies and releases any native
 * resources they hold when this object is disposed.</p>
 */
public final class TextFilters implements Disposable {
    private TextOutline outline;
    private TextGlow glow;
    private TextGradientGlow gradientGlow;
    private TextShadow shadow;
    private TextGradient gradient;
    private TextBevel bevel;
    private int outlineArgb;
    private int[] gradientGlowColors;
    private int[] gradientColors;
    private int bevelHighlightArgb;
    private int bevelShadowArgb;
    private boolean disposed;

    /** Creates an empty filter collection. */
    public TextFilters() {
    }

    /**
     * Adds copies of the supplied filters, replacing filters of the same type.
     *
     * @param filters filters to copy; {@code null} entries and a {@code null} array are ignored.
     * @return this collection.
     * @throws IllegalArgumentException if a filter type is not supported.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextFilters addFilters(TextFilter... filters) {
        ensureOpen();
        if (filters == null) return this;

        for (TextFilter filter : filters) {
            if (filter == null) continue;

            if (filter instanceof TextOutline) {
                setOutline(((TextOutline) filter).clone());
            } else if (filter instanceof TextGlow) {
                setGlow(((TextGlow) filter).clone());
            } else if (filter instanceof TextGradientGlow) {
                setGradientGlow(((TextGradientGlow) filter).clone());
            } else if (filter instanceof TextShadow) {
                setShadow(((TextShadow) filter).clone());
            } else if (filter instanceof TextGradient) {
                setGradient(((TextGradient) filter).clone());
            } else if (filter instanceof TextBevel) {
                setBevel(((TextBevel) filter).clone());
            } else {
                throw new IllegalArgumentException("Unsupported text filter: " + filter.getClass().getName());
            }
        }

        return this;
    }

    /**
     * Returns the configured outline.
     *
     * @return the owned outline, or {@code null} when no outline is configured.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextOutline getOutline() {
        ensureOpen();
        return outline;
    }

    private void setOutline(TextOutline outline) {
        this.outline = outline;
    }

    /**
     * Returns the configured glow.
     *
     * @return the owned glow, or {@code null} when no glow is configured. Do not close it.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextGlow getGlow() {
        ensureOpen();
        return glow;
    }

    private void setGlow(TextGlow glow) {
        TextGlow previous = this.glow;
        this.glow = glow;
        if (previous != null && previous != glow) {
            previous.close();
        }
    }

    /**
     * Returns the configured gradient glow.
     *
     * @return the owned gradient glow, or {@code null} when none is configured.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextGradientGlow getGradientGlow() {
        ensureOpen();
        return gradientGlow;
    }

    private void setGradientGlow(TextGradientGlow gradientGlow) {
        this.gradientGlow = gradientGlow;
        this.gradientGlowColors = gradientGlow == null ? null : new int[gradientGlow.colorsInternal().length];
    }

    /**
     * Returns the configured shadow.
     *
     * @return the owned shadow, or {@code null} when no shadow is configured. Do not close it.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextShadow getShadow() {
        ensureOpen();
        return shadow;
    }

    private void setShadow(TextShadow shadow) {
        TextShadow previous = this.shadow;
        this.shadow = shadow;
        if (previous != null && previous != shadow) {
            previous.close();
        }
    }

    /**
     * Returns the configured gradient.
     *
     * @return the owned gradient, or {@code null} when no gradient is configured.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextGradient getGradient() {
        ensureOpen();
        return gradient;
    }

    private void setGradient(TextGradient gradient) {
        this.gradient = gradient;
        this.gradientColors = gradient == null ? null : new int[gradient.colorsInternal().length];
    }

    /**
     * Returns the configured bevel.
     *
     * @return the owned bevel, or {@code null} when no bevel is configured.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public TextBevel getBevel() {
        ensureOpen();
        return bevel;
    }

    private void setBevel(TextBevel bevel) {
        this.bevel = bevel;
    }

    /**
     * Applies the actor tint and parent alpha to the cached filter colors.
     *
     * @param tint the combined actor tint.
     * @param parentAlpha the accumulated alpha of the parent groups.
     * @param drawColor a reusable color instance for intermediate calculations.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public void prepare(Color tint, float parentAlpha, Color drawColor) {
        ensureOpen();
        if (outline != null) {
            drawColor.set(outline.getColor()).mul(tint);
            drawColor.a *= parentAlpha;
            outlineArgb = Color.argb8888(drawColor);
        }

        if (gradientGlow != null) {
            Color[] colors = gradientGlow.colorsInternal();
            for (int i = 0; i < colors.length; i++) {
                drawColor.set(colors[i]).mul(tint);
                drawColor.a *= parentAlpha;
                gradientGlowColors[i] = Color.argb8888(drawColor);
            }
        }

        if (gradient != null) {
            Color[] colors = gradient.colorsInternal();
            if (gradientColors == null || gradientColors.length != colors.length) {
                gradientColors = new int[colors.length];
            }
            for (int i = 0; i < colors.length; i++) {
                drawColor.set(colors[i]).mul(tint);
                drawColor.a *= parentAlpha;
                gradientColors[i] = Color.argb8888(drawColor);
            }
        }

        if (bevel != null) {
            drawColor.set(bevel.getHighlightColor()).mul(tint);
            drawColor.a *= parentAlpha;
            bevelHighlightArgb = Color.argb8888(drawColor);
            drawColor.set(bevel.getShadowColor()).mul(tint);
            drawColor.a *= parentAlpha;
            bevelShadowArgb = Color.argb8888(drawColor);
        }
    }

    /**
     * Returns the prepared outline color.
     *
     * @return the outline color in ARGB format.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public int getOutlineArgb() {
        ensureOpen();
        return outlineArgb;
    }

    /**
     * Returns the prepared gradient-glow colors.
     *
     * @return the internal ARGB color array, or {@code null} when no gradient glow is configured.
     *         The returned array is owned by this collection and must not be modified.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public int[] getGradientGlowColors() {
        ensureOpen();
        return gradientGlowColors;
    }

    /**
     * Returns the prepared gradient colors.
     *
     * @return the internal ARGB color array, or {@code null} when no gradient is configured.
     *         The returned array is owned by this collection and must not be modified.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public int[] getGradientColors() {
        ensureOpen();
        return gradientColors;
    }

    /**
     * Returns the prepared bevel highlight color.
     *
     * @return the highlight color in ARGB format.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public int getBevelHighlightArgb() {
        ensureOpen();
        return bevelHighlightArgb;
    }

    /**
     * Returns the prepared bevel shadow color.
     *
     * @return the shadow color in ARGB format.
     * @throws IllegalStateException if this collection has been disposed.
     */
    public int getBevelShadowArgb() {
        ensureOpen();
        return bevelShadowArgb;
    }

    /**
     * Releases the filter copies owned by this collection.
     *
     * <p>This method is idempotent. The original filter objects passed to {@link #addFilters(TextFilter...)}
     * are not affected.</p>
     */
    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;

        TextGlow oldGlow = glow;
        TextShadow oldShadow = shadow;
        outline = null;
        glow = null;
        gradientGlow = null;
        shadow = null;
        gradient = null;
        bevel = null;
        gradientGlowColors = null;
        gradientColors = null;

        RuntimeException failure = null;
        if (oldGlow != null) {
            try {
                oldGlow.close();
            } catch (RuntimeException exception) {
                failure = exception;
            }
        }
        if (oldShadow != null) {
            try {
                oldShadow.close();
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) throw failure;
    }

    private void ensureOpen() {
        if (disposed) {
            throw new IllegalStateException("TextFilters has been disposed");
        }
    }
}
