package io.github.alexanderkorolkov.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Stores formatting applied to non-overlapping text ranges.
 *
 * <p>Offsets are UTF-16 indices. Ranges include their start and exclude their end.</p>
 */
public final class TextFormatRange {
    /**
     * A formatted half-open range in the document.
     */
    public static final class Range {
        private int start;
        private int end;
        private final TextFormat format;

        private Range(int start, int end, TextFormat format) {
            this.start = start;
            this.end = end;
            this.format = format.copy();
        }

        /**
         * Returns the inclusive start offset.
         *
         * @return the inclusive start offset.
         */
        public int getStart() {
            return start;
        }

        /**
         * Returns the exclusive end offset.
         *
         * @return the exclusive end offset.
         */
        public int getEnd() {
            return end;
        }

        /**
         * Returns an independent copy of this range's format.
         *
         * @return a copy of the format stored for this range.
         */
        public TextFormat getFormat() {
            return format.copy();
        }
    }

    private final List<Range> ranges = new ArrayList<>();

    /**
     * Creates an empty range collection.
     */
    public TextFormatRange() {
    }

    /**
     * Creates an independent copy of another range collection.
     *
     * @param source the collection to copy.
     */
    public TextFormatRange(TextFormatRange source) {
        set(source);
    }

    /**
     * Replaces this collection with copies of the supplied ranges.
     *
     * @param source the range collection to copy; pass {@code null} to clear this collection.
     */
    public void set(TextFormatRange source) {
        if (source == this) return;
        ranges.clear();
        if (source == null) return;
        for (Range range : source.ranges) {
            ranges.add(new Range(range.start, range.end, range.format));
        }
    }

    /**
     * Returns an independent copy of this collection.
     *
     * @return an independent copy of this range collection.
     */
    public TextFormatRange copy() {
        return new TextFormatRange(this);
    }

    /**
     * Removes all formatting ranges.
     */
    public void clear() {
        ranges.clear();
    }

    /**
     * Returns true when no ranges are stored.
     *
     * @return {@code true} when no ranges are stored.
     */
    public boolean isEmpty() {
        return ranges.isEmpty();
    }

    /**
     * Returns an immutable list of independent range copies.
     *
     * @return an immutable list of independent copies of the stored ranges.
     */
    public List<Range> getRanges() {
        List<Range> result = new ArrayList<>(ranges.size());
        for (Range range : ranges) {
            result.add(new Range(range.start, range.end, range.format));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Returns the format at a UTF-16 offset, or an empty format when none is set.
     *
     * @param index the UTF-16 document offset to inspect.
     * @return a copy of the format at the requested offset, or an empty format when none is set.
     */
    public TextFormat getFormatAt(int index) {
        int low = 0;
        int high = ranges.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            Range range = ranges.get(middle);
            if (index < range.start) {
                high = middle - 1;
            } else if (index >= range.end) {
                low = middle + 1;
            } else {
                return range.format.copy();
            }
        }
        return new TextFormat();
    }

    public TextFormat mergeWithFormatAt(TextFormat basis, int index){
        int low = 0;
        int high = ranges.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            Range range = ranges.get(middle);
            if (index < range.start) {
                high = middle - 1;
            } else if (index >= range.end) {
                low = middle + 1;
            } else {
                return basis.merge(range.format);
            }
        }
        return basis;

    }

    /**
     * Returns the format only when the entire range has one matching format.
     *
     * @param start the inclusive start offset, in UTF-16 code units.
     * @param end the exclusive end offset, in UTF-16 code units.
     * @return the common format for the requested range, or {@code null} when formatting differs.
     */
    public TextFormat getFormat(int start, int end) {
        check(start, end);
        if (start == end) return getFormatAt(start);

        TextFormat result = null;
        int covered = start;
        for (Range range : ranges) {
            if (range.end <= start) continue;
            if (range.start >= end) break;
            if (range.start > covered) return null;
            if (result == null) {
                result = range.format.copy();
            } else if (!result.equals(range.format)) {
                return null;
            }
            covered = Math.max(covered, Math.min(end, range.end));
        }
        return covered >= end ? result : null;
    }

    /**
     * Applies a format to a range and keeps existing formatting outside it.
     *
     * @param start the inclusive start offset, in UTF-16 code units.
     * @param end the exclusive end offset, in UTF-16 code units.
     * @param format the format to copy into the range.
     */
    public void apply(int start, int end, TextFormat format) {
        check(start, end);
        if (start == end || format == null || format.isEmpty()) return;

        List<Range> result = new ArrayList<>(ranges.size() + 2);
        int cursor = start;
        for (Range range : ranges) {
            if (range.end <= start || range.start >= end) {
                result.add(range);
                continue;
            }

            if (range.start < start) {
                result.add(new Range(range.start, start, range.format));
            }

            int overlapStart = Math.max(start, range.start);
            int overlapEnd = Math.min(end, range.end);
            if (cursor < overlapStart) {
                result.add(new Range(cursor, overlapStart, format));
            }
            result.add(new Range(overlapStart, overlapEnd, range.format.copy().merge(format)));
            cursor = overlapEnd;

            if (range.end > end) {
                result.add(new Range(end, range.end, range.format));
            }
        }

        if (cursor < end) {
            result.add(new Range(cursor, end, format));
        }

        ranges.clear();
        ranges.addAll(result);
        normalize();
    }

    /**
     * Shifts later ranges and applies {@code format} to the inserted text.
     *
     * @param index the UTF-16 offset at which text is inserted.
     * @param length the number of UTF-16 code units inserted.
     * @param format the format assigned to inserted text.
     */
    public void insert(int index, int length, TextFormat format) {
        if (index < 0 || length < 0) throw new IndexOutOfBoundsException();
        if (length == 0) return;

        split(index);
        for (Range range : ranges) {
            if (range.start >= index) {
                range.start += length;
                range.end += length;
            }
        }
        if (format != null && !format.isEmpty()) {
            ranges.add(new Range(index, index + length, format));
        }
        normalize();
    }

    /**
     * Removes formatting from deleted text and shifts later ranges to the left.
     *
     * @param start the inclusive start offset, in UTF-16 code units.
     * @param end the exclusive end offset, in UTF-16 code units.
     */
    public void delete(int start, int end) {
        check(start, end);
        if (start == end) return;

        split(start);
        split(end);
        List<Range> result = new ArrayList<>(ranges.size());
        int removedLength = end - start;
        for (Range range : ranges) {
            if (range.end <= start) {
                result.add(range);
            } else if (range.start >= end) {
                range.start -= removedLength;
                range.end -= removedLength;
                result.add(range);
            }
        }
        ranges.clear();
        ranges.addAll(result);
        normalize();
    }

    /**
     * Replaces a range and applies {@code insertedFormat} to the inserted text.
     *
     * @param start the inclusive start offset, in UTF-16 code units.
     * @param end the exclusive end offset, in UTF-16 code units.
     * @param insertedLength the number of UTF-16 code units inserted in place of the removed range.
     * @param insertedFormat the format assigned to the inserted text, or {@code null} to use no explicit format.
     */
    public void replace(int start, int end, int insertedLength, TextFormat insertedFormat) {
        check(start, end);
        if (insertedLength < 0) throw new IndexOutOfBoundsException("Inserted length cannot be negative");
        if (ranges.isEmpty() && (insertedFormat == null || insertedFormat.isEmpty())) return;
        delete(start, end);
        insert(start, insertedLength, insertedFormat);
    }

    /**
     * Trims all ranges to the document length and removes empty ranges.
     *
     * @param length the document length in UTF-16 code units.
     */
    public void clamp(int length) {
        if (length < 0) throw new IllegalArgumentException("Length cannot be negative");
        List<Range> result = new ArrayList<>(ranges.size());
        for (Range range : ranges) {
            int start = Math.min(range.start, length);
            int end = Math.min(range.end, length);
            if (end > start) result.add(new Range(start, end, range.format));
        }
        ranges.clear();
        ranges.addAll(result);
        normalize();
    }

    private void split(int index) {
        for (int i = 0; i < ranges.size(); i++) {
            Range range = ranges.get(i);
            if (index > range.start && index < range.end) {
                ranges.add(i + 1, new Range(index, range.end, range.format));
                range.end = index;
                return;
            }
        }
    }

    private void normalize() {
        ranges.sort(Comparator.comparingInt(range -> range.start));
        List<Range> result = new ArrayList<>(ranges.size());
        for (Range range : ranges) {
            if (range.end <= range.start || range.format.isEmpty()) continue;
            if (!result.isEmpty()) {
                Range previous = result.get(result.size() - 1);
                if (previous.end == range.start && previous.format.equals(range.format)) {
                    previous.end = range.end;
                    continue;
                }
            }
            result.add(new Range(range.start, range.end, range.format));
        }
        ranges.clear();
        ranges.addAll(result);
    }

    private void check(int start, int end) {
        if (start < 0 || end < start) {
            throw new IndexOutOfBoundsException("Invalid range " + start + ".." + end);
        }
    }
}
