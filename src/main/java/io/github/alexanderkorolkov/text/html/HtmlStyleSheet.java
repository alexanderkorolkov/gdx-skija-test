package io.github.alexanderkorolkov.text.html;

import io.github.alexanderkorolkov.text.TextFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Stores CSS rules used by {@link HtmlTextParser}. This is a small stylesheet engine, not a browser CSS implementation. */
public final class HtmlStyleSheet {
    private final List<StyleRule> rules = new ArrayList<>();
    private long nextOrder;

    /** Creates an empty stylesheet. */
    public HtmlStyleSheet() {
    }

    /**
     * Replaces the declarations for each selector in a comma-separated selector list.
     *
     * @param selector one or more supported CSS selectors
     * @param declarations property/value pairs; {@code null} removes the selected rules
     * @return this stylesheet
     * @throws IllegalArgumentException if the selector is empty
     */
    public HtmlStyleSheet setStyle(String selector, Map<String, String> declarations) {
        if (selector == null || selector.trim().isEmpty()) {
            throw new IllegalArgumentException("Selector cannot be empty");
        }
        if (declarations == null) {
            removeStyle(selector);
            return this;
        }
        for (String part : splitSelectors(selector)) {
            String normalized = normalizeSelector(part);
            if (normalized.isEmpty()) continue;
            removeExactRule(normalized);
            addRule(normalized, normalizeDeclarations(declarations));
        }
        return this;
    }

    /**
     * Sets one declaration for a tag, class, ID or supported compound selector.
     *
     * @param selector a supported CSS selector
     * @param property the CSS property name
     * @param value the property value
     * @return this stylesheet
     */
    public HtmlStyleSheet setStyle(String selector, String property, String value) {
        Map<String, String> declarations = new LinkedHashMap<>();
        declarations.put(property, value);
        return setStyle(selector, declarations);
    }

    /**
     * Parses supported CSS rules and adds them to this stylesheet.
     * Existing declarations for a matching selector are merged with the parsed declarations.
     *
     * @param css CSS source text; {@code null} or empty input leaves the stylesheet unchanged
     * @return this stylesheet
     */
    public HtmlStyleSheet parseCSS(String css) {
        if (css == null || css.isEmpty()) return this;
        String source = removeComments(css);
        int position = 0;
        while (position < source.length()) {
            int open = source.indexOf('{', position);
            if (open < 0) break;
            int close = findClosingBrace(source, open + 1);
            if (close < 0) break;
            String selector = source.substring(position, open).trim();
            Map<String, String> declarations = parseDeclarations(source.substring(open + 1, close));
            if (!selector.isEmpty()) {
                for (String part : splitSelectors(selector)) {
                    String normalized = normalizeSelector(part);
                    if (!normalized.isEmpty()) mergeRule(normalized, declarations);
                }
            }
            position = close + 1;
        }
        return this;
    }

    /**
     * Removes every rule from this stylesheet.
     *
     * @return this stylesheet
     */
    public HtmlStyleSheet clear() {
        rules.clear();
        nextOrder = 0L;
        return this;
    }

    /**
     * Removes rules matching the supplied selector list.
     *
     * @param selector one or more comma-separated selectors; {@code null} leaves the stylesheet unchanged
     * @return this stylesheet
     */
    public HtmlStyleSheet removeStyle(String selector) {
        if (selector == null) return this;
        Set<String> selectors = new LinkedHashSet<>();
        for (String part : splitSelectors(selector)) selectors.add(normalizeSelector(part));
        rules.removeIf(rule -> selectors.contains(rule.selector));
        return this;
    }

    /**
     * Returns the declarations registered for an exact selector.
     *
     * @param selector the selector to look up
     * @return an immutable copy of its declarations, or {@code null} when no rule matches exactly
     */
    public Map<String, String> getStyle(String selector) {
        if (selector == null) return Collections.emptyMap();
        String normalized = normalizeSelector(selector);
        for (int i = rules.size() - 1; i >= 0; i--) {
            StyleRule rule = rules.get(i);
            if (rule.selector.equals(normalized)) {
                return Collections.unmodifiableMap(new LinkedHashMap<>(rule.declarations));
            }
        }
        return null;
    }

    /**
     * Returns the distinct selectors currently stored in this stylesheet.
     *
     * @return an immutable list in stylesheet order
     */
    public List<String> getStyleNames() {
        Set<String> names = new LinkedHashSet<>();
        for (StyleRule rule : rules) names.add(rule.selector);
        return Collections.unmodifiableList(new ArrayList<>(names));
    }

    /**
     * Returns the selectors currently stored in this stylesheet.
     *
     * @return the selectors in stylesheet order
     * @deprecated Use {@link #getStyleNames()}.
     */
    @Deprecated
    public List<String> styleNames() {
        return getStyleNames();
    }

    /**
     * Converts supported CSS text properties into a {@link TextFormat}.
     *
     * @param formatObject CSS property/value pairs
     * @return the resulting text format
     */
    public TextFormat transform(Map<String, String> formatObject) {
        return new HtmlTextParser(this).transform(formatObject);
    }

    /**
     * Checks whether the stylesheet contains rules for a link pseudo-state.
     *
     * @param pseudo the pseudo-state name, such as {@code hover} or {@code active}
     * @return {@code true} when at least one rule declares that state
     */
    public boolean hasPseudoRules(String pseudo) {
        if (pseudo == null) return false;
        for (StyleRule rule : rules) {
            if (rule.compiled.hasPseudo(pseudo)) return true;
        }
        return false;
    }

    Map<String, String> resolve(String tag, String classNames, String id, String pseudo) {
        Element element = new Element(tag, classNames, id, null, null, "a".equalsIgnoreCase(tag));
        return resolve(element, pseudo);
    }

    Map<String, String> resolve(Element element, String pseudo) {
        if (element == null) return Collections.emptyMap();
        Set<String> pseudoStates = pseudoStates(element, pseudo);
        List<StyleRule> matched = new ArrayList<>();
        for (StyleRule rule : rules) {
            if (rule.compiled.matches(element, pseudoStates)) matched.add(rule);
        }
        matched.sort(Comparator.comparingInt((StyleRule rule) -> rule.specificity).thenComparingLong(rule -> rule.order));
        Map<String, String> result = new LinkedHashMap<>();
        for (StyleRule rule : matched) result.putAll(rule.declarations);
        return result;
    }

    private Set<String> pseudoStates(Element element, String pseudo) {
        Set<String> states = new LinkedHashSet<>();
        if (pseudo != null) {
            switch (pseudo.toLowerCase(Locale.ROOT)) {
                case "link":
                    states.add("link");
                    break;
                case "hover":
                    states.add("link");
                    states.add("hover");
                    break;
                case "active":
                    states.add("link");
                    states.add("hover");
                    states.add("active");
                    break;
                default:
                    break;
            }
        }
        return states;
    }

    private void addRule(String selector, Map<String, String> declarations) {
        Selector compiled = Selector.parse(selector);
        if (compiled == null) return;
        rules.add(new StyleRule(selector, compiled.specificity, nextOrder++, compiled, new LinkedHashMap<>(declarations)));
    }

    private void mergeRule(String selector, Map<String, String> declarations) {
        Map<String, String> existing = getStyle(selector);
        Map<String, String> merged = existing == null ? new LinkedHashMap<>() : new LinkedHashMap<>(existing);
        merged.putAll(declarations);
        removeExactRule(selector);
        addRule(selector, merged);
    }

    private void removeExactRule(String selector) {
        rules.removeIf(rule -> rule.selector.equals(selector));
    }

    private static Map<String, String> normalizeDeclarations(Map<String, String> declarations) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : declarations.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            String property = normalizeProperty(entry.getKey());
            String value = entry.getValue().trim();
            if (!property.isEmpty() && !value.isEmpty()) result.put(property, value);
        }
        return result;
    }

    static Map<String, String> parseDeclarations(String source) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String declaration : splitOutsideQuotes(source, ';')) {
            int colon = indexOutsideQuotes(declaration, ':');
            if (colon <= 0) continue;
            String property = normalizeProperty(declaration.substring(0, colon));
            String value = declaration.substring(colon + 1).trim();
            if (!property.isEmpty() && !value.isEmpty()) result.put(property, value);
        }
        return result;
    }

    private static String normalizeProperty(String property) {
        return property == null ? "" : property.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeSelector(String selector) {
        if (selector == null) return "";
        String value = selector.trim();
        value = value.replaceAll("\\s*([.#:])\\s*", "$1");
        value = value.replaceAll("\\s*([>+~])\\s*", " $1 ");
        return value.trim().replaceAll("\\s+", " ");
    }

    private static List<String> splitSelectors(String selector) {
        return splitOutsideQuotes(selector, ',');
    }

    private static List<String> splitOutsideQuotes(String source, char delimiter) {
        List<String> result = new ArrayList<>();
        int start = 0;
        char quote = 0;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (c == quote && (i == 0 || source.charAt(i - 1) != '\\')) quote = 0;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == delimiter) {
                result.add(source.substring(start, i).trim());
                start = i + 1;
            }
        }
        result.add(source.substring(start).trim());
        return result;
    }

    private static int indexOutsideQuotes(String source, char delimiter) {
        char quote = 0;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (c == quote && (i == 0 || source.charAt(i - 1) != '\\')) quote = 0;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == delimiter) {
                return i;
            }
        }
        return -1;
    }

    private static String removeComments(String source) {
        StringBuilder result = new StringBuilder(source.length());
        int position = 0;
        while (position < source.length()) {
            int start = source.indexOf("/*", position);
            if (start < 0) {
                result.append(source, position, source.length());
                break;
            }
            result.append(source, position, start);
            int end = source.indexOf("*/", start + 2);
            if (end < 0) break;
            position = end + 2;
        }
        return result.toString();
    }

    private static int findClosingBrace(String source, int start) {
        char quote = 0;
        for (int i = start; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (c == quote && (i == 0 || source.charAt(i - 1) != '\\')) quote = 0;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '}') {
                return i;
            }
        }
        return -1;
    }

    static final class Element {
        final String tag;
        final String id;
        final Set<String> classes;
        final Element parent;
        final Element previousSibling;
        final boolean link;
        Element lastChild;

        Element(String tag, String classNames, String id, Element parent, Element previousSibling, boolean link) {
            this.tag = tag == null ? "" : tag.toLowerCase(Locale.ROOT);
            this.id = id == null ? "" : id;
            this.parent = parent;
            this.previousSibling = previousSibling;
            this.link = link;
            this.classes = new LinkedHashSet<>();
            if (classNames != null) {
                for (String name : classNames.trim().split("\\s+")) {
                    if (!name.isEmpty()) classes.add(name);
                }
            }
        }
    }

    private enum Combinator {
        DESCENDANT,
        CHILD,
        ADJACENT,
        SIBLING
    }

    private static final class Selector {
        private final List<SimpleSelector> parts;
        private final List<Combinator> combinators;
        private final int specificity;

        private Selector(List<SimpleSelector> parts, List<Combinator> combinators) {
            this.parts = parts;
            this.combinators = combinators;
            int value = 0;
            for (SimpleSelector part : parts) value += part.specificity;
            specificity = value;
        }

        static Selector parse(String source) {
            List<SimpleSelector> parts = new ArrayList<>();
            List<Combinator> combinators = new ArrayList<>();
            int position = 0;
            while (position < source.length()) {
                while (position < source.length() && Character.isWhitespace(source.charAt(position))) position++;
                if (position >= source.length()) break;
                int start = position;
                while (position < source.length() && !Character.isWhitespace(source.charAt(position))
                    && source.charAt(position) != '>' && source.charAt(position) != '+' && source.charAt(position) != '~') {
                    position++;
                }
                if (start == position) return null;
                SimpleSelector part = SimpleSelector.parse(source.substring(start, position));
                if (part == null) return null;
                parts.add(part);
                boolean whitespace = false;
                while (position < source.length() && Character.isWhitespace(source.charAt(position))) {
                    whitespace = true;
                    position++;
                }
                if (position >= source.length()) break;
                char operator = source.charAt(position);
                if (operator == '>' || operator == '+' || operator == '~') {
                    position++;
                    while (position < source.length() && Character.isWhitespace(source.charAt(position))) position++;
                    if (position >= source.length()) return null;
                    if (operator == '>') combinators.add(Combinator.CHILD);
                    else if (operator == '+') combinators.add(Combinator.ADJACENT);
                    else combinators.add(Combinator.SIBLING);
                } else if (whitespace) {
                    combinators.add(Combinator.DESCENDANT);
                } else {
                    return null;
                }
            }
            if (parts.isEmpty() || combinators.size() != parts.size() - 1) return null;
            return new Selector(parts, combinators);
        }

        boolean hasPseudo(String pseudo) {
            for (SimpleSelector part : parts) {
                if (pseudo.equalsIgnoreCase(part.pseudo)) return true;
            }
            return false;
        }

        boolean matches(Element element, Set<String> pseudoStates) {
            return matches(parts.size() - 1, element, pseudoStates);
        }

        private boolean matches(int partIndex, Element element, Set<String> pseudoStates) {
            if (element == null || !parts.get(partIndex).matches(element, pseudoStates)) return false;
            if (partIndex == 0) return true;
            Combinator combinator = combinators.get(partIndex - 1);
            if (combinator == Combinator.CHILD) return matches(partIndex - 1, element.parent, pseudoStates);
            if (combinator == Combinator.ADJACENT) return matches(partIndex - 1, element.previousSibling, pseudoStates);
            if (combinator == Combinator.SIBLING) {
                for (Element previous = element.previousSibling; previous != null; previous = previous.previousSibling) {
                    if (matches(partIndex - 1, previous, pseudoStates)) return true;
                }
                return false;
            }
            for (Element ancestor = element.parent; ancestor != null; ancestor = ancestor.parent) {
                if (matches(partIndex - 1, ancestor, pseudoStates)) return true;
            }
            return false;
        }
    }

    private static final class SimpleSelector {
        private final String tag;
        private final String id;
        private final Set<String> classes;
        private final String pseudo;
        private final int specificity;

        private SimpleSelector(String tag, String id, Set<String> classes, String pseudo, int specificity) {
            this.tag = tag;
            this.id = id;
            this.classes = classes;
            this.pseudo = pseudo;
            this.specificity = specificity;
        }

        static SimpleSelector parse(String source) {
            String tag = "";
            String id = "";
            String pseudo = null;
            Set<String> classes = new LinkedHashSet<>();
            int position = 0;
            int specificity = 0;
            if (position < source.length() && source.charAt(position) != '.'
                && source.charAt(position) != '#' && source.charAt(position) != ':') {
                int start = position;
                while (position < source.length() && source.charAt(position) != '.'
                    && source.charAt(position) != '#' && source.charAt(position) != ':') position++;
                tag = source.substring(start, position).toLowerCase(Locale.ROOT);
                if (!tag.equals("*")) specificity++;
            }
            while (position < source.length()) {
                char marker = source.charAt(position++);
                int start = position;
                while (position < source.length() && source.charAt(position) != '.'
                    && source.charAt(position) != '#' && source.charAt(position) != ':') position++;
                if (start == position) return null;
                String value = source.substring(start, position);
                if (marker == '.') {
                    classes.add(value);
                    specificity += 10;
                } else if (marker == '#') {
                    if (!id.isEmpty()) return null;
                    id = value;
                    specificity += 100;
                } else if (marker == ':') {
                    if (pseudo != null) return null;
                    if (!value.equals("link") && !value.equals("hover") && !value.equals("active")
                        && !value.equals("first-child")) return null;
                    pseudo = value.toLowerCase(Locale.ROOT);
                    specificity += 10;
                } else {
                    return null;
                }
            }
            if (tag.isEmpty() && id.isEmpty() && classes.isEmpty() && pseudo == null) return null;
            return new SimpleSelector(tag, id, classes, pseudo, specificity);
        }

        boolean matches(Element element, Set<String> pseudoStates) {
            if (!tag.isEmpty() && !tag.equals("*") && !tag.equals(element.tag)) return false;
            if (!id.isEmpty() && !id.equals(element.id)) return false;
            if (!element.classes.containsAll(classes)) return false;
            if (pseudo == null) return true;
            if (pseudo.equals("first-child")) return element.previousSibling == null;
            if (!element.link) return false;
            return pseudoStates.contains(pseudo);
        }
    }

    private static final class StyleRule {
        private final String selector;
        private final int specificity;
        private final long order;
        private final Selector compiled;
        private final Map<String, String> declarations;

        private StyleRule(String selector, int specificity, long order, Selector compiled, Map<String, String> declarations) {
            this.selector = selector;
            this.specificity = specificity;
            this.order = order;
            this.compiled = compiled;
            this.declarations = declarations;
        }
    }
}
