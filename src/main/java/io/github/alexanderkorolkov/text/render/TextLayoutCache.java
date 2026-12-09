package io.github.alexanderkorolkov.text.render;

import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectMap;
import io.github.alexanderkorolkov.text.FontManager;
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
    private final IntMap<ObjectMap<String, LinkedHashMap<String, Layout>>> nestedLayouts = new IntMap<>(16, 0.75f);
    private long cachedChars;
    private int layoutCount = 0;
    private boolean closed;

    TextLayoutCache(FontManager fonts, Shaper shaper) {
        this.fonts = fonts;
        this.shaper = shaper;
    }

    Layout get(String text, FontManager.FontFace face, float size) {
        ensureOpen();
        if (text == null || text.isEmpty()) return null;
        int bits = Float.floatToIntBits(size);
        ObjectMap<String, LinkedHashMap<String, Layout>> byFace = nestedLayouts.get(bits);
        if(byFace != null){
            LinkedHashMap<String, Layout> byText = byFace.get(face.getKey());
            if(byText != null){
                Layout cached = byText.get(text);
                if (cached != null) return cached;
            }
        }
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
            cache(bits, face.getKey(), text, layout);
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
        return layoutCount;
    }

    void clear() {
        ensureOpen();
        clearEntries();
    }

    private void clearEntries() {
//        Layout[] oldLayouts = layouts.values().toArray(new Layout[0]);
//        layouts.clear();
        RuntimeException failure = null;

        for(ObjectMap<String, LinkedHashMap<String, Layout>> bf : nestedLayouts.values()){
            for(LinkedHashMap<String, Layout> bt : bf.values()){
                for(Layout layout : bt.values()) {
                    try {
                        layout.close();
                    } catch (RuntimeException exception) {
                        if (failure == null) failure = exception;
                        else failure.addSuppressed(exception);
                    }
                }
                bt.clear();
            }
            bf.clear();
        }
        nestedLayouts.clear();
        layoutCount = 0;
        cachedChars = 0L;
        if (failure != null) throw failure;
    }

    private void cache(int bits, String faceKey, String text, Layout layout) {
        long addedChars = text.length();
        ObjectMap<String, LinkedHashMap<String, Layout>> byFace = nestedLayouts.get(bits);
        if(byFace == null) {
            byFace = new ObjectMap<>(16, 0.75f);
            nestedLayouts.put(bits, byFace);
        }
        LinkedHashMap<String, Layout> byText = byFace.get(faceKey);
        if(byText == null){
            byText = new LinkedHashMap<>(128, 0.75f, true);
            byFace.put(faceKey, byText);
        }
        while (!byText.isEmpty() && (layoutCount >= MAX_LAYOUTS || cachedChars + addedChars > MAX_TEXT_CHARS)) {
            Iterator<Map.Entry<String, Layout>> iterator = byText.entrySet().iterator();
            if (!iterator.hasNext()) break;
            Map.Entry<String, Layout> eldest = iterator.next();
            cachedChars -= eldest.getKey().length();
            iterator.remove();
            eldest.getValue().close();
            layoutCount--;
        }
        Layout existingLayout = byText.put(text, layout);
        if(existingLayout == null) layoutCount++;
        else if(!existingLayout.closed) existingLayout.close();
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
}
