package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.graphics.Color;

import java.util.Arrays;
import java.util.Objects;

/**
 * Text and paragraph formatting.
 *
 * <p>A {@code null} property is left unchanged when this format is merged into another one.
 * Text ranges use UTF-16 offsets and follow the half-open {@code [start, end)} convention.</p>
 */
public final class TextFormat {
    /** Controls horizontal alignment of a paragraph. */
    public enum Align {
        /** Aligns text to the leading edge. */
        LEFT,
        /** Centers text within the available line width. */
        CENTER,
        /** Aligns text to the trailing edge. */
        RIGHT,
        /** Distributes spacing between words to fill the line width. */
        JUSTIFY
    }

    public enum VerticalAlign {
        TOP,
        CENTER,
        BOTTOM
    }

    private String font;
    private Float size;
    private Integer color;
    private Boolean bold;
    private Boolean italic;
    private Boolean underline;
    private Boolean strikethrough;
    private Float letterSpacing;
    private String url;
    private String target;
    private Align align;
    private VerticalAlign verticalAlign = VerticalAlign.CENTER;
    private Float leftMargin;
    private Float rightMargin;
    private Float indent;
    private Float leading;
    private Float blockIndent;
    private Boolean bullet;
    private float[] tabStops;

    /**
     * Creates a format with no properties set.
     */
    public TextFormat() {
    }

    /**
     * Creates an independent copy of another format.
     *
     * @param source the format to copy.
     * @throws NullPointerException if {@code source} is {@code null}.
     */
    public TextFormat(TextFormat source) {
        set(source);
    }

    /**
     * Returns the registered font key, or null when no face is specified.
     *
     * @return the registered font key, or {@code null} when no face is specified.
     */
    public String getFont() {
        return font;
    }

    /**
     * Sets the registered font key to use for this range.
     *
     * @param value the registered font key, or {@code null} to leave the font unspecified.
     * @return the updated format.
     */
    public TextFormat setFont(String value) {
        font = value == null || value.trim().isEmpty() ? null : value.trim();
        return this;
    }

    /**
     * Returns the font size, or null when it is not specified.
     *
     * @return the font size in logical units, or {@code null} when unspecified.
     */
    public Float getSize() {
        return size;
    }

    /**
     * Sets the font size in logical units. Pass null to leave it unspecified.
     *
     * @param value the font size in logical units, or {@code null} to leave it unspecified.
     * @return the updated format.
     */
    public TextFormat setSize(Float value) {
        if (value != null && (!(value > 0f) || !Float.isFinite(value))) {
            throw new IllegalArgumentException("Font size must be positive and finite");
        }
        size = value;
        return this;
    }

    /**
     * Returns the packed ARGB color, or null when no color is specified.
     *
     * @return the packed ARGB color, or {@code null} when unspecified.
     */
    public Integer getColor() {
        return color;
    }

    /**
     * Writes the ARGB color into {@code output}, or returns null when no color is set.
     *
     * @param output the color instance to receive the value.
     * @return the supplied output color, or {@code null} when no color is specified.
     */
    public Color getColor(Color output) {
        if (color == null) return null;
        return output.set(
            ((color >>> 16) & 255) / 255f,
            ((color >>> 8) & 255) / 255f,
            (color & 255) / 255f,
            ((color >>> 24) & 255) / 255f
        );
    }

    /**
     * Sets the color as a packed ARGB integer.
     *
     * @param value the color value, or {@code null} to leave the color unspecified.
     * @return the updated format.
     */
    public TextFormat setColor(Integer value) {
        color = value;
        return this;
    }

    /**
     * Copies the supplied libGDX color into this format.
     *
     * @param value the color value, or {@code null} to leave the color unspecified.
     * @return the updated format.
     */
    public TextFormat setColor(Color value) {
        color = value == null ? null : Color.argb8888(value);
        return this;
    }

    /**
     * Returns the bold setting, or null when it is unspecified.
     *
     * @return the bold setting, or {@code null} when unspecified.
     */
    public Boolean getBold() {
        return bold;
    }

    /**
     * Sets bold styling, or clears the property when null is supplied.
     *
     * @param value the bold setting, or {@code null} to leave it unspecified.
     * @return the updated format.
     */
    public TextFormat setBold(Boolean value) {
        bold = value;
        return this;
    }

    /**
     * Returns the italic setting, or null when it is unspecified.
     *
     * @return the italic setting, or {@code null} when unspecified.
     */
    public Boolean getItalic() {
        return italic;
    }

    /**
     * Sets italic styling, or clears the property when null is supplied.
     *
     * @param value the italic setting, or {@code null} to leave it unspecified.
     * @return the updated format.
     */
    public TextFormat setItalic(Boolean value) {
        italic = value;
        return this;
    }

    /**
     * Returns the underline setting, or null when it is unspecified.
     *
     * @return the underline setting, or {@code null} when unspecified.
     */
    public Boolean getUnderline() {
        return underline;
    }

    /**
     * Sets underline styling, or clears the property when null is supplied.
     *
     * @param value the underline setting, or {@code null} to leave it unspecified.
     * @return the updated format.
     */
    public TextFormat setUnderline(Boolean value) {
        underline = value;
        return this;
    }

    /**
     * Returns the strikethrough setting, or null when it is unspecified.
     *
     * @return the strikethrough setting, or {@code null} when unspecified.
     */
    public Boolean getStrikethrough() {
        return strikethrough;
    }

    /**
     * Sets strikethrough styling, or clears the property when null is supplied.
     *
     * @param value the strikethrough setting, or {@code null} to leave it unspecified.
     * @return the updated format.
     */
    public TextFormat setStrikethrough(Boolean value) {
        strikethrough = value;
        return this;
    }

    /**
     * Returns the letter spacing, or null when it is unspecified.
     *
     * @return the additional letter spacing, or {@code null} when unspecified.
     */
    public Float getLetterSpacing() {
        return letterSpacing;
    }

    /**
     * Sets additional letter spacing in logical units.
     *
     * @param value the additional letter spacing in logical units, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setLetterSpacing(Float value) {
        if (value != null && !Float.isFinite(value)) {
            throw new IllegalArgumentException("Letter spacing must be finite");
        }
        letterSpacing = value;
        return this;
    }

    /**
     * Returns the link URL associated with this format.
     *
     * @return the link URL, or {@code null} when unspecified.
     */
    public String getUrl() {
        return url;
    }

    /**
     * Sets the link URL associated with the formatted range.
     *
     * @param value the link URL, or {@code null} to clear it.
     * @return the updated format.
     */
    public TextFormat setUrl(String value) {
        url = value;
        return this;
    }

    /**
     * Returns the link target associated with this format.
     *
     * @return the link target, or {@code null} when unspecified.
     */
    public String getTarget() {
        return target;
    }

    /**
     * Sets the link target associated with the formatted range.
     *
     * @param value the link target, or {@code null} to clear it.
     * @return the updated format.
     */
    public TextFormat setTarget(String value) {
        target = value;
        return this;
    }

    /**
     * Returns the paragraph alignment, or null when it is unspecified.
     *
     * @return the paragraph alignment, or {@code null} when unspecified.
     */
    public Align getAlign() {
        return align;
    }

    /**
     * Sets paragraph alignment.
     *
     * @param value the paragraph alignment, or {@code null} to leave it unspecified.
     * @return the updated format.
     */
    public TextFormat setAlign(Align value) {
        align = value;
        return this;
    }

    public VerticalAlign getVerticalAlign() {
        return verticalAlign;
    }

    public TextFormat setVerticalAlign(VerticalAlign verticalAlign) {
        this.verticalAlign = Objects.requireNonNull(verticalAlign, "verticalAlign");
        return this;
    }

    /**
     * Returns the paragraph left margin, or null when it is unspecified.
     *
     * @return the paragraph left margin in logical units, or {@code null} when unspecified.
     */
    public Float getLeftMargin() {
        return leftMargin;
    }

    /**
     * Sets the paragraph left margin in logical units.
     *
     * @param value the paragraph left margin in logical units, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setLeftMargin(Float value) {
        leftMargin = finite(value);
        return this;
    }

    /**
     * Returns the paragraph right margin, or null when it is unspecified.
     *
     * @return the paragraph right margin in logical units, or {@code null} when unspecified.
     */
    public Float getRightMargin() {
        return rightMargin;
    }

    /**
     * Sets the paragraph right margin in logical units.
     *
     * @param value the paragraph right margin in logical units, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setRightMargin(Float value) {
        rightMargin = finite(value);
        return this;
    }

    /**
     * Returns the first-line indent, or null when it is unspecified.
     *
     * @return the first-line indent in logical units, or {@code null} when unspecified.
     */
    public Float getIndent() {
        return indent;
    }

    /**
     * Sets the first-line indent in logical units.
     *
     * @param value the first-line indent in logical units, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setIndent(Float value) {
        indent = finite(value);
        return this;
    }

    /**
     * Returns the additional line spacing, or null when it is unspecified.
     *
     * @return the additional line spacing in logical units, or {@code null} when unspecified.
     */
    public Float getLeading() {
        return leading;
    }

    /**
     * Sets the additional line spacing in logical units.
     *
     * @param value the additional line spacing in logical units, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setLeading(Float value) {
        leading = finite(value);
        return this;
    }

    /**
     * Returns the block indent, or null when it is unspecified.
     *
     * @return the block indent in logical units, or {@code null} when unspecified.
     */
    public Float getBlockIndent() {
        return blockIndent;
    }

    /**
     * Sets the block indent in logical units.
     *
     * @param value the block indent in logical units, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setBlockIndent(Float value) {
        blockIndent = finite(value);
        return this;
    }

    /**
     * Returns whether the paragraph uses a bullet, or null when unspecified.
     *
     * @return the bullet setting, or {@code null} when unspecified.
     */
    public Boolean getBullet() {
        return bullet;
    }

    /**
     * Enables or disables the paragraph bullet.
     *
     * @param value whether to show a paragraph bullet, or {@code null}.
     * @return the updated format.
     */
    public TextFormat setBullet(Boolean value) {
        bullet = value;
        return this;
    }

    /**
     * Returns a copy of the configured tab-stop positions.
     *
     * @return a copy of the configured tab-stop positions, or {@code null} when none are set.
     */
    public float[] getTabStops() {
        return tabStops == null ? null : tabStops.clone();
    }

    /**
     * Sets tab-stop positions. The supplied array is copied.
     *
     * @param value the tab-stop positions in logical units, or {@code null} to clear them.
     * @return the updated format.
     */
    public TextFormat setTabStops(float[] value) {
        if (value == null) {
            tabStops = null;
            return this;
        }
        float[] copy = value.clone();
        float previous = -1f;
        for (float stop : copy) {
            if (!Float.isFinite(stop) || stop < 0f || stop <= previous) {
                throw new IllegalArgumentException("Tab stops must be ascending non-negative values");
            }
            previous = stop;
        }
        tabStops = copy;
        return this;
    }

    /**
     * Copies every property from {@code source}, including unset properties.
     *
     * @param source the object to copy.
     * @return the updated format.
     */
    public TextFormat set(TextFormat source) {
        Objects.requireNonNull(source, "source");
        font = source.font;
        size = source.size;
        color = source.color;
        bold = source.bold;
        italic = source.italic;
        underline = source.underline;
        strikethrough = source.strikethrough;
        letterSpacing = source.letterSpacing;
        url = source.url;
        target = source.target;
        align = source.align;
        verticalAlign = source.verticalAlign;
        leftMargin = source.leftMargin;
        rightMargin = source.rightMargin;
        indent = source.indent;
        leading = source.leading;
        blockIndent = source.blockIndent;
        bullet = source.bullet;
        tabStops = source.getTabStops();
        return this;
    }

    /**
     * Returns an independent copy of this format.
     *
     * @return an independent copy of this format.
     */
    public TextFormat copy() {
        return new TextFormat(this);
    }

    /**
     * Applies only the properties specified by {@code source}.
     *
     * @param source the object to copy.
     * @return this format after the specified properties have been merged.
     */
    public TextFormat merge(TextFormat source) {
        if (source == null) return this;
        if (source.font != null) font = source.font;
        if (source.size != null) size = source.size;
        if (source.color != null) color = source.color;
        if (source.bold != null) bold = source.bold;
        if (source.italic != null) italic = source.italic;
        if (source.underline != null) underline = source.underline;
        if (source.strikethrough != null) strikethrough = source.strikethrough;
        if (source.letterSpacing != null) letterSpacing = source.letterSpacing;
        if (source.url != null) url = source.url;
        if (source.target != null) target = source.target;
        if (source.align != null) align = source.align;
        if (source.verticalAlign != null) verticalAlign = source.verticalAlign;
        if (source.leftMargin != null) leftMargin = source.leftMargin;
        if (source.rightMargin != null) rightMargin = source.rightMargin;
        if (source.indent != null) indent = source.indent;
        if (source.leading != null) leading = source.leading;
        if (source.blockIndent != null) blockIndent = source.blockIndent;
        if (source.bullet != null) bullet = source.bullet;
        if (source.tabStops != null) tabStops = source.tabStops.clone();
        return this;
    }

    /**
     * Clears every property.
     *
     * @return this format after all properties have been cleared.
     */
    public TextFormat clear() {
        font = null;
        size = null;
        color = null;
        bold = null;
        italic = null;
        underline = null;
        strikethrough = null;
        letterSpacing = null;
        url = null;
        target = null;
        align = null;
        verticalAlign = null;
        leftMargin = null;
        rightMargin = null;
        indent = null;
        leading = null;
        blockIndent = null;
        bullet = null;
        tabStops = null;
        return this;
    }

    /**
     * Returns true when no formatting properties are set.
     *
     * @return {@code true} when no formatting properties are specified.
     */
    public boolean isEmpty() {
        return font == null && size == null && color == null && bold == null && italic == null
            && underline == null && strikethrough == null && letterSpacing == null && url == null && target == null
            && align == null && verticalAlign == null && leftMargin == null && rightMargin == null && indent == null
            && leading == null && blockIndent == null && bullet == null && tabStops == null;
    }

    private static Float finite(Float value) {
        if (value != null && !Float.isFinite(value)) {
            throw new IllegalArgumentException("Value must be finite");
        }
        return value;
    }

    /**
     * Compares all formatting properties, including the tab-stop positions.
     */
    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof TextFormat)) return false;
        TextFormat other = (TextFormat) object;
        return Objects.equals(font, other.font) && Objects.equals(size, other.size)
            && Objects.equals(color, other.color) && Objects.equals(bold, other.bold)
            && Objects.equals(italic, other.italic) && Objects.equals(underline, other.underline)
            && Objects.equals(strikethrough, other.strikethrough)
            && Objects.equals(letterSpacing, other.letterSpacing) && Objects.equals(url, other.url)
            && Objects.equals(target, other.target) && align == other.align && verticalAlign == other.verticalAlign
            && Objects.equals(leftMargin, other.leftMargin) && Objects.equals(rightMargin, other.rightMargin)
            && Objects.equals(indent, other.indent) && Objects.equals(leading, other.leading)
            && Objects.equals(blockIndent, other.blockIndent) && Objects.equals(bullet, other.bullet)
            && Arrays.equals(tabStops, other.tabStops);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(font, size, color, bold, italic, underline, strikethrough, letterSpacing, url,
            target, align, leftMargin, rightMargin, indent, leading, blockIndent, bullet);
        return 31 * result + Arrays.hashCode(tabStops);
    }
}
