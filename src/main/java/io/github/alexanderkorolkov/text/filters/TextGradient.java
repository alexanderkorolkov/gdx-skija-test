package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;

/** Fills the text with a linear color gradient. */
public final class TextGradient implements TextFilter {

    private final Color[] colors;
    private final float[] ratios;
    private final float angle;

    /**
     * Creates a vertical gradient.
     *
     * @param colors gradient stop colors; at least two colors are required.
     * @param ratios stop positions in the range {@code [0, 1]}, in ascending order.
     */
    public TextGradient(Color[] colors, float[] ratios) {
        this(colors, ratios, 90f);
    }

    /**
     * Creates a gradient with color stops and an angle in degrees.
     *
     * @param colors gradient stop colors; at least two colors are required.
     * @param ratios stop positions in the range {@code [0, 1]}, in ascending order.
     * @param angle gradient angle in degrees.
     * @throws IllegalArgumentException if the arrays do not match or contain invalid stops.
     */
    public TextGradient(Color[] colors, float[] ratios, float angle) {
        if (colors == null || ratios == null || colors.length < 2 || colors.length != ratios.length) {
            throw new IllegalArgumentException("Colors and ratios must have the same length (at least 2)");
        }

        if (!Float.isFinite(angle)) {
            throw new IllegalArgumentException("Gradient angle must be finite");
        }

        this.colors = new Color[colors.length];
        this.ratios = ratios.clone();

        for (int i = 0; i < colors.length; i++) {
            if (colors[i] == null) {
                throw new IllegalArgumentException("Gradient colors cannot contain null");
            }

            this.colors[i] = new Color(colors[i]);

            if (!Float.isFinite(ratios[i]) || ratios[i] < 0f || ratios[i] > 1f) {
                throw new IllegalArgumentException("Gradient ratios must be between 0 and 1");
            }

            if (i > 0 && ratios[i] <= ratios[i - 1]) {
                throw new IllegalArgumentException("Gradient ratios must be in ascending order");
            }
        }

        if (ratios[0] != 0f || ratios[ratios.length - 1] != 1f) {
            throw new IllegalArgumentException("Gradient ratios must start at 0 and end at 1");
        }

        this.angle = ((angle % 360f) + 360f) % 360f;
    }

    /**
     * Returns copies of the gradient stop colors.
     *
     * @return an array containing independent color copies.
     */
    public Color[] getColors() {
        Color[] result = new Color[colors.length];

        for (int i = 0; i < colors.length; i++) {
            result[i] = new Color(colors[i]);
        }

        return result;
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
     * Returns the gradient angle.
     *
     * @return the angle in degrees, normalized to the range {@code [0, 360)}.
     */
    public float getAngle() {
        return angle;
    }

    /** Returns an independent copy of this filter. */
    @Override
    public TextGradient clone() {
        return new TextGradient(colors, ratios, angle);
    }
}
