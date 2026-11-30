package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;

/** Adds a multi-color glow around the text. */
public final class TextGradientGlow implements TextFilter {

    private final Color[] colors;
    private final float[] ratios;

    private final float blurX;
    private final float blurY;

    private final float strength;

    /**
     * Creates a multi-color glow using the supplied stops and blur radii.
     *
     * @param colors gradient stop colors; at least two colors are required.
     * @param ratios stop positions in the range {@code [0, 1]}, in ascending order.
     * @param blurX horizontal blur radius in logical units.
     * @param blurY vertical blur radius in logical units.
     * @param strength glow intensity; must be positive and finite.
     * @throws IllegalArgumentException if the arrays, stops or blur parameters are invalid.
     */
    public TextGradientGlow(Color[] colors, float[] ratios, float blurX, float blurY, float strength) {
        if (colors == null || ratios == null || colors.length < 2 || colors.length != ratios.length) {
            throw new IllegalArgumentException("At least two matching gradient colors and ratios are required");
        }

        if (!Float.isFinite(blurX) || !Float.isFinite(blurY) || !Float.isFinite(strength)
            || blurX < 0f || blurY < 0f || (blurX == 0f && blurY == 0f) || !(strength > 0f)) {
            throw new IllegalArgumentException("Invalid gradient glow parameters");
        }

        this.colors = new Color[colors.length];
        this.ratios = ratios.clone();
        for (int i = 0; i < colors.length; i++) {

            if (colors[i] == null || !Float.isFinite(this.ratios[i])
                || this.ratios[i] < 0f || this.ratios[i] > 1f
                || (i > 0 && this.ratios[i] <= this.ratios[i - 1])) {
                throw new IllegalArgumentException("Invalid gradient color or ratio at index " + i);
            }

            this.colors[i] = new Color(colors[i]);
        }
        if (this.ratios[0] != 0f || this.ratios[this.ratios.length - 1] != 1f) {
            throw new IllegalArgumentException("Gradient ratios must start at 0 and end at 1");
        }
        this.blurX = blurX;
        this.blurY = blurY;
        this.strength = strength;
    }

    /**
     * Returns copies of the glow stop colors.
     *
     * @return an array containing independent color copies.
     */
    public Color[] getColors() {
        Color[] copy = new Color[colors.length];
        for (int i = 0; i < colors.length; i++) {
            copy[i] = new Color(colors[i]);
        }
        return copy;
    }

    Color[] colorsInternal() {
        return colors;
    }

    /**
     * Returns a copy of the color-stop positions.
     *
     * @return an independent copy of the stop positions.
     */
    public float[] getRatios() {
        return ratios.clone();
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

    /** Returns an independent copy of this filter. */
    @Override
    public TextGradientGlow clone() {
        return new TextGradientGlow(colors, ratios, blurX, blurY, strength);
    }
}
