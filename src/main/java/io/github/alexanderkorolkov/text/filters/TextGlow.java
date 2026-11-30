package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;
import io.github.humbleui.skija.ImageFilter;

import java.util.Objects;

/** Adds a blurred colored glow around the text. */
public final class TextGlow implements TextFilter {

    private final ImageFilter filter;
    private final float strength;

    private final Color color;
    private final float blurX;
    private final float blurY;

    private boolean closed;

    /**
     * Creates a glow with independent horizontal and vertical blur radii.
     *
     * @param color glow color; its alpha component must be greater than zero.
     * @param blurX horizontal blur radius in logical units.
     * @param blurY vertical blur radius in logical units.
     * @param strength glow intensity; must be positive and finite.
     * @throws NullPointerException if {@code color} is {@code null}.
     * @throws IllegalArgumentException if the color or blur parameters are invalid.
     */
    public TextGlow(Color color, float blurX, float blurY, float strength) {
        Objects.requireNonNull(color, "glow color");

        if (color.a <= 0f) {
            throw new IllegalArgumentException("Glow color must be visible");
        }

        if (!Float.isFinite(blurX) || !Float.isFinite(blurY) || !Float.isFinite(strength)
            || blurX < 0f || blurY < 0f || (blurX == 0f && blurY == 0f) || !(strength > 0f)) {
            throw new IllegalArgumentException("Invalid glow parameters");
        }

        this.color = new Color(color);
        this.blurX = blurX;
        this.blurY = blurY;
        this.filter = ImageFilter.makeDropShadowOnly(0f, 0f, blurX, blurY, Color.argb8888(this.color));
        this.strength = strength;
    }

    /**
     * Returns the native image filter owned by this glow.
     *
     * @return the borrowed Skija image filter. Do not close it.
     * @throws IllegalStateException if this glow has been closed.
     */
    public ImageFilter getFilter() {
        if (closed) {
            throw new IllegalStateException("Glow has already been closed");
        }

        return filter;
    }

    /**
     * Returns a copy of the glow color.
     *
     * @return an independent copy of the glow color.
     */
    public Color getColor() {
        return new Color(color);
    }

    /**
     * Returns the horizontal blur radius.
     *
     * @return the horizontal blur radius in logical units.
     */
    public float getBlurX() {
        return blurX;
    }

    /**
     * Returns the vertical blur radius.
     *
     * @return the vertical blur radius in logical units.
     */
    public float getBlurY() {
        return blurY;
    }

    /**
     * Returns the glow strength.
     *
     * @return the configured glow intensity.
     */
    public float getStrength() {
        return strength;
    }

    /** Releases the native image filter. Repeated calls are safe. */
    @Override
    public void close() {
        if (!closed) {
            closed = true;
            filter.close();
        }
    }

    /** Creates a new glow with its own native image filter. */
    @Override
    public TextGlow clone() {
        if (closed) {
            throw new IllegalStateException("Glow has already been closed");
        }

        return new TextGlow(color, blurX, blurY, strength);
    }

}
