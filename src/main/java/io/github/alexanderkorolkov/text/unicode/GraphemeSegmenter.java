package io.github.alexanderkorolkov.text.unicode;

import com.ibm.icu.text.BreakIterator;
import com.ibm.icu.util.ULocale;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Provides Unicode extended grapheme-cluster segmentation using ICU character boundaries.
 * All offsets are UTF-16 code-unit offsets.
 *
 * <p>The Unicode behavior is determined by the ICU data version supplied by the application.
 * The mutable ICU iterator is confined to the current thread and does not retain supplied text
 * after an operation. Arrays returned by {@link #boundaries(CharSequence)} and
 * {@link #boundaries(String)} are independent copies.</p>
 */
public final class GraphemeSegmenter {
    private static final int INITIAL_BOUNDARY_CAPACITY = 256;
    private static final int MAX_CACHED_STRING_LENGTH = 4096;
    private static final Map<String, int[]> STRING_BOUNDARY_CACHE =
        Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<BreakIterator> ITERATORS = ThreadLocal.withInitial(
        () -> BreakIterator.getCharacterInstance(ULocale.ROOT)
    );

    private GraphemeSegmenter() {}

    /**
     * Returns the UTF-16 offset immediately after the grapheme containing {@code index}.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset at or inside a grapheme.
     * @return the next grapheme boundary, or the text length at the end.
     */
    public static int next(CharSequence value, int index) {
        if (value == null || value.length() == 0) return 0;
        int offset = clamp(value, index);
        if (offset >= value.length()) return value.length();
        if (isAsciiBoundaryAfter(value, offset)) return offset + 1;
        if (value instanceof String) return next((String)value, offset);
        return nextWithIterator(value, offset);
    }

    /**
     * String overload of {@link #next(CharSequence, int)}.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset at or inside a grapheme.
     * @return the next grapheme boundary, or the text length at the end.
     */
    public static int next(String value, int index) {
        if (value == null || value.isEmpty()) return 0;
        int offset = clamp(value, index);
        if (offset >= value.length()) return value.length();
        if (isAsciiBoundaryAfter(value, offset)) return offset + 1;
        if (value.length() <= MAX_CACHED_STRING_LENGTH) return nextFromBoundaries(cachedBoundaries(value), offset);
        return nextWithIterator(value, offset);
    }

    /**
     * Returns the UTF-16 offset immediately before the grapheme preceding {@code index}.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset at or inside a grapheme.
     * @return the previous grapheme boundary, or zero at the beginning.
     */
    public static int previous(CharSequence value, int index) {
        if (value == null || value.length() == 0) return 0;
        int offset = clamp(value, index);
        if (offset <= 0) return 0;
        if (isAsciiBoundaryBefore(value, offset)) return offset - 1;
        if (value instanceof String) return previous((String)value, offset);
        return previousWithIterator(value, offset);
    }

    /**
     * String overload of {@link #previous(CharSequence, int)}.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset at or inside a grapheme.
     * @return the previous grapheme boundary, or zero at the beginning.
     */
    public static int previous(String value, int index) {
        if (value == null || value.isEmpty()) return 0;
        int offset = clamp(value, index);
        if (offset <= 0) return 0;
        if (isAsciiBoundaryBefore(value, offset)) return offset - 1;
        if (value.length() <= MAX_CACHED_STRING_LENGTH) return previousFromBoundaries(cachedBoundaries(value), offset);
        return previousWithIterator(value, offset);
    }

    /**
     * Moves an offset inside a grapheme to the preceding or following boundary.
     * An offset already on a boundary is returned unchanged.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset to normalize.
     * @param preferForward {@code true} to prefer the following boundary.
     * @return a grapheme-safe UTF-16 offset.
     */
    public static int snap(CharSequence value, int index, boolean preferForward) {
        if (value == null || value.length() == 0) return 0;
        int offset = clamp(value, index);
        if (offset == 0 || offset == value.length() || isAsciiBoundary(value, offset)) return offset;
        if (value instanceof String) return snap((String)value, offset, preferForward);
        BreakIterator iterator = iteratorFor(value);
        try {
            if (iterator.isBoundary(offset)) return offset;
            int before = iterator.preceding(offset);
            int after = iterator.following(offset);
            if (before == BreakIterator.DONE) before = 0;
            if (after == BreakIterator.DONE) after = value.length();
            return preferForward ? after : before;
        } finally {
            releaseIterator(iterator);
        }
    }

    /**
     * String overload of {@link #snap(CharSequence, int, boolean)}.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset to normalize.
     * @param preferForward {@code true} to prefer the following boundary.
     * @return a grapheme-safe UTF-16 offset.
     */
    public static int snap(String value, int index, boolean preferForward) {
        if (value == null || value.isEmpty()) return 0;
        int offset = clamp(value, index);
        if (offset == 0 || offset == value.length() || isAsciiBoundary(value, offset)) return offset;
        if (value.length() <= MAX_CACHED_STRING_LENGTH) {
            return snapFromBoundaries(cachedBoundaries(value), offset, preferForward);
        }
        BreakIterator iterator = iteratorFor(value);
        try {
            if (iterator.isBoundary(offset)) return offset;
            int before = iterator.preceding(offset);
            int after = iterator.following(offset);
            if (before == BreakIterator.DONE) before = 0;
            if (after == BreakIterator.DONE) after = value.length();
            return preferForward ? after : before;
        } finally {
            releaseIterator(iterator);
        }
    }

    /**
     * Moves an offset inside a grapheme to the nearest boundary. Ties prefer the preceding boundary.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset to normalize.
     * @return the nearest grapheme-safe UTF-16 offset.
     */
    public static int snapNearest(CharSequence value, int index) {
        if (value == null || value.length() == 0) return 0;
        int offset = clamp(value, index);
        if (offset == 0 || offset == value.length() || isAsciiBoundary(value, offset)) return offset;
        if (value instanceof String) return snapNearest((String)value, offset);
        BreakIterator iterator = iteratorFor(value);
        try {
            if (iterator.isBoundary(offset)) return offset;
            int before = iterator.preceding(offset);
            int after = iterator.following(offset);
            if (before == BreakIterator.DONE) before = 0;
            if (after == BreakIterator.DONE) after = value.length();
            return offset - before <= after - offset ? before : after;
        } finally {
            releaseIterator(iterator);
        }
    }

    /**
     * String overload of {@link #snapNearest(CharSequence, int)}.
     *
     * @param value text to inspect.
     * @param index UTF-16 offset to normalize.
     * @return the nearest grapheme-safe UTF-16 offset.
     */
    public static int snapNearest(String value, int index) {
        if (value == null || value.isEmpty()) return 0;
        int offset = clamp(value, index);
        if (offset == 0 || offset == value.length() || isAsciiBoundary(value, offset)) return offset;
        if (value.length() <= MAX_CACHED_STRING_LENGTH) {
            return snapNearestFromBoundaries(cachedBoundaries(value), offset);
        }
        BreakIterator iterator = iteratorFor(value);
        try {
            if (iterator.isBoundary(offset)) return offset;
            int before = iterator.preceding(offset);
            int after = iterator.following(offset);
            if (before == BreakIterator.DONE) before = 0;
            if (after == BreakIterator.DONE) after = value.length();
            return offset - before <= after - offset ? before : after;
        } finally {
            releaseIterator(iterator);
        }
    }

    /**
     * Returns every grapheme boundary as a UTF-16 offset, including zero and the text length.
     * The returned array is a defensive copy and may be modified by the caller.
     *
     * @param value text to segment.
     * @return an ordered array of grapheme boundaries.
     */
    public static int[] boundaries(CharSequence value) {
        if (value == null || value.length() == 0) return new int[]{0};
        if (value instanceof String) return cachedBoundaries((String)value).clone();
        BreakIterator iterator = iteratorFor(value);
        try {
            return collectBoundaries(iterator, value.length());
        } finally {
            releaseIterator(iterator);
        }
    }

    /**
     * String overload of {@link #boundaries(CharSequence)}.
     *
     * @param value text to segment.
     * @return an ordered array of grapheme boundaries.
     */
    public static int[] boundaries(String value) {
        return cachedBoundaries(value).clone();
    }

    private static int[] cachedBoundaries(String value) {
        if (value == null || value.isEmpty()) return new int[]{0};
        if (value.length() <= MAX_CACHED_STRING_LENGTH) {
            int[] cached = STRING_BOUNDARY_CACHE.get(value);
            if (cached != null) return cached;
        }
        BreakIterator iterator = iteratorFor(value);
        int[] result;
        try {
            result = collectBoundaries(iterator, value.length());
        } finally {
            releaseIterator(iterator);
        }
        if (value.length() <= MAX_CACHED_STRING_LENGTH) STRING_BOUNDARY_CACHE.put(value, result);
        return result;
    }

    /**
     * Counts the extended grapheme clusters in the supplied text.
     *
     * @param value text to count.
     * @return the number of grapheme clusters.
     */
    public static int count(CharSequence value) {
        if (value == null || value.length() == 0) return 0;
        BreakIterator iterator = iteratorFor(value);
        int count = 0;
        try {
            iterator.first();
            while (iterator.next() != BreakIterator.DONE) count++;
            return count;
        } finally {
            releaseIterator(iterator);
        }
    }

    private static int nextFromBoundaries(int[] boundaries, int offset) {
        int position = Arrays.binarySearch(boundaries, offset);
        int next = position >= 0 ? position + 1 : -position - 1;
        return boundaries[Math.min(next, boundaries.length - 1)];
    }

    private static int previousFromBoundaries(int[] boundaries, int offset) {
        int position = Arrays.binarySearch(boundaries, offset);
        int previous = position >= 0 ? position - 1 : -position - 2;
        return boundaries[Math.max(0, previous)];
    }

    private static int snapFromBoundaries(int[] boundaries, int offset, boolean preferForward) {
        int position = Arrays.binarySearch(boundaries, offset);
        if (position >= 0) return offset;
        int insertionPoint = -position - 1;
        return boundaries[preferForward ? insertionPoint : insertionPoint - 1];
    }

    private static int snapNearestFromBoundaries(int[] boundaries, int offset) {
        int position = Arrays.binarySearch(boundaries, offset);
        if (position >= 0) return offset;
        int insertionPoint = -position - 1;
        int before = boundaries[insertionPoint - 1];
        int after = boundaries[insertionPoint];
        return offset - before <= after - offset ? before : after;
    }

    private static int nextWithIterator(CharSequence value, int offset) {
        BreakIterator iterator = iteratorFor(value);
        try {
            int boundary = iterator.following(offset);
            return boundary == BreakIterator.DONE ? value.length() : boundary;
        } finally {
            releaseIterator(iterator);
        }
    }

    private static int previousWithIterator(CharSequence value, int offset) {
        BreakIterator iterator = iteratorFor(value);
        try {
            int boundary = iterator.preceding(offset);
            return boundary == BreakIterator.DONE ? 0 : boundary;
        } finally {
            releaseIterator(iterator);
        }
    }

    private static int[] collectBoundaries(BreakIterator iterator, int textLength) {
        int capacity = Math.max(2, Math.min(textLength, INITIAL_BOUNDARY_CAPACITY - 1) + 1);
        int[] boundaries = new int[capacity];
        int count = 0;
        int boundary = iterator.first();
        boundaries[count++] = boundary;
        while ((boundary = iterator.next()) != BreakIterator.DONE) {
            if (boundary <= boundaries[count - 1]) continue;
            if (count == boundaries.length) {
                boundaries = Arrays.copyOf(boundaries, boundaries.length * 2);
            }
            boundaries[count++] = boundary;
        }
        if (boundaries[count - 1] != textLength) {
            if (count == boundaries.length) boundaries = Arrays.copyOf(boundaries, count + 1);
            boundaries[count++] = textLength;
        }
        return Arrays.copyOf(boundaries, count);
    }

    private static BreakIterator iteratorFor(CharSequence value) {
        BreakIterator iterator = ITERATORS.get();
        iterator.setText(value);
        return iterator;
    }

    private static void releaseIterator(BreakIterator iterator) {
        iterator.setText("");
    }

    private static boolean isAsciiBoundary(CharSequence value, int index) {
        return isPrintableAscii(value.charAt(index - 1)) && isPrintableAscii(value.charAt(index));
    }

    private static boolean isAsciiBoundaryAfter(CharSequence value, int index) {
        return isPrintableAscii(value.charAt(index))
            && (index + 1 == value.length() || isPrintableAscii(value.charAt(index + 1)));
    }

    private static boolean isAsciiBoundaryBefore(CharSequence value, int index) {
        return isPrintableAscii(value.charAt(index - 1))
            && (index == 1 || isPrintableAscii(value.charAt(index - 2)));
    }

    private static boolean isPrintableAscii(char value) {
        return value >= 0x20 && value <= 0x7E;
    }

    private static int clamp(CharSequence value, int index) {
        return Math.max(0, Math.min(index, value.length()));
    }
}
