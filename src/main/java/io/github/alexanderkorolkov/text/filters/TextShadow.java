package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;
import io.github.humbleui.skija.ImageFilter;

import java.util.Objects;

/** Draws a blurred shadow behind the text. */
public final class TextShadow implements TextFilter {

    private final ImageFilter filter;

    private final Color color;
    private final float offsetX;
    private final float offsetY;
    private final float blur;

    private boolean closed;

    /**
     * Creates a shadow with an offset and a uniform blur radius.
     *
     * @param color shadow color; its alpha component must be greater than zero.
     * @param offsetX horizontal offset in logical units.
     * @param offsetY vertical offset in logical units.
     * @param blur blur radius in logical units; must be non-negative and finite.
     * @throws NullPointerException if {@code color} is {@code null}.
     * @throws IllegalArgumentException if an offset or blur value is not finite, or if blur is negative.
     */
    public TextShadow(Color color, float offsetX, float offsetY, float blur) {
        Objects.requireNonNull(color, "shadow color");

        if (color.a <= 0f) {
            throw new IllegalArgumentException("Shadow color must be visible");
        }

        if (!Float.isFinite(offsetX) || !Float.isFinite(offsetY) || blur < 0f || !Float.isFinite(blur)) {
            throw new IllegalArgumentException("Invalid shadow parameters");
        }

        this.color = new Color(color);
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.blur = blur;
        this.filter = ImageFilter.makeDropShadowOnly(offsetX, offsetY, blur, blur, Color.argb8888(this.color));
    }

    /**
     * Returns a copy of the shadow color.
     *
     * @return an independent copy of the shadow color.
     */
    public Color getColor() {
        return new Color(color);
    }

    /**
     * Returns the horizontal shadow offset.
     *
     * @return the horizontal offset in logical units.
     */
    public float getOffsetX() {
        return offsetX;
    }

    /**
     * Returns the vertical shadow offset.
     *
     * @return the vertical offset in logical units.
     */
    public float getOffsetY() {
        return offsetY;
    }

    /**
     * Returns the blur radius.
     *
     * @return the blur radius in logical units.
     */
    public float getBlur() {
        return blur;
    }

    /**
     * Returns the native image filter owned by this shadow.
     *
     * @return the borrowed Skija image filter. Do not close it.
     * @throws IllegalStateException if this shadow has been closed.
     */
    public ImageFilter getFilter() {
        if (closed) {
            throw new IllegalStateException("Shadow has already been closed");
        }
        return filter;
    }

    /** Releases the native image filter. Repeated calls are safe. */
    @Override
    public void close() {
        if (!closed) {
            closed = true;
            filter.close();
        }
    }

    /** Creates a new shadow with its own native image filter. */
    @Override
    public TextShadow clone() {
        if (closed) {
            throw new IllegalStateException("Shadow has already been closed");
        }

        return new TextShadow(color, offsetX, offsetY, blur);
    }
}
