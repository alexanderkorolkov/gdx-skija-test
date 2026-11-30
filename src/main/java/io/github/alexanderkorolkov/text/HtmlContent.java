package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;

import io.github.alexanderkorolkov.text.html.HtmlStyleSheet;
import io.github.alexanderkorolkov.text.html.HtmlText;
import io.github.alexanderkorolkov.text.html.HtmlTextParser;
import io.github.alexanderkorolkov.text.html.HtmlTextSerializer;
import io.github.alexanderkorolkov.text.html.HtmlUrlResolver;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Owns the HTML document state and resources used by a {@code TextField}.
 *
 * <p>This class is an implementation detail of the text field. It keeps parsing, HTML formatting,
 * URL resolution and image resource ownership out of the Scene2D widget. Line layout and drawing
 * remain the responsibility of the text field because they depend on its visual-line model.</p>
 */
final class HtmlContent implements Disposable {

    /** Resolves a font family from HTML to a registered font key. */
    @FunctionalInterface
    interface FontResolver {
        String resolve(String familyName);
    }

    /** Loads an externally managed image region. The returned region is borrowed. */
    @FunctionalInterface
    interface ImageProvider {
        TextureRegion load(String source);
    }

    /** Notifies the owning field when an asynchronously loaded image changes layout metrics. */
    @FunctionalInterface
    interface ImageChangeListener {
        void onImageChanged();
    }

    /** Describes the state of an image referenced by the current document. */
    enum ImageState {
        NOT_FOUND,
        HIDDEN,
        LOADING,
        LOADED,
        FAILED
    }

    /** Snapshot of the HTML state required by undo and redo. */
    static final class State {
        private final String source;
        private final HtmlTextParser parser;
        private final TextFormatRange hoverFormats;
        private final TextFormatRange activeFormats;
        private final List<HtmlText.InlineImage> images;

        private State(String source, HtmlTextParser parser, TextFormatRange hoverFormats,
                      TextFormatRange activeFormats, List<HtmlText.InlineImage> images) {
            this.source = source;
            this.parser = parser;
            this.hoverFormats = hoverFormats.copy();
            this.activeFormats = activeFormats.copy();
            this.images = copyImages(images);
        }
    }

    private static final Comparator<HtmlText.InlineImage> IMAGE_ORDER =
        Comparator.comparingInt(HtmlText.InlineImage::getIndex);

    private final FontResolver fontResolver;
    private final ImageChangeListener imageChangeListener;
    private final TextFormatRange hoverFormats = new TextFormatRange();
    private final TextFormatRange activeFormats = new TextFormatRange();
    private final List<HtmlText.InlineImage> images = new ArrayList<>();
    private final List<HtmlText.InlineImage> imagesView = Collections.unmodifiableList(images);
    private final Map<String, ImageResource> imageResources = new HashMap<>();

    private String source;
    private HtmlTextParser parser;
    private HtmlStyleSheet styleSheet;
    private ImageProvider imageProvider;
    private String baseUrl;
    private boolean condenseWhite;
    private boolean paragraphBehavior;
    private boolean password;
    private boolean disposed;

    HtmlContent(FontResolver fontResolver, ImageChangeListener imageChangeListener) {
        this.fontResolver = Objects.requireNonNull(fontResolver, "fontResolver");
        this.imageChangeListener = Objects.requireNonNull(imageChangeListener, "imageChangeListener");
    }

    HtmlTextParser createParser(float baseFontSize) {
        ensureActive();
        return new HtmlTextParser(styleSheet, fontResolver::resolve, baseFontSize)
            .setCondenseWhite(condenseWhite)
            .setHtmlParagraphBehavior(paragraphBehavior);
    }

    HtmlText parse(String html, float baseFontSize) {
        return createParser(baseFontSize).parseText(html);
    }

    HtmlText parse(String html, HtmlTextParser customParser) {
        ensureActive();
        return Objects.requireNonNull(customParser, "parser").parseText(html);
    }

    HtmlText refresh(float baseFontSize) {
        ensureActive();
        if (source == null) return null;
        HtmlTextParser activeParser = parser == null ? createParser(baseFontSize) : parser;
        return activeParser.parseText(source);
    }

    HtmlTextParser getParser() {
        return parser;
    }

    void setParser(HtmlTextParser parser) {
        ensureActive();
        this.parser = parser;
    }

    void setDocument(HtmlText document) {
        ensureActive();
        Objects.requireNonNull(document, "document");
        clearImages();
        source = document.getSourceHtml();
        hoverFormats.set(document.getHoverTextFormats());
        activeFormats.set(document.getActiveTextFormats());
        for (HtmlText.InlineImage image : document.getImages()) {
            images.add(image.withIndex(image.getIndex()));
        }
        loadImages();
    }

    HtmlStyleSheet getStyleSheet() {
        return styleSheet;
    }

    void setStyleSheet(HtmlStyleSheet styleSheet) {
        ensureActive();
        this.styleSheet = styleSheet;
    }

    void invalidateSource() {
        ensureActive();
        source = null;
        parser = null;
    }

    void clearFormattingState() {
        invalidateSource();
        hoverFormats.clear();
        activeFormats.clear();
    }

    String getHtmlText(String text, TextFormatRange formats, TextFormat defaultFormat) {
        ensureActive();
        if (source != null) return source;
        return serialize(text, formats, defaultFormat, images);
    }

    String serialize(String text, TextFormatRange formats, TextFormat defaultFormat,
                             List<HtmlText.InlineImage> inlineImages) {
        ensureActive();
        return HtmlTextSerializer.serialize(text, formats, defaultFormat, inlineImages);
    }

    boolean isCondenseWhite() {
        return condenseWhite;
    }

    void setCondenseWhite(boolean condenseWhite) {
        ensureActive();
        this.condenseWhite = condenseWhite;
    }

    boolean isParagraphBehavior() {
        return paragraphBehavior;
    }

    void setParagraphBehavior(boolean paragraphBehavior) {
        ensureActive();
        this.paragraphBehavior = paragraphBehavior;
    }

    boolean hasHoverFormats() {
        return !hoverFormats.isEmpty();
    }

    boolean hasActiveFormats() {
        return !activeFormats.isEmpty();
    }

    boolean hasLinkStateFormats() {
        return hasHoverFormats() || hasActiveFormats();
    }

    TextFormat getHoverFormatAt(int index) {
        return hoverFormats.getFormatAt(index);
    }

    TextFormat getActiveFormatAt(int index) {
        return activeFormats.getFormatAt(index);
    }

    TextFormatRange copyHoverFormats(int start, int end) {
        return copyFormatRange(hoverFormats, start, end);
    }

    TextFormatRange copyActiveFormats(int start, int end) {
        return copyFormatRange(activeFormats, start, end);
    }

    void replaceLinkFormats(int targetStart, int targetEnd, TextFormatRange hoverSource,
                            TextFormatRange activeSource, int sourceLength) {
        hoverFormats.delete(targetStart, targetEnd);
        activeFormats.delete(targetStart, targetEnd);
        copyFormatRanges(hoverSource, hoverFormats, 0, sourceLength, targetStart);
        copyFormatRanges(activeSource, activeFormats, 0, sourceLength, targetStart);
    }

    String resolveUrl(String reference) {
        return HtmlUrlResolver.resolve(baseUrl, reference);
    }

    String getBaseUrl() {
        return baseUrl;
    }

    void setBaseUrl(String baseUrl) {
        ensureActive();
        String normalized = HtmlUrlResolver.normalizeBaseUrl(baseUrl);
        if (Objects.equals(this.baseUrl, normalized)) return;
        this.baseUrl = normalized;
        resetImageResources();
    }

    void setImageProvider(ImageProvider imageProvider) {
        ensureActive();
        if (this.imageProvider == imageProvider) return;
        this.imageProvider = imageProvider;
        resetImageResources();
    }

    void setPassword(boolean password) {
        ensureActive();
        if (this.password == password) return;
        this.password = password;
        if (password) clearImageResources();
        else loadImages();
    }

    boolean hasImages() {
        return !images.isEmpty();
    }

    List<HtmlText.InlineImage> getImages() {
        return imagesView;
    }

    List<HtmlText.InlineImage> getImagesSnapshot() {
        return Collections.unmodifiableList(copyImages(images));
    }

    HtmlText.InlineImage getImageById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (HtmlText.InlineImage image : images) {
            if (id.equals(image.getId())) return image.withIndex(image.getIndex());
        }
        return null;
    }

    HtmlText.InlineImage getImageAt(int index) {
        if (password || images.isEmpty()) return null;
        int low = 0;
        int high = images.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            HtmlText.InlineImage image = images.get(middle);
            if (image.getIndex() == index) return image;
            if (image.getIndex() < index) low = middle + 1;
            else high = middle - 1;
        }
        return null;
    }

    boolean hasImageInRange(int start, int end) {
        if (password || images.isEmpty() || start >= end) return false;
        int low = 0;
        int high = images.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int index = images.get(middle).getIndex();
            if (index < start) low = middle + 1;
            else if (index >= end) high = middle - 1;
            else return true;
        }
        return false;
    }

    float getImageWidth(HtmlText.InlineImage image, float fontSize) {
        ImageResource resource = getImageResource(image);
        float naturalWidth = resource != null && resource.region != null ? resource.region.getRegionWidth() : fontSize;
        float naturalHeight = resource != null && resource.region != null ? resource.region.getRegionHeight() : fontSize;
        Float width = image.getWidth();
        Float height = image.getHeight();
        boolean loaded = resource != null && resource.region != null;
        if (width != null) return width;
        if (height != null) return loaded && naturalHeight > 0f ? height * naturalWidth / naturalHeight : Math.max(1f, fontSize);
        return Math.max(1f, naturalWidth);
    }

    float getImageHeight(HtmlText.InlineImage image, float fontSize) {
        ImageResource resource = getImageResource(image);
        float naturalWidth = resource != null && resource.region != null ? resource.region.getRegionWidth() : fontSize;
        float naturalHeight = resource != null && resource.region != null ? resource.region.getRegionHeight() : fontSize;
        Float width = image.getWidth();
        Float height = image.getHeight();
        boolean loaded = resource != null && resource.region != null;
        if (height != null) return height;
        if (width != null) return loaded && naturalWidth > 0f ? width * naturalHeight / naturalWidth : Math.max(1f, fontSize);
        return Math.max(1f, naturalHeight);
    }

    float getImageAdvance(HtmlText.InlineImage image, float fontSize, boolean multiline) {
        if (image.isFloating() && multiline) return 0f;
        return getImageWidth(image, fontSize) + image.getHorizontalSpace() * 2f;
    }

    TextureRegion getImageRegion(HtmlText.InlineImage image) {
        ImageResource resource = getImageResource(image);
        return resource == null ? null : resource.region;
    }

    TextureRegion getImageRegionById(String id) {
        if (password) return null;
        HtmlText.InlineImage image = getImageById(id);
        return image == null ? null : getImageRegion(image);
    }

    ImageState getImageStateById(String id) {
        HtmlText.InlineImage image = getImageById(id);
        if (image == null) return ImageState.NOT_FOUND;
        if (password) return ImageState.HIDDEN;
        ImageResource resource = getImageResource(image);
        if (resource == null) return ImageState.NOT_FOUND;
        if (resource.region != null) return ImageState.LOADED;
        if (resource.loading) return ImageState.LOADING;
        return ImageState.FAILED;
    }

    void reloadImages() {
        ensureActive();
        resetImageResources();
    }

    void updateImagesForEdit(int start, int end, int insertedLength) {
        ensureActive();
        if (images.isEmpty()) return;
        int delta = insertedLength - (end - start);
        List<HtmlText.InlineImage> updated = new ArrayList<>(images.size());
        for (HtmlText.InlineImage image : images) {
            int index = image.getIndex();
            if (index >= start && index < end) continue;
            if (index >= end) index += delta;
            updated.add(image.withIndex(index));
        }
        images.clear();
        images.addAll(updated);
    }

    void removeImagesInRange(int start, int end) {
        ensureActive();
        if (start >= end || images.isEmpty()) return;
        Iterator<HtmlText.InlineImage> iterator = images.iterator();
        while (iterator.hasNext()) {
            int index = iterator.next().getIndex();
            if (index >= start && index < end) iterator.remove();
        }
    }

    void addImages(List<HtmlText.InlineImage> additions) {
        ensureActive();
        if (additions == null || additions.isEmpty()) return;
        for (HtmlText.InlineImage image : additions) {
            if (image != null) images.add(image.withIndex(image.getIndex()));
        }
        images.sort(IMAGE_ORDER);
    }

    void pruneImageResources() {
        ensureActive();
        if (imageResources.isEmpty()) return;
        Set<String> used = new HashSet<>();
        for (HtmlText.InlineImage image : images) used.add(resolveUrl(image.getSource()));
        RuntimeException failure = null;
        Iterator<Map.Entry<String, ImageResource>> iterator = imageResources.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, ImageResource> entry = iterator.next();
            if (used.contains(entry.getKey())) continue;
            ImageResource resource = entry.getValue();
            iterator.remove();
            failure = disposeResource(resource, failure);
        }
        if (failure != null) throw failure;
    }

    State captureState() {
        ensureActive();
        return new State(source, parser, hoverFormats, activeFormats, images);
    }

    void restoreState(State state) {
        ensureActive();
        Objects.requireNonNull(state, "state");
        source = state.source;
        parser = state.parser;
        hoverFormats.set(state.hoverFormats);
        activeFormats.set(state.activeFormats);
        images.clear();
        images.addAll(copyImages(state.images));
        pruneImageResources();
        loadImages();
    }

    void loadImages() {
        ensureActive();
        if (password) return;
        for (HtmlText.InlineImage image : images) getImageResource(image);
    }

    private ImageResource getImageResource(HtmlText.InlineImage image) {
        if (disposed || image == null || image.getSource() == null || image.getSource().isEmpty()) return null;
        String resolvedSource = resolveUrl(image.getSource());
        ImageResource cached = imageResources.get(resolvedSource);
        if (cached != null) return cached;
        ImageResource resource = new ImageResource();
        imageResources.put(resolvedSource, resource);
        try {
            if (imageProvider != null) {
                resource.region = imageProvider.load(resolvedSource);
                resource.failed = resource.region == null;
                if (resource.failed && Gdx.app != null) {
                    Gdx.app.error("HtmlContent", "HTML image provider returned no image: " + resolvedSource);
                }
            } else if (isHttpUrl(resolvedSource)) {
                loadImageFromUrl(resolvedSource, resource);
            } else if (Gdx.files != null) {
                FileHandle file;
                boolean absolutePath = isAbsolutePath(resolvedSource);
                if (resolvedSource.regionMatches(true, 0, "file:", 0, 5)) {
                    String path = new URI(resolvedSource).getPath();
                    if (path == null || path.isEmpty()) path = resolvedSource.substring(5);
                    if (path.length() > 2 && path.charAt(0) == '/' && Character.isLetter(path.charAt(1))
                        && path.charAt(2) == ':') path = path.substring(1);
                    file = Gdx.files.absolute(path);
                    absolutePath = true;
                } else if (absolutePath) {
                    file = Gdx.files.absolute(resolvedSource);
                } else {
                    file = Gdx.files.internal(resolvedSource);
                }
                if (!file.exists() && !absolutePath) file = Gdx.files.local(resolvedSource);
                if (file.exists()) {
                    resource.texture = new Texture(file);
                    resource.texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    resource.region = new TextureRegion(resource.texture);
                    resource.owned = true;
                } else {
                    resource.failed = true;
                    if (Gdx.app != null) Gdx.app.error("HtmlContent", "HTML image not found: " + resolvedSource);
                }
            } else {
                resource.failed = true;
            }
        } catch (Throwable exception) {
            disposeTexture(resource);
            resource.region = null;
            resource.loading = false;
            resource.failed = true;
            if (Gdx.app != null) Gdx.app.error("HtmlContent", "Failed to load HTML image: " + resolvedSource, exception);
        }
        return resource;
    }

    private void loadImageFromUrl(String source, ImageResource resource) {
        if (Gdx.net == null || Gdx.app == null) {
            resource.failed = true;
            if (Gdx.app != null) {
                Gdx.app.error("HtmlContent", "Cannot download HTML image without libGDX networking: " + source);
            }
            return;
        }
        resource.loading = true;
        try {
            Pixmap.downloadFromUrl(source, new Pixmap.DownloadPixmapResponseListener() {
                @Override
                public void downloadComplete(Pixmap pixmap) {
                    if (pixmap == null) {
                        finishImageFailure(source, resource, new IllegalStateException("Downloaded image is empty"));
                        return;
                    }
                    if (!isCurrentResource(source, resource) || password) {
                        pixmap.dispose();
                        return;
                    }
                    Texture texture = null;
                    try {
                        texture = new Texture(pixmap);
                        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                        resource.texture = texture;
                        resource.region = new TextureRegion(texture);
                        resource.owned = true;
                        resource.loading = false;
                        resource.failed = false;
                        imageChangeListener.onImageChanged();
                    } catch (Throwable exception) {
                        if (texture != null) texture.dispose();
                        resource.texture = null;
                        resource.region = null;
                        resource.owned = false;
                        resource.loading = false;
                        resource.failed = true;
                        if (Gdx.app != null) {
                            Gdx.app.error("HtmlContent", "Failed to create texture for HTML image: " + source, exception);
                        }
                    } finally {
                        pixmap.dispose();
                    }
                }

                @Override
                public void downloadFailed(Throwable exception) {
                    if (Gdx.app == null) return;
                    Gdx.app.postRunnable(() -> finishImageFailure(source, resource, exception));
                }
            });
        } catch (Throwable exception) {
            resource.loading = false;
            resource.failed = true;
            if (Gdx.app != null) Gdx.app.error("HtmlContent", "Failed to start HTML image download: " + source, exception);
        }
    }

    private void finishImageFailure(String source, ImageResource resource, Throwable exception) {
        if (!isCurrentResource(source, resource)) return;
        resource.loading = false;
        resource.failed = true;
        if (Gdx.app != null) Gdx.app.error("HtmlContent", "Failed to download HTML image: " + source, exception);
    }

    private boolean isCurrentResource(String source, ImageResource resource) {
        return !disposed && imageResources.get(source) == resource;
    }

    private void resetImageResources() {
        RuntimeException failure = clearImageResources();
        if (failure != null) throw failure;
        loadImages();
    }

    void clearImages() {
        ensureActive();
        images.clear();
        RuntimeException failure = clearImageResources();
        if (failure != null) throw failure;
    }

    private RuntimeException clearImageResources() {
        RuntimeException failure = null;
        for (ImageResource resource : imageResources.values()) {
            failure = disposeResource(resource, failure);
        }
        imageResources.clear();
        return failure;
    }

    private RuntimeException disposeResource(ImageResource resource, RuntimeException failure) {
        if (resource == null || !resource.owned || resource.texture == null) return failure;
        try {
            resource.texture.dispose();
        } catch (RuntimeException exception) {
            if (failure == null) return exception;
            failure.addSuppressed(exception);
        }
        resource.texture = null;
        resource.region = null;
        resource.owned = false;
        return failure;
    }

    private void disposeTexture(ImageResource resource) {
        if (resource.texture != null) resource.texture.dispose();
        resource.texture = null;
        resource.region = null;
        resource.owned = false;
    }

    private static TextFormatRange copyFormatRange(TextFormatRange source, int start, int end) {
        TextFormatRange result = new TextFormatRange();
        copyFormatRanges(source, result, start, end, 0);
        return result;
    }

    private static void copyFormatRanges(TextFormatRange source, TextFormatRange target,
                                         int start, int end, int targetStart) {
        if (source == null || target == null || start >= end) return;
        for (TextFormatRange.Range range : source.getRanges()) {
            int from = Math.max(start, range.getStart());
            int to = Math.min(end, range.getEnd());
            if (to > from) target.apply(targetStart + from - start, targetStart + to - start, range.getFormat());
        }
    }

    private static List<HtmlText.InlineImage> copyImages(List<HtmlText.InlineImage> source) {
        List<HtmlText.InlineImage> result = new ArrayList<>();
        if (source != null) {
            for (HtmlText.InlineImage image : source) {
                if (image != null) result.add(image.withIndex(image.getIndex()));
            }
        }
        return result;
    }

    private static boolean isHttpUrl(String source) {
        return source != null && (source.regionMatches(true, 0, "http://", 0, 7)
            || source.regionMatches(true, 0, "https://", 0, 8));
    }

    private static boolean isAbsolutePath(String source) {
        return source.startsWith("/") || source.length() > 2 && Character.isLetter(source.charAt(0))
            && source.charAt(1) == ':' && (source.charAt(2) == '/' || source.charAt(2) == '\\');
    }

    private void ensureActive() {
        if (disposed) throw new IllegalStateException("HTML content has been disposed");
    }

    @Override
    public void dispose() {
        if (disposed) return;
        disposed = true;
        RuntimeException failure = clearImageResources();
        images.clear();
        hoverFormats.clear();
        activeFormats.clear();
        source = null;
        parser = null;
        styleSheet = null;
        imageProvider = null;
        baseUrl = null;
        if (failure != null) throw failure;
    }

    private static final class ImageResource {
        private Texture texture;
        private TextureRegion region;
        private boolean owned;
        private boolean loading;
        private boolean failed;
    }
}
