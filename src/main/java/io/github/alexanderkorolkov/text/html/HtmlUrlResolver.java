package io.github.alexanderkorolkov.text.html;

import java.net.URI;
import java.net.URISyntaxException;

/** Resolves HTML resource and link references against a document URL. */
public final class HtmlUrlResolver {
    private HtmlUrlResolver() {
    }

    /**
     * Resolves a relative URL or file reference against the supplied base URL.
     *
     * @param baseUrl document URL used as the resolution base, or {@code null}.
     * @param reference relative or absolute URL, path or fragment to resolve.
     * @return the resolved reference; an unresolvable reference is returned unchanged.
     */
    public static String resolve(String baseUrl, String reference) {
        if (reference == null || reference.isEmpty()) return reference;
        String value = reference.trim();
        if (value.isEmpty()) return value;
        if (isWindowsAbsolutePath(value)) return value;
        try {
            URI referenceUri = new URI(escapeUriCharacters(value));
            if (referenceUri.isAbsolute()) return referenceUri.toASCIIString();
            if (baseUrl == null || baseUrl.trim().isEmpty()) return value;
            URI baseUri = new URI(escapeUriCharacters(baseUrl.trim()));
            if ((referenceUri.getRawPath() == null || referenceUri.getRawPath().isEmpty())
                && referenceUri.getRawQuery() != null) {
                return replaceBaseQuery(baseUri, referenceUri);
            }
            if ((referenceUri.getRawPath() == null || referenceUri.getRawPath().isEmpty())
                && referenceUri.getRawFragment() == null && referenceUri.getRawQuery() == null) {
                return baseUri.toASCIIString();
            }
            return baseUri.resolve(referenceUri).toASCIIString();
        } catch (URISyntaxException | IllegalArgumentException exception) {
            return reference;
        }
    }

    private static String replaceBaseQuery(URI baseUri, URI referenceUri) {
        String base = baseUri.toASCIIString();
        int fragmentIndex = base.indexOf('#');
        if (fragmentIndex >= 0) base = base.substring(0, fragmentIndex);
        int queryIndex = base.indexOf('?');
        if (queryIndex >= 0) base = base.substring(0, queryIndex);
        StringBuilder result = new StringBuilder(base).append('?').append(referenceUri.getRawQuery());
        if (referenceUri.getRawFragment() != null) result.append('#').append(referenceUri.getRawFragment());
        return result.toString();
    }

    /**
     * Normalizes a base URL for later relative-reference resolution.
     *
     * @param baseUrl URL to normalize, or {@code null}.
     * @return the normalized URL, or {@code null} when the input is null or blank.
     */
    public static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) return null;
        String value = baseUrl.trim();
        try {
            return new URI(escapeUriCharacters(value)).toASCIIString();
        } catch (URISyntaxException | IllegalArgumentException exception) {
            return value;
        }
    }

    private static String escapeUriCharacters(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == ' ') {
                result.append("%20");
            } else if (character == '\t') {
                result.append("%09");
            } else if (character == '\n') {
                result.append("%0A");
            } else if (character == '\r') {
                result.append("%0D");
            } else if (character == '%' && !hasPercentEscape(value, i)) {
                result.append("%25");
            } else {
                result.append(character);
            }
        }
        return result.toString();
    }

    private static boolean hasPercentEscape(String value, int index) {
        return index + 2 < value.length() && isHexDigit(value.charAt(index + 1))
            && isHexDigit(value.charAt(index + 2));
    }

    private static boolean isHexDigit(char value) {
        return value >= '0' && value <= '9' || value >= 'a' && value <= 'f'
            || value >= 'A' && value <= 'F';
    }

    private static boolean isWindowsAbsolutePath(String value) {
        return value.length() > 2 && Character.isLetter(value.charAt(0))
            && value.charAt(1) == ':' && (value.charAt(2) == '/' || value.charAt(2) == '\\');
    }
}
