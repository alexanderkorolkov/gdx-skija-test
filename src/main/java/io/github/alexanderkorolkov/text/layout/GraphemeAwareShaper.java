package io.github.alexanderkorolkov.text.layout;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.lang.UProperty;
import io.github.alexanderkorolkov.text.unicode.GraphemeSegmenter;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.TextBlob;
import io.github.humbleui.skija.TextLine;
import io.github.humbleui.skija.Typeface;
import io.github.humbleui.skija.shaper.FontMgrRunIterator;
import io.github.humbleui.skija.shaper.FontRun;
import io.github.humbleui.skija.shaper.HbIcuScriptRunIterator;
import io.github.humbleui.skija.shaper.IcuBidiRunIterator;
import io.github.humbleui.skija.shaper.Shaper;
import io.github.humbleui.skija.shaper.ShapingOptions;
import io.github.humbleui.skija.shaper.TextLineRunHandler;
import io.github.humbleui.skija.shaper.TrivialLanguageRunIterator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shapes fallback fonts only at extended grapheme-cluster boundaries.
 * The native TextLine is the single source of truth for drawing and caret geometry.
 * Rebuilding its runs independently would discard platform shaper run offsets.
 *
 * @hidden
 */
public final class GraphemeAwareShaper {
    private static final int MAX_FONT_SCAN_WINDOW = 2048;

    private GraphemeAwareShaper() {
    }

    public static TextLine shapeLine(Shaper shaper, String text, Font primaryFont) {
        try (ShapePlan plan = createPlan(text, primaryFont)) {
            return plan.shape(shaper, text);
        }
    }

    public static ShapedLine shapeLineWithGeometry(Shaper shaper, String text, Font primaryFont) {
        return shapeLineWithPlan(shaper, text, createPlan(text, primaryFont));
    }

    static ShapedLine shapeLineWithGeometry(Shaper shaper, String text, Font primaryFont, Typeface emojiTypeface) {
        return shapeLineWithPlan(shaper, text, createPlan(text, primaryFont, emojiTypeface));
    }

    private static ShapedLine shapeLineWithPlan(Shaper shaper, String text, ShapePlan plan) {
        TextLine line = null;
        TextBlob drawingBlob = null;
        try {
            line = plan.shape(shaper, text);
            drawingBlob = line.getTextBlob();
            return new ShapedLine(text, line, drawingBlob, plan.hasCustomRuns() ? plan.spans.size() : 1);
        } catch (RuntimeException exception) {
            if (drawingBlob != null) {
                try {
                    drawingBlob.close();
                } catch (RuntimeException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            if (line != null) {
                try {
                    line.close();
                } catch (RuntimeException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw exception;
        } finally {
            plan.close();
        }
    }

    private static ShapePlan createPlan(String text, Font primaryFont) {
        return createPlan(text, primaryFont, null);
    }

    private static ShapePlan createPlan(String text, Font primaryFont, Typeface emojiTypeface) {
        if (text == null || text.isEmpty()) return new ShapePlan(primaryFont, new ArrayList<>(), new HashMap<>());
        int primaryTypefaceId = getTypefaceId(primaryFont);
        Map<Integer, Font> fallbackFonts = new HashMap<>();
        List<FontSpan> spans = new ArrayList<>();
        Font activeFont = primaryFont;
        int runStart = 0;
        try {
            int windowStart = 0;
            while (windowStart < text.length()) {
                int windowEnd = Math.min(text.length(), windowStart + MAX_FONT_SCAN_WINDOW);
                if (windowEnd < text.length()) windowEnd = GraphemeSegmenter.snap(text, windowEnd, true);
                if (windowEnd <= windowStart) windowEnd = GraphemeSegmenter.next(text, windowStart);
                String window = text.substring(windowStart, windowEnd);
                int[] codePoints = window.codePoints().toArray();
                short[] glyphs = primaryFont.getUTF32Glyphs(codePoints);
                int codePointIndex = 0;
                int codePointOffset = 0;
                int localOffset = 0;
                while (localOffset < window.length()) {
                    int globalOffset = windowStart + localOffset;
                    int nextGlobalOffset = GraphemeSegmenter.next(text, globalOffset);
                    int nextLocalOffset = Math.min(window.length(), nextGlobalOffset - windowStart);
                    boolean needsFallback = false;
                    while (codePointIndex < codePoints.length && codePointOffset < nextLocalOffset) {
                        int codePoint = codePoints[codePointIndex];
                        if (codePoint == 0xFE0F || glyphs[codePointIndex] == 0 &&
                            !UCharacter.hasBinaryProperty(codePoint, UProperty.DEFAULT_IGNORABLE_CODE_POINT)) {
                            needsFallback = true;
                        }
                        codePointOffset += Character.charCount(codePoint);
                        codePointIndex++;
                    }
                    Font clusterFont = primaryFont;
                    if (needsFallback) {
                        String cluster = window.substring(localOffset, nextLocalOffset);
                        if (emojiTypeface != null && isEmojiCluster(cluster)) {
                            int emojiTypefaceId = emojiTypeface.getUniqueId();
                            clusterFont = fallbackFonts.get(emojiTypefaceId);
                            if (clusterFont == null) {
                                clusterFont = copyFontSettings(emojiTypeface, primaryFont);
                                fallbackFonts.put(emojiTypefaceId, clusterFont);
                            }
                        } else {
                            clusterFont = resolveClusterFont(cluster, primaryFont, primaryTypefaceId, fallbackFonts);
                        }
                    }
                    if (clusterFont != activeFont) {
                        if (globalOffset > runStart) spans.add(new FontSpan(runStart, globalOffset, activeFont));
                        runStart = globalOffset;
                        activeFont = clusterFont;
                    }
                    localOffset = nextLocalOffset;
                }
                windowStart = windowEnd;
            }
            spans.add(new FontSpan(runStart, text.length(), activeFont));
            return new ShapePlan(primaryFont, spans, fallbackFonts);
        } catch (RuntimeException exception) {
            closeFonts(fallbackFonts, exception);
            throw exception;
        }
    }

    private static int getTypefaceId(Font font) {
        Typeface typeface = font.getTypeface();
        if (typeface == null) return -1;
        try {
            return typeface.getUniqueId();
        } finally {
            typeface.close();
        }
    }

    private static Font resolveClusterFont(String cluster, Font primaryFont, int primaryTypefaceId,
                                           Map<Integer, Font> fallbackFonts) {
        int[] codePoints = cluster.codePoints().toArray();
        int requiredGlyphs = 0;
        for (int codePoint : codePoints) {
            if (!UCharacter.hasBinaryProperty(codePoint, UProperty.DEFAULT_IGNORABLE_CODE_POINT)) requiredGlyphs++;
        }
        Font bestFont = primaryFont;
        int bestCoverage = -1;
        try (FontMgrRunIterator iterator = new FontMgrRunIterator(cluster, primaryFont, ShapingOptions.DEFAULT)) {
            while (iterator.hasNext()) {
                FontRun run = iterator.next();
                Font candidate = run.getFont();
                try {
                    Typeface typeface = candidate.getTypeface();
                    if (typeface == null) continue;
                    int typefaceId;
                    try {
                        typefaceId = typeface.getUniqueId();
                        if (typefaceId == primaryTypefaceId) continue;
                        Font fallback = fallbackFonts.get(typefaceId);
                        if (fallback == null) {
                            fallback = copyFontSettings(typeface, primaryFont);
                            fallbackFonts.put(typefaceId, fallback);
                        }
                        int coverage = countSupportedGlyphs(fallback, codePoints);
                        if (coverage > bestCoverage) {
                            bestCoverage = coverage;
                            bestFont = fallback;
                        }
                        if (coverage == requiredGlyphs) return fallback;
                    } finally {
                        typeface.close();
                    }
                } finally {
                    candidate.close();
                }
            }
        }
        return bestFont;
    }

    private static Font copyFontSettings(Typeface typeface, Font source) {
        return new Font(typeface, source.getSize(), source.getScaleX(), source.getSkewX())
            .setEdging(source.getEdging())
            .setHinting(source.getHinting())
            .setSubpixel(source.isSubpixel())
            .setBaselineSnapped(source.isBaselineSnapped())
            .setEmboldened(source.isEmboldened())
            .setAutoHintingForced(source.isAutoHintingForced())
            .setBitmapsEmbedded(source.areBitmapsEmbedded())
            .setMetricsLinear(source.areMetricsLinear());
    }

    private static int countSupportedGlyphs(Font font, int[] codePoints) {
        short[] glyphs = font.getUTF32Glyphs(codePoints);
        int count = 0;
        for (int i = 0; i < codePoints.length; i++) {
            if (UCharacter.hasBinaryProperty(codePoints[i], UProperty.DEFAULT_IGNORABLE_CODE_POINT)) continue;
            if (glyphs[i] != 0) count++;
        }
        return count;
    }

    private static boolean isEmojiCluster(String cluster) {
        boolean emojiPresentation = false;
        boolean variationEmoji = false;
        boolean keycap = false;
        int regionalIndicators = 0;
        for (int offset = 0; offset < cluster.length();) {
            int codePoint = cluster.codePointAt(offset);
            emojiPresentation |= UCharacter.hasBinaryProperty(codePoint, UProperty.EMOJI_PRESENTATION);
            variationEmoji |= codePoint == 0xFE0F;
            keycap |= codePoint == 0x20E3;
            if (UCharacter.hasBinaryProperty(codePoint, UProperty.REGIONAL_INDICATOR)) regionalIndicators++;
            offset += Character.charCount(codePoint);
        }
        return emojiPresentation || variationEmoji || keycap || regionalIndicators >= 2;
    }

    private static TextLine shapeWithFontRuns(Shaper shaper, String text, List<FontSpan> spans) {
        List<FontRun> fontRuns = new ArrayList<>(spans.size());
        for (FontSpan span : spans) fontRuns.add(new FontRun(span.end, span.font));
        IcuBidiRunIterator bidiRuns = new IcuBidiRunIterator(text, 0);
        HbIcuScriptRunIterator scriptRuns = new HbIcuScriptRunIterator(text);
        TextLineRunHandler<?> handler = new TextLineRunHandler<>(text);
        try {
            shaper.shape(text, fontRuns.iterator(), bidiRuns, scriptRuns,
                new TrivialLanguageRunIterator(text, "und"), ShapingOptions.DEFAULT, 0f, handler);
            return handler.makeLine();
        } finally {
            RuntimeException failure = null;
            try {
                handler.close();
            } catch (RuntimeException exception) {
                failure = exception;
            }
            try {
                scriptRuns.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
            try {
                bidiRuns.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
            if (failure != null) throw failure;
        }
    }

    private static void closeFonts(Map<Integer, Font> fonts, RuntimeException failure) {
        for (Font font : fonts.values()) {
            try {
                font.close();
            } catch (RuntimeException exception) {
                failure.addSuppressed(exception);
            }
        }
    }

    /** Holds one native shaped line, its drawing blob and the shared caret/hit-test geometry. */
    public static final class ShapedLine implements AutoCloseable {
        private final String text;
        private final TextLine line;
        private final TextBlob drawingBlob;
        private final int runCount;
        private boolean closed;

        private ShapedLine(String text, TextLine line, TextBlob drawingBlob, int runCount) {
            this.text = text;
            this.line = line;
            this.drawingBlob = drawingBlob;
            this.runCount = runCount;
        }

        /**
         * Returns the native line used for drawing and geometry.
         * @return native shaped line owned by this result
         */
        public TextLine getLine() {
            ensureOpen();
            return line;
        }

        /**
         * Returns the drawing blob owned by this shaped line.
         * @return native drawing blob
         */
        public TextBlob getDrawingBlob() {
            ensureOpen();
            return drawingBlob;
        }

        /**
         * Returns the number of font runs used when shaping.
         * @return font run count
         */
        public int getRunCount() {
            ensureOpen();
            return runCount;
        }

        /**
         * Returns the native caret X coordinate at a UTF-16 offset.
         *
         * @param utf16Offset requested text offset
         * @return caret X coordinate in shaping units
         */
        public float getCaretX(int utf16Offset) {
            ensureOpen();
            int offset = Math.max(0, Math.min(utf16Offset, text.length()));
            return line.getCoordAtOffset(offset);
        }

        /**
         * Returns the native text offset nearest a shaping-space X coordinate.
         *
         * @param x horizontal coordinate in shaping units
         * @return UTF-16 text offset
         */
        public int getOffsetAtX(float x) {
            ensureOpen();
            return Math.max(0, Math.min(line.getOffsetAtCoord(x), text.length()));
        }

        private void ensureOpen() {
            if (closed) throw new IllegalStateException("Shaped line is closed");
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            RuntimeException failure = null;
            if (drawingBlob != null) {
                try {
                    drawingBlob.close();
                } catch (RuntimeException exception) {
                    failure = exception;
                }
            }
            try {
                line.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
            if (failure != null) throw failure;
        }
    }

    private static final class ShapePlan implements AutoCloseable {
        private final Font primaryFont;
        private final List<FontSpan> spans;
        private final Map<Integer, Font> fallbackFonts;
        private boolean closed;

        private ShapePlan(Font primaryFont, List<FontSpan> spans, Map<Integer, Font> fallbackFonts) {
            this.primaryFont = primaryFont;
            this.spans = spans;
            this.fallbackFonts = fallbackFonts;
        }

        private boolean hasCustomRuns() {
            return spans.size() > 1 || !spans.isEmpty() && spans.get(0).font != primaryFont;
        }

        private TextLine shape(Shaper shaper, String text) {
            if (text == null || text.isEmpty() || !hasCustomRuns()) {
                return shaper.shapeLine(text == null ? "" : text, primaryFont);
            }
            return shapeWithFontRuns(shaper, text, spans);
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            RuntimeException failure = null;
            for (Font font : fallbackFonts.values()) {
                try {
                    font.close();
                } catch (RuntimeException exception) {
                    if (failure == null) failure = exception;
                    else failure.addSuppressed(exception);
                }
            }
            if (failure != null) throw failure;
        }
    }

    private static final class FontSpan {
        private final int start;
        private final int end;
        private final Font font;

        private FontSpan(int start, int end, Font font) {
            this.start = start;
            this.end = end;
            this.font = font;
        }
    }

}
