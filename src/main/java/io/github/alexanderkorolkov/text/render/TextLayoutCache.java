package io.github.alexanderkorolkov.text.render;

import io.github.alexanderkorolkov.text.FontManager;
import io.github.alexanderkorolkov.text.TextField;
import io.github.alexanderkorolkov.text.layout.GraphemeAwareShaper;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.TextBlob;
import io.github.humbleui.skija.TextLine;
import io.github.humbleui.skija.shaper.Shaper;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Keeps shaped text runs alive while they are likely to be reused. */
final class TextLayoutCache implements AutoCloseable {
    private static final int MAX_LAYOUTS = 512;
    private static final long MAX_TEXT_CHARS = 262144L;

    private final FontManager fonts;
    private final Shaper shaper;
    private final LinkedHashMap<Key, Layout> layouts = new LinkedHashMap<>(128, 0.75f, true);
    private long cachedChars;
    private boolean closed;

    TextLayoutCache(FontManager fonts, Shaper shaper) {
        this.fonts = fonts;
        this.shaper = shaper;
    }

    Layout get(String text, FontManager.FontFace face, float size) {
        ensureOpen();
        if (text == null || text.isEmpty()) return null;
        Key key = new Key(text, face.getKey(), Float.floatToIntBits(size));
        Layout cached = layouts.get(key);
        if (cached != null) return cached;
        Font font = fonts.getFont(face, size);
        GraphemeAwareShaper.ShapedLine shapedLine = GraphemeAwareShaper.shapeLineWithGeometry(shaper, text, font);
        TextLine line = shapedLine.getLine();
        if (line == null) {
            shapedLine.close();
            return null;
        }
        TextBlob blob;
        try {
            blob = shapedLine.getDrawingBlob();
        } catch (RuntimeException exception) {
            try {
                shapedLine.close();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
        if (blob == null) {
            shapedLine.close();
            return null;
        }
        Layout layout = new Layout(text, shapedLine, line, blob);
        try {
            cache(key, layout);
        } catch (RuntimeException exception) {
            try {
                layout.close();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
        return layout;
    }

    int size() {
        ensureOpen();
        return layouts.size();
    }

    void clear() {
        ensureOpen();
        clearEntries();
    }

    private void clearEntries() {
        Layout[] oldLayouts = layouts.values().toArray(new Layout[0]);
        layouts.clear();
        cachedChars = 0L;
        RuntimeException failure = null;
        for (Layout layout : oldLayouts) {
            try {
                layout.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }
        if (failure != null) throw failure;
    }

    private void cache(Key key, Layout layout) {
        long addedChars = key.text.length();
        while (!layouts.isEmpty() && (layouts.size() >= MAX_LAYOUTS || cachedChars + addedChars > MAX_TEXT_CHARS)) {
            Iterator<Map.Entry<Key, Layout>> iterator = layouts.entrySet().iterator();
            if (!iterator.hasNext()) break;
            Map.Entry<Key, Layout> eldest = iterator.next();
            cachedChars -= eldest.getKey().text.length();
            iterator.remove();
            eldest.getValue().close();
        }
        layouts.put(key, layout);
        cachedChars += addedChars;
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Text layout cache is closed");
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        clearEntries();
    }

    static final class Layout implements AutoCloseable {
        final String text;
        final GraphemeAwareShaper.ShapedLine shapedLine;
        final TextLine line;
        final TextBlob blob;
        private boolean closed;

        private Layout(String text, GraphemeAwareShaper.ShapedLine shapedLine, TextLine line, TextBlob blob) {
            this.text = text;
            this.shapedLine = shapedLine;
            this.line = line;
            this.blob = blob;
        }

        float getCaretX(int utf16Offset) {
            return shapedLine.getCaretX(utf16Offset);
        }

        int getOffsetAtX(float x) {
            return shapedLine.getOffsetAtX(x);
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            RuntimeException failure = null;
            try {
                shapedLine.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
            if (failure != null) throw failure;
        }
    }

    private static final class Key {
        private final String text;
        private final String fontKey;
        private final int sizeBits;
        private final int hashCode;

        private Key(String text, String fontKey, int sizeBits) {
            this.text = text;
            this.fontKey = fontKey;
            this.sizeBits = sizeBits;
            int hash = text.hashCode();
            hash = 31 * hash + fontKey.hashCode();
            hash = 31 * hash + sizeBits;
            hashCode = hash;

            TextField.keysCreated++;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof Key)) return false;
            Key other = (Key) object;
            return sizeBits == other.sizeBits && fontKey.equals(other.fontKey) && text.equals(other.text);
        }

        @Override
        public int hashCode() {
            return hashCode;
        }
    }
}
