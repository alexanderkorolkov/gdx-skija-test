package io.github.alexanderkorolkov.text.html;

import io.github.alexanderkorolkov.text.TextFormat;
import io.github.alexanderkorolkov.text.TextFormatRange;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Writes formatted text back to HTML. */
public final class HtmlTextSerializer {
    private HtmlTextSerializer() {
    }

    /**
     * Serializes text and its explicit formatting ranges to an HTML fragment.
     *
     * @param text document text; {@code null} is treated as empty input.
     * @param formats formatting ranges, or {@code null} when no ranges are present.
     * @return an HTML fragment representing the text and supported formatting.
     */
    public static String serialize(String text, TextFormatRange formats) {
        return serialize(text, formats, null);
    }

    /**
     * Serializes text using the supplied default format when no range overrides it.
     *
     * @param text document text; {@code null} is treated as empty input.
     * @param formats formatting ranges, or {@code null} when no ranges are present.
     * @param defaultFormat format used where no range overrides it, or {@code null}.
     * @return an HTML fragment representing the text and supported formatting.
     */
    public static String serialize(String text, TextFormatRange formats, TextFormat defaultFormat) {
        return serialize(text, formats, defaultFormat, null);
    }

    /**
     * Serializes text, formatting and inline image descriptors to an HTML fragment.
     *
     * @param text document text; {@code null} is treated as empty input.
     * @param formats formatting ranges, or {@code null} when no ranges are present.
     * @param defaultFormat format used where no range overrides it, or {@code null}.
     * @param images inline image descriptors, or {@code null} when the document has no images.
     * @return an HTML fragment representing the document.
     */
    public static String serialize(String text, TextFormatRange formats, TextFormat defaultFormat,
                                   List<HtmlText.InlineImage> images) {
        if (text == null || text.isEmpty()) return "";
        TextFormatRange ranges = formats == null ? new TextFormatRange() : formats;
        Map<Integer, HtmlText.InlineImage> imageByIndex = new HashMap<>();
        if (images != null) {
            for (HtmlText.InlineImage image : images) {
                if (image != null && image.getIndex() >= 0 && image.getIndex() < text.length()) {
                    imageByIndex.put(image.getIndex(), image);
                }
            }
        }
        StringBuilder result = new StringBuilder(text.length() + 64);
        int paragraphStart = 0;
        while (paragraphStart < text.length()) {
            int paragraphEnd = text.indexOf('\n', paragraphStart);
            if (paragraphEnd < 0) paragraphEnd = text.length();
            if (paragraphEnd == paragraphStart) {
                result.append("<br/>");
            } else {
                TextFormat paragraphFormat = resolveFormat(ranges, defaultFormat, paragraphStart);
                openParagraphFormat(result, paragraphFormat);
                appendRuns(result, text, ranges, defaultFormat, imageByIndex, paragraphStart, paragraphEnd);
                closeParagraphFormat(result, paragraphFormat);
            }
            if (paragraphEnd < text.length() && paragraphEnd > paragraphStart) result.append("<br/>");
            paragraphStart = paragraphEnd + 1;
        }
        return result.toString();
    }

    private static void appendRuns(StringBuilder result, String text, TextFormatRange ranges,
                                   TextFormat defaultFormat, Map<Integer, HtmlText.InlineImage> images,
                                   int start, int end) {
        int index = start;
        while (index < end) {
            HtmlText.InlineImage image = images.get(index);
            TextFormat format = resolveFormat(ranges, defaultFormat, index);
            openInlineFormat(result, format);
            if (image != null && text.charAt(index) == '\uFFFC') {
                appendImage(result, image);
                index++;
            } else {
                int next = index + Character.charCount(text.codePointAt(index));
                while (next < end && !images.containsKey(next)
                    && resolveFormat(ranges, defaultFormat, next).equals(format)) {
                    next += Character.charCount(text.codePointAt(next));
                }
                escape(result, text.substring(index, next));
                index = next;
            }
            closeInlineFormat(result, format);
        }
    }

    private static void appendImage(StringBuilder result, HtmlText.InlineImage image) {
        result.append("<img src='");
        escapeAttribute(result, image.getSource());
        result.append("\'");
        if (image.getId() != null && !image.getId().isEmpty()) {
            result.append(" id='");
            escapeAttribute(result, image.getId());
            result.append("\'");
        }
        if (image.getWidth() != null) result.append(" width='").append(number(image.getWidth())).append("\'");
        if (image.getHeight() != null) result.append(" height='").append(number(image.getHeight())).append("\'");
        if (image.getAlign() != null) {
            result.append(" align='");
            escapeAttribute(result, image.getAlign());
            result.append("\'");
        }
        result.append(" hspace='").append(number(image.getHorizontalSpace())).append("\'");
        result.append(" vspace='").append(number(image.getVerticalSpace())).append("'/>");
    }

    private static TextFormat resolveFormat(TextFormatRange ranges, TextFormat defaultFormat, int index) {
        TextFormat format = defaultFormat == null ? new TextFormat() : defaultFormat.copy();
        format.merge(ranges.getFormatAt(index));
        return format;
    }

    private static void openParagraphFormat(StringBuilder result, TextFormat format) {
        StringBuilder style = new StringBuilder();
        if (format.getAlign() != null) {
            appendStyle(style, "text-align", format.getAlign().name().toLowerCase(Locale.ROOT));
        }
        if (format.getBullet() != null) {
            appendStyle(style, "bullet", Boolean.toString(format.getBullet()));
        }
        if (style.length() > 0) {
            result.append("<span style='");
            escapeAttribute(result, style.toString());
            result.append("'>");
        }
        if (hasTextFormat(format)) {
            result.append("<textformat");
            appendNumber(result, "blockindent", format.getBlockIndent());
            appendNumber(result, "indent", format.getIndent());
            appendNumber(result, "leading", format.getLeading());
            appendNumber(result, "leftmargin", format.getLeftMargin());
            appendNumber(result, "rightmargin", format.getRightMargin());
            float[] stops = format.getTabStops();
            if (stops != null) {
                result.append(" tabstops='");
                for (int i = 0; i < stops.length; i++) {
                    if (i > 0) result.append(',');
                    result.append(number(stops[i]));
                }
                result.append('\'');
            }
            result.append('>');
        }
    }

    private static void closeParagraphFormat(StringBuilder result, TextFormat format) {
        if (hasTextFormat(format)) result.append("</textformat>");
        if (format.getAlign() != null || format.getBullet() != null) result.append("</span>");
    }

    private static void openInlineFormat(StringBuilder result, TextFormat format) {
        if (format.getUrl() != null) {
            result.append("<a href='");
            escapeAttribute(result, format.getUrl());
            result.append('\'');
            if (format.getTarget() != null) {
                result.append(" target='");
                escapeAttribute(result, format.getTarget());
                result.append('\'');
            }
            result.append('>');
        }
        if (format.getFont() != null || format.getSize() != null || format.getColor() != null) {
            result.append("<font");
            if (format.getFont() != null) {
                result.append(" face='");
                escapeAttribute(result, format.getFont());
                result.append('\'');
            }
            if (format.getSize() != null) result.append(" size='").append(number(format.getSize())).append('\'');
            if (format.getColor() != null) {
                int color = format.getColor();
                String hex = (color >>> 24) == 0xFF
                    ? String.format(Locale.ROOT, "%06X", color & 0xFFFFFF)
                    : String.format(Locale.ROOT, "%08X", color);
                result.append(" color='#").append(hex).append('\'');
            }
            result.append('>');
        }
        boolean styleSpan = format.getBold() == Boolean.FALSE || format.getItalic() == Boolean.FALSE
            || format.getUnderline() == Boolean.FALSE || format.getStrikethrough() == Boolean.FALSE
            || format.getLetterSpacing() != null;
        if (styleSpan) {
            StringBuilder style = new StringBuilder();
            if (format.getBold() == Boolean.FALSE) appendStyle(style, "font-weight", "normal");
            if (format.getItalic() == Boolean.FALSE) appendStyle(style, "font-style", "normal");
            if (format.getUnderline() == Boolean.FALSE || format.getStrikethrough() == Boolean.FALSE) {
                boolean underline = Boolean.TRUE.equals(format.getUnderline());
                boolean strike = Boolean.TRUE.equals(format.getStrikethrough());
                String decoration = underline && strike ? "underline line-through"
                    : underline ? "underline" : strike ? "line-through" : "none";
                appendStyle(style, "text-decoration", decoration);
            }
            if (format.getLetterSpacing() != null) appendStyle(style, "letter-spacing", number(format.getLetterSpacing()) + "px");
            result.append("<span style='");
            escapeAttribute(result, style.toString());
            result.append("'>");
        }
        if (Boolean.TRUE.equals(format.getBold())) result.append("<b>");
        if (Boolean.TRUE.equals(format.getItalic())) result.append("<i>");
        if (Boolean.TRUE.equals(format.getUnderline())) result.append("<u>");
        if (Boolean.TRUE.equals(format.getStrikethrough())) result.append("<s>");
    }

    private static void closeInlineFormat(StringBuilder result, TextFormat format) {
        if (Boolean.TRUE.equals(format.getStrikethrough())) result.append("</s>");
        if (Boolean.TRUE.equals(format.getUnderline())) result.append("</u>");
        if (Boolean.TRUE.equals(format.getItalic())) result.append("</i>");
        if (Boolean.TRUE.equals(format.getBold())) result.append("</b>");
        if (format.getBold() == Boolean.FALSE || format.getItalic() == Boolean.FALSE
            || format.getUnderline() == Boolean.FALSE || format.getStrikethrough() == Boolean.FALSE
            || format.getLetterSpacing() != null) result.append("</span>");
        if (format.getFont() != null || format.getSize() != null || format.getColor() != null) result.append("</font>");
        if (format.getUrl() != null) result.append("</a>");
    }

    private static void appendStyle(StringBuilder style, String property, String value) {
        if (style.length() > 0) style.append(';');
        style.append(property).append(':').append(value);
    }

    private static boolean hasTextFormat(TextFormat format) {
        return format.getBlockIndent() != null || format.getIndent() != null || format.getLeading() != null
            || format.getLeftMargin() != null || format.getRightMargin() != null || format.getTabStops() != null;
    }

    private static void appendNumber(StringBuilder result, String name, Float value) {
        if (value != null) result.append(' ').append(name).append("='").append(number(value)).append('\'');
    }

    private static String number(float value) {
        if (value == Math.rint(value)) return Long.toString((long)value);
        return Float.toString(value);
    }

    private static void escape(StringBuilder result, String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '&') result.append("&amp;");
            else if (c == '<') result.append("&lt;");
            else if (c == '>') result.append("&gt;");
            else result.append(c);
        }
    }

    private static void escapeAttribute(StringBuilder result, String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '&') result.append("&amp;");
            else if (c == '<') result.append("&lt;");
            else if (c == '>') result.append("&gt;");
            else if (c == '\'') result.append("&apos;");
            else result.append(c);
        }
    }
}
