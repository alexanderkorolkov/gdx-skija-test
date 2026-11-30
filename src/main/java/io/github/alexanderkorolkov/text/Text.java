package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.Gdx;
import io.github.alexanderkorolkov.text.bidi.BidiEngine;
import io.github.alexanderkorolkov.text.render.TextRenderer;

import java.util.IdentityHashMap;
import java.util.Map;

public final class Text {

    private static final BidiEngine bidi = new BidiEngine();
    private static FontManager fonts;
    private static TextRenderer renderer;
    private static boolean initialized;
    private static final Map<TextField, Throwable> activeFields = new IdentityHashMap<>();

    private Text() {
    }

    public static void init() {
        if (Gdx.graphics == null || Gdx.gl == null) {
            throw new IllegalStateException("Text.init() must be called after the libGDX application is created");
        }
        init(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    /**
     * Initializes the library using the logical size of the application's viewport.
     * Call this after the libGDX GL context has been created.
     *
     * @param logicalWidth the logical viewport width in Scene2D units.
     * @param logicalHeight the logical viewport height in Scene2D units.
     */
    public static void init(int logicalWidth, int logicalHeight) {
        if (initialized) throw new IllegalStateException("Text is already initialized");
        if (Gdx.graphics == null || Gdx.gl == null) {
            throw new IllegalStateException("Text.init() must be called after the libGDX application is created");
        }
        if (logicalWidth <= 0 || logicalHeight <= 0) throw new IllegalArgumentException("Logical size must be positive");
        FontManager newFonts = new FontManager();
        TextRenderer newRenderer = null;
        try {
            newRenderer = new TextRenderer(newFonts);
            newRenderer.resize(logicalWidth, logicalHeight);
            fonts = newFonts;
            renderer = newRenderer;
            initialized = true;
        } catch (RuntimeException exception) {
            if (newRenderer != null) {
                try {
                    newRenderer.dispose();
                } catch (RuntimeException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            try {
                newFonts.dispose();
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }

    public static BidiEngine bidi() {
        return bidi;
    }

    public static FontManager fonts() {
        requireInitialized();
        return fonts;
    }

    /**
     * Updates the logical viewport size after the Stage viewport has been resized.
     *
     * @param logicalWidth the logical viewport width in Scene2D units.
     * @param logicalHeight the logical viewport height in Scene2D units.
     */
    public static void resize(int logicalWidth, int logicalHeight) {
        requireInitialized();
        renderer.resize(logicalWidth, logicalHeight);
    }

    public static boolean isInitialized() {
        return initialized;
    }

    static TextRenderer renderer() {
        requireInitialized();
        return renderer;
    }

    static void requireInitialized() {
        if (!initialized || fonts == null || renderer == null) {
            throw new IllegalStateException("Call Text.init() after creating the libGDX application and before creating TextField");
        }
    }

    static void registerField(TextField field) {
        requireInitialized();
        activeFields.put(field, new Throwable("TextField created here"));
    }

    static boolean unregisterField(TextField field) {
        if (activeFields.remove(field) == null) {
            throw new IllegalStateException("TextField is not registered");
        }
        return activeFields.isEmpty();
    }

    public static void dispose() {
        if (!initialized) return;
        if (!activeFields.isEmpty()) {
            IllegalStateException exception = new IllegalStateException(
                "Cannot dispose Text: " + activeFields.size() + " TextField instance(s) still active"
            );

            for (Map.Entry<TextField, Throwable> entry : activeFields.entrySet()) {
                TextField field = entry.getKey();

                exception.addSuppressed(new IllegalStateException(
                    "TextField: " + field.getName()
                        + ", parent: " + (field.getParent() == null ? "none" : field.getParent().getClass().getName())
                        + ", stage: " + (field.getStage() == null ? "none" : "attached")
                ));

                exception.addSuppressed(entry.getValue());
            }

            throw exception;
        }
        RuntimeException failure = null;
        try {
            renderer.dispose();
        } catch (RuntimeException exception) {
            failure = exception;
        }
        try {
            fonts.dispose();
        } catch (RuntimeException exception) {
            if (failure == null) failure = exception;
            else failure.addSuppressed(exception);
        }
        renderer = null;
        fonts = null;
        initialized = false;
        if (failure != null) throw failure;
    }
}
