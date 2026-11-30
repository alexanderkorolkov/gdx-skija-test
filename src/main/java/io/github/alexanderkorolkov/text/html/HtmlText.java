package io.github.alexanderkorolkov.text.html;

import io.github.alexanderkorolkov.text.TextFormatRange;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Parsed HTML content: plain text, formatting ranges and inline image references. */
public final class HtmlText {
    private final String sourceHtml;
    private final String text;
    private final TextFormatRange formats;
    private final TextFormatRange hoverFormats;
    private final TextFormatRange activeFormats;
    private final List<InlineImage> images;

    HtmlText(String sourceHtml, String text, TextFormatRange formats, TextFormatRange hoverFormats,
             TextFormatRange activeFormats, List<InlineImage> images) {
        this.sourceHtml = sourceHtml == null ? "" : sourceHtml;
        this.text = text == null ? "" : text;
        this.formats = formats == null ? new TextFormatRange() : formats.copy();
        this.hoverFormats = hoverFormats == null ? new TextFormatRange() : hoverFormats.copy();
        this.activeFormats = activeFormats == null ? new TextFormatRange() : activeFormats.copy();
        this.images = new ArrayList<>();
        if (images != null) {
            for (InlineImage image : images) this.images.add(new InlineImage(image));
        }
    }

    /**
     * Returns the original HTML fragment.
     *
     * @return the original HTML fragment supplied to the parser
     */
    public String getSourceHtml() {
        return sourceHtml;
    }

    /**
     * Returns the plain text produced by parsing.
     *
     * @return the plain text produced by parsing
     */
    public String getText() {
        return text;
    }

    /**
     * Returns a copy of the parsed formatting ranges.
     *
     * @return an independent copy of the parsed formatting ranges
     */
    public TextFormatRange getTextFormats() {
        return formats.copy();
    }

    /**
     * Returns a copy of the formatting applied while a link is hovered.
     *
     * @return an independent copy of the formatting applied while a link is hovered
     */
    public TextFormatRange getHoverTextFormats() {
        return hoverFormats.copy();
    }

    /**
     * Returns a copy of the formatting applied while a link is active.
     *
     * @return an independent copy of the formatting applied while a link is active
     */
    public TextFormatRange getActiveTextFormats() {
        return activeFormats.copy();
    }

    /**
     * Returns an immutable list of copies of the inline image descriptors.
     *
     * @return an immutable list containing copies of the inline image descriptors
     */
    public List<InlineImage> getImages() {
        List<InlineImage> result = new ArrayList<>();
        for (InlineImage image : images) result.add(new InlineImage(image));
        return Collections.unmodifiableList(result);
    }

    /**
     * Returns true when the fragment contains inline images.
     *
     * @return {@code true} when the fragment contains inline images
     */
    public boolean hasImages() {
        return !images.isEmpty();
    }

    /**
     * Returns a copy of the inline image descriptor with the specified ID.
     *
     * @param id the HTML image ID to find.
     * @return a copy of the matching image descriptor, or {@code null} when no image has that ID.
     */
    public InlineImage getImageById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (InlineImage image : images) {
            if (id.equals(image.getId())) return new InlineImage(image);
        }
        return null;
    }

    /**
     * Returns the original HTML fragment.
     *
     * @return the original HTML fragment
     */
    public String toHtml() {
        return sourceHtml;
    }

    /**
     * Returns the original HTML fragment without reserializing it.
     *
     * @return the original HTML fragment without reserialization
     */
    public String toSourceHtml() {
        return sourceHtml;
    }

    /**
     * Serializes the parsed text and its supported formatting back to HTML.
     *
     * @return HTML generated from the parsed text and its supported formatting
     */
    public String toFormattedHtml() {
        return HtmlTextSerializer.serialize(text, formats, null, images);
    }

    /**
     * Describes an inline image and its position in the parsed text.
     */
    public static final class InlineImage {
        private final int index;
        private final String source;
        private final String id;
        private final Float width;
        private final Float height;
        private final String align;
        private final float horizontalSpace;
        private final float verticalSpace;
        InlineImage(int index, String source, String id, Float width, Float height, String align,
                    float horizontalSpace, float verticalSpace) {
            this.index = index;
            this.source = source;
            this.id = id;
            this.width = width;
            this.height = height;
            this.align = align;
            this.horizontalSpace = horizontalSpace;
            this.verticalSpace = verticalSpace;
        }

        private InlineImage(InlineImage source) {
            this(source.index, source.source, source.id, source.width, source.height, source.align,
                source.horizontalSpace, source.verticalSpace);
        }

        /**
         * Returns the UTF-16 offset of the image placeholder.
         *
         * @return the image placeholder offset in the parsed document.
         */
        public int getIndex() { return index; }

        /**
         * Returns the image source as stored by the parser.
         *
         * @return the resolved or relative image source.
         */
        public String getSource() { return source; }

        /**
         * Returns the HTML {@code id} attribute.
         *
         * @return the image ID, or {@code null} when no ID was supplied.
         */
        public String getId() { return id; }

        /**
         * Returns the explicit image width.
         *
         * @return the width in logical units, or {@code null} when omitted.
         */
        public Float getWidth() { return width; }

        /**
         * Returns the explicit image height.
         *
         * @return the height in logical units, or {@code null} when omitted.
         */
        public Float getHeight() { return height; }

        /**
         * Returns the image alignment attribute.
         *
         * @return the HTML alignment value, or {@code null} when omitted.
         */
        public String getAlign() { return align; }

        /**
         * Returns the horizontal spacing around the image.
         *
         * @return horizontal spacing in logical units.
         */
        public float getHorizontalSpace() { return horizontalSpace; }

        /**
         * Returns the vertical spacing around the image.
         *
         * @return vertical spacing in logical units.
         */
        public float getVerticalSpace() { return verticalSpace; }

        /**
         * Returns whether the image uses floating layout.
         *
         * @return {@code true} when the image floats to the left or right of text.
         */
        public boolean isFloating() { return "left".equals(align) || "right".equals(align); }

        /**
         * Returns whether the image floats to the left.
         *
         * @return {@code true} when the alignment is {@code left}.
         */
        public boolean isFloatLeft() { return "left".equals(align); }

        /**
         * Returns whether the image floats to the right.
         *
         * @return {@code true} when the alignment is {@code right}.
         */
        public boolean isFloatRight() { return "right".equals(align); }

        /**
         * Returns whether an explicit width was supplied in HTML.
         *
         * @return {@code true} when the width attribute was present.
         */
        public boolean hasExplicitWidth() { return width != null; }

        /**
         * Returns whether an explicit height was supplied in HTML.
         *
         * @return {@code true} when the height attribute was present.
         */
        public boolean hasExplicitHeight() { return height != null; }

        /**
         * Creates a copy with a different document offset.
         *
         * @param index the new UTF-16 document offset
         * @return a new image descriptor
         */
        public InlineImage withIndex(int index) {
            return new InlineImage(index, source, id, width, height, align, horizontalSpace, verticalSpace);
        }

        /**
         * Creates a copy with a different image source.
         *
         * @param source the new image source
         * @return a new image descriptor
         */
        public InlineImage withSource(String source) {
            return new InlineImage(index, source, id, width, height, align, horizontalSpace, verticalSpace);
        }
    }
}
