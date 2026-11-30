package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;

import java.util.Objects;

/** Draws an outline around the text. */
public final class TextOutline implements TextFilter {

    private final Color color;
    private final float thickness;

    /**
     * Creates an outline with the given color and stroke width.
     *
     * @param color outline color.
     * @param thickness stroke width in logical units; must be positive and finite.
     */
    public TextOutline(Color color, float thickness) {
        this.color = new Color(Objects.requireNonNull(color, "outline color"));

        if (!(thickness > 0f) || !Float.isFinite(thickness)) {
            throw new IllegalArgumentException("Outline width must be a positive finite number");
        }

        this.thickness = thickness;
    }

    /**
     * Returns a copy of the outline color.
     *
     * @return an independent copy of the outline color.
     */
    public Color getColor() {
        return new Color(color);
    }

    /**
     * Returns the outline width.
     *
     * @return the stroke width in logical units.
     */
    public float getThickness() {
        return thickness;
    }

    /** Returns an independent copy of this filter. */
    @Override
    public TextOutline clone() {
        return new TextOutline(color, thickness);
    }
}
