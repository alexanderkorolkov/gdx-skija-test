package io.github.alexanderkorolkov.text.filters;

import com.badlogic.gdx.graphics.Color;

import java.util.Objects;

/** Adds a light and dark edge to the text. */
public final class TextBevel implements TextFilter {

    private final Color highlightColor;
    private final Color shadowColor;
    private final float size;

    /**
     * Creates a bevel using the supplied highlight, shadow and depth.
     *
     * @param highlightColor color of the upper light edge.
     * @param shadowColor color of the lower dark edge.
     * @param size bevel depth in logical units; must be positive and finite.
     */
    public TextBevel(Color highlightColor, Color shadowColor, float size) {
        this.highlightColor = new Color(Objects.requireNonNull(highlightColor, "bevel highlight color"));
        this.shadowColor = new Color(Objects.requireNonNull(shadowColor, "bevel shadow color"));

        if (!(size > 0f) || !Float.isFinite(size)) {
            throw new IllegalArgumentException("Bevel size must be a positive finite number");
        }

        this.size = size;
    }

    /**
     * Returns a copy of the highlight color.
     *
     * @return an independent copy of the highlight color.
     */
    public Color getHighlightColor() {
        return new Color(highlightColor);
    }

    /**
     * Returns a copy of the shadow color.
     *
     * @return an independent copy of the shadow color.
     */
    public Color getShadowColor() {
        return new Color(shadowColor);
    }

    /**
     * Returns the bevel depth.
     *
     * @return the bevel depth in logical units.
     */
    public float getSize() {
        return size;
    }

    /** Returns an independent copy of this filter. */
    @Override
    public TextBevel clone() {
        return new TextBevel(highlightColor, shadowColor, size);
    }
}
