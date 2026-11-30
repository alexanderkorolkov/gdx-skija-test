package io.github.alexanderkorolkov.text.render;

import com.badlogic.gdx.utils.Disposable;
import io.github.alexanderkorolkov.text.filters.TextBevel;
import io.github.alexanderkorolkov.text.filters.TextFilters;
import io.github.alexanderkorolkov.text.filters.TextGradientGlow;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.TextBlob;
import io.github.humbleui.types.Rect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

final class FilterRenderer implements Disposable {

    private static final int MAX_CACHED_BEVEL_IMAGES = 64;
    private static final int MAX_CACHED_GRADIENT_GLOW_IMAGES = 64;

    private static final int BEVEL_SUPERSAMPLE = 4;
    private static final int GRADIENT_GLOW_SUPERSAMPLE = 3;
    private static final float SQRT_TWO = 1.41421356f;
    private static final float BEVEL_INTENSITY = 0.3f;

    private final Paint maskPaint = new Paint().setAntiAlias(true);
    private boolean disposed;
    private final LinkedHashMap<BevelKey, BevelImage> bevelImages = new LinkedHashMap<>(64, 0.75f, true);
    private final LinkedHashMap<GradientGlowKey, GradientGlowImage> gradientGlowImages = new LinkedHashMap<>(64, 0.75f, true);

    PreparedEffects prepare(
        String text,
        String fontKey,
        float fontSize,
        boolean bold,
        TextBlob blob,
        TextFilters effects
    ) {
        GradientGlowImage gradientGlowImage = null;
        TextGradientGlow gradientGlow = effects.getGradientGlow();
        if (gradientGlow != null) {
            int[] colors = effects.getGradientGlowColors();
            float[] ratios = gradientGlow.getRatios();
            float blurX = gradientGlow.getBlurX();
            float blurY = gradientGlow.getBlurY();
            float strength = gradientGlow.getStrength();
            if (colors != null && ratios != null && colors.length >= 2 && colors.length == ratios.length
                && blurX >= 0f && blurY >= 0f && (blurX > 0f || blurY > 0f)
                && Float.isFinite(strength) && strength > 0f) {
                gradientGlowImage = getGradientGlowImage(
                    text, fontKey, fontSize, bold, blob, colors, ratios, blurX, blurY, strength
                );
            }
        }

        BevelImage bevelImage = null;
        TextBevel bevel = effects.getBevel();
        if (bevel != null && bevel.getSize() > 0f) {
            bevelImage = getBevelImage(
                text,
                fontKey,
                fontSize,
                bold,
                blob,
                effects.getBevelHighlightArgb(),
                effects.getBevelShadowArgb(),
                bevel.getSize()
            );
        }
        return new PreparedEffects(gradientGlowImage, bevelImage);
    }

    private BevelImage getBevelImage(
        String text,
        String fontKey,
        float fontSize,
        boolean bold,
        TextBlob blob,
        int highlightArgb,
        int shadowArgb,
        float bevelSize
    ) {
        int radius = Math.max(1, Math.round(bevelSize * BEVEL_SUPERSAMPLE));
        BevelKey key = new BevelKey(text, fontKey, Float.floatToIntBits(fontSize), bold, radius, highlightArgb, shadowArgb);
        BevelImage cached = bevelImages.get(key);
        if (cached != null) {
            return cached;
        }

        BevelImage created = createBevelImage(blob, fontSize, bold, radius, highlightArgb, shadowArgb);
        if (created != null) {
            cacheValue(bevelImages, key, created, MAX_CACHED_BEVEL_IMAGES, value -> value.image.close());
        }
        return created;
    }

    private BevelImage createBevelImage(
        TextBlob blob,
        float fontSize,
        boolean bold,
        int radius,
        int highlightArgb,
        int shadowArgb
    ) {
        Rect bounds = blob.getBounds();
        if (bounds.getWidth() <= 0f || bounds.getHeight() <= 0f) {
            return null;
        }

        int supersample = BEVEL_SUPERSAMPLE;
        float boldStroke = bold ? fontSize * 0.05f : 0f;
        int padding = radius + (int) Math.ceil(boldStroke * supersample) + 2;
        int width = (int) Math.ceil(bounds.getWidth() * supersample) + padding * 2;
        int height = (int) Math.ceil(bounds.getHeight() * supersample) + padding * 2;
        ImageInfo info = new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL);
        byte[] maskPixels = createTextMask(blob, bounds, bold, boldStroke, supersample, padding, width, height, info);
        if (maskPixels == null) {
            return null;
        }

        float[] distance = buildDistanceField(maskPixels, width, height, false);
        byte[] outputPixels = new byte[width * height * 4];
        int highlightAlpha = (highlightArgb >>> 24) & 0xFF;
        int shadowAlpha = (shadowArgb >>> 24) & 0xFF;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int pixelIndex = index * 4;
                float centerAlpha = (maskPixels[pixelIndex + 3] & 0xFF) / 255f;
                if (centerAlpha <= 0f) {
                    continue;
                }
                float depth = distance[index];
                if (depth >= radius + 0.5f) {
                    continue;
                }
                float dx = getDistance(distance, width, height, x + 1, y)
                    - getDistance(distance, width, height, x - 1, y);
                float dy = getDistance(distance, width, height, x, y + 1)
                    - getDistance(distance, width, height, x, y - 1);
                float normalLength = (float) Math.sqrt(dx * dx + dy * dy);
                if (normalLength < 0.001f) {
                    continue;
                }
                float lighting = (dx + dy) / (normalLength * SQRT_TWO);
                if (Math.abs(lighting) < 0.01f) {
                    continue;
                }
                float t = Math.max(0f, Math.min(1f, (depth - 0.5f) / radius));
                float coverage = 1f - t * t * (3f - 2f * t);
                int color = lighting > 0f ? highlightArgb : shadowArgb;
                int colorAlpha = lighting > 0f ? highlightAlpha : shadowAlpha;
                int alpha = Math.round(centerAlpha * coverage * Math.abs(lighting) * BEVEL_INTENSITY * colorAlpha);
                if (alpha <= 0) {
                    continue;
                }
                int red = (color >>> 16) & 0xFF;
                int green = (color >>> 8) & 0xFF;
                int blue = color & 0xFF;
                outputPixels[pixelIndex] = (byte) (red * alpha / 255);
                outputPixels[pixelIndex + 1] = (byte) (green * alpha / 255);
                outputPixels[pixelIndex + 2] = (byte) (blue * alpha / 255);
                outputPixels[pixelIndex + 3] = (byte) alpha;
            }
        }

        Image image = Image.makeRasterFromBytes(info, outputPixels, (long) width * 4L);
        return new BevelImage(image, bounds.getLeft() - padding / (float) supersample, bounds.getTop() - padding / (float) supersample);
    }

    private GradientGlowImage getGradientGlowImage(
        String text,
        String fontKey,
        float fontSize,
        boolean bold,
        TextBlob blob,
        int[] colors,
        float[] ratios,
        float blurX,
        float blurY,
        float strength
    ) {
        GradientGlowKey key = new GradientGlowKey(
            text,
            fontKey,
            Float.floatToIntBits(fontSize),
            bold,
            Float.floatToIntBits(blurX),
            Float.floatToIntBits(blurY),
            Float.floatToIntBits(strength),
            colors,
            ratios
        );
        GradientGlowImage cached = gradientGlowImages.get(key);
        if (cached != null) {
            return cached;
        }

        GradientGlowImage created = createGradientGlowImage(blob, fontSize, bold, colors, ratios, blurX, blurY, strength);
        if (created != null) {
            cacheValue(gradientGlowImages, key, created, MAX_CACHED_GRADIENT_GLOW_IMAGES, value -> value.image.close());
        }
        return created;
    }

    private GradientGlowImage createGradientGlowImage(
        TextBlob blob,
        float fontSize,
        boolean bold,
        int[] colors,
        float[] ratios,
        float blurX,
        float blurY,
        float strength
    ) {
        Rect bounds = blob.getBounds();
        if (bounds.getWidth() <= 0f || bounds.getHeight() <= 0f) {
            return null;
        }

        int supersample = GRADIENT_GLOW_SUPERSAMPLE;
        float maxBlur = Math.max(blurX, blurY);
        int padding = Math.max(2, (int) Math.ceil(maxBlur * 3f * supersample) + 2);
        float boldStroke = bold ? fontSize * 0.05f : 0f;
        padding += (int) Math.ceil(boldStroke * supersample);
        int width = (int) Math.ceil(bounds.getWidth() * supersample) + padding * 2;
        int height = (int) Math.ceil(bounds.getHeight() * supersample) + padding * 2;
        ImageInfo info = new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL);
        byte[] maskPixels = createTextMask(blob, bounds, bold, boldStroke, supersample, padding, width, height, info);
        if (maskPixels == null) {
            return null;
        }

        float[] distance = buildDistanceField(maskPixels, width, height, true);
        byte[] outputPixels = new byte[width * height * 4];
        float maxDistance = Math.max(1f, maxBlur * 3f * supersample);
        float sigmaX = Math.max(0.5f, blurX * supersample);
        float sigmaY = Math.max(0.5f, blurY * supersample);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                float d = distance[index];
                if (d > maxDistance) {
                    continue;
                }
                float dx = getDistance(distance, width, height, x + 1, y)
                    - getDistance(distance, width, height, x - 1, y);
                float dy = getDistance(distance, width, height, x, y + 1)
                    - getDistance(distance, width, height, x, y - 1);
                float normalLength = (float) Math.sqrt(dx * dx + dy * dy);
                float nx = normalLength > 0.001f ? dx / normalLength : 0f;
                float ny = normalLength > 0.001f ? dy / normalLength : 0f;
                float sigma = (float) Math.sqrt(nx * nx * sigmaX * sigmaX + ny * ny * sigmaY * sigmaY);
                if (sigma < 0.5f) {
                    sigma = Math.max(sigmaX, sigmaY);
                }
                float gaussian = 0.65f * (float) Math.exp(-0.5f * (d / sigma) * (d / sigma));
                float ratio = Math.min(1f, d / maxDistance);
                int color = sampleGradientColor(colors, ratios, ratio);
                float colorAlpha = ((color >>> 24) & 0xFF) / 255f;
                float baseAlpha = Math.min(1f, gaussian * colorAlpha);
                float alphaValue = 1f - (float) Math.pow(1f - baseAlpha, strength);
                int alpha = Math.round(alphaValue * 255f);
                if (alpha <= 0) {
                    continue;
                }
                int pixelIndex = index * 4;
                int red = (color >>> 16) & 0xFF;
                int green = (color >>> 8) & 0xFF;
                int blue = color & 0xFF;
                outputPixels[pixelIndex] = (byte) (red * alpha / 255);
                outputPixels[pixelIndex + 1] = (byte) (green * alpha / 255);
                outputPixels[pixelIndex + 2] = (byte) (blue * alpha / 255);
                outputPixels[pixelIndex + 3] = (byte) alpha;
            }
        }

        Image image = Image.makeRasterFromBytes(info, outputPixels, (long) width * 4L);
        return new GradientGlowImage(image, bounds.getLeft() - padding / (float) supersample, bounds.getTop() - padding / (float) supersample);
    }

    private byte[] createTextMask(
        TextBlob blob,
        Rect bounds,
        boolean bold,
        float boldStroke,
        int supersample,
        int padding,
        int width,
        int height,
        ImageInfo info
    ) {
        try (Surface maskSurface = Surface.makeRaster(ImageInfo.makeN32Premul(width, height));
             Bitmap bitmap = new Bitmap()) {
            Canvas maskCanvas = maskSurface.getCanvas();
            maskCanvas.scale(supersample, supersample);
            maskPaint.setShader(null);
            maskPaint.setImageFilter(null);
            maskPaint.setColor(0xFFFFFFFF);
            maskPaint.setMode(bold ? PaintMode.STROKE_AND_FILL : PaintMode.FILL);
            maskPaint.setStrokeWidth(boldStroke);
            maskCanvas.drawTextBlob(
                blob,
                padding / (float) supersample - bounds.getLeft(),
                padding / (float) supersample - bounds.getTop(),
                maskPaint
            );
            try (Image snapshot = maskSurface.makeImageSnapshot()) {
                if (!bitmap.allocPixels(info) || !snapshot.readPixels(bitmap)) {
                    return null;
                }
                return bitmap.readPixels();
            }
        }
    }

    private float[] buildDistanceField(byte[] pixels, int width, int height, boolean fromOpaquePixels) {
        int size = width * height;
        float infinity = width + height;
        float[] distance = new float[size];
        for (int i = 0; i < size; i++) {
            boolean opaque = (pixels[i * 4 + 3] & 0xFF) >= 128;
            distance[i] = opaque == fromOpaquePixels ? 0f : infinity;
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                float d = distance[i];
                if (x > 0) {
                    d = Math.min(d, distance[i - 1] + 1f);
                }
                if (y > 0) {
                    d = Math.min(d, distance[i - width] + 1f);
                }
                if (x > 0 && y > 0) {
                    d = Math.min(d, distance[i - width - 1] + SQRT_TWO);
                }
                if (x + 1 < width && y > 0) {
                    d = Math.min(d, distance[i - width + 1] + SQRT_TWO);
                }
                distance[i] = d;
            }
        }
        for (int y = height - 1; y >= 0; y--) {
            for (int x = width - 1; x >= 0; x--) {
                int i = y * width + x;
                float d = distance[i];
                if (x + 1 < width) {
                    d = Math.min(d, distance[i + 1] + 1f);
                }
                if (y + 1 < height) {
                    d = Math.min(d, distance[i + width] + 1f);
                }
                if (x + 1 < width && y + 1 < height) {
                    d = Math.min(d, distance[i + width + 1] + SQRT_TWO);
                }
                if (x > 0 && y + 1 < height) {
                    d = Math.min(d, distance[i + width - 1] + SQRT_TWO);
                }
                distance[i] = d;
            }
        }
        return distance;
    }

    private float getDistance(float[] distance, int width, int height, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return 0f;
        }
        return distance[y * width + x];
    }

    private int sampleGradientColor(int[] colors, float[] ratios, float ratio) {
        if (ratio <= ratios[0]) {
            return colors[0];
        }
        for (int i = 1; i < colors.length; i++) {
            if (ratio <= ratios[i]) {
                float range = ratios[i] - ratios[i - 1];
                float t = range <= 0f ? 1f : (ratio - ratios[i - 1]) / range;
                return interpolateColor(colors[i - 1], colors[i], t);
            }
        }
        return colors[colors.length - 1];
    }

    private int interpolateColor(int first, int second, float t) {
        int a = Math.round(((first >>> 24) & 0xFF) + (((second >>> 24) & 0xFF) - ((first >>> 24) & 0xFF)) * t);
        int r = Math.round(((first >>> 16) & 0xFF) + (((second >>> 16) & 0xFF) - ((first >>> 16) & 0xFF)) * t);
        int g = Math.round(((first >>> 8) & 0xFF) + (((second >>> 8) & 0xFF) - ((first >>> 8) & 0xFF)) * t);
        int b = Math.round((first & 0xFF) + ((second & 0xFF) - (first & 0xFF)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private <K, V> void cacheValue(
        LinkedHashMap<K, V> cache,
        K key,
        V value,
        int capacity,
        Consumer<V> disposeValue
    ) {
        cache.put(key, value);
        RuntimeException failure = null;
        while (cache.size() > capacity) {
            Iterator<Map.Entry<K, V>> iterator = cache.entrySet().iterator();
            if (!iterator.hasNext()) break;
            Map.Entry<K, V> eldest = iterator.next();
            iterator.remove();
            try {
                disposeValue.accept(eldest.getValue());
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }
        if (failure != null) throw failure;
    }

    void clear() {
        ensureOpen();
        RuntimeException failure = clearCaches(null);
        if (failure != null) throw failure;
    }

    private RuntimeException clearCaches(RuntimeException failure) {
        failure = closeValues(bevelImages, value -> value.image.close(), failure);
        return closeValues(gradientGlowImages, value -> value.image.close(), failure);
    }

    private void ensureOpen() {
        if (disposed) throw new IllegalStateException("FilterRenderer has been disposed");
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        RuntimeException failure = clearCaches(null);
        try {
            maskPaint.close();
        } catch (RuntimeException exception) {
            if (failure == null) failure = exception;
            else failure.addSuppressed(exception);
        }
        if (failure != null) throw failure;
    }

    private <K, V> RuntimeException closeValues(LinkedHashMap<K, V> cache, Consumer<V> closeValue, RuntimeException failure) {
        ArrayList<V> values = new ArrayList<>(cache.values());
        cache.clear();
        for (V value : values) {
            try {
                closeValue.accept(value);
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }
        return failure;
    }

    static final class PreparedEffects {
        private final GradientGlowImage gradientGlowImage;
        private final BevelImage bevelImage;

        private PreparedEffects(GradientGlowImage gradientGlowImage, BevelImage bevelImage) {
            this.gradientGlowImage = gradientGlowImage;
            this.bevelImage = bevelImage;
        }

        boolean drawGradientGlow(Canvas canvas, float x, float baselineY) {
            if (gradientGlowImage == null) {
                return false;
            }
            canvas.save();
            try {
                canvas.scale(1f / GRADIENT_GLOW_SUPERSAMPLE, 1f / GRADIENT_GLOW_SUPERSAMPLE);
                canvas.drawImage(
                    gradientGlowImage.image,
                    (x + gradientGlowImage.offsetX) * GRADIENT_GLOW_SUPERSAMPLE,
                    (baselineY + gradientGlowImage.offsetY) * GRADIENT_GLOW_SUPERSAMPLE
                );
            } finally {
                canvas.restore();
            }
            return true;
        }

        void drawBevel(Canvas canvas, float x, float baselineY) {
            if (bevelImage == null) {
                return;
            }
            canvas.save();
            try {
                canvas.scale(1f / BEVEL_SUPERSAMPLE, 1f / BEVEL_SUPERSAMPLE);
                canvas.drawImage(
                    bevelImage.image,
                    (x + bevelImage.offsetX) * BEVEL_SUPERSAMPLE,
                    (baselineY + bevelImage.offsetY) * BEVEL_SUPERSAMPLE
                );
            } finally {
                canvas.restore();
            }
        }
    }

    private static final class BevelImage {
        private final Image image;
        private final float offsetX;
        private final float offsetY;

        private BevelImage(Image image, float offsetX, float offsetY) {
            this.image = image;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
        }
    }

    private static final class BevelKey {
        private final String text;
        private final String fontKey;
        private final int sizeBits;
        private final boolean bold;
        private final int radius;
        private final int highlightArgb;
        private final int shadowArgb;

        private BevelKey(String text, String fontKey, int sizeBits, boolean bold, int radius, int highlightArgb, int shadowArgb) {
            this.text = text;
            this.fontKey = fontKey;
            this.sizeBits = sizeBits;
            this.bold = bold;
            this.radius = radius;
            this.highlightArgb = highlightArgb;
            this.shadowArgb = shadowArgb;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) {
                return true;
            }
            if (!(object instanceof BevelKey)) {
                return false;
            }
            BevelKey other = (BevelKey) object;
            return sizeBits == other.sizeBits
                && bold == other.bold
                && radius == other.radius
                && highlightArgb == other.highlightArgb
                && shadowArgb == other.shadowArgb
                && fontKey.equals(other.fontKey)
                && text.equals(other.text);
        }

        @Override
        public int hashCode() {
            return Objects.hash(text, fontKey, sizeBits, bold, radius, highlightArgb, shadowArgb);
        }
    }

    private static final class GradientGlowImage {
        private final Image image;
        private final float offsetX;
        private final float offsetY;

        private GradientGlowImage(Image image, float offsetX, float offsetY) {
            this.image = image;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
        }
    }

    private static final class GradientGlowKey {
        private final String text;
        private final String fontKey;
        private final int sizeBits;
        private final boolean bold;
        private final int blurXBits;
        private final int blurYBits;
        private final int strengthBits;
        private final int[] colors;
        private final float[] ratios;

        private GradientGlowKey(
            String text,
            String fontKey,
            int sizeBits,
            boolean bold,
            int blurXBits,
            int blurYBits,
            int strengthBits,
            int[] colors,
            float[] ratios
        ) {
            this.text = text;
            this.fontKey = fontKey;
            this.sizeBits = sizeBits;
            this.bold = bold;
            this.blurXBits = blurXBits;
            this.blurYBits = blurYBits;
            this.strengthBits = strengthBits;
            this.colors = colors.clone();
            this.ratios = ratios.clone();
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) {
                return true;
            }
            if (!(object instanceof GradientGlowKey)) {
                return false;
            }
            GradientGlowKey other = (GradientGlowKey) object;
            return sizeBits == other.sizeBits
                && bold == other.bold
                && blurXBits == other.blurXBits
                && blurYBits == other.blurYBits
                && strengthBits == other.strengthBits
                && fontKey.equals(other.fontKey)
                && text.equals(other.text)
                && Arrays.equals(colors, other.colors)
                && Arrays.equals(ratios, other.ratios);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(text, fontKey, sizeBits, bold, blurXBits, blurYBits, strengthBits);
            result = 31 * result + Arrays.hashCode(colors);
            result = 31 * result + Arrays.hashCode(ratios);
            return result;
        }
    }
}
