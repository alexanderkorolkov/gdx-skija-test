package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.files.FileHandle;
import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontEdging;
import io.github.humbleui.skija.FontMgr;
import io.github.humbleui.skija.Typeface;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class FontManager {

    private static final int DEFAULT_FONT_CACHE_SIZE = 256;

    FontManager() {
    }

    private final FontMgr fontManager = FontMgr.getDefault();
    private final Map<String, Typeface> typefaces = new LinkedHashMap<>();
    private final Map<String, FontFace> faces = new LinkedHashMap<>();
    private final LinkedHashMap<FontKey, Font> fonts = new LinkedHashMap<>(128, 0.75f, true);
    private int maxCachedFonts = DEFAULT_FONT_CACHE_SIZE;
    private String defaultFontKey;
    private boolean disposed;

    public static final class FontFace {
        private final FontManager owner;
        private final String key;

        private FontFace(FontManager owner, String key) {
            this.owner = owner;
            this.key = key;
        }

        public String getKey() {
            return key;
        }

        @Override
        public String toString() {
            return key;
        }
    }

    private static final class FontKey {
        private final String family;
        private final int sizeBits;

        private FontKey(String family, float size) {
            this.family = family;
            sizeBits = Float.floatToIntBits(size);
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof FontKey)) return false;
            FontKey other = (FontKey) object;
            return sizeBits == other.sizeBits && family.equals(other.family);
        }

        @Override
        public int hashCode() {
            return 31 * family.hashCode() + sizeBits;
        }
    }

    public FontFace register(String key, FileHandle file) {
        ensureOpen();
        String name = normalizeKey(key);
        Objects.requireNonNull(file, "font file");
        if (!file.exists() || file.isDirectory()) {
            throw new IllegalArgumentException("Font file not found: " + file.path());
        }
        if (typefaces.containsKey(name)) {
            throw new IllegalArgumentException("Font is already registered: " + name);
        }

        Typeface typeface = loadTypeface(file.readBytes(), file.path());
        typefaces.put(name, typeface);
        FontFace face = new FontFace(this, name);
        faces.put(name, face);
        if (defaultFontKey == null) defaultFontKey = name;
        return face;
    }

    public FontFace register(String key, byte[] bytes) {
        ensureOpen();
        String name = normalizeKey(key);
        Objects.requireNonNull(bytes, "font data");
        if (bytes.length == 0) throw new IllegalArgumentException("Font data is empty");
        if (typefaces.containsKey(name)) {
            throw new IllegalArgumentException("Font is already registered: " + name);
        }

        Typeface typeface = loadTypeface(bytes, name);
        typefaces.put(name, typeface);
        FontFace face = new FontFace(this, name);
        faces.put(name, face);
        if (defaultFontKey == null) defaultFontKey = name;
        return face;
    }

    public boolean isRegistered(String key) {
        if (disposed || key == null) return false;
        return typefaces.containsKey(normalizeKey(key));
    }

    public FontFace getFont(String key) {
        ensureOpen();
        String name = normalizeKey(key);
        FontFace face = faces.get(name);
        if (face == null) throw new IllegalArgumentException("Font is not registered: " + name);
        return face;
    }

    public FontFace getDefaultFont() {
        ensureOpen();
        if (defaultFontKey == null) throw new IllegalStateException("No fonts registered. Register a font first.");
        return getFont(defaultFontKey);
    }

    public FontManager setDefaultFont(String key) {
        defaultFontKey = getFont(key).key;
        return this;
    }

    public String getDefaultFontKey() {
        ensureOpen();
        return defaultFontKey;
    }

    public Font getFont(FontFace face, float size) {
        ensureOpen();

        if (face == null || face.owner != this) {
            throw new IllegalArgumentException("Font face belongs to another FontManager");
        }

        if (!(size > 0f) || !Float.isFinite(size)) {
            throw new IllegalArgumentException("Font size must be positive and finite: " + size);
        }

        FontKey key = new FontKey(face.key, size);
        Font font = fonts.get(key);
        if (font != null) return font;

        font = new Font(getTypeface(face.key), size)
            .setEdging(FontEdging.ANTI_ALIAS)
            .setSubpixel(true)
            .setBaselineSnapped(false);
        fonts.put(key, font);
        trimFontCache();
        return font;
    }

    public Font getFont(String key, float size) {
        return getFont(getFont(key), size);
    }

    public FontManager setMaxCachedFonts(int limit) {
        ensureOpen();
        if (limit < 1) throw new IllegalArgumentException("Font cache size must be at least 1");
        maxCachedFonts = limit;
        trimFontCache();
        return this;
    }

    public int getCachedFontCount() {
        ensureOpen();
        return fonts.size();
    }

    private Typeface loadTypeface(byte[] bytes, String description) {
        Typeface typeface = null;
        try (Data data = Data.makeFromBytes(bytes)) {
            typeface = fontManager.makeFromData(data);
        } catch (RuntimeException exception) {
            if (typeface != null) {
                try {
                    typeface.close();
                } catch (RuntimeException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw exception;
        }
        if (typeface == null) throw new IllegalArgumentException("Unable to load font: " + description);
        return typeface;
    }

    private Typeface getTypeface(String key) {
        Typeface typeface = typefaces.get(key);
        if (typeface == null) throw new IllegalArgumentException("Font is not registered: " + key);
        return typeface;
    }

    private void trimFontCache() {
        Iterator<Map.Entry<FontKey, Font>> iterator = fonts.entrySet().iterator();
        RuntimeException failure = null;
        while (fonts.size() > maxCachedFonts && iterator.hasNext()) {
            Map.Entry<FontKey, Font> entry = iterator.next();
            iterator.remove();
            try {
                entry.getValue().close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }
        if (failure != null) throw failure;
    }

    private static String normalizeKey(String key) {
        if (key == null || key.trim().isEmpty()) throw new IllegalArgumentException("Font key cannot be empty");
        return key.trim().toUpperCase(Locale.ROOT);
    }

    private void ensureOpen() {
        if (disposed) throw new IllegalStateException("FontManager is disposed");
    }

    void dispose() {
        if (disposed) return;
        disposed = true;

        RuntimeException failure = null;
        for (Font font : fonts.values()) {
            try {
                font.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }

        fonts.clear();

        for (Typeface typeface : typefaces.values()) {
            try {
                typeface.close();
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            }
        }

        typefaces.clear();
        faces.clear();
        defaultFontKey = null;

        if (failure != null)
            throw failure;
    }
}
