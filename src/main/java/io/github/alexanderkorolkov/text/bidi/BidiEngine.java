package io.github.alexanderkorolkov.text.bidi;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.lang.UCharacterDirection;
import com.ibm.icu.text.Bidi;
import com.ibm.icu.text.BidiRun;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Paragraph-level Unicode Bidirectional Algorithm (UAX #9) analysis.
 *
 * <p>All ranges and offsets exposed by this class are absolute UTF-16 document offsets.
 * Runs are never represented by visually reordered copies of the source text; each run
 * points back to its original logical range.</p>
 *
 * <p>ICU4J performs the Unicode Bidirectional Algorithm, including explicit embeddings,
 * overrides, isolates, weak and neutral resolution, paired-bracket resolution and
 * implicit levels. This class packages that result into immutable paragraph and run
 * objects suitable for the renderer and editor.</p>
 */
public final class BidiEngine {
    /** Paragraph base direction policy. AUTO policies use first-strong detection. */
    public enum BaseDirection {
        /** First strong character determines the paragraph direction; LTR if none exists. */
        AUTO_LTR(Bidi.LEVEL_DEFAULT_LTR),
        /** First strong character determines the paragraph direction; RTL if none exists. */
        AUTO_RTL(Bidi.LEVEL_DEFAULT_RTL),
        /** Force a left-to-right paragraph base level. */
        LEFT_TO_RIGHT(Bidi.LTR),
        /** Force a right-to-left paragraph base level. */
        RIGHT_TO_LEFT(Bidi.RTL);

        private final byte icuLevel;

        BaseDirection(byte icuLevel) {
            this.icuLevel = icuLevel;
        }
    }

    /** Resolved direction of an embedding or visual run. */
    public enum Direction {
        /** The run is laid out left to right. */
        LEFT_TO_RIGHT,
        /** The run is laid out right to left. */
        RIGHT_TO_LEFT
    }

    /** Creates a stateless BiDi analyzer. */
    public BidiEngine() {
    }

    /**
     * Analyzes text using auto-detected direction with an LTR fallback for neutral paragraphs.
     *
     * @param text source text; it is not modified
     * @return immutable paragraph and run analysis
     */
    public Analysis analyze(CharSequence text) {
        return analyze(text, BaseDirection.AUTO_LTR);
    }

    /**
     * Analyzes every bidi paragraph in {@code text}.
     *
     * <p>Paragraph boundaries follow ICU's Unicode Bidi_Class=B property, including CRLF
     * as one paragraph terminator. U+2028 LINE SEPARATOR is not treated as a paragraph
     * separator because its Unicode bidi class is WS, not B.</p>
     *
     * @param text source text; it is not modified
     * @param baseDirection paragraph base-direction policy
     * @return immutable analysis with absolute UTF-16 ranges
     */
    public Analysis analyze(CharSequence text, BaseDirection baseDirection) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(baseDirection, "baseDirection");
        int textLength = text.length();
        if (textLength == 0) return new Analysis(0, Collections.emptyList());

        List<Paragraph> paragraphs = new ArrayList<>();
        int paragraphStart = 0;
        int offset = 0;
        while (offset < textLength) {
            int codePoint = Character.codePointAt(text, offset);
            offset += Character.charCount(codePoint);
            if (UCharacter.getDirection(codePoint) != UCharacterDirection.BLOCK_SEPARATOR) continue;
            if (codePoint == '\r' && offset < textLength && text.charAt(offset) == '\n') offset++;
            paragraphs.add(analyzeParagraph(text, paragraphStart, offset, paragraphs.size(), baseDirection));
            paragraphStart = offset;
        }
        if (paragraphStart < textLength) {
            paragraphs.add(analyzeParagraph(text, paragraphStart, textLength, paragraphs.size(), baseDirection));
        }
        return new Analysis(textLength, paragraphs);
    }

    private static Paragraph analyzeParagraph(CharSequence text, int absoluteStart, int absoluteLimit,
                                              int paragraphIndex, BaseDirection baseDirection) {
        String paragraphText = text.subSequence(absoluteStart, absoluteLimit).toString();
        Bidi bidi = new Bidi();
        bidi.setPara(paragraphText, baseDirection.icuLevel, null);
        int baseLevel = bidi.getBaseLevel() & 0xFF;

        if (bidi.countParagraphs() != 1) {
            throw new IllegalStateException("Paragraph segmentation disagrees with ICU for UTF-16 range "
                + absoluteStart + ".." + absoluteLimit);
        }

        List<Run> visualRuns = new ArrayList<>(bidi.countRuns());
        Map<Long, Integer> visualIndices = new HashMap<>();
        for (int visualIndex = 0; visualIndex < bidi.countRuns(); visualIndex++) {
            BidiRun run = bidi.getVisualRun(visualIndex);
            int start = run.getStart();
            int limit = run.getLimit();
            validateRunRange(paragraphText.length(), start, limit);
            long key = runKey(start, limit);
            if (visualIndices.put(key, visualIndex) != null) {
                throw new IllegalStateException("ICU returned duplicate visual bidi run " + start + ".." + limit);
            }
            visualRuns.add(new Run(absoluteStart + start, absoluteStart + limit,
                run.getEmbeddingLevel() & 0xFF, visualIndex));
        }

        List<Run> logicalRuns = new ArrayList<>(visualRuns.size());
        int logicalOffset = 0;
        while (logicalOffset < paragraphText.length()) {
            BidiRun run = bidi.getLogicalRun(logicalOffset);
            int start = run.getStart();
            int limit = run.getLimit();
            validateRunRange(paragraphText.length(), start, limit);
            if (start != logicalOffset || limit <= logicalOffset) {
                throw new IllegalStateException("ICU returned a non-progressing logical bidi run at " + logicalOffset);
            }
            Integer visualIndex = visualIndices.get(runKey(start, limit));
            if (visualIndex == null) {
                throw new IllegalStateException("ICU logical run has no corresponding visual run: " + start + ".." + limit);
            }
            int embeddingLevel = run.getEmbeddingLevel() & 0xFF;
            if (visualRuns.get(visualIndex).embeddingLevel != embeddingLevel) {
                throw new IllegalStateException("ICU logical and visual run levels differ at " + start + ".." + limit);
            }
            logicalRuns.add(new Run(absoluteStart + start, absoluteStart + limit, embeddingLevel, visualIndex));
            logicalOffset = limit;
        }

        validateRunCoverage(absoluteStart, absoluteLimit, logicalRuns);
        validateVisualRuns(absoluteStart, absoluteLimit, logicalRuns, visualRuns);

        return new Paragraph(paragraphIndex, absoluteStart, absoluteLimit, baseLevel,
            logicalRuns, visualRuns);
    }

    private static long runKey(int start, int limit) {
        return ((long) start << 32) | (limit & 0xFFFFFFFFL);
    }

    private static void validateRunRange(int textLength, int start, int limit) {
        if (start < 0 || limit < start || limit > textLength) {
            throw new IllegalStateException("ICU returned an invalid bidi run range: " + start + ".." + limit);
        }
    }

    private static void validateRunCoverage(int start, int limit, List<Run> runs) {
        int expected = start;
        for (Run run : runs) {
            if (run.logicalStart != expected) {
                throw new IllegalStateException("ICU logical bidi runs do not cover the paragraph at UTF-16 offset " + expected);
            }
            expected = run.logicalEnd;
        }
        if (expected != limit) {
            throw new IllegalStateException("ICU logical bidi runs end at " + expected + " instead of " + limit);
        }
    }

    private static void validateVisualRuns(int start, int limit, List<Run> logicalRuns, List<Run> visualRuns) {
        if (logicalRuns.size() != visualRuns.size()) {
            throw new IllegalStateException("ICU logical and visual bidi run counts do not match");
        }
        List<Run> sortedVisualRuns = new ArrayList<>(visualRuns);
        sortedVisualRuns.sort((first, second) -> Integer.compare(first.logicalStart, second.logicalStart));
        validateRunCoverage(start, limit, sortedVisualRuns);
    }

    /** Immutable result for an entire document. */
    public static final class Analysis {
        private final int textLength;
        private final List<Paragraph> paragraphs;

        private Analysis(int textLength, List<Paragraph> paragraphs) {
            this.textLength = textLength;
            this.paragraphs = Collections.unmodifiableList(new ArrayList<>(paragraphs));
        }

        /** Returns the source length in UTF-16 code units.
         * @return UTF-16 source length
         */
        public int getTextLength() {
            return textLength;
        }

        /** Returns immutable paragraph results in logical document order.
         * @return paragraphs in logical order
         */
        public List<Paragraph> getParagraphs() {
            return paragraphs;
        }

        /** Returns the number of non-empty paragraph ranges in the source.
         * @return paragraph count
         */
        public int getParagraphCount() {
            return paragraphs.size();
        }

        /**
         * Returns the paragraph containing a UTF-16 character offset, or -1 for empty text.
         * An offset equal to the document length resolves to the last paragraph.
         *
         * @param utf16Offset absolute UTF-16 document offset in the inclusive range 0..textLength
         * @return paragraph index, or -1 when the source is empty
         */
        public int getParagraphIndexAt(int utf16Offset) {
            if (utf16Offset < 0 || utf16Offset > textLength) {
                throw new IndexOutOfBoundsException("UTF-16 offset " + utf16Offset + " outside 0.." + textLength);
            }
            if (paragraphs.isEmpty()) return -1;
            if (utf16Offset == textLength) return paragraphs.size() - 1;
            int low = 0;
            int high = paragraphs.size() - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                Paragraph paragraph = paragraphs.get(middle);
                if (utf16Offset < paragraph.start) high = middle - 1;
                else if (utf16Offset >= paragraph.limit) low = middle + 1;
                else return middle;
            }
            throw new IllegalStateException("No bidi paragraph contains UTF-16 offset " + utf16Offset);
        }

        /**
         * Returns the paragraph containing an absolute UTF-16 offset.
         *
         * @param utf16Offset absolute UTF-16 document offset in the inclusive range 0..textLength
         * @return paragraph, or {@code null} for empty text
         */
        public Paragraph getParagraphAt(int utf16Offset) {
            int index = getParagraphIndexAt(utf16Offset);
            return index < 0 ? null : paragraphs.get(index);
        }

        /**
         * Returns the resolved embedding level for a UTF-16 character offset.
         *
         * @param utf16Offset absolute UTF-16 offset of a source character; textLength is not a character
         * @return resolved Unicode embedding level
         */
        public int getEmbeddingLevelAt(int utf16Offset) {
            Paragraph paragraph = getParagraphAt(utf16Offset);
            if (paragraph == null || utf16Offset == textLength) {
                throw new IndexOutOfBoundsException("No character at UTF-16 offset " + utf16Offset);
            }
            return paragraph.getEmbeddingLevelAt(utf16Offset);
        }
    }

    /** Immutable analysis of one paragraph. Its range includes the paragraph separator, if present. */
    public static final class Paragraph {
        private final int index;
        private final int start;
        private final int limit;
        private final int baseLevel;
        private final Direction baseDirection;
        private final List<Run> logicalRuns;
        private final List<Run> visualRuns;
        private final boolean mixedDirection;

        private Paragraph(int index, int start, int limit, int baseLevel,
                          List<Run> logicalRuns, List<Run> visualRuns) {
            this.index = index;
            this.start = start;
            this.limit = limit;
            this.baseLevel = baseLevel;
            this.baseDirection = directionOf(baseLevel);
            this.logicalRuns = Collections.unmodifiableList(new ArrayList<>(logicalRuns));
            this.visualRuns = Collections.unmodifiableList(new ArrayList<>(visualRuns));
            boolean hasLtr = false;
            boolean hasRtl = false;
            for (Run run : logicalRuns) {
                hasLtr |= run.getDirection() == Direction.LEFT_TO_RIGHT;
                hasRtl |= run.getDirection() == Direction.RIGHT_TO_LEFT;
            }
            mixedDirection = hasLtr && hasRtl;
        }

        /** Returns this paragraph's zero-based index in the analyzed document.
         * @return zero-based paragraph index
         */
        public int getIndex() {
            return index;
        }

        /** Returns the absolute logical UTF-16 start offset, inclusive.
         * @return absolute UTF-16 start offset
         */
        public int getLogicalStart() {
            return start;
        }

        /** Exclusive absolute UTF-16 end offset. Includes CR/LF or another B-class separator.
         * @return absolute UTF-16 end offset
         */
        public int getLogicalEnd() {
            return limit;
        }

        /** Returns the paragraph length in UTF-16 code units.
         * @return paragraph length
         */
        public int getLength() {
            return limit - start;
        }

        /** Returns the resolved paragraph base embedding level (0 for LTR, 1 for RTL).
         * @return paragraph base embedding level
         */
        public int getBaseLevel() {
            return baseLevel;
        }

        /** Returns the direction selected for this paragraph's base level.
         * @return base direction
         */
        public Direction getBaseDirection() {
            return baseDirection;
        }

        /** Returns whether this paragraph contains both even-level and odd-level runs.
         * @return true when both writing directions occur
         */
        public boolean isMixedDirection() {
            return mixedDirection;
        }

        /**
         * Returns runs sorted by absolute logical UTF-16 start offset.
         *
         * @return immutable logical run list
         */
        public List<Run> getLogicalRuns() {
            return logicalRuns;
        }

        /**
         * Returns runs in visual left-to-right order, without modifying the source text.
         *
         * @return immutable visual run list
         */
        public List<Run> getVisualRuns() {
            return visualRuns;
        }

        /**
         * Returns a run by its visual left-to-right index.
         *
         * @param visualIndex index in {@link #getVisualRuns()}
         * @return visual run
         */
        public Run getVisualRun(int visualIndex) {
            return visualRuns.get(visualIndex);
        }

        /**
         * Returns the run containing a character at an absolute logical UTF-16 offset.
         *
         * @param utf16Offset absolute UTF-16 character offset inside this paragraph
         * @return containing logical run
         */
        public Run getRunAtLogicalOffset(int utf16Offset) {
            if (utf16Offset < start || utf16Offset >= limit) {
                throw new IndexOutOfBoundsException("UTF-16 offset " + utf16Offset + " outside paragraph " + start + ".." + limit);
            }
            int low = 0;
            int high = logicalRuns.size() - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                Run run = logicalRuns.get(middle);
                if (utf16Offset < run.logicalStart) high = middle - 1;
                else if (utf16Offset >= run.logicalEnd) low = middle + 1;
                else return run;
            }
            throw new IllegalStateException("No bidi run contains UTF-16 offset " + utf16Offset);
        }

        /**
         * Returns the resolved embedding level at an absolute UTF-16 character offset.
         *
         * @param utf16Offset absolute UTF-16 character offset inside this paragraph
         * @return resolved embedding level
         */
        public int getEmbeddingLevelAt(int utf16Offset) {
            return getRunAtLogicalOffset(utf16Offset).embeddingLevel;
        }

        private static Direction directionOf(int level) {
            return (level & 1) == 0 ? Direction.LEFT_TO_RIGHT : Direction.RIGHT_TO_LEFT;
        }
    }

    /** A directional run with an absolute logical range and its visual sequence index. */
    public static final class Run {
        private final int logicalStart;
        private final int logicalEnd;
        private final int embeddingLevel;
        private final int visualIndex;
        private final Direction direction;

        private Run(int logicalStart, int logicalEnd, int embeddingLevel, int visualIndex) {
            this.logicalStart = logicalStart;
            this.logicalEnd = logicalEnd;
            this.embeddingLevel = embeddingLevel;
            this.visualIndex = visualIndex;
            this.direction = (embeddingLevel & 1) == 0 ? Direction.LEFT_TO_RIGHT : Direction.RIGHT_TO_LEFT;
        }

        /** Returns the absolute logical UTF-16 start offset, inclusive.
         * @return absolute UTF-16 start offset
         */
        public int getLogicalStart() {
            return logicalStart;
        }

        /** Returns the absolute logical UTF-16 end offset, exclusive.
         * @return absolute UTF-16 end offset
         */
        public int getLogicalEnd() {
            return logicalEnd;
        }

        /** Returns the run length in UTF-16 code units.
         * @return run length
         */
        public int getLength() {
            return logicalEnd - logicalStart;
        }

        /** Returns this run's resolved UAX #9 embedding level.
         * @return resolved embedding level
         */
        public int getEmbeddingLevel() {
            return embeddingLevel;
        }

        /** Returns LTR for even embedding levels and RTL for odd levels.
         * @return visual direction of this run
         */
        public Direction getDirection() {
            return direction;
        }

        /**
         * Returns this run's index in the paragraph's visual left-to-right list.
         *
         * @return zero-based visual run index
         */
        public int getVisualIndex() {
            return visualIndex;
        }

        @Override
        public String toString() {
            return "BidiRun{" + logicalStart + ".." + logicalEnd + ", level=" + embeddingLevel
                + ", direction=" + direction + ", visualIndex=" + visualIndex + '}';
        }
    }
}
