package io.github.alexanderkorolkov.text.html;

import io.github.alexanderkorolkov.text.TextFormat;
import io.github.alexanderkorolkov.text.TextFormatRange;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Parses the supported HTML and CSS subset into text, formatting ranges and image references. */
public final class HtmlTextParser {
    private final HtmlStyleSheet styleSheet;
    private final FontResolver fontResolver;
    private final float baseFontSize;
    private boolean condenseWhite;
    private boolean htmlParagraphBehavior;

    /** Resolves a CSS font-family value to a registered font key. */
    @FunctionalInterface
    public interface FontResolver {
        /**
         * Resolves one font-family name.
         *
         * @param familyName the family name declared in HTML or CSS.
         * @return the registered font key, or {@code null} to use the default font.
         */
        String resolve(String familyName);
    }

    /** Creates a parser with default options and no stylesheet. */
    public HtmlTextParser() {
        this(null, null, 13f);
    }

    /**
     * Creates a parser that applies the supplied stylesheet.
     *
     * @param styleSheet stylesheet to apply, or {@code null}
     */
    public HtmlTextParser(HtmlStyleSheet styleSheet) {
        this(styleSheet, null, 13f);
    }

    /**
     * Creates a parser with a stylesheet and optional font-name resolver.
     *
     * @param styleSheet stylesheet to apply, or {@code null}
     * @param fontResolver maps CSS font-family values to registered font keys; {@code null} uses the default resolver
     */
    public HtmlTextParser(HtmlStyleSheet styleSheet, FontResolver fontResolver) {
        this(styleSheet, fontResolver, 13f);
    }

    /**
     * Creates a parser with a stylesheet, font resolver and base font size.
     *
     * @param styleSheet stylesheet to apply, or {@code null}
     * @param fontResolver maps CSS font-family values to registered font keys; {@code null} uses the default resolver
     * @param baseFontSize default font size in logical units
     * @throws IllegalArgumentException if {@code baseFontSize} is not positive and finite
     */
    public HtmlTextParser(HtmlStyleSheet styleSheet, FontResolver fontResolver, float baseFontSize) {
        if (!(baseFontSize > 0f) || !Float.isFinite(baseFontSize)) {
            throw new IllegalArgumentException("Base font size must be positive and finite");
        }
        this.styleSheet = styleSheet;
        this.fontResolver = fontResolver == null ? HtmlTextParser::normalizeFontName : fontResolver;
        this.baseFontSize = baseFontSize;
    }

    /**
     * Parses an HTML fragment with default parser settings.
     *
     * @param html source fragment; {@code null} is treated as empty input
     * @return the parsed text, formatting ranges and image descriptors
     */
    public static HtmlText parse(String html) {
        return new HtmlTextParser().parseText(html);
    }

    /**
     * Parses an HTML fragment with the supplied stylesheet and font resolver.
     *
     * @param html source fragment; {@code null} is treated as empty input
     * @param styleSheet stylesheet to apply, or {@code null}
     * @param fontResolver maps CSS font-family values to registered font keys; {@code null} uses the default resolver
     * @return the parsed text, formatting ranges and image descriptors
     */
    public static HtmlText parse(String html, HtmlStyleSheet styleSheet, FontResolver fontResolver) {
        return new HtmlTextParser(styleSheet, fontResolver).parseText(html);
    }

    /**
     * Enables or disables collapsing consecutive whitespace characters.
     *
     * @param condenseWhite {@code true} to collapse whitespace runs
     * @return this parser
     */
    public HtmlTextParser setCondenseWhite(boolean condenseWhite) {
        this.condenseWhite = condenseWhite;
        return this;
    }

    /**
     * Returns whether whitespace collapsing is enabled.
     *
     * @return {@code true} when consecutive whitespace is collapsed
     */
    public boolean isCondenseWhite() {
        return condenseWhite;
    }

    /**
     * Enables or disables the legacy paragraph spacing behavior used by Flash-style content.
     *
     * @param htmlParagraphBehavior {@code true} to apply the legacy paragraph spacing rules
     * @return this parser
     */
    public HtmlTextParser setHtmlParagraphBehavior(boolean htmlParagraphBehavior) {
        this.htmlParagraphBehavior = htmlParagraphBehavior;
        return this;
    }

    /**
     * Returns whether the legacy paragraph spacing behavior is enabled.
     *
     * @return {@code true} when the legacy paragraph spacing rules are applied
     */
    public boolean isHtmlParagraphBehavior() {
        return htmlParagraphBehavior;
    }

    /**
     * Parses an HTML fragment using this parser's stylesheet and options.
     *
     * @param html source fragment; {@code null} is treated as empty input
     * @return the parsed text, formatting ranges and image descriptors
     */
    public HtmlText parseText(String html) {
        String source = html == null ? "" : html;
        ParsedText normal = new Parser(source, "link").parse();
        TextFormatRange hover = styleSheet != null && styleSheet.hasPseudoRules("hover")
            ? new Parser(source, "hover").parse().formats : new TextFormatRange();
        TextFormatRange active = styleSheet != null && styleSheet.hasPseudoRules("active")
            ? new Parser(source, "active").parse().formats : new TextFormatRange();
        return new HtmlText(source, normal.text, normal.formats, hover, active, normal.images);
    }

    /**
     * Converts one CSS declaration map into a {@link TextFormat}.
     *
     * @param css CSS property/value pairs; {@code null} produces an empty format
     * @return the converted text format
     */
    public TextFormat transform(Map<String, String> css) {
        TextFormat format = new TextFormat();
        applyCss(normalizeCssProperties(css), format);
        return format;
    }

    private static String normalizeFontName(String familyName) {
        if (familyName == null || familyName.trim().isEmpty()) return null;
        return familyName.trim();
    }

    private final class Parser {
        private static final String OBJECT_REPLACEMENT = "\uFFFC";
        private final String source;
        private final String linkPseudo;
        private final StringBuilder text = new StringBuilder();
        private final TextFormatRange formats = new TextFormatRange();
        private final List<HtmlText.InlineImage> images = new ArrayList<>();
        private final Deque<Frame> stack = new ArrayDeque<>();
        private HtmlStyleSheet.Element rootLastElement;
        private int position;
        private boolean pendingSpace;
        private TextFormat pendingSpaceFormat;

        private Parser(String source, String linkPseudo) {
            this.source = source;
            this.linkPseudo = linkPseudo;
        }

        private ParsedText parse() {
            while (position < source.length()) {
                if (source.startsWith("<!--", position)) {
                    skipComment();
                    continue;
                }
                if (source.charAt(position) == '<') {
                    int end = findTagEnd(position + 1);
                    if (end >= 0) {
                        String token = source.substring(position + 1, end);
                        position = end + 1;
                        processTag(token);
                        continue;
                    }
                    appendText("<");
                    position++;
                    continue;
                }
                int next = source.indexOf('<', position);
                if (next < 0) next = source.length();
                appendText(source.substring(position, next));
                position = next;
            }
            pendingSpace = false;
            while (!stack.isEmpty()) closeFrame(stack.pop());
            return new ParsedText(text.toString(), formats, images);
        }

        private void skipComment() {
            int end = source.indexOf("-->", position + 4);
            position = end < 0 ? source.length() : end + 3;
        }

        private int findTagEnd(int start) {
            char quote = 0;
            for (int i = start; i < source.length(); i++) {
                char c = source.charAt(i);
                if (quote != 0) {
                    if (c == quote) quote = 0;
                } else if (c == '\'' || c == '"') {
                    quote = c;
                } else if (c == '>') {
                    return i;
                }
            }
            return -1;
        }

        private void processTag(String token) {
            String value = token.trim();
            if (value.isEmpty() || value.charAt(0) == '!' || value.charAt(0) == '?') return;
            boolean closing = value.charAt(0) == '/';
            if (closing) value = value.substring(1).trim();
            boolean selfClosing = !closing && value.endsWith("/");
            if (selfClosing) value = value.substring(0, value.length() - 1).trim();
            int nameEnd = 0;
            while (nameEnd < value.length() && !Character.isWhitespace(value.charAt(nameEnd)) && value.charAt(nameEnd) != '/') nameEnd++;
            if (nameEnd == 0) return;
            String tag = value.substring(0, nameEnd).toLowerCase(Locale.ROOT);
            if (closing) {
                closeTag(tag);
                return;
            }
            Map<String, String> attributes = parseAttributes(value, nameEnd);
            openTag(tag, attributes, selfClosing);
        }

        private void openTag(String tag, Map<String, String> attributes, boolean selfClosing) {
            HtmlStyleSheet.Element parent = stack.isEmpty() ? null : stack.peek().element;
            HtmlStyleSheet.Element previousSibling = parent == null ? rootLastElement : parent.lastChild;
            HtmlStyleSheet.Element element = new HtmlStyleSheet.Element(tag, attributes.get("class"),
                attributes.get("id"), parent, previousSibling, tag.equals("a") && attributes.containsKey("href"));
            if (parent == null) rootLastElement = element;
            else parent.lastChild = element;
            String display = styleValue(tag, attributes, "display", element);
            boolean hidden = isHidden() || "none".equalsIgnoreCase(display);
            if (tag.equals("br")) {
                if (!hidden) appendBreak();
                return;
            }
            TextFormat format = currentFormat();
            applyTagFormat(tag, attributes, format, element);
            if (tag.equals("img")) {
                appendImage(attributes, format, hidden);
                return;
            }
            boolean paragraph = tag.equals("p") && !"inline".equalsIgnoreCase(display);
            boolean block = "block".equalsIgnoreCase(display)
                || display == null && (paragraph || tag.equals("li"));
            if (block && !hidden && (!paragraph || htmlParagraphBehavior)) appendBlockBreak();
            Frame frame = new Frame(tag, format, hidden, block, paragraph, element);
            if (!isVoid(tag) && !selfClosing) {
                stack.push(frame);
            } else {
                closeFrame(frame);
            }
        }

        private void closeTag(String tag) {
            if (stack.isEmpty()) return;
            List<Frame> popped = new ArrayList<>();
            boolean found = false;
            while (!stack.isEmpty()) {
                Frame frame = stack.pop();
                popped.add(frame);
                if (frame.tag.equals(tag)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                for (int i = popped.size() - 1; i >= 0; i--) stack.push(popped.get(i));
                return;
            }
            for (Frame frame : popped) closeFrame(frame);
        }

        private void closeFrame(Frame frame) {
            if (!frame.block || frame.hidden) return;
            if (frame.paragraph && htmlParagraphBehavior && !hasTextAfterPosition()) return;
            appendBlockBreak();
        }

        private boolean hasTextAfterPosition() {
            int index = position;
            while (index < source.length()) {
                if (source.startsWith("<!--", index)) {
                    int commentEnd = source.indexOf("-->", index + 4);
                    index = commentEnd < 0 ? source.length() : commentEnd + 3;
                    continue;
                }
                if (source.charAt(index) == '<') {
                    int tagEnd = findTagEnd(index + 1);
                    if (tagEnd >= 0) {
                        index = tagEnd + 1;
                        continue;
                    }
                }
                int nextTag = source.indexOf('<', index);
                if (nextTag < 0) nextTag = source.length();
                if (nextTag > index) {
                    if (!condenseWhite || !source.substring(index, nextTag).trim().isEmpty()) return true;
                }
                index = nextTag;
            }
            return false;
        }

        private void appendText(String raw) {
            if (raw.isEmpty() || isHidden()) return;
            String decoded = decodeEntities(raw);
            if (decoded.isEmpty()) return;
            TextFormat format = currentFormat();
            if (!condenseWhite) {
                appendFormatted(decoded, format);
                return;
            }
            for (int i = 0; i < decoded.length(); i++) {
                char c = decoded.charAt(i);
                if (isCollapsibleWhitespace(c)) {
                    if (!pendingSpace && text.length() > 0 && text.charAt(text.length() - 1) != '\n') {
                        pendingSpace = true;
                        pendingSpaceFormat = format.copy();
                    }
                    continue;
                }
                if (pendingSpace) {
                    appendFormatted(" ", pendingSpaceFormat == null ? format : pendingSpaceFormat);
                    pendingSpace = false;
                    pendingSpaceFormat = null;
                }
                int count = Character.isHighSurrogate(c) && i + 1 < decoded.length() && Character.isLowSurrogate(decoded.charAt(i + 1)) ? 2 : 1;
                appendFormatted(decoded.substring(i, i + count), format);
                i += count - 1;
            }
        }

        private void appendFormatted(String value, TextFormat format) {
            if (value.isEmpty()) return;
            int start = text.length();
            text.append(value);
            if (format != null && !format.isEmpty()) formats.apply(start, text.length(), format);
        }

        private boolean isCollapsibleWhitespace(char value) {
            return value == ' ' || value == '\t' || value == '\n' || value == '\r' || value == '\f';
        }

        private void appendImage(Map<String, String> attributes, TextFormat format, boolean hidden) {
            if (hidden) return;
            if (pendingSpace) {
                appendFormatted(" ", pendingSpaceFormat == null ? format : pendingSpaceFormat);
                pendingSpace = false;
                pendingSpaceFormat = null;
            }
            String src = attributes.get("src");
            if (src == null || src.isEmpty()) return;
            int index = text.length();
            text.append(OBJECT_REPLACEMENT);
            if (!format.isEmpty()) formats.apply(index, index + 1, format);
            images.add(new HtmlText.InlineImage(index, src, attributes.get("id"),
                parseOptionalNumber(attributes.get("width")), parseOptionalNumber(attributes.get("height")),
                normalizedAlign(attributes.get("align")), Math.max(0f, parseNumber(attributes.get("hspace"), 8f)),
                Math.max(0f, parseNumber(attributes.get("vspace"), 8f))));
        }

        private void appendBreak() {
            pendingSpace = false;
            pendingSpaceFormat = null;
            text.append('\n');
        }

        private void appendBlockBreak() {
            pendingSpace = false;
            pendingSpaceFormat = null;
            if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append('\n');
        }

        private TextFormat currentFormat() {
            return stack.isEmpty() ? new TextFormat() : stack.peek().format.copy();
        }

        private boolean isHidden() {
            return !stack.isEmpty() && stack.peek().hidden;
        }

        private void applyTagFormat(String tag, Map<String, String> attributes, TextFormat format,
                                    HtmlStyleSheet.Element element) {
            switch (tag) {
                case "b":
                case "strong":
                    format.setBold(true);
                    break;
                case "i":
                case "em":
                    format.setItalic(true);
                    break;
                case "u":
                    format.setUnderline(true);
                    break;
                case "s":
                case "strike":
                case "del":
                    format.setStrikethrough(true);
                    break;
                case "a":
                    String href = attributes.get("href");
                    if (href != null) {
                        format.setUrl(href);
                        format.setTarget(attributes.get("target") == null && !href.regionMatches(true, 0, "event:", 0, 6)
                            ? "_blank" : attributes.get("target"));
                    }
                    break;
                case "font":
                    applyFontAttributes(attributes, format);
                    break;
                case "p":
                    applyAlignment(attributes.get("align"), format);
                    break;
                case "li":
                    format.setBullet(true);
                    break;
                case "textformat":
                    applyTextFormatAttributes(attributes, format);
                    break;
                default:
                    break;
            }
            applyCss(resolveCss(tag, attributes, element), format);
        }

        private Map<String, String> resolveCss(String tag, Map<String, String> attributes,
                                               HtmlStyleSheet.Element element) {
            Map<String, String> css = styleSheet == null ? new LinkedHashMap<>()
                : styleSheet.resolve(element, linkPseudo);
            String inlineStyle = attributes.get("style");
            if (inlineStyle != null) css.putAll(HtmlStyleSheet.parseDeclarations(inlineStyle));
            return css;
        }

        private String styleValue(String tag, Map<String, String> attributes, String property,
                                  HtmlStyleSheet.Element element) {
            String inline = attributes.get("style");
            if (inline != null) {
                String value = HtmlStyleSheet.parseDeclarations(inline).get(property);
                if (value != null) return value;
            }
            if (styleSheet == null) return null;
            Map<String, String> css = styleSheet.resolve(element, "link");
            return css.get(property);
        }

        private void applyFontAttributes(Map<String, String> attributes, TextFormat format) {
            String color = attributes.get("color");
            if (color != null) applyColor(color, format);
            String face = attributes.get("face");
            if (face != null) applyFontFamily(face, format);
            String size = attributes.get("size");
            if (size != null) {
                float base = format.getSize() == null ? baseFontSize : format.getSize();
                Float parsed = parseFontSize(size, base);
                if (parsed != null) format.setSize(parsed);
            }
        }

        private void applyTextFormatAttributes(Map<String, String> attributes, TextFormat format) {
            setNumber(attributes, "blockindent", format::setBlockIndent);
            setNumber(attributes, "indent", format::setIndent);
            setNumber(attributes, "leading", format::setLeading);
            setNumber(attributes, "leftmargin", format::setLeftMargin);
            setNumber(attributes, "rightmargin", format::setRightMargin);
            String stops = attributes.get("tabstops");
            if (stops != null) {
                float[] values = parseTabStops(stops);
                if (values != null) format.setTabStops(values);
            }
        }
    }

    private void applyCss(Map<String, String> css, TextFormat format) {
        if (css.isEmpty()) return;
        String value = css.get("color");
        if (value != null) applyColor(value, format);
        value = css.get("font-family");
        if (value != null) applyFontFamily(value, format);
        value = css.get("font-size");
        if (value != null) {
            Float size = parseCssNumber(value);
            if (size != null && size > 0f) format.setSize(size);
        }
        value = css.get("font-style");
        if (value != null) {
            if (value.equalsIgnoreCase("italic")) format.setItalic(true);
            else if (value.equalsIgnoreCase("normal")) format.setItalic(false);
        }
        value = css.get("font-weight");
        if (value != null) {
            if (value.equalsIgnoreCase("bold")) format.setBold(true);
            else if (value.equalsIgnoreCase("normal")) format.setBold(false);
            else {
                try {
                    int weight = Integer.parseInt(value.trim());
                    if (weight >= 100 && weight <= 900) format.setBold(weight >= 600);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        value = css.get("text-decoration");
        if (value != null) {
            String decoration = value.toLowerCase(Locale.ROOT).trim();
            if (decoration.equals("none")) {
                format.setUnderline(false);
                format.setStrikethrough(false);
            } else if (decoration.contains("underline") || decoration.contains("line-through")) {
                format.setUnderline(decoration.contains("underline"));
                format.setStrikethrough(decoration.contains("line-through"));
            }
        }
        value = css.get("text-align");
        if (value != null) applyAlignment(value, format);
        setCssNumber(css, "letter-spacing", format::setLetterSpacing);
        setCssNumber(css, "leading", format::setLeading);
        setCssNumber(css, "margin-left", format::setLeftMargin);
        setCssNumber(css, "margin-right", format::setRightMargin);
        setCssNumber(css, "text-indent", format::setIndent);
        setCssNumber(css, "block-indent", format::setBlockIndent);
        String tabStops = css.get("tab-stops");
        if (tabStops != null) {
            float[] values = parseTabStops(tabStops);
            if (values != null) format.setTabStops(values);
        }
        value = css.get("text-align");
        if (value == null) value = css.get("align");
        if (value != null) applyAlignment(value, format);
        value = css.get("url");
        if (value != null) format.setUrl(value);
        value = css.get("target");
        if (value != null) format.setTarget(value);
        value = css.get("bullet");
        if (value != null) format.setBullet(Boolean.parseBoolean(value));
    }

    private Map<String, String> normalizeCssProperties(Map<String, String> css) {
        Map<String, String> normalized = new LinkedHashMap<>();
        if (css == null) return normalized;
        for (Map.Entry<String, String> entry : css.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            String property = entry.getKey().trim();
            StringBuilder key = new StringBuilder(property.length() + 4);
            for (int i = 0; i < property.length(); i++) {
                char c = property.charAt(i);
                if (Character.isUpperCase(c)) {
                    key.append('-').append(Character.toLowerCase(c));
                } else {
                    key.append(Character.toLowerCase(c));
                }
            }
            String name = key.toString().replace('_', '-');
            normalized.put(name, entry.getValue().trim());
        }
        return normalized;
    }

    private void applyFontFamily(String value, TextFormat format) {
        if (fontResolver == null || value == null) return;
        for (String family : value.split(",")) {
            String name = stripQuotes(family.trim());
            String resolved = fontResolver.resolve(name);
            if (resolved != null) {
                format.setFont(resolved);
                return;
            }
        }
    }

    private void applyAlignment(String value, TextFormat format) {
        if (value == null) return;
        switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "left": format.setAlign(TextFormat.Align.LEFT); break;
            case "center": format.setAlign(TextFormat.Align.CENTER); break;
            case "right": format.setAlign(TextFormat.Align.RIGHT); break;
            case "justify": format.setAlign(TextFormat.Align.JUSTIFY); break;
            default: break;
        }
    }

    private void applyColor(String value, TextFormat format) {
        String color = value.trim().toLowerCase(Locale.ROOT);
        if (color.startsWith("#")) color = color.substring(1);
        if (color.length() == 3) {
            color = "" + color.charAt(0) + color.charAt(0) + color.charAt(1) + color.charAt(1) + color.charAt(2) + color.charAt(2);
        }
        if (color.equals("black")) color = "000000";
        else if (color.equals("white")) color = "ffffff";
        else if (color.equals("red")) color = "ff0000";
        else if (color.equals("green")) color = "008000";
        else if (color.equals("blue")) color = "0000ff";
        else if (color.equals("yellow")) color = "ffff00";
        else if (color.equals("gray") || color.equals("grey")) color = "808080";
        else if (color.equals("silver")) color = "c0c0c0";
        else if (color.equals("maroon")) color = "800000";
        else if (color.equals("purple")) color = "800080";
        else if (color.equals("fuchsia")) color = "ff00ff";
        else if (color.equals("lime")) color = "00ff00";
        else if (color.equals("olive")) color = "808000";
        else if (color.equals("navy")) color = "000080";
        else if (color.equals("teal")) color = "008080";
        else if (color.equals("aqua")) color = "00ffff";
        if (color.length() != 6 && color.length() != 8) return;
        try {
            int parsed = (int)Long.parseLong(color, 16);
            format.setColor(color.length() == 6 ? 0xFF000000 | parsed : parsed);
        } catch (NumberFormatException ignored) {
        }
    }

    private void setNumber(Map<String, String> attributes, String name, NumberSetter setter) {
        Float value = parseCssNumber(attributes.get(name));
        if (value != null) setter.set(value);
    }

    private void setCssNumber(Map<String, String> styles, String name, NumberSetter setter) {
        Float value = parseCssNumber(styles.get(name));
        if (value != null) setter.set(value);
    }

    private float[] parseTabStops(String source) {
        String[] parts = source.trim().split("[,\\s]+");
        List<Float> values = new ArrayList<>();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            Float value = parseCssNumber(part);
            if (value == null || value < 0f || !values.isEmpty() && value <= values.get(values.size() - 1)) return null;
            values.add(value);
        }
        float[] result = new float[values.size()];
        for (int i = 0; i < values.size(); i++) result[i] = values.get(i);
        return result;
    }

    private Map<String, String> parseAttributes(String tag, int start) {
        Map<String, String> result = new LinkedHashMap<>();
        int index = start;
        while (index < tag.length()) {
            while (index < tag.length() && Character.isWhitespace(tag.charAt(index))) index++;
            if (index >= tag.length() || tag.charAt(index) == '/') break;
            int nameStart = index;
            while (index < tag.length() && !Character.isWhitespace(tag.charAt(index)) && tag.charAt(index) != '=' && tag.charAt(index) != '/') index++;
            if (nameStart == index) {
                index++;
                continue;
            }
            String name = tag.substring(nameStart, index).toLowerCase(Locale.ROOT);
            while (index < tag.length() && Character.isWhitespace(tag.charAt(index))) index++;
            String value = "";
            if (index < tag.length() && tag.charAt(index) == '=') {
                index++;
                while (index < tag.length() && Character.isWhitespace(tag.charAt(index))) index++;
                if (index < tag.length() && (tag.charAt(index) == '\'' || tag.charAt(index) == '"')) {
                    char quote = tag.charAt(index++);
                    int valueStart = index;
                    while (index < tag.length() && tag.charAt(index) != quote) index++;
                    value = tag.substring(valueStart, index);
                    if (index < tag.length()) index++;
                } else {
                    int valueStart = index;
                    while (index < tag.length() && !Character.isWhitespace(tag.charAt(index))) index++;
                    value = tag.substring(valueStart, index);
                }
            }
            result.put(name, decodeEntities(value));
        }
        return result;
    }

    private String decodeEntities(String value) {
        if (value.indexOf('&') < 0) return value;
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current != '&') {
                result.append(current);
                continue;
            }
            int semicolon = value.indexOf(';', i + 1);
            if (semicolon < 0 || semicolon - i > 16) {
                result.append('&');
                continue;
            }
            String entity = value.substring(i + 1, semicolon);
            String decoded = decodeEntity(entity);
            if (decoded == null) result.append(value, i, semicolon + 1);
            else result.append(decoded);
            i = semicolon;
        }
        return result.toString();
    }

    private String decodeEntity(String entity) {
        switch (entity) {
            case "lt": return "<";
            case "gt": return ">";
            case "amp": return "&";
            case "quot": return "\"";
            case "apos": return "'";
            default: break;
        }
        if (!entity.startsWith("#")) return null;
        try {
            int codePoint = entity.length() > 2 && (entity.charAt(1) == 'x' || entity.charAt(1) == 'X')
                ? Integer.parseInt(entity.substring(2), 16) : Integer.parseInt(entity.substring(1));
            if (!Character.isValidCodePoint(codePoint) || codePoint >= 0xD800 && codePoint <= 0xDFFF || codePoint == 0) return null;
            return new String(Character.toChars(codePoint));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Float parseOptionalNumber(String value) {
        if (value == null) return null;
        Float parsed = parseCssNumber(value);
        return parsed != null && parsed > 0f ? parsed : null;
    }

    private float parseNumber(String value, float fallback) {
        Float parsed = parseCssNumber(value);
        return parsed == null ? fallback : parsed;
    }

    private Float parseCssNumber(String value) {
        if (value == null) return null;
        String input = value.trim();
        int end = 0;
        if (end < input.length() && (input.charAt(end) == '+' || input.charAt(end) == '-')) end++;
        boolean digit = false;
        while (end < input.length() && Character.isDigit(input.charAt(end))) {
            end++;
            digit = true;
        }
        if (end < input.length() && input.charAt(end) == '.') {
            end++;
            while (end < input.length() && Character.isDigit(input.charAt(end))) {
                end++;
                digit = true;
            }
        }
        if (!digit) return null;
        try {
            float parsed = Float.parseFloat(input.substring(0, end));
            return Float.isFinite(parsed) ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Float parseFontSize(String value, float inheritedSize) {
        String input = value.trim();
        if (input.isEmpty()) return null;
        if (input.charAt(0) == '+' || input.charAt(0) == '-') {
            Float offset = parseCssNumber(input);
            if (offset == null) return null;
            return Math.max(1f, inheritedSize + offset);
        }
        Float parsed = parseCssNumber(input);
        return parsed != null && parsed > 0f ? parsed : null;
    }

    private String normalizedAlign(String value) {
        if (value == null || value.trim().isEmpty()) return "left";
        String align = value.trim().toLowerCase(Locale.ROOT);
        switch (align) {
            case "left":
            case "right":
            case "top":
            case "middle":
            case "bottom":
                return align;
            default:
                return "left";
        }
    }

    private String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '\'' || first == '"') && first == last) return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private boolean isVoid(String tag) {
        return tag.equals("br") || tag.equals("img");
    }

    private static final class ParsedText {
        private final String text;
        private final TextFormatRange formats;
        private final List<HtmlText.InlineImage> images;

        private ParsedText(String text, TextFormatRange formats, List<HtmlText.InlineImage> images) {
            this.text = text;
            this.formats = formats;
            this.images = images;
        }
    }

    private static final class Frame {
        private final String tag;
        private final TextFormat format;
        private final boolean hidden;
        private final boolean block;
        private final boolean paragraph;
        private final HtmlStyleSheet.Element element;

        private Frame(String tag, TextFormat format, boolean hidden, boolean block, boolean paragraph,
                      HtmlStyleSheet.Element element) {
            this.tag = tag;
            this.format = format;
            this.hidden = hidden;
            this.block = block;
            this.paragraph = paragraph;
            this.element = element;
        }
    }

    @FunctionalInterface
    private interface NumberSetter {
        void set(Float value);
    }
}
