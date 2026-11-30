package io.github.alexanderkorolkov.text.render;

/** Font and text measurements returned by the renderer. */
public final class FontMetrics {

    private final float width;
    private final float ascent;
    private final float descent;
    private final float leading;

    private final float textTop;

    /**
     * Creates a measurement result in logical coordinate units.
     *
     * @param width measured advance width
     * @param ascent distance from the baseline to the top of the font metrics
     * @param descent distance from the baseline to the bottom of the font metrics
     * @param leading additional line spacing
     * @param textTop top of the shaped glyph bounds relative to the baseline
     */
    public FontMetrics(float width, float ascent, float descent, float leading, float textTop) {
        this.width = width;
        this.ascent = ascent;
        this.descent = descent;
        this.leading = leading;
        this.textTop = textTop;
    }

    /** Returns the measured text width.
     *
     * @return the measured advance width
     */
    public float getWidth() {
        return width;
    }

    /** Returns the distance from the baseline to the top of the font metrics.
     *
     * @return the font ascent, expressed as a negative distance from the baseline
     */
    public float getAscent() {
        return ascent;
    }

    /** Returns the distance from the baseline to the bottom of the font metrics.
     *
     * @return the font descent, expressed as a positive distance from the baseline
     */
    public float getDescent() {
        return descent;
    }

    /** Returns the additional line spacing supplied by the font.
     *
     * @return the additional line spacing
     */
    public float getLeading() {
        return leading;
    }

    /** Returns ascent-to-descent height plus leading.
     *
     * @return the ascent-to-descent height plus leading
     */
    public float getHeight() {
        return descent - ascent + leading;
    }

    /** Returns the top of the actual shaped glyph bounds relative to the baseline.
     *
     * @return the top of the shaped glyph bounds relative to the baseline
     */
    public float getTextTop() {
        return textTop;
    }
}
