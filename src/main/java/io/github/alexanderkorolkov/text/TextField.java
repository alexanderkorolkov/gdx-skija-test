package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;

import io.github.alexanderkorolkov.text.filters.TextFilter;
import io.github.alexanderkorolkov.text.filters.TextFilters;
import io.github.alexanderkorolkov.text.html.HtmlStyleSheet;
import io.github.alexanderkorolkov.text.html.HtmlText;
import io.github.alexanderkorolkov.text.html.HtmlTextParser;
import io.github.alexanderkorolkov.text.render.FontMetrics;
import io.github.alexanderkorolkov.text.render.TextRenderer;
import io.github.alexanderkorolkov.text.unicode.GraphemeSegmenter;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A Scene2D text component with editing, selection, formatting and HTML support.
 *
 * <p>Call {@link Text#init()} before creating a field. Dispose each field when it is no longer
 * used, then call {@link Text#dispose()} when the application is done with the text library.</p>
 */
public final class TextField extends WidgetGroup implements Disposable {

    public static long substringLengthAllocated = 0L;

    public static String loggingSubstring(String text, int beginIndex, int endIndex){
        substringLengthAllocated += endIndex - beginIndex;
        return text.substring(beginIndex, endIndex);
    }

    /**
     * Describes the current state of an HTML image resource.
     */
    public enum HtmlImageState {
        /**
         * The requested image ID does not exist in the current HTML document.
         */
        NOT_FOUND,
        /**
         * Image loading is suppressed, for example while password mode is enabled.
         */
        HIDDEN,
        /**
         * The image request is in progress.
         */
        LOADING,
        /**
         * The image has been loaded and is ready to draw.
         */
        LOADED,
        /**
         * The image could not be loaded.
         */
        FAILED
    }

    /**
     * Controls how the field adjusts its width to fit its text.
     */
    public enum AutoSizeMode {
        /**
         * Keeps the widget size unchanged.
         */
        NONE,
        /**
         * Anchors the widget's left edge while its width follows the text.
         */
        LEFT,
        /**
         * Anchors the widget's right edge while its width follows the text.
         */
        RIGHT,
        /**
         * Keeps the widget centered while its width follows the text.
         */
        CENTER
    }

    /**
     * Bridges the field's rich clipboard support to the host application's clipboard.
     */
    public interface RichTextClipboardAdapter {
        /**
         * Writes both representations to the platform clipboard.
         *
         * @param plainText the plain-text representation.
         * @param htmlText the HTML representation.
         */
        void setContents(String plainText, String htmlText);

        /**
         * Reads rich clipboard content.
         *
         * @return the clipboard content, or {@code null} when no rich content is available.
         */
        RichTextClipboardContent getContents();
    }

    /**
     * Holds the plain-text and HTML forms of clipboard content.
     */
    public static final class RichTextClipboardContent {
        private final String plainText;
        private final String htmlText;

        /**
         * Creates clipboard content, treating {@code null} values as empty strings.
         *
         * @param plainText the plain-text representation.
         * @param htmlText the HTML representation.
         */
        public RichTextClipboardContent(String plainText, String htmlText) {
            this.plainText = plainText == null ? "" : plainText;
            this.htmlText = htmlText == null ? "" : htmlText;
        }

        /**
         * Returns the plain text copied to the clipboard.
         *
         * @return the plain-text clipboard representation.
         */
        public String getPlainText() {
            return plainText;
        }

        /**
         * Returns the HTML representation copied to the clipboard.
         *
         * @return the HTML representation of the clipboard content.
         */
        public String getHtmlText() {
            return htmlText;
        }
    }

    /**
     * Events emitted by a text field.
     */
    public enum EventType {
        /**
         * The document contents changed.
         */
        CHANGE,
        /**
         * Text is about to be inserted and may be replaced or cancelled.
         */
        TEXT_INPUT,
        /**
         * The field received or lost keyboard focus.
         */
        FOCUS,
        /**
         * The field lost keyboard focus.
         */
        FOCUS_LOST,
        /**
         * Keyboard focus entered the field.
         */
        FOCUS_IN,
        /**
         * Keyboard focus left the field.
         */
        FOCUS_OUT,
        /**
         * A link in the HTML document was activated.
         */
        LINK_CLICK,
        /**
         * The Enter key was pressed.
         */
        ENTER,
        /**
         * The caret or selection changed.
         */
        SELECTION_CHANGED,
        /**
         * Text is about to be copied.
         */
        COPY,
        /**
         * Selected text is about to be cut.
         */
        CUT,
        /**
         * Clipboard text is about to be inserted.
         */
        PASTE,
        /**
         * The Select All action was requested.
         */
        SELECT_ALL,
        /**
         * The document is about to be cleared.
         */
        CLEAR,
        /**
         * The scroll position changed.
         */
        SCROLL
    }

    /**
     * Receives events dispatched by a text field.
     */
    @FunctionalInterface
    public interface EventListener {
        /**
         * Handles one event. Call {@link TextFieldEvent#preventDefault()} to cancel a supported action.
         *
         * @param event the event data.
         */
        void handle(TextFieldEvent event);
    }

    /**
     * Supplies externally owned image regions for HTML image references.
     */
    @FunctionalInterface
    public interface HtmlImageProvider {
        /**
         * Returns an application-managed region for the resolved image source.
         * The returned region is borrowed; the field does not dispose its texture.
         *
         * @param source the resolved image URL or path.
         * @return the image region, or {@code null} when the image is unavailable.
         */
        TextureRegion load(String source);
    }

    /**
     * Optional listener with one callback for each event type.
     */
    public interface TextFieldListener {
        /**
         * Called after the document text changes.
         *
         * @param event the change event.
         */
        default void onChange(TextFieldEvent event) {}
        /**
         * Called before proposed text is inserted.
         *
         * @param event the event data.
         */
        default void onTextInput(TextFieldEvent event) {}
        /**
         * Called when the field receives or loses focus.
         *
         * @param event the event data.
         */
        default void onFocus(TextFieldEvent event) {}
        /**
         * Called when the field loses keyboard focus.
         *
         * @param event the event data.
         */
        default void onFocusLost(TextFieldEvent event) {}
        /**
         * Called when focus enters the field.
         *
         * @param event the event data.
         */
        default void onFocusIn(TextFieldEvent event) {}
        /**
         * Called when focus leaves the field.
         *
         * @param event the event data.
         */
        default void onFocusOut(TextFieldEvent event) {}
        /**
         * Called when a link is activated.
         *
         * @param event the event data.
         */
        default void onLinkClick(TextFieldEvent event) {}
        /**
         * Called when Enter is pressed.
         *
         * @param event the event data.
         */
        default void onEnter(TextFieldEvent event) {}
        /**
         * Called when the caret or selection changes.
         *
         * @param event the event data.
         */
        default void onSelectionChanged(TextFieldEvent event) {}
        /**
         * Called before the copy action is performed.
         *
         * @param event the event data.
         */
        default void onCopy(TextFieldEvent event) {}
        /**
         * Called before selected text is cut.
         *
         * @param event the event data.
         */
        default void onCut(TextFieldEvent event) {}
        /**
         * Called before clipboard text is inserted.
         *
         * @param event the event data.
         */
        default void onPaste(TextFieldEvent event) {}
        /**
         * Called when Select All is requested.
         *
         * @param event the event data.
         */
        default void onSelectAll(TextFieldEvent event) {}
        /**
         * Called before the document is cleared.
         *
         * @param event the event data.
         */
        default void onClear(TextFieldEvent event) {}
        /**
         * Called when the scroll position changes.
         *
         * @param event the event data.
         */
        default void onScroll(TextFieldEvent event) {}
    }

    /**
     * Event data passed to a {@link EventListener} or {@link TextFieldListener}.
     */
    public static final class TextFieldEvent {
        private final TextField target;
        private final EventType type;
        private String inputText;
        private final String linkUrl;
        private final String linkTarget;
        private boolean defaultPrevented;
        private final float scrollX;
        private final float scrollY;

        private TextFieldEvent(TextField target, EventType type, String inputText) {
            this(target, type, inputText, null, null);
        }

        private TextFieldEvent(TextField target, EventType type, String inputText, String linkUrl, String linkTarget) {
            this.target = target;
            this.type = type;
            this.inputText = inputText;
            this.linkUrl = linkUrl;
            this.linkTarget = linkTarget;
            this.scrollX = target.scrollX;
            this.scrollY = target.scrollY;
        }

        /**
         * Returns the field that emitted the event.
         *
         * @return the field that emitted the event.
         */
        public TextField getTarget() {
            return target;
        }

        /**
         * Returns the event type.
         *
         * @return the event type.
         */
        public EventType getType() {
            return type;
        }

        /**
         * Returns the text associated with this event.
         *
         * @return the text associated with this event.
         */
        public String getText() {
            if (type == EventType.LINK_CLICK) {
                String event = getLinkEvent();
                return event == null ? inputText : event;
            }
            return type == EventType.TEXT_INPUT ? inputText : target.getText();
        }

        /**
         * Returns the field contents at the time this method is called.
         *
         * @return the current document text.
         */
        public String getCurrentText() {
            return target.getText();
        }

        /**
         * Returns the text proposed for insertion by a text-input event.
         *
         * @return the text proposed for insertion.
         */
        public String getInputText() {
            return inputText;
        }

        /**
         * Returns the URL associated with a link-click event.
         *
         * @return the link URL, or {@code null} for non-link events.
         */
        public String getLinkUrl() {
            return linkUrl;
        }

        /**
         * Returns the link target attribute, or {@code null}.
         *
         * @return the link target attribute, or {@code null}.
         */
        public String getLinkTarget() {
            return linkTarget;
        }

        /**
         * Returns the event name from an {@code event:} link, or {@code null}.
         *
         * @return the event name, or {@code null} when the link is not an event link.
         */
        public String getLinkEvent() {
            return linkUrl != null && linkUrl.regionMatches(true, 0, "event:", 0, 6)
                ? linkUrl.substring(6) : null;
        }

        /**
         * Replaces the pending text for a cancelable text-input event.
         *
         * @param text the replacement text for the pending text-input event.
         */
        public void setText(String text) {
            setInputText(text);
        }

        /**
         * Sets the text that will be inserted when the event is not cancelled.
         *
         * @param inputText the replacement text for the pending text-input event.
         * @throws IllegalStateException if this is not a {@link EventType#TEXT_INPUT} event.
         */
        public void setInputText(String inputText) {
            if (type != EventType.TEXT_INPUT) {
                throw new IllegalStateException("Input text can only be changed during TEXT_INPUT");
            }
            this.inputText = inputText != null ? inputText : "";
        }

        /**
         * Returns the caret position as a UTF-16 document offset.
         *
         * @return the caret offset in UTF-16 code units.
         */
        public int getCaretPosition() {
            return target.getCaretPosition();
        }

        /**
         * Returns the lower UTF-16 selection bound at the time of the call.
         *
         * @return the lower UTF-16 selection bound.
         */
        public int getSelectionStart() {
            return target.getSelectionStart();
        }

        /**
         * Returns the upper UTF-16 selection bound at the time of the call.
         *
         * @return the upper UTF-16 selection bound.
         */
        public int getSelectionEnd() {
            return target.getSelectionEnd();
        }

        /**
         * Returns whether the target field currently has a selection.
         *
         * @return {@code true} when the document has a non-empty selection.
         */
        public boolean hasSelection() {
            return target.hasSelection();
        }

        /**
         * Returns the horizontal scroll offset when the event was created.
         *
         * @return the horizontal scroll offset in Scene2D units.
         */
        public float getScrollX() {
            return scrollX;
        }

        /**
         * Returns the vertical scroll offset when the event was created.
         *
         * @return the vertical scroll offset in Scene2D units.
         */
        public float getScrollY() {
            return scrollY;
        }

        /**
         * Cancels the default action for this event when cancellation is supported.
         */
        public void preventDefault() {
            switch (type) {
                case TEXT_INPUT:
                case ENTER:
                case COPY:
                case CUT:
                case PASTE:
                case SELECT_ALL:
                case CLEAR:
                case LINK_CLICK:
                    defaultPrevented = true;
                    break;
                default:
                    break;
            }
        }

        /**
         * Returns whether a listener cancelled the default action.
         *
         * @return {@code true} when the event action has been cancelled.
         */
        public boolean isDefaultPrevented() {
            return defaultPrevented;
        }
    }

    /**
     * Measured geometry and font metrics for one visual line.
     */
    public static final class LineMetrics {
        private final float x;
        private final float width;
        private final float height;
        private final float ascent;
        private final float descent;
        private final float leading;

        private LineMetrics(float x, float width, float height, float ascent, float descent, float leading) {
            this.x = x;
            this.width = width;
            this.height = height;
            this.ascent = ascent;
            this.descent = descent;
            this.leading = leading;
        }

        /**
         * Returns the left edge of the visual line.
         *
         * @return the line's left edge in logical units.
         */
        public float getX() {
            return x;
        }

        /**
         * Returns the measured line width.
         *
         * @return the measured width in logical units.
         */
        public float getWidth() {
            return width;
        }

        /**
         * Returns the line height.
         *
         * @return the line height in logical units.
         */
        public float getHeight() {
            return height;
        }

        /**
         * Returns the font ascent for this line.
         *
         * @return the line ascent.
         */
        public float getAscent() {
            return ascent;
        }

        /**
         * Returns the font descent for this line.
         *
         * @return the line descent.
         */
        public float getDescent() {
            return descent;
        }

        /**
         * Returns the additional line spacing.
         *
         * @return the additional line spacing.
         */
        public float getLeading() {
            return leading;
        }
    }

    private FontManager fonts;
    private TextRenderer renderer;
    private final TextFilters effects = new TextFilters();
    private final TextFormatRange textFormats = new TextFormatRange();
    private TextFormat defaultTextFormat = new TextFormat();
    private TextFormat tempTextFormat = new TextFormat();
    private final HtmlContent htmlContent;
    private final List<HtmlImagePlacement> htmlImagePlacements = new ArrayList<>();
    private HtmlImageProvider htmlImageProvider;
    private boolean htmlImageLayoutDirty;
    private final Color savedImageBatchColor = new Color();
    private int hoveredLinkIndex = -1;
    private int activeLinkIndex = -1;
    private int pressedLinkIndex = -1;
    private String pressedLinkUrl;
    private String pressedLinkTarget;
    private final Vector2 drawPosition = new Vector2();
    private final Vector2 clipBottomLeft = new Vector2();
    private final Vector2 clipTopRight = new Vector2();
    private final IntBuffer savedScissor = BufferUtils.newIntBuffer(4);
    private final Color fontColor = new Color(Color.WHITE);
    private final Color placeholderColor = new Color(0.65f, 0.65f, 0.65f, 1f);
    private final Color drawColor = new Color();
    private final Color backgroundColor = new Color(0f, 0f, 0f, 0f);
    private final Color borderColor = new Color(Color.BLACK);
    private final Color renderColor = new Color();
    private TextureRegion backgroundTexture;
    private ShapeRenderer shapeRenderer;
    private boolean background;
    private boolean border;
    private float borderWidth = 1f;

    private FontManager.FontFace font;
    private float fontSize = 13f;
    private String placeholder = "";
    private boolean bold;
    private boolean underline;
    private boolean strikethrough;
    private boolean password;
    private int maxLength = Integer.MAX_VALUE;
    private boolean multiline;
    private boolean wordWrap = true;
    private float scrollY;
    private int firstLineShowing;
    private float scrollX;
    private float lineHeight;
    private float preferredCaretX = -1f;
    private List<VisualLine> lines = new ArrayList<>();
    private float contentLinesHeight;
    private float maximumLineWidth;
    private boolean maximumLineWidthDirty;
    private static final int SINGLE_LINE_CHUNK_SIZE = 512;
    private final List<SingleLineChunk> singleLineChunks = new ArrayList<>();
    private boolean singleLineChunked;
    private float singleLineChunkWidth;
    private float singleLineChunkInkTop;
    private int singleLineChunkEditCount;

    private TextBuffer text = new TextBuffer();
    private TextBuffer displayText = text;
    private int tabCount;

    private int caretPosition;
    private int selectionAnchor;
    private int dragAnchor;
    private int caretLineHint = -1;

    private FontMetrics metrics;

    private TextFieldType type = TextFieldType.INPUT;
    private boolean editable = true;
    private boolean selectable = true;
    private AutoSizeMode autoSizeMode = AutoSizeMode.LEFT;
    private boolean updatingSize;
    private boolean useRichTextClipboard;
    private RichTextClipboardAdapter richTextClipboardAdapter;
    private static volatile RichClipboardData sharedRichClipboard;
    private boolean alwaysShowSelection;
    private boolean doubleClickEnabled = true;
    private boolean mouseWheelEnabled = true;
    private boolean tabEnabled = true;
    private int tabIndex = -1;
    private String restrict;

    private final Map<EventType, List<EventListener>> eventListeners = new EnumMap<>(EventType.class);
    private TextFieldListener listener;
    private int notifiedCaretPosition;
    private int notifiedSelectionAnchor;

    private long lastClickTime;
    private float lastClickX;
    private float lastClickY;
    private int clickCount;
    private static final long DOUBLE_CLICK_TIME = 400L;
    private static final float DOUBLE_CLICK_DISTANCE = 8f;

    private static final float CURSOR_BLINK_INTERVAL = 0.5f;
    private static final float TEXT_VERTICAL_PADDING = 4f;
    private static final float WRAP_WIDTH_EPSILON = 0.5f;
    private static final int MAX_TAB_MEASURE_CHUNK_CHARS = 256;

    private float cursorBlinkTime;
    private boolean cursorVisible = true;
    private char pendingHighSurrogate;
    private boolean wasFocused;
    private boolean focusRequested;
    private float notifiedScrollX;
    private float notifiedScrollY;

    private int dragWordStart;
    private int dragWordEnd;
    private boolean draggingWord;

    private static final int MAX_UNDO_STEPS = 100;
    private static final long HISTORY_MERGE_TIMEOUT = 750L;
    private final List<EditState> undoHistory = new ArrayList<>();
    private final List<EditState> redoHistory = new ArrayList<>();
    private EditType lastEditType = EditType.NONE;
    private int lastEditCaret = -1;
    private long lastEditTime;

    private static final float KEY_REPEAT_DELAY = 0.4f;
    private static final float KEY_REPEAT_INTERVAL = 0.045f;
    private int repeatingKeycode = -1;
    private float keyRepeatTimer;
    private boolean keyRepeatStarted;
    private boolean controlLeftDown;
    private boolean controlRightDown;
    private boolean commandDown;
    private boolean altLeftDown;
    private boolean altRightDown;

    private final InputListener outsideFocusListener = new InputListener() {
        @Override
        public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
            Stage stage = event.getStage();

            if (button == Input.Buttons.LEFT && stage != null
                && stage.getKeyboardFocus() == TextField.this
                && !isInsideField(event.getTarget())) {
                updateFocusState();
                stage.setKeyboardFocus(null);
                updateFocusState();
            }

            return false;
        }
    };

    private boolean disposed;


    private final class InputHandler extends InputListener {
        @Override
        public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
            return scrollAt(x, y, amountY);
        }

        private boolean scrollAt(float x, float y, float amount) {
            if (mouseWheelEnabled && multiline && x >= 0f && x <= getWidth() && y >= 0f && y <= getHeight() && getMaxScrollY() > 0f) {
                setFirstLineShowing(firstLineShowing + Math.round(amount * 3f));
                notifyScrollChanged();
                return true;
            }
            return false;
        }

        @Override
        public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
            if (button != Input.Buttons.LEFT) {
                return false;
            }

            Stage stage = event.getStage();
            if (stage != null) {
                stage.setKeyboardFocus(TextField.this);
                updateFocusState();
            }

            resetCursorBlink();
            breakHistoryMerge();

            int clickedLine = getVisualLineIndexAt(y);
            int position = getTextIndexAt(x, y);

            long currentTime = System.currentTimeMillis();
            boolean sameClickSequence = currentTime - lastClickTime <= DOUBLE_CLICK_TIME
                && Math.abs(x - lastClickX) <= DOUBLE_CLICK_DISTANCE
                && Math.abs(y - lastClickY) <= DOUBLE_CLICK_DISTANCE;
            clickCount = sameClickSequence ? clickCount % 3 + 1 : 1;

            lastClickTime = currentTime;
            lastClickX = x;
            lastClickY = y;

            pressedLinkIndex = -1;
            pressedLinkUrl = null;
            pressedLinkTarget = null;
            boolean shift = isShiftPressed() && selectable;
            if (!shift && clickCount == 1) {
                String url = getLinkAt(position);
                if (url != null && !url.isEmpty()) {
                    pressedLinkIndex = position;
                    pressedLinkUrl = url;
                    pressedLinkTarget = getLinkTargetAt(position);
                    if (htmlContent.hasActiveFormats()) {
                        activeLinkIndex = position;
                        updateMetrics();
                    }
                }
            }
            if (shift) {
                draggingWord = false;
                dragAnchor = selectionAnchor;
                caretPosition = position;
                caretLineHint = clickedLine;
                preferredCaretX = -1f;
                ensureCaretVisible();
            } else if (clickCount == 3 && selectable) {
                selectVisualLine(clickedLine);
                draggingWord = false;
                dragAnchor = selectionAnchor;
                preferredCaretX = -1f;
                ensureCaretVisible();
            } else if (clickCount == 2 && doubleClickEnabled && selectable) {
                selectWord(position);
                caretLineHint = getVisualLineForIndex(caretPosition);
                preferredCaretX = -1f;
                draggingWord = hasSelection();
                dragWordStart = getSelectionStart();
                dragWordEnd = getSelectionEnd();
                dragAnchor = selectionAnchor;
            } else {
                draggingWord = false;
                caretPosition = position;
                selectionAnchor = position;
                dragAnchor = position;
                caretLineHint = clickedLine;
                preferredCaretX = -1f;
                ensureCaretVisible();
            }

            notifySelectionChanged();
            updateFocusState();
            return true;
        }

        @Override
        public void touchDragged(InputEvent event, float x, float y, int pointer) {
            breakHistoryMerge();
            updateActiveLink(x, y);
            if (!selectable) {
                return;
            }
            int draggedLine = getVisualLineIndexAt(y);
            int position = getTextIndexAt(x, y);

            if (draggingWord) {
                if (position < dragWordStart) {
                    selectionAnchor = dragWordEnd;
                    caretPosition = getWordStart(position);
                } else if (position > dragWordEnd) {
                    selectionAnchor = dragWordStart;
                    caretPosition = getWordEnd(position);
                }
            } else {
                caretPosition = position;
                selectionAnchor = dragAnchor;
            }

            caretLineHint = draggingWord ? getVisualLineForIndex(caretPosition) : draggedLine;
            preferredCaretX = -1f;
            ensureCaretVisible();
            resetCursorBlink();
            notifySelectionChanged();
        }

        @Override
        public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
            if (pressedLinkIndex >= 0 && pressedLinkUrl != null) {
                int releasePosition = getTextIndexAt(x, y);
                boolean releasedInside = x >= 0f && x <= getWidth() && y >= 0f && y <= getHeight();
                if (releasedInside && sameLink(pressedLinkIndex, releasePosition)) {
                    String url = pressedLinkUrl;
                    String target = pressedLinkTarget;
                    TextFieldEvent linkEvent = dispatchEvent(new TextFieldEvent(TextField.this, EventType.LINK_CLICK, url, url, target));
                    if (!linkEvent.isDefaultPrevented() && !url.regionMatches(true, 0, "event:", 0, 6)) {
                        Gdx.net.openURI(htmlContent.resolveUrl(url));
                    }
                }
            }
            pressedLinkIndex = -1;
            pressedLinkUrl = null;
            pressedLinkTarget = null;
            if (activeLinkIndex >= 0) {
                activeLinkIndex = -1;
                updateMetrics();
            }
        }

        @Override
        public boolean mouseMoved(InputEvent event, float x, float y) {
            return updateHoveredLink(x, y);
        }

        @Override
        public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
            if (pointer == -1) updateHoveredLink(x, y);
        }

        @Override
        public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
            if (pointer == -1 && hoveredLinkIndex >= 0) {
                hoveredLinkIndex = -1;
                updateLinkCursor(false);
                if (htmlContent.hasHoverFormats()) updateMetrics();
            }
        }

        @Override
        public boolean keyTyped(InputEvent event, char character) {
            if (isShortcutModifierPressed() || isAltPressed()) {
                pendingHighSurrogate = 0;
                return false;
            }

            if (!editable) {
                pendingHighSurrogate = 0;
                return true;
            }

            if (Character.isHighSurrogate(character)) {
                pendingHighSurrogate = character;
                return true;
            }

            String input;
            if (Character.isLowSurrogate(character)) {
                if (pendingHighSurrogate == 0) {
                    return true;
                }
                input = new String(new char[]{pendingHighSurrogate, character});
                pendingHighSurrogate = 0;
            } else {
                pendingHighSurrogate = 0;
                if (Character.isISOControl(character)) {
                    return false;
                }
                input = String.valueOf(character);
            }

            replaceUserInput(input, EditType.TYPING);
            resetCursorBlink();
            return true;
        }

        @Override
        public boolean keyDown(InputEvent event, int keycode) {
            updateModifierState(keycode, true);
            boolean handled = handleKeyDown(keycode);

            if (handled && isRepeatableKey(keycode)) {
                repeatingKeycode = keycode;
                keyRepeatTimer = 0f;
                keyRepeatStarted = false;
            }

            return handled;
        }

        @Override
        public boolean keyUp(InputEvent event, int keycode) {
            updateModifierState(keycode, false);
            if (repeatingKeycode == keycode) {
                resetKeyRepeat();
            }

            return false;
        }
    }

    /**
     * Creates an empty field. Call {@link Text#init()} before constructing it.
     */
    public TextField() {
        Text.requireInitialized();
        fonts = Text.fonts();
        renderer = Text.renderer();
        htmlContent = new HtmlContent(this::resolveHtmlFont, this::onHtmlImageChanged);
        font = fonts.getDefaultFont();
        setSize(160f, 24f);
        setTouchable(Touchable.enabled);
        setDebug(false);
        updateMetrics();

        addListener(new InputHandler());
        Text.registerField(this);
    }


    /**
     * Returns the plain text stored in the field.
     *
     * @return the current document text.
     */
    public String getText() {
        return text.toString();
    }


    /**
     * Returns the document length in UTF-16 code units.
     *
     * @return the document length in UTF-16 code units.
     */
    public int getLength() {
        return text.length();
    }


    /**
     * Returns the caret position as a UTF-16 document offset.
     *
     * @return the caret offset in UTF-16 code units.
     */
    public int getCaretPosition() {
        return caretPosition;
    }


    /**
     * Returns the selected document text, or an empty string when there is no selection.
     *
     * @return the selected text, or an empty string when no selection exists.
     */
    public String getSelectedText() {
        return hasSelection() ? text.substring(getSelectionStart(), getSelectionEnd()) : "";
    }

    /**
     * Appends text to the end of the document.
     *
     * @param value the text to append. A {@code null} or empty value is ignored.
     */
    public void appendText(String value) {
        if (value != null && !value.isEmpty()) {
            replaceRangeInternal(text.length(), text.length(), value, EditType.OTHER);
        }
    }

    /**
     * Replaces the current selection with the supplied text.
     *
     * @param value the replacement text. A {@code null} value is treated as empty text.
     */
    public void replaceSelectedText(String value) {
        replaceSelection(value != null ? value : "", EditType.OTHER);
    }

    /**
     * Replaces the half-open UTF-16 range {@code [start, end)}.
     *
     * @param start the inclusive start offset, in UTF-16 code units.
     * @param end the exclusive end offset, in UTF-16 code units.
     * @param value the replacement text.
     */
    public void replaceText(int start, int end, String value) {
        replaceRange(start, end, value);
    }

    /**
     * Clears the document unless a CLEAR event listener cancels the action.
     */
    public void clearText() {
        TextFieldEvent event = dispatchEvent(EventType.CLEAR);
        if (!event.isDefaultPrevented() && !text.isEmpty()) {
            replaceRangeInternal(0, text.length(), "", EditType.OTHER);
        }
    }

    /**
     * Replaces the document contents and clears its existing HTML state.
     *
     * @param text the new document text. Line endings are normalized to {@code \n}.
     */
    public void setText(String text) {
        pendingHighSurrogate = 0;
        String value = text != null ? text.replace("\r\n", "\n").replace('\r', '\n') : "";
        if (!multiline) {
            value = value.replace('\n', ' ');
        }

        if (this.text.contentEquals(value)) {
            return;
        }

        clearHistory();
        textFormats.clear();
        clearHtmlImages();
        boolean changed = updateText(value);

        caretPosition = value.length();
        selectionAnchor = caretPosition;
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        resetCursorBlink();
        ensureCaretVisible();
        if (changed) {
            dispatchEvent(EventType.CHANGE);
        }
        notifySelectionChanged();
    }

    /**
     * Parses and displays an HTML string.
     *
     * @param html the HTML source to parse.
     * @return the parsed HTML document.
     */
    public HtmlText setHtmlText(String html) {
        HtmlText parsed = htmlContent.parse(html, getHtmlBaseFontSize());
        setHtmlText(parsed);
        return parsed;
    }

    private float getHtmlBaseFontSize() {
        return defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
    }

    private String resolveHtmlFont(String familyName) {
        if (familyName == null || familyName.trim().isEmpty()) return null;
        String key = familyName.trim();
        return fonts.isRegistered(key) ? fonts.getFont(key).getKey() : null;
    }

    private void onHtmlImageChanged() {
        if (disposed) return;
        htmlImageLayoutDirty = true;
        updateMetrics();
    }

    /**
     * Returns the stylesheet used by the HTML parser.
     *
     * @return the current stylesheet, or {@code null}.
     */
    public HtmlStyleSheet getStyleSheet() {
        return htmlContent.getStyleSheet();
    }

    /**
     * Sets the stylesheet for the next HTML parse or refresh.
     *
     * @param styleSheet the stylesheet used for subsequent HTML parsing.
     */
    public void setStyleSheet(HtmlStyleSheet styleSheet) {
        htmlContent.setStyleSheet(styleSheet);
    }

    /**
     * Re-parses the last HTML source using the current stylesheet and parser settings.
     *
     * @return the refreshed HTML document, or {@code null} when no HTML source is stored.
     */
    public HtmlText refreshHtmlText() {
        HtmlTextParser customParser = htmlContent.getParser();
        HtmlText parsed = htmlContent.refresh(getHtmlBaseFontSize());
        if (parsed == null) return null;
        setHtmlText(parsed);
        if (customParser != null) htmlContent.setParser(customParser);
        return parsed;
    }

    /**
     * Parses HTML with a caller-configured parser and displays the result.
     *
     * @param html the HTML source to parse.
     * @param parser the parser used to convert the HTML source.
     * @return the parsed HTML document.
     */
    public HtmlText setHtmlText(String html, HtmlTextParser parser) {
        HtmlText parsed = htmlContent.parse(html, Objects.requireNonNull(parser, "parser"));
        setHtmlText(parsed);
        htmlContent.setParser(parser);
        return parsed;
    }

    /**
     * Displays parsed HTML content, including its formatting and inline image references.
     *
     * @param htmlText the parsed HTML document to display.
     */
    public void setHtmlText(HtmlText htmlText) {
        Objects.requireNonNull(htmlText, "htmlText");
        pendingHighSurrogate = 0;
        clearHtmlState();
        htmlImagePlacements.clear();
        htmlImageLayoutDirty = true;
        String value = htmlText.getText().replace("\r\n", "\n").replace('\r', '\n');
        if (!multiline) value = value.replace('\n', ' ');
        boolean sameText = this.text.contentEquals(value);
        clearHistory();
        textFormats.set(htmlText.getTextFormats());
        textFormats.clamp(value.length());
        boolean changed;
        if (sameText) {
            normalizeTextFormatRanges();
            updateMetrics();
            changed = false;
        } else {
            changed = updateText(value);
        }
        caretPosition = value.length();
        selectionAnchor = caretPosition;
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        resetCursorBlink();
        ensureCaretVisible();
        htmlContent.setDocument(htmlText);
        htmlImageLayoutDirty = true;
        updateMetrics();
        hoveredLinkIndex = -1;
        activeLinkIndex = -1;
        if (changed) dispatchEvent(EventType.CHANGE);
        notifySelectionChanged();
    }

    private void updateHtmlImagesForEdit(int start, int end, int insertedLength) {
        htmlContent.updateImagesForEdit(start, end, insertedLength);
        htmlImageLayoutDirty = true;
    }

    private void clearHtmlImages() {
        htmlContent.clearImages();
        htmlImagePlacements.clear();
        htmlImageLayoutDirty = true;
    }

    private void clearHtmlState() {
        htmlContent.clearFormattingState();
        if (hoveredLinkIndex >= 0) updateLinkCursor(false);
        hoveredLinkIndex = -1;
        activeLinkIndex = -1;
        pressedLinkIndex = -1;
        pressedLinkUrl = null;
        pressedLinkTarget = null;
    }

    /**
     * Sets an application-managed image provider. Returned regions remain owned by the provider;
     * the field never disposes their textures. Pass null to use internal/local file loading.
     *
     * @param provider the application-managed image provider, or {@code null} to use the built-in loader.
     */
    public void setHtmlImageProvider(HtmlImageProvider provider) {
        if (htmlImageProvider == provider) return;
        htmlImageProvider = provider;
        htmlContent.setImageProvider(provider == null ? null : provider::load);
        htmlImageLayoutDirty = true;
        if (htmlContent.hasImages()) updateMetrics();
    }

    /**
     * Returns the provider used to resolve HTML image sources, or {@code null}.
     *
     * @return the current image provider, or {@code null} when the default loader is used.
     */
    public HtmlImageProvider getHtmlImageProvider() {
        return htmlImageProvider;
    }

    /**
     * Sets the base URL used to resolve relative image and link URLs.
     *
     * @param baseUrl the base URL used to resolve relative image and link references.
     */
    public void setHtmlBaseUrl(String baseUrl) {
        String previous = htmlContent.getBaseUrl();
        htmlContent.setBaseUrl(baseUrl);
        if (!Objects.equals(previous, htmlContent.getBaseUrl())) {
            htmlImageLayoutDirty = true;
            if (htmlContent.hasImages()) updateMetrics();
        }
    }

    /**
     * Returns the base URL used to resolve relative HTML links and images.
     *
     * @return the normalized base URL, or {@code null}.
     */
    public String getHtmlBaseUrl() {
        return htmlContent.getBaseUrl();
    }

    /**
     * Returns an immutable snapshot of the images referenced by the current HTML content.
     *
     * @return an immutable snapshot of the current inline image references.
     */
    public List<HtmlText.InlineImage> getHtmlImages() {
        return htmlContent.getImagesSnapshot();
    }

    /**
     * Finds an inline image by its HTML {@code id}, or returns {@code null}.
     *
     * @param id the HTML {@code id} of the image.
     * @return a copy of the matching image reference, or {@code null}.
     */
    public HtmlText.InlineImage getHtmlImageById(String id) {
        return htmlContent.getImageById(id);
    }

    /**
     * Returns the loaded region for an image ID, or {@code null} while unavailable.
     *
     * @param id the HTML {@code id} of the image.
     * @return the loaded image region, or {@code null} while unavailable.
     */
    public TextureRegion getHtmlImageRegionById(String id) {
        return htmlContent.getImageRegionById(id);
    }

    /**
     * Returns the loading state of the image with the supplied ID.
     *
     * @param id the HTML {@code id} of the image.
     * @return the current loading state of the requested image.
     */
    public HtmlImageState getHtmlImageStateById(String id) {
        HtmlContent.ImageState state = htmlContent.getImageStateById(id);
        switch (state) {
            case LOADED: return HtmlImageState.LOADED;
            case LOADING: return HtmlImageState.LOADING;
            case HIDDEN: return HtmlImageState.HIDDEN;
            case FAILED: return HtmlImageState.FAILED;
            default: return HtmlImageState.NOT_FOUND;
        }
    }

    /** Retries loading the images referenced by the current HTML document. */
    public void reloadHtmlImages() {
        htmlContent.reloadImages();
        htmlImageLayoutDirty = true;
        if (htmlContent.hasImages()) updateMetrics();
    }

    private HtmlText.InlineImage getHtmlImageAt(int index) {
        return htmlContent.getImageAt(index);
    }

    private float getHtmlImageWidth(HtmlText.InlineImage image) {
        return htmlContent.getImageWidth(image, fontSize);
    }

    private float getHtmlImageHeight(HtmlText.InlineImage image) {
        return htmlContent.getImageHeight(image, fontSize);
    }

    private float getHtmlImageAdvance(HtmlText.InlineImage image) {
        return htmlContent.getImageAdvance(image, fontSize, multiline);
    }

    private boolean hasHtmlImageInRange(int start, int end) {
        return htmlContent.hasImageInRange(start, end);
    }

    private boolean isFloatingImageAt(int index) {
        HtmlText.InlineImage image = getHtmlImageAt(index);
        return image != null && image.isFloating() && multiline;
    }

    private boolean updateText(String value) {
        if (this.text.contentEquals(value)) {
            return false;
        }

        clearHtmlState();
        text = new TextBuffer(value);
        tabCount = countTabs(value, 0, value.length());
        normalizeTextFormatRanges();
        updateDisplayText();
        updateMetrics();

        return true;
    }

    /**
     * Keeps formatting boundaries aligned to extended grapheme clusters.
     * If an edit joins previously separate code points into one grapheme, the
     * format of the first code point is applied to the whole grapheme.
     */
    private void normalizeTextFormatRanges() {
        if (text.isEmpty() || textFormats.getRanges().isEmpty()) {
            if (text.isEmpty()) {
                textFormats.clear();
            }
            return;
        }

        TextFormatRange normalized = new TextFormatRange();
        int runStart = 0;
        TextFormat runFormat = textFormats.getFormatAt(0);

        for (int index = GraphemeSegmenter.next(text, 0); index < text.length(); index = GraphemeSegmenter.next(text, index)) {
            TextFormat nextFormat = textFormats.getFormatAt(index);
            if (!runFormat.equals(nextFormat)) {
                if (!runFormat.isEmpty()) {
                    normalized.apply(runStart, index, runFormat);
                }
                runStart = index;
                runFormat = nextFormat;
            }
        }

        if (!runFormat.isEmpty()) {
            normalized.apply(runStart, text.length(), runFormat);
        }
        textFormats.set(normalized);
    }


    /**
     * Returns whether the field accepts line breaks.
     *
     * @return {@code true} when the field accepts line breaks.
     */
    public boolean isMultiline() {
        return multiline;
    }


    /**
     * Enables or disables multiline editing and layout.
     *
     * @param multiline whether the field accepts line breaks.
     */
    public void setMultiline(boolean multiline) {
        if (this.multiline == multiline) {
            return;
        }

        clearHistory();
        this.multiline = multiline;
        boolean changed = false;
        if (!multiline && text.newlineCount() > 0) {
            changed = updateText(text.replace('\n', ' '));
            if (changed) {
                caretPosition = GraphemeSegmenter.snap(text, clamp(caretPosition, 0, text.length()), true);
                selectionAnchor = GraphemeSegmenter.snap(text, clamp(selectionAnchor, 0, text.length()), true);
            }
        }

        rebuildLines();
        updateSizeFromText();
        scrollX = clampScrollX(scrollX);
        caretLineHint = getVisualLineForIndex(caretPosition);
        ensureCaretVisible();
        if (changed) {
            dispatchEvent(EventType.CHANGE);
        }
    }


    /**
     * Returns whether lines wrap at the field width.
     *
     * @return {@code true} when visual lines wrap at the available width.
     */
    public boolean isWordWrap() {
        return wordWrap;
    }


    /**
     * Enables or disables wrapping at the available field width.
     *
     * @param wordWrap whether visual lines wrap at the available content width.
     */
    public void setWordWrap(boolean wordWrap) {
        if (this.wordWrap == wordWrap) {
            return;
        }
        this.wordWrap = wordWrap;
        rebuildLines();
        updateSizeFromText();
        caretLineHint = getVisualLineForIndex(caretPosition);
        ensureCaretVisible();
    }

    /**
     * Scrolls a multiline field to its last visible line.
     */
    public void scrollToBottom() {
        setFirstLineShowing(getMaxFirstLineShowing());
        notifyScrollChanged();
    }

    /**
     * Scrolls the field until the caret is visible.
     */
    public void scrollToCaret() {
        ensureCaretVisible();
        notifyScrollChanged();
    }


    /**
     * Returns the vertical scroll offset in Scene2D units.
     *
     * @return the vertical scroll offset in Scene2D units.
     */
    public float getScrollY() {
        return scrollY;
    }

    /**
     * Returns the horizontal scroll offset in Scene2D units.
     *
     * @return the horizontal scroll offset in Scene2D units.
     */
    public float getScrollX() {
        return scrollX;
    }

    /**
     * Sets the vertical scroll position in Scene2D units.
     *
     * @param scrollY the vertical scroll offset in Scene2D units.
     */
    public void setScrollY(float scrollY) {
        setFirstLineShowing(getLineIndexAtScrollOffset(scrollY));
        notifyScrollChanged();
    }


    /**
     * Sets the horizontal scroll position in Scene2D units.
     *
     * @param scrollX the horizontal scroll offset in Scene2D units.
     */
    public void setScrollX(float scrollX) {
        this.scrollX = clampScrollX(scrollX);
        notifyScrollChanged();
    }


    /**
     * Returns the horizontal scroll position as a line-independent scroll unit.
     *
     * @return the horizontal scroll offset rounded to whole Scene2D units.
     */
    public int getScrollH() {
        return Math.round(scrollX);
    }

    /**
     * Sets the horizontal scroll offset in whole Scene2D units.
     *
     * @param scrollH the horizontal scroll offset in whole Scene2D units.
     */
    public void setScrollH(int scrollH) {
        setScrollX(scrollH);
    }


    /**
     * Returns the first visible visual-line index.
     *
     * @return the one-based first visible visual-line number.
     */
    public int getScrollV() {
        return Math.min(Math.max(1, lines.size()), firstLineShowing + 1);
    }

    /**
     * Sets the first visible visual line using a one-based line number.
     *
     * @param scrollV the one-based number of the first visible visual line.
     */
    public void setScrollV(int scrollV) {
        setFirstLineShowing(scrollV - 1);
        notifyScrollChanged();
    }


    /**
     * Returns the maximum horizontal scroll position.
     *
     * @return the maximum horizontal scroll offset.
     */
    public int getMaxScrollH() {
        float available = Math.max(1f, getWidth() - 8f);
        if (!lines.isEmpty()) available = Math.max(1f, getWidth() - getLineLeft(lines.get(0)) - 4f - getLineRightMargin(lines.get(0)));
        return (int)Math.ceil(Math.max(0f, getMaximumLineWidth() - available));
    }


    /**
     * Returns the greatest one-based first-visible line number.
     *
     * @return the maximum one-based first visible visual-line number.
     */
    public int getMaxScrollV() {
        return getMaxFirstLineShowing() + 1;
    }


    /**
     * Returns the one-based number of the last visible visual line.
     *
     * @return the one-based last visible visual-line number.
     */
    public int getBottomScrollV() {
        if (lines.isEmpty()) return 1;
        return Math.min(getNumLines(), firstLineShowing + getVisibleLineCount(firstLineShowing));
    }


    /**
     * Returns the number of visual lines after wrapping.
     *
     * @return the number of visual lines after wrapping.
     */
    public int getNumLines() {
        return lines.size();
    }


    /**
     * Returns the measured width of the document content.
     *
     * @return the measured width of the document content.
     */
    public float getTextWidth() {
        return getMaximumLineWidth();
    }


    /**
     * Returns the measured height of the document content.
     *
     * @return the measured height of the document content.
     */
    public float getTextHeight() {
        return text.isEmpty() ? 0f : getTotalLinesHeight();
    }

    private float getMaximumLineWidth() {
        if (maximumLineWidthDirty) {
            float maximum = 0f;
            for (VisualLine line : lines) maximum = Math.max(maximum, line.textWidth);
            maximumLineWidth = maximum;
            maximumLineWidthDirty = false;
        }
        return maximumLineWidth;
    }

    private float clampScrollX(float value) {
        if (multiline && wordWrap) {
            return 0f;
        }
        if (lines.isEmpty()) {
            return 0f;
        }
        VisualLine line = lines.get(0);
        float available = Math.max(1f, getWidth() - getLineLeft(line) - 4f - getLineRightMargin(line));
        float textWidth = getLineTextWidth(line);
        if (textWidth <= available) {
            return 0f;
        }
        return Math.max(0f, Math.min(value, textWidth - available));
    }


    /**
     * Sets the maximum document length. Zero prevents input; use {@link Integer#MAX_VALUE} for no practical limit.
     *
     * @param maxLength the maximum document length in UTF-16 code units. Use {@link Integer#MAX_VALUE} for no practical limit.
     */
    public void setMaxLength(int maxLength) {
        if (maxLength < 0) {
            throw new IllegalArgumentException("Max length cannot be negative: " + maxLength);
        }

        this.maxLength = maxLength;
    }


    /**
     * Returns the maximum allowed document length in UTF-16 code units.
     *
     * @return the maximum document length in UTF-16 code units.
     */
    public int getMaxLength() {
        return maxLength;
    }


    /**
     * Sets whether the field accepts edits or only displays text.
     *
     * @param type the field mode.
     */
    public void setType(TextFieldType type) {
        this.type = Objects.requireNonNull(type, "text field type");
        setEditable(type == TextFieldType.INPUT);
    }

    /**
     * Returns whether the field is editable or display-only.
     *
     * @return the current field mode.
     */
    public TextFieldType getType() {
        return type;
    }

    /**
     * Sets whether keyboard and editing commands can change the document.
     *
     * @param editable whether the user can edit the document.
     */
    public void setEditable(boolean editable) {
        this.editable = editable;
        type = editable ? TextFieldType.INPUT : TextFieldType.STATIC;
        if (!editable) {
            resetKeyRepeat();
            breakHistoryMerge();
        }
    }

    /**
     * Returns whether keyboard input can change the document.
     *
     * @return {@code true} when user input can modify the document.
     */
    public boolean isEditable() {
        return editable;
    }

    /**
     * Enables left-aligned automatic sizing, or disables it.
     *
     * @param autoSize whether automatic sizing is enabled.
     */
    public void setAutoSize(boolean autoSize) {
        setAutoSizeMode(autoSize ? AutoSizeMode.LEFT : AutoSizeMode.NONE);
    }

    /**
     * Sets the automatic sizing mode.
     *
     * @param mode the automatic sizing mode.
     */
    public void setAutoSize(AutoSizeMode mode) {
        setAutoSizeMode(mode);
    }

    /**
     * Sets how the field adjusts its size to fit the document.
     *
     * @param mode the automatic sizing mode.
     */
    public void setAutoSizeMode(AutoSizeMode mode) {
        AutoSizeMode next = Objects.requireNonNull(mode, "auto size mode");
        if (autoSizeMode == next) return;
        autoSizeMode = next;
        if (autoSizeMode != AutoSizeMode.NONE) {
            updateSizeFromText();
            ensureCaretVisible();
        }
        invalidateHierarchy();
    }

    /**
     * Returns the current automatic sizing mode.
     *
     * @return the current automatic sizing mode.
     */
    public AutoSizeMode getAutoSizeMode() {
        return autoSizeMode;
    }

    /**
     * Returns whether automatic sizing is enabled.
     *
     * @return {@code true} when automatic sizing is enabled.
     */
    public boolean isAutoSize() {
        return autoSizeMode != AutoSizeMode.NONE;
    }

    /**
     * Returns whether automatic sizing is enabled.
     *
     * @return {@code true} when automatic sizing is enabled.
     */
    public boolean getAutoSize() {
        return isAutoSize();
    }

    /**
     * Enables or disables rich HTML clipboard handling.
     *
     * @param useRichTextClipboard whether HTML is read from and written to the clipboard in addition to plain text.
     */
    public void setUseRichTextClipboard(boolean useRichTextClipboard) {
        this.useRichTextClipboard = useRichTextClipboard;
    }

    /**
     * Returns whether rich HTML clipboard transfer is enabled.
     *
     * @return {@code true} when rich HTML clipboard transfer is enabled.
     */
    public boolean isUseRichTextClipboard() {
        return useRichTextClipboard;
    }

    /**
     * Sets the application-provided adapter used for rich clipboard reads and writes.
     *
     * @param adapter the clipboard adapter, or {@code null} to use the platform clipboard.
     */
    public void setRichTextClipboardAdapter(RichTextClipboardAdapter adapter) {
        richTextClipboardAdapter = adapter;
    }

    /**
     * Returns the clipboard adapter, or {@code null} when the platform clipboard is used.
     *
     * @return the current adapter, or {@code null} when the platform clipboard is used.
     */
    public RichTextClipboardAdapter getRichTextClipboardAdapter() {
        return richTextClipboardAdapter;
    }


    /**
     * Controls whether the user can select text with the mouse or keyboard.
     *
     * @param selectable whether the user can select text.
     */
    public void setSelectable(boolean selectable) {
        if (this.selectable == selectable) {
            return;
        }

        this.selectable = selectable;
        if (!selectable && hasSelection()) {
            selectionAnchor = caretPosition;
            notifySelectionChanged();
        }
        breakHistoryMerge();
    }


    /**
     * Returns whether users can select text with the mouse or keyboard.
     *
     * @return {@code true} when text selection is enabled.
     */
    public boolean isSelectable() {
        return selectable;
    }


    /**
     * Sets the allowed or excluded code-point ranges for user input.
     *
     * @param restrict the character restriction expression, or {@code null} to accept all characters.
     */
    public void setRestrict(String restrict) {
        this.restrict = restrict;
    }

    /**
     * Returns the character restriction expression.
     *
     * @return the restriction expression, or {@code null} when no restriction is configured.
     */
    public String getRestrict() {
        return restrict;
    }


    /**
     * Keeps the selection highlight visible while the field is not focused.
     *
     * @param alwaysShowSelection whether the selection remains visible while the field is unfocused.
     */
    public void setAlwaysShowSelection(boolean alwaysShowSelection) {
        this.alwaysShowSelection = alwaysShowSelection;
    }


    /**
     * Returns whether selection remains visible while the field is unfocused.
     *
     * @return {@code true} when selection remains visible without focus.
     */
    public boolean isAlwaysShowSelection() {
        return alwaysShowSelection;
    }


    /**
     * Enables or disables double-click word selection.
     *
     * @param doubleClickEnabled whether a double-click selects a word.
     */
    public void setDoubleClickEnabled(boolean doubleClickEnabled) {
        this.doubleClickEnabled = doubleClickEnabled;
    }

    /**
     * Returns whether double-click word selection is enabled.
     *
     * @return {@code true} when double-click selects a word.
     */
    public boolean isDoubleClickEnabled() {
        return doubleClickEnabled;
    }


    /**
     * Enables or disables mouse-wheel scrolling in multiline fields.
     *
     * @param mouseWheelEnabled whether the mouse wheel scrolls multiline content.
     */
    public void setMouseWheelEnabled(boolean mouseWheelEnabled) {
        this.mouseWheelEnabled = mouseWheelEnabled;
    }

    /**
     * Returns whether the mouse wheel scrolls multiline content.
     *
     * @return {@code true} when the mouse wheel scrolls multiline content.
     */
    public boolean isMouseWheelEnabled() {
        return mouseWheelEnabled;
    }


    /**
     * Sets whether this field participates in Tab-key focus traversal.
     *
     * @param tabEnabled whether this field participates in Tab-key focus traversal.
     */
    public void setTabEnabled(boolean tabEnabled) {
        this.tabEnabled = tabEnabled;
    }


    /**
     * Returns whether this field can receive focus through Tab-key traversal.
     *
     * @return {@code true} when Tab traversal can focus this field.
     */
    public boolean isTabEnabled() {
        return tabEnabled;
    }


    /**
     * Sets the focus order. Non-negative indices come first; {@code -1} keeps scene graph order.
     *
     * @param tabIndex the focus traversal order. Use {@code -1} to retain scene graph order.
     */
    public void setTabIndex(int tabIndex) {
        if (tabIndex < -1) {
            throw new IllegalArgumentException("Tab index must be -1 or greater: " + tabIndex);
        }
        this.tabIndex = tabIndex;
    }


    /**
     * Returns the field order used by Tab navigation.
     *
     * @return the focus traversal index, or {@code -1} when scene graph order is used.
     */
    public int getTabIndex() {
        return tabIndex;
    }

    /**
     * Adds copies of the supplied built-in filters. The caller retains the originals.
     *
     * @param filters the filters to copy into this field. The supplied instances remain owned by the caller.
     */
    public void addFilters(TextFilter... filters) {
        if (filters != null) {
            effects.addFilters(filters);
        }
    }

    /**
     * Adds copies of the filters in a libGDX array.
     *
     * @param filters the filters to copy into this field. The supplied instances remain owned by the caller.
     */
    public void addFilters(Array<TextFilter> filters) {
        if (filters != null) {
            effects.addFilters(filters.toArray());
        }
    }

    /**
     * Adds filters from an array and from additional individual arguments.
     *
     * @param filters the filters to copy into this field. The supplied instances remain owned by the caller.
     * @param additionalFilters additional filters to copy into this field.
     */
    public void addFilters(Array<TextFilter> filters, TextFilter... additionalFilters) {
        addFilters(filters);
        addFilters(additionalFilters);
    }

    /**
     * Adds copies of the filters contained in each supplied array.
     *
     * @param filterArrays the arrays containing filters to copy.
     */
    @SafeVarargs
    public final void addFilters(Array<TextFilter>... filterArrays) {
        if (filterArrays != null) {
            for (Array<TextFilter> filters : filterArrays) {
                addFilters(filters);
            }
        }
    }

    /**
     * Sets the single listener interface for the field's common events.
     *
     * @param listener the listener to register, or {@code null} to remove the current listener.
     */
    public void setTextFieldListener(TextFieldListener listener) {
        this.listener = listener;
    }

    /**
     * Returns the current event listener, or {@code null}.
     *
     * @return the registered listener, or {@code null} when none is set.
     */
    public TextFieldListener getTextFieldListener() {
        return listener;
    }


    /**
     * Registers a listener for one event type. The same listener is not added twice.
     *
     * @param type the event type to observe.
     * @param listener the listener to register.
     */
    public void addEventListener(EventType type, EventListener listener) {
        Objects.requireNonNull(type, "event type");
        Objects.requireNonNull(listener, "event listener");
        List<EventListener> listeners = eventListeners.computeIfAbsent(type, key -> new ArrayList<>());
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    /**
     * Removes a previously registered listener.
     *
     * @param type the event type from which the listener should be removed.
     * @param listener the listener to remove.
     */
    public void removeEventListener(EventType type, EventListener listener) {
        List<EventListener> listeners = eventListeners.get(type);
        if (listeners == null) {
            return;
        }

        listeners.remove(listener);
        if (listeners.isEmpty()) {
            eventListeners.remove(type);
        }
    }

    /**
     * Removes every listener registered for the given event type.
     *
     * @param type the event type whose listeners should be removed.
     */
    public void removeAllEventListeners(EventType type) {
        eventListeners.remove(type);
    }


    /**
     * Returns whether the field masks its displayed characters.
     *
     * @return {@code true} when displayed characters are masked.
     */
    public boolean isPassword() {
        return password;
    }


    /**
     * Masks displayed characters while retaining the original document text.
     *
     * @param password whether the field masks displayed characters. The underlying text remains unchanged.
     */
    public void setPassword(boolean password) {
        if (this.password != password) {
            this.password = password;
            updateDisplayText();
            htmlContent.setPassword(password);
            htmlImageLayoutDirty = true;
            updateMetrics();
            ensureCaretVisible();
        }
    }


    /**
     * Sets the format inherited by text that has no explicit range formatting.
     *
     * @param format the default format copied for text without explicit range formatting.
     */
    public void setDefaultTextFormat(TextFormat format) {
        TextFormat nextFormat = Objects.requireNonNull(format, "format").copy();
        validateFormatFont(nextFormat);
        defaultTextFormat = nextFormat;
        updateMetrics();
        ensureCaretVisible();
    }

    /**
     * Applies a format to the entire document.
     *
     * @param format the format to apply.
     */
    public void setTextFormat(TextFormat format) {
        setTextFormat(format, 0, text.length());
    }

    /**
     * Applies formatting to the half-open UTF-16 range {@code [beginIndex, endIndex)}.
     *
     * @param format the format to apply.
     * @param beginIndex the inclusive start offset, in UTF-16 code units.
     * @param endIndex the exclusive end offset, in UTF-16 code units.
     */
    public void setTextFormat(TextFormat format, int beginIndex, int endIndex) {
        Objects.requireNonNull(format, "format");
        validateFormatFont(format);
        int start = clamp(beginIndex, 0, text.length());
        int end = clamp(endIndex, start, text.length());
        if (start == end) {
            start = GraphemeSegmenter.snapNearest(text, start);
            end = start;
        } else {
            start = GraphemeSegmenter.snap(text, start, false);
            end = GraphemeSegmenter.snap(text, end, true);
        }
        textFormats.apply(start, end, format);
        htmlContent.invalidateSource();
        updateMetrics();
        ensureCaretVisible();
    }

    /**
     * Returns the common format for the whole document, or null when values differ.
     *
     * @return the common format, or {@code null} when the range has mixed formatting.
     */
    public TextFormat getTextFormat() {
        return getTextFormat(0, text.length());
    }

    /**
     * Returns the link URL at a document offset, or {@code null}.
     *
     * @param index the UTF-16 document offset to inspect.
     * @return the link URL at the offset, or {@code null}.
     */
    public String getLinkAt(int index) {
        if (index < 0 || index >= text.length()) return null;
        return resolveFormat(index).getUrl();
    }

    /**
     * Returns the target attribute of the link at a document offset.
     *
     * @param index the UTF-16 document offset to inspect.
     * @return the link target at the offset, or {@code null}.
     */
    public String getLinkTargetAt(int index) {
        if (index < 0 || index >= text.length()) return null;
        return resolveFormat(index).getTarget();
    }

    /**
     * Returns the current document as HTML.
     *
     * @return the HTML representation of the clipboard content.
     */
    public String getHtmlText() {
        return htmlContent.getHtmlText(text.toString(), textFormats, defaultTextFormat);
    }

    /**
     * Returns whether repeated HTML whitespace is collapsed.
     *
     * @return {@code true} when repeated HTML whitespace is collapsed.
     */
    public boolean isCondenseWhite() {
        return htmlContent.isCondenseWhite();
    }

    /**
     * Controls whether repeated whitespace in parsed HTML is collapsed.
     *
     * @param condenseWhite whether repeated whitespace in parsed HTML is collapsed.
     */
    public void setCondenseWhite(boolean condenseWhite) {
        htmlContent.setCondenseWhite(condenseWhite);
    }

    /**
     * Returns whether HTML block elements insert paragraph breaks.
     *
     * @return {@code true} when HTML block elements insert paragraph breaks.
     */
    public boolean isHtmlParagraphBehavior() {
        return htmlContent.isParagraphBehavior();
    }

    /**
     * Controls whether HTML block elements contribute paragraph breaks.
     *
     * @param htmlParagraphBehavior whether HTML block elements contribute paragraph breaks.
     */
    public void setHtmlParagraphBehavior(boolean htmlParagraphBehavior) {
        htmlContent.setParagraphBehavior(htmlParagraphBehavior);
    }

    /**
     * Returns the common format for the half-open range, or {@code null} when values differ.
     *
     * @param beginIndex the inclusive start offset, in UTF-16 code units.
     * @param endIndex the exclusive end offset, in UTF-16 code units.
     * @return the common format, or {@code null} when the range has mixed formatting.
     */
    public TextFormat getTextFormat(int beginIndex, int endIndex) {
        int start = clamp(beginIndex, 0, text.length());
        int end = clamp(endIndex, start, text.length());
        return textFormats.getFormat(start, end);
    }

    private void validateFormatFont(TextFormat format) {
        String fontKey = format.getFont();
        if (fontKey == null) return;
        FontManager.FontFace face = fonts.getFont(fontKey);
        Float size = format.getSize();
        if (size != null) fonts.getFont(face, size);
    }

    private TextFormat getFormatAtInsertion(int index) {
        if (index > 0) return textFormats.getFormatAt(index - 1);
        if (index < text.length()) return textFormats.getFormatAt(index);
        return new TextFormat();
    }

    private TextFormat getCaretFormat() {
        TextFormat format = tempTextFormat.set(defaultTextFormat);
        if (!text.isEmpty()) {
            int index = caretPosition > 0 ? GraphemeSegmenter.previous(text, caretPosition) : caretPosition;
            textFormats.mergeWithFormatAt(format, clamp(index, 0, text.length() - 1));
        }
        return format;
    }

    private TextFormat resolveFormat(int index) {
        TextFormat format = resolveBaseFormat(index);
        int stateIndex = activeLinkIndex >= 0 && sameLink(index, activeLinkIndex) ? activeLinkIndex
            : hoveredLinkIndex >= 0 && sameLink(index, hoveredLinkIndex) ? hoveredLinkIndex : -1;
        if (stateIndex >= 0) {
            format.merge(stateIndex == activeLinkIndex
                ? htmlContent.getActiveFormatAt(index) : htmlContent.getHoverFormatAt(index));
        }
        return format;
    }

    private TextFormat resolveBaseFormat(int index) {
        TextFormat format = tempTextFormat.set(defaultTextFormat);
        textFormats.mergeWithFormatAt(format, index);
        return format;
    }

    private boolean sameLink(int firstIndex, int secondIndex) {
        if (firstIndex < 0 || firstIndex >= text.length() || secondIndex < 0 || secondIndex >= text.length()) return false;
        TextFormat first = resolveBaseFormat(firstIndex);
        TextFormat second = resolveBaseFormat(secondIndex);
        return first.getUrl() != null && first.getUrl().equals(second.getUrl())
            && Objects.equals(first.getTarget(), second.getTarget());
    }

    private boolean updateHoveredLink(float x, float y) {
        int position = getTextIndexAt(x, y);
        int next = getLinkAt(position) == null ? -1 : position;
        if (hoveredLinkIndex == next || hoveredLinkIndex >= 0 && next >= 0 && sameLink(hoveredLinkIndex, next)) return false;
        hoveredLinkIndex = next;
        updateLinkCursor(next >= 0);
        if (htmlContent.hasHoverFormats()) {
            updateMetrics();
            return true;
        }
        return false;
    }

    private void updateLinkCursor(boolean link) {
        if (Gdx.graphics != null) {
            Gdx.graphics.setSystemCursor(link ? Cursor.SystemCursor.Hand : Cursor.SystemCursor.Arrow);
        }
    }

    private void updateActiveLink(float x, float y) {
        if (!htmlContent.hasActiveFormats()) return;
        int position = getTextIndexAt(x, y);
        int next = getLinkAt(position) == null ? -1 : position;
        if (activeLinkIndex == next || activeLinkIndex >= 0 && next >= 0 && sameLink(activeLinkIndex, next)) return;
        activeLinkIndex = next;
        updateMetrics();
    }


    /**
     * Sets the base font used by text without an explicit font range.
     *
     * @param font the registered font face to use.
     */
    public void setFont(FontManager.FontFace font) {
        FontManager.FontFace nextFont = Objects.requireNonNull(font, "font");
        fonts.getFont(nextFont, fontSize);
        this.font = nextFont;
        updateMetrics();
        ensureCaretVisible();
    }

    /**
     * Sets the base font by its registered key.
     *
     * @param key the key of a font registered with {@link FontManager}.
     */
    public void setFont(String key) {
        setFont(fonts.getFont(key));
    }

    /**
     * Returns the default typeface used by this field.
     *
     * @return the registered font face used by this field.
     */
    public FontManager.FontFace getFont() {
        return font;
    }

    /**
     * Returns the registered key of the field typeface.
     *
     * @return the registered font key.
     */
    public String getFontKey() {
        return font.getKey();
    }

    /**
     * Returns the default font size in logical units.
     *
     * @return the default font size in logical units.
     */
    public float getFontSize() {
        return fontSize;
    }

    /**
     * Sets the base font size in Scene2D units.
     *
     * @param fontSize the default font size in logical units. It must be positive and finite.
     */
    public void setFontSize(float fontSize) {
        if (!(fontSize > 0f) || !Float.isFinite(fontSize)) {
            throw new IllegalArgumentException("Font size must be a positive finite number: " + fontSize);
        }
        fonts.getFont(font, fontSize);
        this.fontSize = fontSize;
        updateMetrics();
        ensureCaretVisible();
    }

    /**
     * Sets the base text color.
     *
     * @param color the default text color.
     */
    public void setFontColor(Color color) {
        fontColor.set(Objects.requireNonNull(color, "font color"));
    }


    /**
     * Returns a copy of the default text color.
     *
     * @return a copy of the default text color.
     */
    public Color getFontColor() {
        return new Color(fontColor);
    }

    /** Sets the hint shown while this field has no text. The hint is not part of the field value. */
    public void setPlaceholder(String placeholder) {
        this.placeholder = placeholder == null ? "" : placeholder;
    }

    /** Returns the hint shown while this field has no text. */
    public String getPlaceholder() {
        return placeholder;
    }

    /** Sets the placeholder color. */
    public void setPlaceholderColor(Color color) {
        placeholderColor.set(Objects.requireNonNull(color, "placeholder color"));
    }

    /** Returns a copy of the placeholder color. */
    public Color getPlaceholderColor() {
        return new Color(placeholderColor);
    }


    /**
     * Enables or disables the field background.
     *
     * @param background whether the field background is drawn.
     */
    public void setBackground(boolean background) {
        this.background = background;
    }


    /**
     * Returns whether the field background is drawn.
     *
     * @return {@code true} when the field background is drawn.
     */
    public boolean isBackground() {
        return background;
    }


    /**
     * Sets the background color.
     *
     * @param color the background color.
     */
    public void setBackgroundColor(Color color) {
        backgroundColor.set(Objects.requireNonNull(color, "background color"));
    }


    /**
     * Returns a copy of the background color.
     *
     * @return a copy of the background color.
     */
    public Color getBackgroundColor() {
        return new Color(backgroundColor);
    }


    /**
     * Sets a background region. The field does not own or dispose its texture.
     *
     * @param texture the background region. Its texture remains owned by the caller.
     */
    public void setBackgroundTexture(TextureRegion texture) {
        backgroundTexture = texture;
    }

    /**
     * Returns the background texture region, or {@code null}.
     *
     * @return the borrowed background region, or {@code null} when none is set.
     */
    public TextureRegion getBackgroundTexture() {
        return backgroundTexture;
    }


    /**
     * Sets the border color.
     *
     * @param color the border color.
     */
    public void setBorderColor(Color color) {
        borderColor.set(Objects.requireNonNull(color, "border color"));
    }

    /**
     * Returns a copy of the border color.
     *
     * @return a copy of the border color.
     */
    public Color getBorderColor() {
        return new Color(borderColor);
    }

    /**
     * Enables or disables the border.
     *
     * @param border whether the field border is drawn.
     */
    public void setBorder(boolean border) {
        this.border = border;
    }


    /**
     * Returns whether the border is drawn.
     *
     * @return {@code true} when the field border is drawn.
     */
    public boolean isBorder() {
        return border;
    }


    /**
     * Sets the border width in logical units.
     *
     * @param width the border width in logical units. It must be finite and non-negative.
     */
    public void setBorderWidth(float width) {
        if (!Float.isFinite(width) || width < 0f) {
            throw new IllegalArgumentException("Border width must be a finite non-negative number: " + width);
        }
        borderWidth = width;
    }

    /**
     * Returns the border width in logical units.
     *
     * @return the border width in logical units.
     */
    public float getBorderWidth() {
        return borderWidth;
    }


    /**
     * Sets the default bold style.
     *
     * @param bold whether the default text is bold.
     */
    public void setFontBold(boolean bold) {
        this.bold = bold;
        updateMetrics();
        ensureCaretVisible();
    }

    /**
     * Sets the default underline style.
     *
     * @param underline whether the default text is underlined.
     */
    public void setFontUnderline(boolean underline) {
        this.underline = underline;
    }

    /**
     * Returns whether the default text format is bold.
     *
     * @return {@code true} when the default text is bold.
     */
    public boolean isFontBold() {
        return bold;
    }

    /**
     * Returns whether the default text format is underlined.
     *
     * @return {@code true} when the default text is underlined.
     */
    public boolean isFontUnderline() {
        return underline;
    }

    /**
     * Sets the default strikethrough style.
     *
     * @param strikethrough whether the default text is struck through.
     */
    public void setFontStrikethrough(boolean strikethrough) {
        this.strikethrough = strikethrough;
    }

    /**
     * Returns whether the default text format is struck through.
     *
     * @return {@code true} when the default text is struck through.
     */
    public boolean isFontStrikethrough() {
        return strikethrough;
    }


    /**
     * Returns the lower UTF-16 bound of the current selection.
     *
     * @return the lower UTF-16 selection bound.
     */
    public int getSelectionStart() {
        return Math.min(caretPosition, selectionAnchor);
    }

    /**
     * Returns the upper UTF-16 bound of the current selection.
     *
     * @return the upper UTF-16 selection bound.
     */
    public int getSelectionEnd() {
        return Math.max(caretPosition, selectionAnchor);
    }

    /**
     * Returns whether the document currently has a selection.
     *
     * @return {@code true} when the document has a non-empty selection.
     */
    public boolean hasSelection() {
        return caretPosition != selectionAnchor;
    }

    /**
     * Selects the entire document.
     */
    public void selectAll() {
        if (!selectable || dispatchEvent(EventType.SELECT_ALL).isDefaultPrevented()) {
            return;
        }

        selectionAnchor = 0;
        caretPosition = text.length();
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        ensureCaretVisible();
        notifySelectionChanged();
    }

    /**
     * Requests keyboard focus for this field.
     */
    public void focus() {
        focusRequested = true;
        Stage stage = getStage();

        if (stage != null) {
            stage.setKeyboardFocus(this);
            updateFocusState();
            if (isFocused()) {
                focusRequested = false;
            }
        }
    }

    /**
     * Releases keyboard focus when this field currently owns it.
     */
    public void unfocus() {
        focusRequested = false;
        Stage stage = getStage();

        if (stage != null && stage.getKeyboardFocus() == this) {
            stage.setKeyboardFocus(null);
            updateFocusState();
        }
    }


    /**
     * Returns whether this field currently has keyboard focus.
     *
     * @return {@code true} when this field currently owns keyboard focus.
     */
    public boolean isFocused() {
        Stage stage = getStage();
        return stage != null && stage.getKeyboardFocus() == this;
    }

    private boolean isShortcutModifierPressed() {
        return controlLeftDown || controlRightDown || commandDown;
    }

    private void updateModifierState(int keycode, boolean pressed) {
        switch (keycode) {
            case Input.Keys.CONTROL_LEFT:
                controlLeftDown = pressed;
                break;
            case Input.Keys.CONTROL_RIGHT:
                controlRightDown = pressed;
                break;
            case Input.Keys.SYM:
                commandDown = pressed;
                break;
            case Input.Keys.ALT_LEFT:
                altLeftDown = pressed;
                break;
            case Input.Keys.ALT_RIGHT:
                altRightDown = pressed;
                break;
        }
    }

    private void resetModifierState() {
        controlLeftDown = false;
        controlRightDown = false;
        commandDown = false;
        altLeftDown = false;
        altRightDown = false;
    }

    private void synchronizeModifierState() {
        if (!Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)) controlLeftDown = false;
        if (!Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)) controlRightDown = false;
        if (!Gdx.input.isKeyPressed(Input.Keys.SYM)) commandDown = false;
        if (!Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)) altLeftDown = false;
        if (!Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT)) altRightDown = false;
    }

    private boolean isShiftPressed() {
        return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
            || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
    }

    private boolean isAltPressed() {
        return altLeftDown || altRightDown;
    }

    private void moveCaret(int position, boolean extendSelection) {
        extendSelection = extendSelection && selectable;
        caretPosition = GraphemeSegmenter.snapNearest(text, clamp(position, 0, text.length()));
        caretLineHint = getVisualLineForIndex(caretPosition);

        if (!extendSelection) {
            selectionAnchor = caretPosition;
        }

        preferredCaretX = -1f;
        ensureCaretVisible();
        notifySelectionChanged();
    }

    private void replaceSelection(String value) {
        replaceSelection(value, EditType.OTHER);
    }

    private void replaceSelection(String value, EditType editType) {
        replaceRangeInternal(getSelectionStart(), getSelectionEnd(), value, editType);
    }

    /**
     * Moves the caret to a UTF-16 offset, snapping to a grapheme boundary.
     *
     * @param position the requested UTF-16 document offset. The value is clamped and snapped to a grapheme boundary.
     */
    public void setCaretPosition(int position) {
        caretPosition = GraphemeSegmenter.snapNearest(text, clamp(position, 0, text.length()));
        selectionAnchor = caretPosition;
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        breakHistoryMerge();
        resetCursorBlink();
        ensureCaretVisible();
        notifySelectionChanged();
    }

    /**
     * Selects the half-open UTF-16 range {@code [start, end)}.
     *
     * @param start the first UTF-16 selection endpoint.
     * @param end the second UTF-16 selection endpoint.
     */
    public void setSelection(int start, int end) {
        int safeStart = clamp(start, 0, text.length());
        int safeEnd = clamp(end, 0, text.length());

        if (!selectable) {
            setCaretPosition(safeEnd);
            return;
        }

        if (safeStart == safeEnd) {
            safeStart = GraphemeSegmenter.snapNearest(text, safeStart);
            safeEnd = safeStart;
        } else if (safeStart < safeEnd) {
            safeStart = GraphemeSegmenter.snap(text, safeStart, false);
            safeEnd = GraphemeSegmenter.snap(text, safeEnd, true);
        } else {
            int lower = GraphemeSegmenter.snap(text, safeEnd, false);
            int upper = GraphemeSegmenter.snap(text, safeStart, true);
            safeStart = upper;
            safeEnd = lower;
        }

        selectionAnchor = safeStart;
        caretPosition = safeEnd;
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        breakHistoryMerge();
        resetCursorBlink();
        ensureCaretVisible();
        notifySelectionChanged();
    }

    /**
     * Selects the half-open UTF-16 range {@code [start, end)}.
     *
     * @param start the first UTF-16 selection endpoint.
     * @param end the second UTF-16 selection endpoint.
     */
    public void selectRange(int start, int end) {
        setSelection(start, end);
    }

    /**
     * Collapses the current selection at the caret.
     */
    public void clearSelection() {
        if (!hasSelection()) {
            return;
        }

        selectionAnchor = caretPosition;
        breakHistoryMerge();
        notifySelectionChanged();
    }

    /**
     * Replaces the half-open UTF-16 range {@code [start, end)}.
     *
     * @param start the inclusive start offset, in UTF-16 code units.
     * @param end the exclusive end offset, in UTF-16 code units.
     * @param value the replacement text.
     */
    public void replaceRange(int start, int end, String value) {
        start = clamp(start, 0, text.length());
        end = clamp(end, start, text.length());
        if (start == end) {
            start = GraphemeSegmenter.snapNearest(text, start);
            end = start;
        } else {
            start = GraphemeSegmenter.snap(text, start, false);
            end = GraphemeSegmenter.snap(text, end, true);
        }
        replaceRangeInternal(start, end, value, EditType.OTHER);
    }

    private void replaceRangeInternal(int start, int end, String value, EditType editType) {
        pendingHighSurrogate = 0;
        start = clamp(start, 0, text.length());
        end = clamp(end, start, text.length());
        if (start == end) {
            start = GraphemeSegmenter.snapNearest(text, start);
            end = start;
        } else {
            start = GraphemeSegmenter.snap(text, start, false);
            end = GraphemeSegmenter.snap(text, end, true);
        }
        if (!multiline) value = value.replace('\r', ' ').replace('\n', ' ');
        else value = value.replace("\r\n", "\n").replace('\r', '\n');
        int available = Math.max(0, maxLength - (text.length() - (end - start)));
        if (value.length() > available) {
            int safeEnd = GraphemeSegmenter.snap(value, available, false);
            value = value.substring(0, safeEnd);
        }
        int targetCaret = snapCaretAroundEdit(text, start, end, value, start + value.length());
        boolean changed = start != end || !value.isEmpty();
        if (changed && start != end && value.length() == end - start) {
            changed = !text.regionMatches(start, value, 0, value.length());
        }
        if (changed) {
            long now = System.currentTimeMillis();
            boolean merge = canMergeEdit(editType, start, end, value, now);
            if (!merge) {
                EditState undoState = captureEditState();
                undoState.setChange(start, end, start + value.length());
                addUndoState(undoState);
            } else {
                extendUndoChange(editType, start, end, value.length());
            }
            clearHtmlState();
            updateHtmlImagesForEdit(start, end, value.length());
            htmlContent.pruneImageResources();
            redoHistory.clear();
            TextBuffer oldText = text.copy();
            TextBuffer oldDisplayText = password ? displayText.copy() : oldText;
            int oldParagraphStart = getParagraphStart(start);
            int oldRegionEnd = getParagraphEnd(end);
            TextFormat insertionFormat = getFormatAtInsertion(start);
            textFormats.replace(start, end, value.length(), insertionFormat);
            String displayInserted = password ? maskText(value) : value;
            text.replace(start, end, value);
            if (password) displayText.replace(start, end, displayInserted);
            else displayText = text;
            updateTextIncremental(oldText, oldDisplayText, start, end, value, oldParagraphStart, oldRegionEnd);
            lastEditType = editType;
            lastEditCaret = targetCaret;
            lastEditTime = now;
        } else {
            breakHistoryMerge();
        }
        caretPosition = targetCaret;
        selectionAnchor = caretPosition;
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        resetCursorBlink();
        ensureCaretVisible();
        if (changed) dispatchEvent(EventType.CHANGE);
        notifySelectionChanged();
    }

    private int snapCaretAroundEdit(CharSequence oldText, int start, int end, String inserted, int targetCaret) {
        int contextStart = start > 0 ? GraphemeSegmenter.previous(oldText, start) : 0;
        int oldContextEnd = end < oldText.length() ? GraphemeSegmenter.next(oldText, end) : end;
        String context = oldText.subSequence(contextStart, start).toString() + inserted
            + oldText.subSequence(end, oldContextEnd).toString();
        return contextStart + GraphemeSegmenter.snap(context, targetCaret - contextStart, true);
    }

    private boolean replaceUserInput(String value, EditType editType) {
        if (!editable) {
            breakHistoryMerge();
            return false;
        }

        TextFieldEvent event = dispatchEvent(EventType.TEXT_INPUT, value);
        if (event.isDefaultPrevented()) {
            breakHistoryMerge();
            return false;
        }

        value = event.getInputText();
        if (multiline) {
            value = value.replace("\r\n", "\n").replace('\r', '\n');
        }
        value = filterRestrictedInput(value);
        if (value.isEmpty()) {
            breakHistoryMerge();
            return false;
        }

        replaceRangeInternal(getSelectionStart(), getSelectionEnd(), value, editType);
        return true;
    }

    private String filterRestrictedInput(String value) {
        if (restrict == null || value.isEmpty()) {
            return value;
        }

        StringBuilder result = new StringBuilder(value.length());
        for (int offset = 0; offset < value.length();) {
            int next = GraphemeSegmenter.next(value, offset);
            boolean allowed = true;
            for (int index = offset; index < next;) {
                int codePoint = value.codePointAt(index);
                if (!(multiline && codePoint == '\n') && !isAllowedByRestrict(codePoint)) {
                    allowed = false;
                    break;
                }
                index += Character.charCount(codePoint);
            }
            if (allowed) {
                result.append(value, offset, next);
            }
            offset = next;
        }
        return result.toString();
    }

    private boolean isAllowedByRestrict(int codePoint) {
        if (restrict == null) {
            return true;
        }

        boolean exclude = !restrict.isEmpty() && restrict.charAt(0) == '^';
        int index = exclude ? 1 : 0;
        boolean allowed = exclude;

        while (index < restrict.length()) {
            int current = restrict.codePointAt(index);
            int currentLength = Character.charCount(current);

            if (current == '^') {
                exclude = !exclude;
                index += currentLength;
                continue;
            }

            RestrictToken first = readRestrictToken(index);
            index = first.nextIndex;

            if (!first.escaped && index < restrict.length() && restrict.charAt(index) == '-' && index + 1 < restrict.length()) {
                RestrictToken last = readRestrictToken(index + 1);
                if (last.codePoint != '^' || last.escaped) {
                    int minimum = Math.min(first.codePoint, last.codePoint);
                    int maximum = Math.max(first.codePoint, last.codePoint);
                    if (codePoint >= minimum && codePoint <= maximum) {
                        allowed = !exclude;
                    }
                    index = last.nextIndex;
                    continue;
                }
            }

            if (!first.escaped && first.codePoint == '-') {
                continue;
            }

            if (codePoint == first.codePoint) {
                allowed = !exclude;
            }
        }

        return allowed;
    }

    private RestrictToken readRestrictToken(int index) {
        int codePoint = restrict.codePointAt(index);
        int nextIndex = index + Character.charCount(codePoint);
        boolean escaped = false;

        if (codePoint == '\\' && nextIndex < restrict.length()) {
            codePoint = restrict.codePointAt(nextIndex);
            nextIndex += Character.charCount(codePoint);
            escaped = true;
        }

        return new RestrictToken(codePoint, nextIndex, escaped);
    }

    private static final class RestrictToken {
        private final int codePoint;
        private final int nextIndex;
        private final boolean escaped;

        private RestrictToken(int codePoint, int nextIndex, boolean escaped) {
            this.codePoint = codePoint;
            this.nextIndex = nextIndex;
            this.escaped = escaped;
        }
    }

    private void deleteBackward(boolean byWord) {
        if (hasSelection()) {
            replaceSelection("", EditType.BACKSPACE);
            return;
        }

        if (caretPosition == 0) {
            breakHistoryMerge();
            return;
        }

        int start = byWord ? findPreviousWord(caretPosition) : GraphemeSegmenter.previous(text, caretPosition);
        replaceRangeInternal(start, caretPosition, "", EditType.BACKSPACE);
    }

    private void deleteForward(boolean byWord) {
        if (hasSelection()) {
            replaceSelection("", EditType.DELETE);
            return;
        }

        if (caretPosition >= text.length()) {
            breakHistoryMerge();
            return;
        }

        int end = byWord ? findNextWord(caretPosition) : GraphemeSegmenter.next(text, caretPosition);
        replaceRangeInternal(caretPosition, end, "", EditType.DELETE);
    }

    private int findPreviousWord(int position) {
        int index = GraphemeSegmenter.snapNearest(text, position);

        while (index > 0) {
            int previous = GraphemeSegmenter.previous(text, index);
            if (!Character.isWhitespace(text.codePointAt(previous))) break;
            index = previous;
        }

        if (index > 0) {
            int previous = GraphemeSegmenter.previous(text, index);
            boolean word = isWordCharacter(text.codePointAt(previous));
            while (index > 0) {
                previous = GraphemeSegmenter.previous(text, index);
                if (isWordCharacter(text.codePointAt(previous)) != word) break;
                index = previous;
            }
        }

        return index;
    }

    private int findNextWord(int position) {
        int index = GraphemeSegmenter.snapNearest(text, position);

        if (index < text.length()) {
            boolean word = isWordCharacter(text.codePointAt(index));
            while (index < text.length() && isWordCharacter(text.codePointAt(index)) == word) {
                index = GraphemeSegmenter.next(text, index);
            }
        }

        while (index < text.length() && Character.isWhitespace(text.codePointAt(index))) {
            index = GraphemeSegmenter.next(text, index);
        }

        return index;
    }

    private boolean isWordCharacter(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || codePoint == '_';
    }

    private void selectWord(int position) {
        if (text.isEmpty()) {
            caretPosition = 0;
            selectionAnchor = 0;
            return;
        }

        int index = GraphemeSegmenter.snap(text, clamp(position, 0, text.length() - 1), false);
        int start = index;
        int end = GraphemeSegmenter.next(text, index);

        if (isWordCharacter(text.codePointAt(index))) {
            while (start > 0) {
                int previous = GraphemeSegmenter.previous(text, start);
                if (!isWordCharacter(text.codePointAt(previous))) break;
                start = previous;
            }

            while (end < text.length() && isWordCharacter(text.codePointAt(end))) {
                end = GraphemeSegmenter.next(text, end);
            }
        }

        selectionAnchor = start;
        caretPosition = end;
        caretLineHint = getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        ensureCaretVisible();
        notifySelectionChanged();
    }

    private int getTextIndexAt(float x, float y) {
        int imageIndex = getHtmlImageIndexAtPoint(x, y);
        if (imageIndex >= 0) return imageIndex;
        int result;
        if (lines.isEmpty()) {
            result = 0;
        } else if (!multiline) {
            VisualLine line = lines.get(0);
            result = getTextIndexAtLineX(line, x - getLineLeft(line) - getLineAlignmentOffset(line) + scrollX);
        } else {
            VisualLine line = lines.get(getVisualLineIndexAt(y));
            result = getTextIndexAtLineX(line, Math.max(0f, x - getLineLeft(line) - getLineAlignmentOffset(line) + scrollX));
        }
        return result;
    }

    private int getHtmlImageIndexAtPoint(float x, float y) {
        if (password) return -1;
        for (int i = htmlImagePlacements.size() - 1; i >= 0; i--) {
            HtmlImagePlacement placement = htmlImagePlacements.get(i);
            float left = placement.x - scrollX;
            float bottom = getHeight() - TEXT_VERTICAL_PADDING - placement.absoluteTop - placement.height + scrollY;
            if (x >= left && x <= left + placement.width && y >= bottom && y <= bottom + placement.height) {
                return placement.image.getIndex();
            }
        }
        for (HtmlText.InlineImage image : htmlContent.getImages()) {
            if (image.isFloating() && multiline) continue;
            int lineIndex = getVisualLineForIndex(image.getIndex());
            if (lineIndex < 0 || lineIndex >= lines.size()) continue;
            VisualLine line = lines.get(lineIndex);
            float baseline = getLineBaseline(lineIndex) + (multiline ? scrollY : 0f);
            float xLeft = getLineLeft(line) + getLineAlignmentOffset(line)
                + getLineOffsetX(line, image.getIndex()) - scrollX + image.getHorizontalSpace();
            float imageHeight = getHtmlImageHeight(image);
            float imageWidth = getHtmlImageWidth(image);
            float imageBottom = getInlineImageY(image, line, lineIndex, baseline, imageHeight);
            if (x >= xLeft && x <= xLeft + imageWidth && y >= imageBottom && y <= imageBottom + imageHeight) {
                return image.getIndex();
            }
        }
        return -1;
    }

    private float getInlineImageY(HtmlText.InlineImage image, VisualLine line, int lineIndex, float baseline, float imageHeight) {
        String align = image.getAlign();
        if ("top".equals(align)) return baseline - line.ascent - imageHeight - image.getVerticalSpace();
        if ("middle".equals(align)) return baseline - (line.ascent + line.descent) * 0.5f - imageHeight * 0.5f;
        return baseline + image.getVerticalSpace();
    }

    /**
     * Returns the document offset under a field-local point, or {@code -1} outside text.
     *
     * @param x the x-coordinate in the field local coordinate system.
     * @param y the y-coordinate in the field local coordinate system.
     * @return the nearest UTF-16 document offset for the supplied point.
     */
    public int getCharIndexAtPoint(float x, float y) {
        if (x < 0f || x > getWidth() || y < 0f || y > getHeight() || text.isEmpty()) return -1;
        int imageIndex = getHtmlImageIndexAtPoint(x, y);
        if (imageIndex >= 0) return imageIndex;
        int lineIndex = multiline ? getVisualLineIndexAt(y) : 0;
        VisualLine line = lines.get(lineIndex);
        float targetX = x - getLineLeft(line) - getLineAlignmentOffset(line) + scrollX;
        if (targetX < 0f) return -1;
        if (!hasHtmlImageInRange(line.start, line.end)) {
            return getTextIndexAtLineX(line, targetX);
        }
        String sourceLine = text.substring(line.start, line.end);
        int nearestOffset = line.start;
        float nearestDistance = Math.abs(targetX - getLineOffsetX(line, nearestOffset));
        for (int localIndex = 0; localIndex < sourceLine.length();) {
            int nextLocal = GraphemeSegmenter.next(sourceLine, localIndex);
            int next = line.start + nextLocal;
            float nextX = getLineOffsetX(line, next);
            float distance = Math.abs(targetX - nextX);
            if (distance < nearestDistance) {
                nearestOffset = next;
                nearestDistance = distance;
            }
            localIndex = nextLocal;
        }
        return nearestOffset;
    }

    /**
     * Returns the visual-line index under a field-local point, or {@code -1}.
     *
     * @param x the x-coordinate in the field local coordinate system.
     * @param y the y-coordinate in the field local coordinate system.
     * @return the visual-line index containing the supplied point.
     */
    public int getLineIndexAtPoint(float x, float y) {
        if (x < 0f || x > getWidth() || y < 0f || y > getHeight() || lines.isEmpty()) {
            return -1;
        }
        return getVisualLineIndexAt(y);
    }

    /**
     * Returns the visual line containing a UTF-16 document offset.
     *
     * @param charIndex the UTF-16 document offset of the character.
     * @return the visual-line index containing the character.
     */
    public int getLineIndexOfChar(int charIndex) {
        if (charIndex < 0 || charIndex >= text.length()) {
            throw new IndexOutOfBoundsException("Character index out of range: " + charIndex);
        }
        return getVisualLineForIndex(charIndex);
    }

    /**
     * Returns the first UTF-16 document offset on a visual line.
     *
     * @param lineIndex the zero-based visual-line index.
     * @return the UTF-16 offset at which the visual line begins.
     */
    public int getLineOffset(int lineIndex) {
        return getLine(lineIndex).start;
    }

    /**
     * Returns the plain text of a visual line, excluding its line break.
     *
     * @param lineIndex the zero-based visual-line index.
     * @return the text displayed on the visual line.
     */
    public String getLineText(int lineIndex) {
        VisualLine line = getLine(lineIndex);
        return text.substring(line.start, line.end);
    }

    /**
     * Returns the line length, including its terminating line break when present.
     *
     * @param lineIndex the zero-based visual-line index.
     * @return the number of UTF-16 code units on the visual line.
     */
    public int getLineLength(int lineIndex) {
        VisualLine line = getLine(lineIndex);
        int length = line.end - line.start;
        if (line.end < text.length() && text.charAt(line.end) == '\n') {
            length++;
        }
        return length;
    }

    /**
     * Returns the measured bounds and font metrics for a visual line.
     *
     * @param lineIndex the zero-based visual-line index.
     * @return the metrics for the requested visual line.
     */
    public LineMetrics getLineMetrics(int lineIndex) {
        VisualLine line = getLine(lineIndex);
        float width = getLineTextWidth(line);
        float height = getLineHeight(lineIndex);
        float ascent = getLineAscent(lineIndex);
        float descent = getLineDescent(lineIndex);
        float leading = getLineLeading(lineIndex);
        return new LineMetrics(getLineLeft(line) + getLineAlignmentOffset(line), width, height, ascent, descent, leading);
    }

    /**
     * Returns the bounds of the grapheme containing the supplied UTF-16 index.
     *
     * @param charIndex the UTF-16 document offset of the character.
     * @return the bounds of the character at the requested offset, or {@code null} when unavailable.
     */
    public Rectangle getCharBoundaries(int charIndex) {
        if (charIndex < 0 || charIndex >= text.length()) {
            return null;
        }

        int safeIndex = GraphemeSegmenter.snap(text, charIndex, false);
        HtmlText.InlineImage image = getHtmlImageAt(safeIndex);
        if (image != null) {
            if (image.isFloating() && multiline) {
                for (HtmlImagePlacement placement : htmlImagePlacements) {
                    if (placement.image.getIndex() != safeIndex) continue;
                    float y = getHeight() - TEXT_VERTICAL_PADDING - placement.absoluteTop
                        - placement.height + scrollY;
                    return new Rectangle(placement.x - scrollX, y, placement.width, placement.height);
                }
            } else {
                int imageLineIndex = getLineIndexOfChar(safeIndex);
                VisualLine imageLine = lines.get(imageLineIndex);
                float baseline = getLineBaseline(imageLineIndex) + (multiline ? scrollY : 0f);
                float x = getLineLeft(imageLine) + getLineAlignmentOffset(imageLine)
                    + getLineOffsetX(imageLine, safeIndex) - scrollX + image.getHorizontalSpace();
                float height = getHtmlImageHeight(image);
                float y = getInlineImageY(image, imageLine, imageLineIndex, baseline, height);
                return new Rectangle(x, y, getHtmlImageWidth(image), height);
            }
        }
        int lineIndex = getLineIndexOfChar(safeIndex);
        VisualLine line = lines.get(lineIndex);
        int end = GraphemeSegmenter.next(text, safeIndex);
        if (end > line.end || text.charAt(safeIndex) == '\n') end = safeIndex;
        float baseX = getLineLeft(line) + getLineAlignmentOffset(line) - scrollX;
        float firstX = baseX + getLineOffsetX(line, safeIndex);
        float secondX = end > safeIndex ? baseX + getLineOffsetX(line, end) : firstX;
        float x = Math.min(firstX, secondX);
        float width = Math.abs(secondX - firstX);
        float height = getLineHeight(lineIndex);
        float baseline = getLineBaseline(lineIndex) + scrollY;
        return new Rectangle(x, baseline - height, width, height);
    }

    /**
     * Returns the first UTF-16 offset of the paragraph containing the given index.
     *
     * @param charIndex the UTF-16 document offset used to locate the paragraph.
     * @return the UTF-16 offset of the first character in the paragraph.
     */
    public int getFirstCharInParagraph(int charIndex) {
        if (charIndex < 0 || charIndex > text.length()) {
            throw new IndexOutOfBoundsException("Character index out of range: " + charIndex);
        }
        return getParagraphStart(Math.min(charIndex, text.length()));
    }

    /**
     * Returns the paragraph length, including its terminating line break when present.
     *
     * @param charIndex the UTF-16 document offset used to locate the paragraph.
     * @return the number of UTF-16 code units in the paragraph.
     */
    public int getParagraphLength(int charIndex) {
        if (charIndex < 0 || charIndex > text.length()) {
            throw new IndexOutOfBoundsException("Character index out of range: " + charIndex);
        }
        int start = getFirstCharInParagraph(charIndex);
        int end = getParagraphEnd(start);
        return (end < text.length() ? end + 1 : end) - start;
    }

    private VisualLine getLine(int lineIndex) {
        if (lineIndex < 0 || lineIndex >= lines.size()) {
            throw new IndexOutOfBoundsException("Line index out of range: " + lineIndex);
        }
        return lines.get(lineIndex);
    }

    private int getNearestGraphemeOffsetAtCoord(String value, int rawOffset, float targetX,
                                                FontManager.FontFace face, float size) {
        if (value == null || value.isEmpty()) return 0;
        int nearest = GraphemeSegmenter.snapNearest(value, rawOffset);
        int previous = nearest > 0 ? GraphemeSegmenter.previous(value, nearest) : nearest;
        int next = nearest < value.length() ? GraphemeSegmenter.next(value, nearest) : nearest;
        int result = nearest;
        float bestDistance = Math.abs(renderer.measureTextOffsetAtBoundary(value, face, size, nearest) - targetX);
        float previousDistance = Math.abs(renderer.measureTextOffsetAtBoundary(value, face, size, previous) - targetX);
        if (previousDistance < bestDistance) {
            result = previous;
            bestDistance = previousDistance;
        }
        float nextDistance = Math.abs(renderer.measureTextOffsetAtBoundary(value, face, size, next) - targetX);
        if (nextDistance < bestDistance) result = next;
        return result;
    }

    private int getTextIndexAtLineX(VisualLine line, float targetX) {
        if (line.start == line.end) {
            return line.start;
        }

        if (singleLineChunked && !multiline && line == lines.get(0)) {
            return getSingleLineTextIndexAtX(targetX);
        }
        if (hasHtmlImageInRange(line.start, line.end)) {
            int cursor = line.start;
            while (cursor < line.end) {
                int next = Math.min(line.end, GraphemeSegmenter.next(text, cursor));
                float left = getLineOffsetX(line, cursor);
                float right = getLineOffsetX(line, next);
                if (targetX < (left + right) * 0.5f) return cursor;
                if (targetX < right) return next;
                cursor = next;
            }
            return line.end;
        }
        String lineText = line.displayText;
        if (textFormats.isEmpty() && !htmlContent.hasLinkStateFormats()
            && !hasTabInRange(line.start, line.end) && !hasHtmlImageInRange(line.start, line.end)) {
            FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
            float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
            float spacing = value(defaultTextFormat.getLetterSpacing());
            float shapedX = Math.max(0f, Math.min(line.textWidth, targetX));
            int offset = spacing == 0f
                ? getNearestGraphemeOffsetAtCoord(lineText,
                renderer.getTextOffsetAtCoordDirect(lineText, face, size, shapedX), shapedX, face, size)
                : getTrackedRunOffsetAtCoord(lineText, line.start, face, size, spacing, shapedX);
            return line.start + offset;
        }
        int index = 0;
        float runX = 0f;
        while (index < lineText.length()) {
            int absoluteIndex = line.start + index;
            TextFormat format = resolveFormat(absoluteIndex);
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            float spacing = value(format.getLetterSpacing());

            if (lineText.charAt(index) == '\t') {
                float tabWidth = getTabAdvance(runX, format, face, size);
                if (targetX < runX + tabWidth * 0.5f) {
                    return absoluteIndex;
                }
                runX += tabWidth;
                index++;
                continue;
            }

            int runEnd = findFormattedRunEnd(lineText, line.start, index, format);
            String runText = lineText.substring(index, runEnd);
            float runWidth = measureFormattedRun(runText, absoluteIndex, face, size, spacing);
            if (targetX <= runX + runWidth) {
                float localX = targetX - runX;
                int localOffset = spacing == 0f
                    ? getNearestGraphemeOffsetAtCoord(runText,
                    renderer.getTextOffsetAtCoordDirect(runText, face, size, localX), localX, face, size)
                    : getTrackedRunOffsetAtCoord(runText, absoluteIndex, face, size, spacing, localX);
                return absoluteIndex + localOffset;
            }

            runX += runWidth;
            index = runEnd;
        }

        return line.end;
    }

    private int findFormattedRunEnd(String value, int absoluteStart, int localStart, TextFormat format) {
        int cursor = localStart;
        while (cursor < value.length() && value.charAt(cursor) != '\t') {
            int absoluteIndex = absoluteStart + cursor;
            if (!resolveFormat(absoluteIndex).equals(format)) {
                break;
            }
            int next = GraphemeSegmenter.next(value, cursor);
            cursor = Math.min(value.length(), Math.max(cursor + 1, next));
        }
        return cursor;
    }

    private float measureFormattedRun(String value, int absoluteStart, FontManager.FontFace face, float size, float spacing) {
        if (value.isEmpty()) {
            return 0f;
        }
        if (spacing == 0f) {
            return renderer.measureText(value, face, size).getWidth();
        }
        float width = 0f;
        for (int offset = 0; offset < value.length();) {
            int next = GraphemeSegmenter.next(value, offset);
            width += renderer.measureText(value.substring(offset, next), face, size).getWidth();
            if (next < value.length()) {
                width += spacing;
            }
            offset = next;
        }
        return width;
    }

    private int getTrackedRunOffsetAtCoord(String value, int absoluteStart, FontManager.FontFace face, float size, float spacing, float targetX) {
        float cursorX = 0f;
        int offset = 0;
        while (offset < value.length()) {
            int next = GraphemeSegmenter.next(value, offset);
            float glyphWidth = renderer.measureText(value.substring(offset, next), face, size).getWidth();
            float nextX = cursorX + glyphWidth;
            if (next < value.length()) {
                nextX += spacing;
            }
            if (targetX < (cursorX + nextX) * 0.5f) {
                return offset;
            }
            if (targetX < nextX || next == value.length()) {
                return next;
            }
            cursorX = nextX;
            offset = next;
        }
        return value.length();
    }

    private void selectVisualLine(int lineIndex) {
        if (lines.isEmpty()) {
            setSelection(0, 0);
            return;
        }

        int index = clamp(lineIndex, 0, lines.size() - 1);
        VisualLine line = lines.get(index);
        int start = clamp(line.start, 0, text.length());
        int end = clamp(line.end, start, text.length());

        selectionAnchor = start;
        caretPosition = end;
        caretLineHint = index;
        dragAnchor = start;
        notifySelectionChanged();
    }

    private int getVisualLineIndexAt(float y) {
        if (lines.isEmpty() || !multiline) return 0;
        float distance = getHeight() - TEXT_VERTICAL_PADDING - y + scrollY;
        int low = 0;
        int high = lines.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            VisualLine line = lines.get(middle);
            if (line.top + line.height <= distance) low = middle + 1;
            else high = middle;
        }
        return clamp(low, 0, lines.size() - 1);
    }

    private int getCaretLineIndex() {
        if (caretLineHint >= 0 && caretLineHint < lines.size()) {
            VisualLine line = lines.get(caretLineHint);
            if (caretPosition >= line.start && caretPosition <= line.end) {
                return caretLineHint;
            }
        }
        return getVisualLineForIndex(caretPosition);
    }


    private float getLineBaseline(int lineIndex) {
        float ascent = getLineAscent(lineIndex);
        float descent = getLineDescent(lineIndex);

        if (getHeight() == 0f) {
            return (ascent + descent) * 0.5f - getLineTop(lineIndex);
        }

        TextFormat.VerticalAlign verticalAlign = type == TextFieldType.STATIC
                ? defaultTextFormat.getVerticalAlign()
                : null;

        if (verticalAlign != null) {
            boolean singleLine = !multiline || lines.size() == 1;
            float padding = singleLine ? 0f : TEXT_VERTICAL_PADDING;
            float contentHeight = singleLine
                    ? Math.max(1f, descent - ascent + getLineLeading(lineIndex))
                    : getTotalLinesHeight();
            float availableHeight = Math.max(0f, getHeight() - padding * 2f);
            float freeSpace = Math.max(0f, availableHeight - contentHeight);
            float offset = 0f;

            if (verticalAlign == TextFormat.VerticalAlign.CENTER) {
                offset = freeSpace * 0.5f;
            } else if (verticalAlign == TextFormat.VerticalAlign.BOTTOM) {
                offset = freeSpace;
            }

            return getHeight() - padding - offset - getLineTop(lineIndex) + ascent;
        }

        if (!multiline || type == TextFieldType.STATIC && lines.size() == 1) {
            float visualHeight = Math.max(1f, descent - ascent + getLineLeading(lineIndex));
            float topPadding = Math.max(0f, (getHeight() - visualHeight) * 0.5f);
            return getHeight() - topPadding - getLineTop(lineIndex) + ascent;
        }

        return getHeight() - TEXT_VERTICAL_PADDING - getLineTop(lineIndex) + ascent;
    }

    private float getLineInkTop(int lineIndex) {
        return lineIndex < 0 || lineIndex >= lines.size() ? metrics.getTextTop() : lines.get(lineIndex).inkTop;
    }

    private TextFormat resolveParagraphFormat(int paragraphStart, int paragraphEnd) {
        TextFormat format = tempTextFormat.set(defaultTextFormat);
        if (paragraphStart >= 0 && paragraphStart <= text.length()) {
            textFormats.mergeWithFormatAt(format, paragraphStart);
        }
        return format;
    }

    private int getParagraphStart(int index) {
        int safeIndex = clamp(index, 0, text.length());
        int count = text.countNewlinesBefore(safeIndex);
        if (count == 0) return 0;
        return text.findNewline(count - 1) + 1;
    }

    private int getParagraphEnd(int start) {
        int safeStart = clamp(start, 0, text.length());
        int count = text.countNewlinesBefore(safeStart);
        int newline = text.findNewline(count);
        return newline < 0 ? text.length() : newline;
    }

    private TextFormat getParagraphFormat(VisualLine line) {
        return line.paragraphFormat != null ? line.paragraphFormat : resolveParagraphFormat(line.start, getParagraphEnd(line.start));
    }

    private boolean isFirstVisualLine(VisualLine line) {
        return line.firstInParagraph;
    }

    private float getBulletWidth(TextFormat format) {
        return Boolean.TRUE.equals(format.getBullet()) ? Math.max(10f, fontSize) : 0f;
    }

    private float getLineLeft(VisualLine line) {
        return line.left;
    }

    private float getLineRightMargin(VisualLine line) {
        return line.rightMargin;
    }

    private float getLineTextWidth(VisualLine line) {
        return line.textWidth;
    }

    private float getLineAlignmentOffset(VisualLine line) {
        return line.alignmentOffset;
    }

    private float getLineAscent(int lineIndex) {
        return lineIndex < 0 || lineIndex >= lines.size() ? metrics.getAscent() : lines.get(lineIndex).ascent;
    }

    private float getLineDescent(int lineIndex) {
        return lineIndex < 0 || lineIndex >= lines.size() ? metrics.getDescent() : lines.get(lineIndex).descent;
    }

    private float getLineLeading(int lineIndex) {
        return lineIndex < 0 || lineIndex >= lines.size() ? metrics.getLeading() : lines.get(lineIndex).leading;
    }

    private float getLineFontSize(int lineIndex) {
        TextFormat format = lineIndex < 0 || lineIndex >= lines.size()
            ? defaultTextFormat
            : getParagraphFormat(lines.get(lineIndex));
        return format.getSize() == null ? fontSize : format.getSize();
    }

    private float getLineHeight(int lineIndex) {
        return lineIndex < 0 || lineIndex >= lines.size() ? lineHeight : lines.get(lineIndex).height;
    }

    private float getLineTop(int lineIndex) {
        if (lines.isEmpty() || lineIndex <= 0) return 0f;
        return lines.get(Math.min(lineIndex, lines.size() - 1)).top;
    }

    private float value(Float value) {
        return value == null ? 0f : value;
    }

    private float getTabAdvance(float currentWidth, TextFormat format, FontManager.FontFace face, float size) {
        float[] stops = format.getTabStops();
        if (stops != null) {
            for (float stop : stops) if (stop > currentWidth) return stop - currentWidth;
        }
        float space = renderer.measureText("    ", face, size).getWidth();
        float tab = Math.max(1f, space);
        return tab - currentWidth % tab;
    }

    private float measureWidth(String value, int absoluteStart) {
        return measureWidthToOffset(value, absoluteStart, value.length());
    }

    private float measureWidthToOffset(String value, int absoluteStart, int localOffset) {
        int limit = clamp(localOffset, 0, value.length());
        limit = GraphemeSegmenter.snap(value, limit, false);
        if (singleLineChunked && !multiline && absoluteStart == 0 && value.length() == displayText.length()) {
            return getSingleLineWidthToOffset(limit);
        }
        if (value.isEmpty() || localOffset <= 0) {
            return 0f;
        }
        if (hasHtmlImageInRange(absoluteStart, absoluteStart + limit)) {
            return measureImageAwareRange(value, absoluteStart, limit);
        }
        if (textFormats.isEmpty() && !htmlContent.hasLinkStateFormats()
            && !hasTabInRange(absoluteStart, absoluteStart + value.length())) {
            FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
            float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
            float spacing = value(defaultTextFormat.getLetterSpacing());
            if (spacing != 0f) return measureTrackedRunToOffset(value, absoluteStart, face, size, spacing, limit);
            if (limit == value.length()) return renderer.measureText(value, face, size).getWidth();
            float startX = renderer.measureTextOffsetAtBoundary(value, face, size, 0);
            float endX = renderer.measureTextOffsetAtBoundary(value, face, size, limit);
            return Math.abs(endX - startX);
        }
        float width = 0f;
        int index = 0;
        while (index < value.length() && index < limit) {
            int absoluteIndex = clamp(absoluteStart + index, 0, text.length());
            TextFormat format = resolveFormat(Math.min(absoluteIndex, Math.max(0, text.length() - 1)));
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            float spacing = value(format.getLetterSpacing());

            if (value.charAt(index) == '\t') {
                width += getTabAdvance(width, format, face, size);
                index++;
                continue;
            }

            int runEnd = findFormattedRunEnd(value, absoluteStart, index, format);
            if (runEnd <= index) {
                throw new IllegalStateException("Formatted text layout did not advance at a grapheme boundary.");
            }
            String runText = value.substring(index, runEnd);
            int runLimit = clamp(limit - index, 0, runText.length());
            if (runLimit > 0) {
                if (spacing == 0f) {
                    float runStartX = renderer.measureTextOffsetAtBoundary(runText, face, size, 0);
                    float runEndX = runLimit == runText.length()
                        ? renderer.measureText(runText, face, size).getWidth()
                        : renderer.measureTextOffsetAtBoundary(runText, face, size, runLimit);
                    width += runLimit == runText.length() ? runEndX : Math.abs(runEndX - runStartX);
                } else {
                    width += measureTrackedRunToOffset(runText, absoluteStart + index, face, size, spacing, runLimit);
                }
            }
            if (limit <= runEnd) {
                return width;
            }
            index = runEnd;
        }
        return width;
    }

    private float measureImageAwareRange(String value, int absoluteStart, int limit) {
        float width = 0f;
        int index = 0;
        while (index < limit) {
            int absoluteIndex = absoluteStart + index;
            HtmlText.InlineImage image = getHtmlImageAt(absoluteIndex);
            if (image != null && value.charAt(index) == '\uFFFC') {
                width += getHtmlImageAdvance(image);
                index++;
                continue;
            }
            TextFormat format = resolveFormat(Math.min(absoluteIndex, Math.max(0, text.length() - 1)));
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            float spacing = value(format.getLetterSpacing());
            if (value.charAt(index) == '\t') {
                width += getTabAdvance(width, format, face, size);
                index++;
                continue;
            }
            int runEnd = index;
            while (runEnd < limit) {
                int runAbsoluteIndex = absoluteStart + runEnd;
                if (getHtmlImageAt(runAbsoluteIndex) != null || value.charAt(runEnd) == '\t') break;
                if (runEnd > index && !resolveFormat(runAbsoluteIndex).equals(format)) break;
                int next = GraphemeSegmenter.next(value, runEnd);
                runEnd = Math.min(limit, next);
            }
            if (runEnd <= index) {
                throw new IllegalStateException("Image-aware text layout did not advance at a grapheme boundary.");
            }
            String run = value.substring(index, runEnd);
            width += spacing == 0f
                ? renderer.measureText(run, face, size).getWidth()
                : measureTrackedRunToOffset(run, absoluteStart + index, face, size, spacing, run.length());
            index = runEnd;
        }
        return width;
    }

    private float measureTrackedRunToOffset(String value, int absoluteStart, FontManager.FontFace face, float size, float spacing, int localOffset) {
        int limit = clamp(localOffset, 0, value.length());
        limit = GraphemeSegmenter.snap(value, limit, false);
        float width = 0f;
        int offset = 0;
        while (offset < limit) {
            int next = GraphemeSegmenter.next(value, offset);
            if (next > limit) {
                break;
            }
            width += renderer.measureText(value.substring(offset, next), face, size).getWidth();
            if (next < value.length()) {
                width += spacing;
            }
            offset = next;
        }
        return width;
    }

    private float getLineOffsetX(VisualLine line, int absoluteOffset) {
        if (singleLineChunked && !multiline && line == lines.get(0)) return getSingleLineWidthToOffset(absoluteOffset);
        String lineText = line.displayText;
        int localOffset = clamp(absoluteOffset - line.start, 0, lineText.length());
        if (textFormats.isEmpty() && !htmlContent.hasLinkStateFormats()
            && !hasTabInRange(line.start, line.end) && !hasHtmlImageInRange(line.start, line.end)) {
            FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
            float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
            if (value(defaultTextFormat.getLetterSpacing()) == 0f) {
                int safeOffset = GraphemeSegmenter.snap(lineText, localOffset, false);
                return renderer.measureTextOffsetAtBoundary(lineText, face, size, safeOffset);
            }
        }
        return measureWidthToOffset(lineText, line.start, localOffset);
    }
    private void updateDisplayText() {
        displayText = password ? new TextBuffer(maskText(text)) : text;
    }

    private void updateMetrics() {
        FontManager.FontFace defaultFont = defaultTextFormat.getFont() == null
            ? font
            : fonts.getFont(defaultTextFormat.getFont());
        float defaultSize = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
        metrics = renderer.measureFont(defaultFont, defaultSize);
        lineHeight = Math.max(1f, metrics.getDescent() - metrics.getAscent()
            + Math.max(0f, metrics.getLeading()) + value(defaultTextFormat.getLeading()));
        rebuildLines();
        refreshFirstLineMetrics();
        caretLineHint = getVisualLineForIndex(caretPosition);
        updateSizeFromText();
        invalidateHierarchy();
    }

    private boolean isTextWrapping() {
        return multiline && wordWrap;
    }

    private float getAutoSizeWidth() {
        if (text.isEmpty() || lines.isEmpty()) {
            return 0f;
        }

        float width = 0f;
        for (VisualLine line : lines) {
            width = Math.max(width, line.left + line.textWidth + 4f + line.rightMargin);
        }
        return Math.max(0f, width);
    }

    private void updateSizeFromText() {
        if (autoSizeMode == AutoSizeMode.NONE || lines == null || lines.isEmpty()) {
            return;
        }

        float oldWidth = getWidth();
        float width = isTextWrapping() ? oldWidth : getAutoSizeWidth();
        float oldHeight = getHeight();
        float height = Math.max(lineHeight, contentLinesHeight) + TEXT_VERTICAL_PADDING * 2f;
        float newX = getX();
        float newY = getY() + oldHeight - height;
        float widthDelta = oldWidth - width;
        if (autoSizeMode == AutoSizeMode.RIGHT) {
            newX += widthDelta;
        } else if (autoSizeMode == AutoSizeMode.CENTER) {
            newX += widthDelta * 0.5f;
        }
        boolean widthChanged = Float.compare(oldWidth, width) != 0;
        boolean positionChanged = Float.compare(getX(), newX) != 0 || Float.compare(getY(), newY) != 0;
        boolean heightChanged = Float.compare(oldHeight, height) != 0;
        if (!widthChanged && !heightChanged && !positionChanged) return;

        updatingSize = true;
        try {
            if (positionChanged) super.setPosition(newX, newY);
            super.setSize(width, height);
            if (widthChanged) updateLineAlignmentOffsets();
        } finally {
            updatingSize = false;
        }
    }

    private void updateLineAlignmentOffsets() {
        for (VisualLine line : lines) {
            float available = Math.max(1f, getWidth() - line.left - 4f - line.rightMargin);
            TextFormat.Align align = getParagraphFormat(line).getAlign();
            if (align == TextFormat.Align.CENTER) {
                line.alignmentOffset = Math.max(0f, (available - line.textWidth) * 0.5f);
            } else if (align == TextFormat.Align.RIGHT) {
                line.alignmentOffset = Math.max(0f, available - line.textWidth);
            } else {
                line.alignmentOffset = 0f;
            }
        }
    }

    /**
     * Returns the preferred width derived from the current text.
     */
    @Override
    public float getPrefWidth() {
        return getWidth();
    }

    /**
     * Returns the preferred height derived from the current text.
     */
    @Override
    public float getPrefHeight() {
        return getHeight();
    }

    private void refreshFirstLineMetrics() {
        TextFormat firstFormat = lines.isEmpty() || lines.get(0).start >= text.length()
            ? defaultTextFormat
            : resolveFormat(lines.get(0).start);
        FontManager.FontFace firstFont = firstFormat.getFont() == null
            ? font
            : fonts.getFont(firstFormat.getFont());
        float firstSize = firstFormat.getSize() == null ? fontSize : firstFormat.getSize();
        metrics = renderer.measureFont(firstFont, firstSize);
    }

    private void rebuildLines() {
        if (!multiline) rebuildSingleLineChunks();
        else clearSingleLineChunks();
        lines.clear();
        htmlImagePlacements.clear();
        maximumLineWidth = 0f;
        maximumLineWidthDirty = false;
        contentLinesHeight = 0f;
        if (lineHeight <= 0f) lineHeight = fontSize * 1.25f;
        if (!multiline) {
            lines.add(new VisualLine(0, displayText.length()));
        } else {
            lines.addAll(buildLinesInRange(0, displayText.length(), 0));
        }
        computeLineCaches();
        updateHtmlImagePlacementTops();
        htmlImageLayoutDirty = false;
        if (!multiline) {
            firstLineShowing = 0;
            scrollY = 0f;
        } else {
            setFirstLineShowing(firstLineShowing);
        }
    }

    private List<VisualLine> buildLinesInRange(int rangeStart, int rangeEnd, int paragraphStartHint) {
        List<VisualLine> result = new ArrayList<>();
        if (rangeStart >= rangeEnd) {
            result.add(new VisualLine(rangeStart, rangeEnd));
            return result;
        }
        if (!multiline || !hasHtmlImageInRange(rangeStart, rangeEnd)) {
            int paragraphStart = rangeStart;
            while (paragraphStart < rangeEnd) {
                int newline = text.findNewline(text.countNewlinesBefore(paragraphStart));
                if (newline < 0 || newline >= rangeEnd) newline = -1;
                int paragraphEnd = newline >= 0 ? newline : rangeEnd;
                appendParagraphLines(result, paragraphStart, paragraphEnd,
                    paragraphStart == rangeStart ? paragraphStartHint : paragraphStart);
                if (newline < 0) break;
                paragraphStart = newline + 1;
                if (paragraphStart == rangeEnd) {
                    result.add(new VisualLine(paragraphStart, paragraphStart));
                    break;
                }
            }
            return result;
        }
        List<ActiveFloat> activeFloats = new ArrayList<>();
        float documentY = 0f;
        int paragraphStart = rangeStart;
        while (paragraphStart < rangeEnd) {
            int newline = text.findNewline(text.countNewlinesBefore(paragraphStart));
            if (newline < 0 || newline >= rangeEnd) newline = -1;
            int paragraphEnd = newline >= 0 ? newline : rangeEnd;
            int logicalParagraphStart = paragraphStart == rangeStart ? paragraphStartHint : paragraphStart;
            removeExpiredFloats(activeFloats, documentY);
            int firstLine = result.size();
            float paragraphHeight;
            if (!activeFloats.isEmpty() || hasHtmlImageInRange(paragraphStart, paragraphEnd)) {
                paragraphHeight = appendImageParagraphLines(result, paragraphStart, paragraphEnd,
                    logicalParagraphStart, activeFloats, documentY);
            } else {
                appendParagraphLines(result, paragraphStart, paragraphEnd, logicalParagraphStart);
                paragraphHeight = measureParagraphLinesForFlow(result, firstLine, logicalParagraphStart, paragraphEnd);
            }
            documentY += paragraphHeight;
            if (newline < 0) break;
            paragraphStart = newline + 1;
            if (paragraphStart == rangeEnd) {
                removeExpiredFloats(activeFloats, documentY);
                if (!activeFloats.isEmpty()) {
                    float emptyHeight = appendImageParagraphLines(result, paragraphStart, paragraphStart,
                        paragraphStart, activeFloats, documentY);
                    documentY += emptyHeight;
                } else {
                    int firstEmptyLine = result.size();
                    appendParagraphLines(result, paragraphStart, paragraphStart, paragraphStart);
                    documentY += measureParagraphLinesForFlow(result, firstEmptyLine, paragraphStart, paragraphStart);
                }
                break;
            }
        }
        float floatBottom = documentY;
        for (ActiveFloat active : activeFloats) floatBottom = Math.max(floatBottom, active.top + active.height);
        if (!result.isEmpty() && floatBottom > documentY) {
            result.get(result.size() - 1).extraHeight += floatBottom - documentY;
        }
        return result;
    }

    private float measureParagraphLinesForFlow(List<VisualLine> target, int firstLine,
                                               int logicalParagraphStart, int paragraphEnd) {
        if (firstLine >= target.size()) return 0f;
        TextFormat paragraphFormat = resolveParagraphFormat(logicalParagraphStart, paragraphEnd);
        float height = 0f;
        for (int i = firstLine; i < target.size(); i++) {
            VisualLine line = target.get(i);
            line.paragraphStart = logicalParagraphStart;
            line.paragraphEnd = paragraphEnd;
            line.firstInParagraph = line.start == logicalParagraphStart;
            line.paragraphFormat = paragraphFormat;
            line.displayText = displayText.substring(line.start, line.end);
            calculateLineMetrics(line);
            height += line.height + line.extraHeight;
        }
        return height;
    }

    private void removeExpiredFloats(List<ActiveFloat> activeFloats, float top) {
        activeFloats.removeIf(active -> active.top + active.height <= top);
    }

    private void appendParagraphLines(List<VisualLine> target, int paragraphStart, int paragraphEnd, int logicalParagraphStart) {
        if (paragraphStart == paragraphEnd) {
            target.add(new VisualLine(paragraphStart, paragraphEnd));
            return;
        }
        if (!wordWrap) {
            target.add(new VisualLine(paragraphStart, paragraphEnd));
            return;
        }
        TextFormat paragraphFormat = resolveParagraphFormat(logicalParagraphStart, paragraphEnd);
        float baseLeft = 4f + value(paragraphFormat.getLeftMargin()) + value(paragraphFormat.getBlockIndent()) + getBulletWidth(paragraphFormat);
        float right = 4f + value(paragraphFormat.getRightMargin());
        boolean fastWrap = canUseFastWrap(paragraphStart, paragraphEnd);
        String source = fastWrap ? null : displayText.substring(paragraphStart, paragraphEnd);
        float[] prefixWidths = fastWrap ? null : buildParagraphPrefixWidths(paragraphStart, paragraphEnd, source);
        FontManager.FontFace fastFace = fastWrap
            ? (defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont()))
            : null;
        float fastSize = fastWrap ? (defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize()) : 0f;
        int lineStart = paragraphStart;
        while (lineStart < paragraphEnd) {
            float left = baseLeft + (lineStart == logicalParagraphStart ? value(paragraphFormat.getIndent()) : 0f);
            float available = Math.max(1f, getWidth() - left - right);
            int end;
            int lastWhitespace;
            if (fastWrap) {
                int[] wrap = findWrappedLineEndFast(paragraphStart, paragraphEnd, lineStart, available, fastFace, fastSize);
                end = wrap[0];
                lastWhitespace = wrap[1];
            } else if (prefixWidths == null) {
                int[] wrap = findWrappedLineEndWithTabs(source, paragraphStart, paragraphEnd, lineStart, available);
                end = wrap[0];
                lastWhitespace = wrap[1];
            } else {
                end = lineStart;
                lastWhitespace = -1;
                while (end < paragraphEnd) {
                    int next = paragraphStart + GraphemeSegmenter.next(source, end - paragraphStart);
                    float width = prefixWidths[next - paragraphStart] - prefixWidths[lineStart - paragraphStart];
                    if (width > available && end > lineStart) break;
                    if (Character.isWhitespace(displayText.codePointAt(end))) lastWhitespace = next;
                    end = next;
                }
            }
            if (end < paragraphEnd && lastWhitespace > lineStart) end = lastWhitespace;
            if (end == lineStart) end = GraphemeSegmenter.next(displayText, end);
            target.add(new VisualLine(lineStart, end));
            lineStart = end;
        }
    }

    private float appendImageParagraphLines(List<VisualLine> target, int paragraphStart, int paragraphEnd,
                                            int logicalParagraphStart, List<ActiveFloat> activeFloats,
                                            float documentTop) {
        TextFormat paragraphFormat = resolveParagraphFormat(logicalParagraphStart, paragraphEnd);
        float paragraphBaseLeft = 4f + value(paragraphFormat.getLeftMargin())
            + value(paragraphFormat.getBlockIndent()) + getBulletWidth(paragraphFormat);
        float baseRight = 4f + value(paragraphFormat.getRightMargin());
        float paragraphY = 0f;
        float[] prefixWidths = buildImageParagraphPrefixWidths(paragraphStart, paragraphEnd);
        if (paragraphStart == paragraphEnd) {
            VisualLine empty = new VisualLine(paragraphStart, paragraphEnd);
            empty.paragraphStart = logicalParagraphStart;
            empty.paragraphEnd = paragraphEnd;
            empty.firstInParagraph = true;
            empty.paragraphFormat = paragraphFormat;
            empty.floatLeftInset = getActiveFloatInset(activeFloats, documentTop, true);
            empty.floatRightInset = getActiveFloatInset(activeFloats, documentTop, false);
            empty.displayText = "";
            calculateLineMetrics(empty);
            target.add(empty);
            return empty.height;
        }
        int lineStart = paragraphStart;
        while (lineStart < paragraphEnd) {
            float currentTop = documentTop + paragraphY;
            removeExpiredFloats(activeFloats, currentTop);
            float leftInset = getActiveFloatInset(activeFloats, currentTop, true);
            float rightInset = getActiveFloatInset(activeFloats, currentTop, false);
            float lineBaseLeft = paragraphBaseLeft
                + (lineStart == logicalParagraphStart ? value(paragraphFormat.getIndent()) : 0f);
            int cursor = lineStart;
            while (cursor < paragraphEnd && isFloatingImageAt(cursor)) {
                HtmlText.InlineImage image = getHtmlImageAt(cursor);
                float imageWidth = getHtmlImageWidth(image);
                float imageHeight = getHtmlImageHeight(image);
                float horizontalSpace = image.getHorizontalSpace();
                float verticalSpace = image.getVerticalSpace();
                float boxWidth = imageWidth + horizontalSpace * 2f;
                float boxHeight = imageHeight + verticalSpace * 2f;
                float x;
                if (image.isFloatLeft()) {
                    x = lineBaseLeft + leftInset + horizontalSpace;
                    leftInset += boxWidth;
                } else {
                    x = getWidth() - baseRight - rightInset - imageWidth - horizontalSpace;
                    rightInset += boxWidth;
                }
                HtmlImagePlacement placement = new HtmlImagePlacement(image, logicalParagraphStart, x,
                    paragraphY + verticalSpace, imageWidth, imageHeight);
                htmlImagePlacements.add(placement);
                activeFloats.add(new ActiveFloat(image, currentTop, boxWidth, boxHeight));
                cursor++;
            }
            leftInset = getActiveFloatInset(activeFloats, currentTop, true);
            rightInset = getActiveFloatInset(activeFloats, currentTop, false);
            float lineLeft = lineBaseLeft + leftInset;
            float rawAvailable = getWidth() - lineLeft - baseRight - rightInset;
            float available = Math.max(1f, rawAvailable);
            if (wordWrap && rawAvailable < Math.max(1f, fontSize * 0.5f)) {
                float nextFloatBottom = Float.POSITIVE_INFINITY;
                for (ActiveFloat active : activeFloats) {
                    float bottom = active.top + active.height;
                    if (bottom > currentTop) nextFloatBottom = Math.min(nextFloatBottom, bottom);
                }
                if (Float.isFinite(nextFloatBottom)) {
                    VisualLine spacer = new VisualLine(lineStart, cursor);
                    spacer.paragraphStart = logicalParagraphStart;
                    spacer.paragraphEnd = paragraphEnd;
                    spacer.firstInParagraph = lineStart == logicalParagraphStart;
                    spacer.paragraphFormat = paragraphFormat;
                    spacer.floatLeftInset = leftInset;
                    spacer.floatRightInset = rightInset;
                    spacer.displayText = displayText.substring(lineStart, cursor);
                    calculateLineMetrics(spacer);
                    spacer.extraHeight = Math.max(0f, nextFloatBottom - currentTop - spacer.height);
                    target.add(spacer);
                    paragraphY += spacer.height + spacer.extraHeight;
                    lineStart = cursor;
                    continue;
                }
            }
            int visibleStart = cursor;
            int lastWhitespace = -1;
            float measured = 0f;
            while (cursor < paragraphEnd) {
                if (isFloatingImageAt(cursor)) break;
                int next = GraphemeSegmenter.next(displayText, cursor);
                measured = prefixWidths[next - paragraphStart] - prefixWidths[visibleStart - paragraphStart];
                if (wordWrap && measured > available && cursor > visibleStart) break;
                if (Character.isWhitespace(displayText.codePointAt(cursor))) lastWhitespace = next;
                cursor = next;
            }
            if (wordWrap && cursor < paragraphEnd && lastWhitespace > visibleStart) cursor = lastWhitespace;
            if (cursor == visibleStart && cursor < paragraphEnd && !isFloatingImageAt(cursor)) {
                cursor = GraphemeSegmenter.next(displayText, cursor);
                if (cursor <= visibleStart) cursor = Math.min(paragraphEnd, visibleStart + 1);
            }
            if (cursor <= lineStart) {
                if (lineStart < paragraphEnd && isFloatingImageAt(lineStart)) cursor = lineStart + 1;
                else cursor = Math.min(paragraphEnd, GraphemeSegmenter.next(displayText, lineStart));
            }
            VisualLine line = new VisualLine(lineStart, cursor);
            line.paragraphStart = logicalParagraphStart;
            line.paragraphEnd = paragraphEnd;
            line.firstInParagraph = lineStart == logicalParagraphStart;
            line.paragraphFormat = paragraphFormat;
            line.floatLeftInset = leftInset;
            line.floatRightInset = rightInset;
            line.displayText = displayText.substring(lineStart, cursor);
            calculateLineMetrics(line);
            target.add(line);
            paragraphY += line.height;
            lineStart = cursor;
        }
        return paragraphY;
    }

    private float[] buildImageParagraphPrefixWidths(int start, int end) {
        float[] prefix = new float[end - start + 1];
        float x = 0f;
        int index = start;
        while (index < end) {
            HtmlText.InlineImage image = getHtmlImageAt(index);
            if (image != null && displayText.charAt(index) == '\uFFFC') {
                x += getHtmlImageAdvance(image);
                prefix[index + 1 - start] = x;
                index++;
                continue;
            }
            TextFormat format = resolveFormat(Math.min(index, Math.max(0, text.length() - 1)));
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            if (displayText.charAt(index) == '\t') {
                x += getTabAdvance(x, format, face, size);
                prefix[index + 1 - start] = x;
                index++;
                continue;
            }
            int runEnd = index;
            while (runEnd < end) {
                if (getHtmlImageAt(runEnd) != null || displayText.charAt(runEnd) == '\t') break;
                if (runEnd > index && !resolveFormat(runEnd).equals(format)) break;
                int next = GraphemeSegmenter.next(displayText, runEnd);
                runEnd = Math.min(end, next);
            }
            if (runEnd <= index) {
                throw new IllegalStateException("Formatted prefix layout did not advance at a grapheme boundary.");
            }
            String run = displayText.substring(index, runEnd);
            float[] runWidths = buildParagraphPrefixWidths(index, runEnd, run);
            for (int offset = 0; offset <= run.length(); offset++) {
                prefix[index - start + offset] = x + runWidths[offset];
            }
            x += runWidths[run.length()];
            index = runEnd;
        }
        return prefix;
    }

    private float getActiveFloatInset(List<ActiveFloat> activeFloats, float top, boolean left) {
        float inset = 0f;
        for (ActiveFloat active : activeFloats) {
            if (active.image.isFloatLeft() != left) continue;
            if (top >= active.top && top < active.top + active.height) inset += active.width;
        }
        return inset;
    }

    static String maskText(CharSequence value) {
        StringBuilder mask = new StringBuilder(value.length());
        for (int start = 0; start < value.length();) {
            int end = GraphemeSegmenter.next(value, start);
            boolean lineBreak = value.charAt(start) == '\n' || value.charAt(start) == '\r';
            if (lineBreak) {
                mask.append(value, start, end);
            } else {
                mask.append('*');
                for (int index = start + 1; index < end; index++) mask.append('\u034F');
            }
            start = end;
        }
        return mask.toString();
    }

    private boolean updateTextIncremental(TextBuffer oldText, TextBuffer oldDisplayText, int start, int oldEnd,
                                          String inserted, int oldParagraphStart, int oldRegionEnd) {
        int insertedLength = inserted.length();
        tabCount += countTabs(inserted, 0, insertedLength) - oldText.countTabs(start, oldEnd);
        if (htmlImageLayoutDirty) {
            htmlImageLayoutDirty = false;
            updateMetrics();
            return true;
        }
        if (!multiline) {
            if (singleLineChunked && canUseSingleLineChunks()) updateSingleLineChunks(oldDisplayText, start, oldEnd, insertedLength);
            else updateMetrics();
            if (singleLineChunked && canUseSingleLineChunks()) updateSingleLineVisualLine();
            return true;
        }
        if (start == 0 && oldEnd == oldText.length()) {
            lines = new ArrayList<>();
            updateMetrics();
            return true;
        }
        boolean tailEdit = wordWrap && oldEnd == oldText.length() && !lines.isEmpty()
            && lines.get(lines.size() - 1).end == oldText.length()
            && start >= lines.get(lines.size() - 1).start;
        if (tailEdit) {
            VisualLine oldLast = lines.remove(lines.size() - 1);
            int paragraphStart = oldLast.paragraphStart;
            int reflowStart = oldLast.start;
            float top = oldLast.top;
            List<VisualLine> newLines;
            if (text.length() == reflowStart && reflowStart > paragraphStart) newLines = new ArrayList<>();
            else newLines = buildLinesInRange(reflowStart, text.length(), paragraphStart);
            lines.addAll(newLines);
            top = cacheLineCachesRange(lines.size() - newLines.size(), lines.size(), top, paragraphStart);
            contentLinesHeight = top;
            if (newLines.isEmpty() && !lines.isEmpty()) {
                VisualLine previousLine = lines.get(lines.size() - 1);
                if (previousLine.paragraphStart == paragraphStart) previousLine.paragraphEnd = getParagraphEnd(paragraphStart);
            }
        } else {
            rebuildAffectedParagraphs(oldText, start, oldEnd, insertedLength, oldParagraphStart, oldRegionEnd);
        }
        maximumLineWidthDirty = true;
        refreshFirstLineMetrics();
        caretLineHint = getVisualLineForIndex(caretPosition);
        updateSizeFromText();
        firstLineShowing = clamp(firstLineShowing, 0, Math.max(0, lines.size() - 1));
        setFirstLineShowing(firstLineShowing);
        invalidateHierarchy();
        return true;
    }

    private void rebuildAffectedParagraphs(CharSequence oldText, int start, int oldEnd, int insertedLength,
                                           int paragraphStart, int oldRegionEnd) {
        int oldDelimiter = oldRegionEnd < oldText.length() ? oldRegionEnd : -1;
        int delta = insertedLength - (oldEnd - start);
        int newRegionEnd = oldDelimiter >= 0 ? oldDelimiter + delta : text.length();
        newRegionEnd = clamp(newRegionEnd, paragraphStart, text.length());
        int editLine = findVisualLineIndexForOffset(start);
        int prefixCount = editLine;
        if (prefixCount > 0 && prefixCount < lines.size()
            && lines.get(prefixCount - 1).paragraphStart == lines.get(prefixCount).paragraphStart) prefixCount--;
        if (prefixCount >= lines.size()) prefixCount = Math.max(0, lines.size() - 1);
        int reflowStart = lines.isEmpty() ? paragraphStart : lines.get(prefixCount).start;
        float top = prefixCount == 0 ? 0f : lines.get(prefixCount - 1).top + lines.get(prefixCount - 1).height;
        List<VisualLine> rebuiltLines = new ArrayList<>();
        int syncLine = buildAffectedLinesIncremental(reflowStart, newRegionEnd, start, oldEnd,
            insertedLength, delta, rebuiltLines);
        int oldFirstLine = firstLineShowing;
        if (syncLine >= 0) {
            float oldSyncTop = lines.get(syncLine).top;
            lines.subList(prefixCount, syncLine).clear();
            lines.addAll(prefixCount, rebuiltLines);
            int newSyncLine = prefixCount + rebuiltLines.size();
            float newSyncTop = cacheLineCachesRange(prefixCount, newSyncLine, top, getParagraphStart(reflowStart));
            float heightDelta = newSyncTop - oldSyncTop;
            for (int i = newSyncLine; i < lines.size(); i++) {
                VisualLine line = lines.get(i);
                line.start += delta;
                line.end += delta;
                line.top += heightDelta;
            }
            updateReusedLineParagraphs(newSyncLine, lines.size());
            contentLinesHeight += heightDelta;
            if (oldFirstLine < prefixCount) firstLineShowing = oldFirstLine;
            else if (oldFirstLine >= syncLine) firstLineShowing = oldFirstLine + newSyncLine - syncLine;
            else firstLineShowing = prefixCount;
            return;
        }
        int suffixStart = prefixCount;
        float removedHeight = 0f;
        while (suffixStart < lines.size() && lines.get(suffixStart).paragraphStart <= oldRegionEnd) {
            removedHeight += lines.get(suffixStart).height;
            suffixStart++;
        }
        lines.subList(prefixCount, suffixStart).clear();
        lines.addAll(prefixCount, rebuiltLines);
        int newSuffixStart = prefixCount + rebuiltLines.size();
        float newEndTop = cacheLineCachesRange(prefixCount, newSuffixStart, top, getParagraphStart(reflowStart));
        float heightDelta = newEndTop - top - removedHeight;
        for (int i = newSuffixStart; i < lines.size(); i++) {
            VisualLine line = lines.get(i);
            line.start += delta;
            line.end += delta;
            line.paragraphStart += delta;
            line.paragraphEnd += delta;
            line.top += heightDelta;
        }
        contentLinesHeight += heightDelta;
        int removedCount = suffixStart - prefixCount;
        int addedCount = rebuiltLines.size();
        if (oldFirstLine < prefixCount) firstLineShowing = oldFirstLine;
        else if (oldFirstLine >= suffixStart) firstLineShowing = oldFirstLine + addedCount - removedCount;
        else firstLineShowing = prefixCount;
    }

    private int findVisualLineIndexForOffset(int offset) {
        if (lines.isEmpty()) return 0;
        int low = 0;
        int high = lines.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (lines.get(middle).start <= offset) low = middle + 1;
            else high = middle;
        }
        int index = Math.max(0, low - 1);
        if (index + 1 < lines.size() && offset == lines.get(index).end
            && lines.get(index + 1).start == offset) {
            index++;
        }
        return index;
    }

    private int findVisualLineStartingAt(int offset) {
        int low = 0;
        int high = lines.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int start = lines.get(middle).start;
            if (start < offset) low = middle + 1;
            else if (start > offset) high = middle - 1;
            else return middle;
        }
        return -1;
    }

    private int buildAffectedLinesIncremental(int rangeStart, int rangeEnd, int editStart, int oldEnd,
                                              int insertedLength, int delta, List<VisualLine> target) {
        if (rangeStart >= rangeEnd) {
            target.add(new VisualLine(rangeStart, rangeStart));
            return -1;
        }
        int cursor = rangeStart;
        int changedEnd = editStart + insertedLength;
        while (cursor < rangeEnd) {
            int paragraphStart = getParagraphStart(cursor);
            int paragraphEnd = Math.min(getParagraphEnd(paragraphStart), rangeEnd);
            TextFormat paragraphFormat = resolveParagraphFormat(paragraphStart, paragraphEnd);
            boolean fastWrap = wordWrap && canUseFastWrap(paragraphStart, paragraphEnd);
            String paragraphDisplay = fastWrap ? null : displayText.substring(paragraphStart, paragraphEnd);
            FontManager.FontFace fastFace = fastWrap
                ? (defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont()))
                : null;
            float fastSize = fastWrap ? (defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize()) : 0f;
            if (paragraphStart == paragraphEnd) {
                target.add(new VisualLine(paragraphStart, paragraphEnd));
            }
            while (cursor < paragraphEnd) {
                if (cursor >= changedEnd && cursor - delta >= oldEnd) {
                    int oldOffset = cursor - delta;
                    int candidate = findVisualLineStartingAt(oldOffset);
                    if (candidate < 0) candidate = findVisualLineStartingAtOrAfter(oldOffset);
                    if (candidate >= 0 && canReuseVisualLineSuffix(candidate, delta, oldEnd)) {
                        VisualLine line = lines.get(candidate);
                        int newCandidateStart = line.start + delta;
                        float expectedLeft = getParagraphLineLeft(paragraphFormat, cursor == paragraphStart);
                        boolean compatible = line.paragraphFormat != null
                            && line.paragraphFormat.equals(paragraphFormat)
                            && nearlyEqual(line.left, expectedLeft)
                            && nearlyEqual(line.rightMargin, value(paragraphFormat.getRightMargin()));
                        if (compatible && newCandidateStart > cursor && newCandidateStart <= paragraphEnd) {
                            boolean exactBoundary = newCandidateStart == cursor;
                            boolean safeBridge = exactBoundary || canUseNearWrapSync(cursor, newCandidateStart,
                                Math.max(1f, getWidth() - expectedLeft - 4f - value(paragraphFormat.getRightMargin())),
                                fastWrap, fastFace, fastSize);
                            if (safeBridge) {
                                if (!exactBoundary) target.add(new VisualLine(cursor, newCandidateStart));
                                return candidate;
                            }
                        } else if (compatible && newCandidateStart == cursor) {
                            return candidate;
                        }
                    }
                }
                int lineEnd;
                if (!wordWrap) {
                    lineEnd = paragraphEnd;
                } else {
                    float left = getParagraphLineLeft(paragraphFormat, cursor == paragraphStart);
                    float right = value(paragraphFormat.getRightMargin());
                    float available = Math.max(1f, getWidth() - left - 4f - right);
                    int[] wrap = fastWrap
                        ? findWrappedLineEndFast(paragraphStart, paragraphEnd, cursor, available, fastFace, fastSize)
                        : findWrappedLineEndWithTabs(paragraphDisplay, paragraphStart, paragraphEnd, cursor, available);
                    lineEnd = wrap[0];
                    if (lineEnd < paragraphEnd && wrap[1] > cursor) lineEnd = wrap[1];
                    if (lineEnd <= cursor) {
                        lineEnd = Math.min(paragraphEnd, GraphemeSegmenter.next(displayText, cursor));
                    }
                }
                target.add(new VisualLine(cursor, lineEnd));
                cursor = lineEnd;
            }
            if (paragraphEnd < rangeEnd && text.charAt(paragraphEnd) == '\n') {
                cursor = paragraphEnd + 1;
                if (cursor == rangeEnd) {
                    target.add(new VisualLine(cursor, cursor));
                    break;
                }
            } else {
                break;
            }
        }
        return -1;
    }

    private int findVisualLineStartingAtOrAfter(int offset) {
        int low = 0;
        int high = lines.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (lines.get(middle).start < offset) low = middle + 1;
            else high = middle;
        }
        return low < lines.size() ? low : -1;
    }

    private boolean canUseNearWrapSync(int start, int end, float available, boolean fastWrap,
                                       FontManager.FontFace face, float size) {
        if (!fastWrap || end <= start || end > displayText.length()) return false;
        String bridge = displayText.substring(start, end);
        float width = renderer.measureText(bridge, face, size).getWidth();
        return Float.isFinite(width) && Float.isFinite(available) && width <= available + WRAP_WIDTH_EPSILON;
    }

    private boolean canReuseVisualLineSuffix(int oldStartIndex, int delta, int oldEnd) {
        if (!hasFormatRanges() && tabCount == 0 && text.newlineCount() == 0) return true;
        int paragraphStart = -1;
        int paragraphEnd = -1;
        TextFormat paragraphFormat = null;
        for (int i = oldStartIndex; i < lines.size(); i++) {
            VisualLine line = lines.get(i);
            if (line.start < oldEnd) return false;
            int newStart = line.start + delta;
            int newEnd = line.end + delta;
            if (newStart < 0 || newEnd < newStart || newEnd > text.length()) return false;
            if (paragraphStart < 0 || newStart > paragraphEnd) {
                paragraphStart = getParagraphStart(newStart);
                paragraphEnd = getParagraphEnd(paragraphStart);
                paragraphFormat = resolveParagraphFormat(paragraphStart, paragraphEnd);
            }
            if (newEnd > paragraphEnd || line.paragraphFormat == null
                || !line.paragraphFormat.equals(paragraphFormat)) return false;
            float expectedLeft = getParagraphLineLeft(paragraphFormat, newStart == paragraphStart);
            if (!nearlyEqual(line.left, expectedLeft)
                || !nearlyEqual(line.rightMargin, value(paragraphFormat.getRightMargin()))) return false;
        }
        return true;
    }

    private void updateReusedLineParagraphs(int startIndex, int endIndex) {
        if (!hasFormatRanges() && tabCount == 0 && text.newlineCount() == 0) return;
        int paragraphStart = -1;
        int paragraphEnd = -1;
        TextFormat paragraphFormat = null;
        for (int i = startIndex; i < endIndex; i++) {
            VisualLine line = lines.get(i);
            if (paragraphStart < 0 || line.start > paragraphEnd) {
                paragraphStart = getParagraphStart(line.start);
                paragraphEnd = getParagraphEnd(paragraphStart);
                paragraphFormat = resolveParagraphFormat(paragraphStart, paragraphEnd);
            }
            line.paragraphStart = paragraphStart;
            line.paragraphEnd = paragraphEnd;
            line.firstInParagraph = line.start == paragraphStart;
            line.paragraphFormat = paragraphFormat;
        }
    }

    private float getParagraphLineLeft(TextFormat paragraphFormat, boolean firstLine) {
        float left = 4f + value(paragraphFormat.getLeftMargin())
            + value(paragraphFormat.getBlockIndent()) + getBulletWidth(paragraphFormat);
        if (firstLine) left += value(paragraphFormat.getIndent());
        return left;
    }

    private boolean nearlyEqual(float first, float second) {
        return Math.abs(first - second) < 0.01f;
    }

    private float cacheLineCachesRange(int from, int to, float top, int initialParagraphStart) {
        int paragraphStart = initialParagraphStart;
        int paragraphEnd = getParagraphEnd(paragraphStart);
        TextFormat paragraphFormat = resolveParagraphFormat(paragraphStart, paragraphEnd);
        for (int i = from; i < to; i++) {
            VisualLine line = lines.get(i);
            if (line.start > paragraphEnd) {
                paragraphStart = line.start;
                paragraphEnd = getParagraphEnd(paragraphStart);
                paragraphFormat = resolveParagraphFormat(paragraphStart, paragraphEnd);
            }
            line.paragraphStart = paragraphStart;
            line.paragraphEnd = paragraphEnd;
            line.firstInParagraph = line.start == paragraphStart;
            line.paragraphFormat = paragraphFormat;
            cacheVisualLine(line, top);
            top += line.height;
        }
        return top;
    }

    private float cacheParagraphLines(List<VisualLine> target, float top, int paragraphStart, int paragraphEnd, TextFormat paragraphFormat) {
        for (VisualLine line : target) {
            line.paragraphStart = paragraphStart;
            line.paragraphEnd = paragraphEnd;
            line.firstInParagraph = line.start == paragraphStart;
            line.paragraphFormat = paragraphFormat;
            cacheVisualLine(line, top);
            top += line.height;
        }
        return top;
    }

    private void cacheVisualLine(VisualLine line, float top) {
        line.top = top;
        line.displayText = singleLineChunked && !multiline ? "" : displayText.substring(line.start, line.end);
        calculateLineMetrics(line);
        line.height += line.extraHeight;
        line.textWidth = singleLineChunked && !multiline
            ? singleLineChunkWidth
            : measureWidth(line.displayText, line.start);
        TextFormat paragraphFormat = line.paragraphFormat;
        line.left = 4f + value(paragraphFormat.getLeftMargin()) + value(paragraphFormat.getBlockIndent()) + getBulletWidth(paragraphFormat);
        if (line.firstInParagraph) line.left += value(paragraphFormat.getIndent());
        line.left += line.floatLeftInset;
        line.rightMargin = value(paragraphFormat.getRightMargin()) + line.floatRightInset;
        float available = Math.max(1f, getWidth() - line.left - 4f - line.rightMargin);
        if (paragraphFormat.getAlign() == TextFormat.Align.CENTER) line.alignmentOffset = Math.max(0f, (available - line.textWidth) * 0.5f);
        else if (paragraphFormat.getAlign() == TextFormat.Align.RIGHT) line.alignmentOffset = Math.max(0f, available - line.textWidth);
        else line.alignmentOffset = 0f;
    }


    private boolean hasFormatRanges() {
        return !textFormats.isEmpty() || htmlContent.hasLinkStateFormats();
    }

    private boolean canUseFastWrap(int paragraphStart, int paragraphEnd) {
        return !hasHtmlImageInRange(paragraphStart, paragraphEnd) && !hasFormatRanges()
            && !hasTabInRange(paragraphStart, paragraphEnd) && value(defaultTextFormat.getLetterSpacing()) == 0f;
    }

    private boolean hasTabInRange(int start, int end) {
        if (password || tabCount == 0 || start >= end) return false;
        int tab = displayText.indexOf('\t', start);
        return tab >= 0 && tab < end;
    }

    private int countTabs(String value, int start, int end) {
        return countTabs((CharSequence)value, start, end);
    }

    private int countTabs(CharSequence value, int start, int end) {
        int count = 0;
        for (int i = Math.max(0, start); i < Math.min(value.length(), end); i++) if (value.charAt(i) == '\t') count++;
        return count;
    }

    private int[] findWrappedLineEndFast(int paragraphStart, int paragraphEnd, int lineStart,
                                         float available, FontManager.FontFace face, float size) {
        if (lineStart >= paragraphEnd) return new int[]{lineStart, -1};
        int lookAhead = clamp((int)(available / Math.max(1f, size * 0.28f)) + 128, 256, 4096);
        String window;
        int offset;
        float origin;
        float direction;
        while (true) {
            int windowEnd = Math.min(paragraphEnd, lineStart + lookAhead);
            if (windowEnd < paragraphEnd) windowEnd = GraphemeSegmenter.next(displayText, windowEnd);
            windowEnd = Math.min(paragraphEnd, windowEnd);
            window = displayText.substring(lineStart, windowEnd);
            origin = renderer.measureTextOffsetAtBoundary(window, face, size, 0);
            float endCoordinate = renderer.measureTextOffsetAtBoundary(window, face, size, window.length());
            direction = endCoordinate >= origin ? 1f : -1f;
            float targetCoordinate = origin + direction * available;
            offset = renderer.getTextOffsetAtCoordDirect(window, face, size, targetCoordinate);
            offset = GraphemeSegmenter.snapNearest(window, clamp(offset, 0, window.length()));
            while (offset > 0) {
                float coordinate = renderer.measureTextOffsetAtBoundary(window, face, size, offset);
                if (Math.max(0f, (coordinate - origin) * direction) <= available) break;
                offset = GraphemeSegmenter.previous(window, offset);
            }
            while (offset < window.length()) {
                int next = GraphemeSegmenter.next(window, offset);
                if (next <= offset) break;
                float coordinate = renderer.measureTextOffsetAtBoundary(window, face, size, next);
                if (Math.max(0f, (coordinate - origin) * direction) > available) break;
                offset = next;
            }
            if (offset < window.length() || windowEnd >= paragraphEnd || lookAhead >= 65536) break;
            lookAhead = Math.min(65536, lookAhead * 2);
        }
        if (offset <= 0) offset = GraphemeSegmenter.next(window, 0);
        int lastWhitespace = -1;
        int cursor = 0;
        while (cursor < offset) {
            int next = GraphemeSegmenter.next(window, cursor);
            if (next <= cursor) break;
            if (Character.isWhitespace(window.codePointAt(cursor))) lastWhitespace = lineStart + next;
            cursor = next;
        }
        return new int[]{lineStart + offset, lastWhitespace};
    }

    private int[] findWrappedLineEndWithTabs(CharSequence paragraph, int paragraphStart, int paragraphEnd, int lineStart, float available) {
        int cursor = lineStart;
        int lastWhitespace = -1;
        float width = 0f;
        while (cursor < paragraphEnd) {
            if (displayText.charAt(cursor) == '\t') {
                TextFormat format = resolveFormat(cursor);
                FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
                float size = format.getSize() == null ? fontSize : format.getSize();
                float nextWidth = width + getTabAdvance(width, format, face, size);
                int next = paragraphStart + GraphemeSegmenter.next(paragraph, cursor - paragraphStart);
                if (nextWidth > available && cursor > lineStart) break;
                width = nextWidth;
                cursor = next;
                continue;
            }
            TextFormat format = hasFormatRanges() ? resolveFormat(cursor) : defaultTextFormat;
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            float spacing = value(format.getLetterSpacing());
            int runEnd = cursor;
            while (runEnd < paragraphEnd && displayText.charAt(runEnd) != '\t'
                && (runEnd == cursor || !hasFormatRanges() || resolveFormat(runEnd).equals(format))) {
                int next = paragraphStart + GraphemeSegmenter.next(paragraph, runEnd - paragraphStart);
                if (runEnd > cursor && next - cursor > MAX_TAB_MEASURE_CHUNK_CHARS) break;
                runEnd = next;
            }
            String runText = displayText.substring(cursor, runEnd);
            float runOrigin = renderer.measureTextOffset(runText, face, size, 0);
            float direction = renderer.measureTextOffset(runText, face, size, runText.length()) >= runOrigin ? 1f : -1f;
            int runCursor = cursor;
            if (spacing == 0f) {
                float runStartWidth = width;
                while (runCursor < runEnd) {
                    int next = paragraphStart + GraphemeSegmenter.next(paragraph, runCursor - paragraphStart);
                    float shaped = renderer.measureTextOffset(runText, face, size, next - cursor);
                    float nextWidth = runStartWidth + Math.max(0f, (shaped - runOrigin) * direction);
                    if (nextWidth > available && runCursor > lineStart) return new int[]{runCursor, lastWhitespace};
                    width = nextWidth;
                    if (Character.isWhitespace(displayText.codePointAt(runCursor))) lastWhitespace = next;
                    runCursor = next;
                }
            } else {
                while (runCursor < runEnd) {
                    int next = paragraphStart + GraphemeSegmenter.next(paragraph, runCursor - paragraphStart);
                    float glyphWidth = renderer.measureText(displayText.substring(runCursor, next), face, size).getWidth();
                    boolean continuesRun = next < runEnd || (next == runEnd && runEnd < paragraphEnd
                        && displayText.charAt(runEnd) != '\t'
                        && (!hasFormatRanges() || resolveFormat(runEnd).equals(format)));
                    float nextWidth = width + glyphWidth + (continuesRun ? spacing : 0f);
                    if (nextWidth > available && runCursor > lineStart) return new int[]{runCursor, lastWhitespace};
                    width = nextWidth;
                    if (Character.isWhitespace(displayText.codePointAt(runCursor))) lastWhitespace = next;
                    runCursor = next;
                }
            }
            cursor = runEnd;
        }
        return new int[]{cursor, lastWhitespace};
    }

    private float[] buildParagraphPrefixWidths(int start, int end, String source) {
        if (hasTabInRange(start, end)) return null;
        if (!hasFormatRanges()) return buildDefaultPrefixWidths(start, end, source);
        float[] prefix = new float[end - start + 1];
        float x = 0f;
        int index = start;
        while (index < end) {
            TextFormat format = resolveFormat(index);
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            float spacing = value(format.getLetterSpacing());
            int runEnd = index;
            while (runEnd < end && displayText.charAt(runEnd) != '\t') {
                if (runEnd > index && !resolveFormat(runEnd).equals(format)) break;
                int next = start + GraphemeSegmenter.next(source, runEnd - start);
                if (next <= runEnd) {
                    throw new IllegalStateException("Paragraph prefix layout did not advance at a grapheme boundary.");
                }
                runEnd = next;
            }
            if (runEnd <= index) {
                throw new IllegalStateException("Formatted prefix layout did not advance at a grapheme boundary.");
            }
            String runText = displayText.substring(index, runEnd);
            float runStartX = x;
            if (spacing == 0f) {
                float origin = renderer.measureTextOffset(runText, face, size, 0);
                float direction = renderer.measureTextOffset(runText, face, size, runText.length()) >= origin ? 1f : -1f;
                int cursor = index;
                while (cursor < runEnd) {
                    int next = start + GraphemeSegmenter.next(source, cursor - start);
                    float shapedX = renderer.measureTextOffset(runText, face, size, next - index);
                    x = runStartX + Math.max(0f, (shapedX - origin) * direction);
                    for (int i = cursor + 1; i < next; i++) prefix[i - start] = prefix[cursor - start];
                    prefix[next - start] = x;
                    cursor = next;
                }
            } else {
                int cursor = index;
                while (cursor < runEnd) {
                    int next = start + GraphemeSegmenter.next(source, cursor - start);
                    float glyphWidth = renderer.measureText(displayText.substring(cursor, next), face, size).getWidth();
                    x += glyphWidth;
                    if (next < runEnd) x += spacing;
                    for (int i = cursor + 1; i < next; i++) prefix[i - start] = prefix[cursor - start];
                    prefix[next - start] = x;
                    cursor = next;
                }
            }
            index = runEnd;
        }
        return prefix;
    }

    private float[] buildDefaultPrefixWidths(int start, int end, String source) {
        float[] prefix = new float[end - start + 1];
        FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
        float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
        float spacing = value(defaultTextFormat.getLetterSpacing());
        String runText = displayText.substring(start, end);
        int boundaryCount = 1;
        for (int offset = 0; offset < source.length();) {
            offset = GraphemeSegmenter.next(source, offset);
            boundaryCount++;
        }
        int[] boundaries = new int[boundaryCount];
        int boundaryIndex = 1;
        for (int offset = 0; offset < source.length();) {
            offset = GraphemeSegmenter.next(source, offset);
            boundaries[boundaryIndex++] = offset;
        }
        if (spacing == 0f) {
            float[] positions = renderer.measureTextOffsetsAtBoundaries(runText, face, size, boundaries);
            float origin = positions[0];
            float direction = positions[positions.length - 1] >= origin ? 1f : -1f;
            for (int i = 0; i < boundaries.length - 1; i++) {
                int offset = boundaries[i];
                int next = boundaries[i + 1];
                float width = Math.max(0f, (positions[i + 1] - origin) * direction);
                for (int j = offset + 1; j < next; j++) {
                    prefix[j] = prefix[offset];
                }
                prefix[next] = width;
            }
        } else {
            float x = 0f;
            for (int i = 0; i < boundaries.length - 1; i++) {
                int offset = boundaries[i];
                int next = boundaries[i + 1];
                x += renderer.measureText(displayText.substring(start + offset, start + next), face, size).getWidth();
                if (next < source.length()) x += spacing;
                for (int j = offset + 1; j < next; j++) {
                    prefix[j] = prefix[offset];
                }
                prefix[next] = x;
            }
        }
        return prefix;
    }

    private void computeLineCaches() {
        contentLinesHeight = cacheLineCachesRange(0, lines.size(), 0f, 0);
        float maximum = 0f;
        for (VisualLine line : lines) maximum = Math.max(maximum, line.textWidth);
        maximumLineWidth = maximum;
        maximumLineWidthDirty = false;
    }

    private void updateHtmlImagePlacementTops() {
        for (HtmlImagePlacement placement : htmlImagePlacements) {
            int lineIndex = getVisualLineForIndex(placement.paragraphStart);
            float paragraphTop = lineIndex >= 0 && lineIndex < lines.size() ? lines.get(lineIndex).top : 0f;
            placement.absoluteTop = paragraphTop + placement.relativeTop;
            contentLinesHeight = Math.max(contentLinesHeight, placement.absoluteTop
                + placement.height + placement.image.getVerticalSpace());
        }
    }

    private void calculateLineMetrics(VisualLine line) {
        TextFormat paragraphFormat = line.paragraphFormat;
        if (singleLineChunked && !multiline) {
            FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
            float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
            FontMetrics fontMetrics = renderer.measureFont(face, size);
            line.ascent = fontMetrics.getAscent();
            line.descent = fontMetrics.getDescent();
            line.leading = Math.max(0f, fontMetrics.getLeading()) + value(defaultTextFormat.getLeading());
            line.inkTop = singleLineChunkInkTop;
            line.height = Math.max(1f, line.descent - line.ascent + line.leading);
            return;
        }
        if (!hasFormatRanges() && line.start < line.end && !hasTabInRange(line.start, line.end)
            && !hasHtmlImageInRange(line.start, line.end)) {
            FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
            float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
            FontMetrics fontMetrics = renderer.measureFont(face, size);
            line.ascent = fontMetrics.getAscent();
            line.descent = fontMetrics.getDescent();
            line.leading = Math.max(0f, fontMetrics.getLeading()) + value(defaultTextFormat.getLeading());
            line.inkTop = containsNonWhitespace(line.displayText) ? renderer.measureText(line.displayText, face, size).getTextTop() : line.ascent;
            line.height = Math.max(1f, line.descent - line.ascent + line.leading);
            return;
        }
        if (line.start == line.end) {
            FontManager.FontFace face = paragraphFormat.getFont() == null ? font : fonts.getFont(paragraphFormat.getFont());
            float size = paragraphFormat.getSize() == null ? fontSize : paragraphFormat.getSize();
            FontMetrics fontMetrics = renderer.measureFont(face, size);
            line.ascent = fontMetrics.getAscent();
            line.descent = fontMetrics.getDescent();
            line.leading = Math.max(0f, fontMetrics.getLeading()) + value(paragraphFormat.getLeading());
            line.inkTop = line.ascent;
            line.height = Math.max(1f, line.descent - line.ascent + line.leading);
            return;
        }
        float ascent = 0f;
        float descent = 0f;
        float leading = 0f;
        float inkTop = Float.POSITIVE_INFINITY;
        boolean hasMetrics = false;
        boolean hasInk = false;
        float inlineImageHeight = 0f;
        String lineSource = text.substring(line.start, line.end);
        int index = line.start;
        while (index < line.end) {
            int codePoint = displayText.codePointAt(index);
            HtmlText.InlineImage inlineImage = getHtmlImageAt(index);
            if (codePoint == 0xFFFC && inlineImage != null) {
                if (!inlineImage.isFloating() || !multiline) {
                    inlineImageHeight = Math.max(inlineImageHeight,
                        getHtmlImageHeight(inlineImage) + inlineImage.getVerticalSpace() * 2f);
                }
                index++;
                continue;
            }
            if (codePoint == '\t') {
                index = line.start + GraphemeSegmenter.next(lineSource, index - line.start);
                continue;
            }
            TextFormat format = resolveFormat(index);
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            int runEnd = line.start + GraphemeSegmenter.next(lineSource, index - line.start);
            while (runEnd < line.end && displayText.charAt(runEnd) != '\t' && getHtmlImageAt(runEnd) == null) {
                TextFormat nextFormat = resolveFormat(runEnd);
                FontManager.FontFace nextFont = nextFormat.getFont() == null ? font : fonts.getFont(nextFormat.getFont());
                float nextSize = nextFormat.getSize() == null ? fontSize : nextFormat.getSize();
                if (!nextFont.getKey().equals(face.getKey()) || Float.compare(nextSize, size) != 0) break;
                runEnd = line.start + GraphemeSegmenter.next(lineSource, runEnd - line.start);
            }
            if (runEnd <= index) {
                throw new IllegalStateException("Line metrics did not advance at a grapheme boundary.");
            }
            FontMetrics fontMetrics = renderer.measureFont(face, size);
            ascent = Math.min(ascent, fontMetrics.getAscent());
            descent = Math.max(descent, fontMetrics.getDescent());
            leading = Math.max(leading, fontMetrics.getLeading());
            hasMetrics = true;
            String runText = displayText.substring(index, runEnd);
            if (containsNonWhitespace(runText)) {
                inkTop = Math.min(inkTop, renderer.measureText(runText, face, size).getTextTop());
                hasInk = true;
            }
            index = runEnd;
        }
        if (!hasMetrics) {
            FontManager.FontFace face = paragraphFormat.getFont() == null ? font : fonts.getFont(paragraphFormat.getFont());
            float size = paragraphFormat.getSize() == null ? fontSize : paragraphFormat.getSize();
            FontMetrics fontMetrics = renderer.measureFont(face, size);
            ascent = fontMetrics.getAscent();
            descent = fontMetrics.getDescent();
            leading = fontMetrics.getLeading();
        }
        line.ascent = ascent;
        line.descent = descent;
        line.leading = Math.max(0f, leading) + value(paragraphFormat.getLeading());
        line.inkTop = hasInk && Float.isFinite(inkTop) ? inkTop : ascent;
        line.height = Math.max(Math.max(1f, descent - ascent + line.leading), inlineImageHeight);
    }

    private boolean containsNonWhitespace(String value) {
        for (int index = 0; index < value.length();) {
            int codePoint = value.codePointAt(index);
            if (!Character.isWhitespace(codePoint)) return true;
            index += Character.charCount(codePoint);
        }
        return false;
    }

    private float getTotalLinesHeight() {
        return contentLinesHeight;
    }

    private float contentHeight() {
        return getTotalLinesHeight() + TEXT_VERTICAL_PADDING * 2f;
    }

    private int getVisibleLineCount(int firstLine) {
        if (lines.isEmpty()) {
            return 0;
        }
        float availableHeight = Math.max(0f, getHeight() - TEXT_VERTICAL_PADDING * 2f);
        float usedHeight = 0f;
        int count = 0;
        for (int i = Math.max(0, firstLine); i < lines.size(); i++) {
            float height = getLineHeight(i);
            if (count > 0 && usedHeight + height > availableHeight) {
                break;
            }
            usedHeight += height;
            count++;
            if (usedHeight >= availableHeight) {
                break;
            }
        }
        return Math.max(1, count);
    }

    private int getMaxFirstLineShowing() {
        if (!multiline || lines.size() <= 1) return 0;
        float availableHeight = Math.max(0f, getHeight() - TEXT_VERTICAL_PADDING * 2f);
        float minimumTop = Math.max(0f, contentLinesHeight - availableHeight);
        int low = 0;
        int high = lines.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (lines.get(middle).top < minimumTop) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private int getLineIndexAtScrollOffset(float offset) {
        if (lines.isEmpty() || offset <= 0f) return 0;
        int low = 0;
        int high = lines.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            VisualLine line = lines.get(middle);
            float midpoint = line.top + line.height * 0.5f;
            if (offset < midpoint) high = middle;
            else low = middle + 1;
        }
        return low;
    }

    private void setFirstLineShowing(int lineIndex) {
        if (lines.isEmpty()) {
            firstLineShowing = 0;
            scrollY = 0f;
            return;
        }
        firstLineShowing = clamp(lineIndex, 0, getMaxFirstLineShowing());
        scrollY = getLineTop(firstLineShowing);
    }

    private float getMaxScrollY() {
        return getLineTop(getMaxFirstLineShowing());
    }

    private float clampScroll(float value) {
        setFirstLineShowing(getLineIndexAtScrollOffset(value));
        return scrollY;
    }

    private void ensureCaretVisible() {
        if (lines.isEmpty()) return;
        if (!multiline) {
            float viewportWidth = Math.max(1f, getWidth() - getLineLeft(lines.get(0)) - 4f - getLineRightMargin(lines.get(0)));
            int safeCaretPosition = clamp(caretPosition, 0, displayText.length());
            float caretX = getLineOffsetX(lines.get(0), safeCaretPosition);
            if (caretX < scrollX) scrollX = caretX;
            else if (caretX > scrollX + viewportWidth) scrollX = caretX - viewportWidth;
            float textWidth = getLineTextWidth(lines.get(0));
            scrollX = textWidth <= viewportWidth ? 0f : Math.max(0f, Math.min(scrollX, textWidth - viewportWidth));
            firstLineShowing = 0;
            scrollY = 0f;
            return;
        }
        int lineIndex = getCaretLineIndex();
        if (wordWrap) {
            scrollX = 0f;
        } else {
            VisualLine currentLine = lines.get(lineIndex);
            int safeCaretPosition = clamp(caretPosition, currentLine.start, currentLine.end);
            float caretX = getLineOffsetX(currentLine, safeCaretPosition);
            float viewportWidth = Math.max(1f, getWidth() - getLineLeft(currentLine) - 4f - getLineRightMargin(currentLine));
            if (caretX < scrollX) scrollX = caretX;
            else if (caretX > scrollX + viewportWidth) scrollX = caretX - viewportWidth;
            scrollX = clampScrollX(scrollX);
        }
        int visibleLines = getVisibleLineCount(firstLineShowing);
        int lastVisibleLine = firstLineShowing + visibleLines - 1;
        if (lineIndex < firstLineShowing) setFirstLineShowing(lineIndex);
        else if (lineIndex > lastVisibleLine) setFirstLineShowing(lineIndex - visibleLines + 1);
        else scrollY = getLineTop(firstLineShowing);
    }

    private int getVisualLineForIndex(int index) {
        if (lines.isEmpty()) return 0;
        int safeIndex = clamp(index, 0, text.length());
        int low = 0;
        int high = lines.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (lines.get(middle).start <= safeIndex) low = middle + 1;
            else high = middle;
        }
        int lineIndex = Math.max(0, low - 1);
        VisualLine line = lines.get(lineIndex);
        if (lineIndex + 1 < lines.size() && safeIndex == line.end && lines.get(lineIndex + 1).start == safeIndex) {
            return lineIndex + 1;
        }
        return lineIndex;
    }

    private void moveCaretHorizontal(int direction, boolean extendSelection) {
        if (multiline) {
            int lineIndex = getCaretLineIndex();
            VisualLine line = lines.get(lineIndex);

            if (direction > 0 && caretPosition == line.end && lineIndex + 1 < lines.size()
                && lines.get(lineIndex + 1).start == caretPosition) {
                caretLineHint = lineIndex + 1;
                if (!extendSelection) selectionAnchor = caretPosition;
                preferredCaretX = -1f;
                ensureCaretVisible();
                return;
            }

            if (direction < 0 && caretPosition == line.start && lineIndex > 0
                && lines.get(lineIndex - 1).end == caretPosition) {
                caretLineHint = lineIndex - 1;
                if (!extendSelection) selectionAnchor = caretPosition;
                preferredCaretX = -1f;
                ensureCaretVisible();
                return;
            }
        }

        int previousLineIndex = multiline ? getCaretLineIndex() : 0;
        VisualLine previousLine = multiline && !lines.isEmpty() ? lines.get(previousLineIndex) : null;
        int target = direction < 0
            ? GraphemeSegmenter.previous(text, caretPosition)
            : GraphemeSegmenter.next(text, caretPosition);
        moveCaret(target, extendSelection);

        if (multiline && previousLine != null && direction > 0
            && target == previousLine.end && previousLineIndex + 1 < lines.size()
            && lines.get(previousLineIndex + 1).start == target) {
            caretLineHint = previousLineIndex;
        } else if (multiline && previousLine != null && direction < 0
            && target == previousLine.start && previousLineIndex > 0
            && lines.get(previousLineIndex - 1).end == target) {
            caretLineHint = previousLineIndex;
        }
    }

    private void moveCaretVertical(int direction, boolean extendSelection) {
        if (!multiline || lines.isEmpty()) {
            moveCaret(direction < 0 ? 0 : text.length(), extendSelection);
            return;
        }

        int currentLineIndex = getCaretLineIndex();
        VisualLine currentLine = lines.get(currentLineIndex);
        int currentOffset = clamp(caretPosition, currentLine.start, currentLine.end);
        float currentX = getLineOffsetX(currentLine, currentOffset);

        if (preferredCaretX < 0f) {
            preferredCaretX = currentX;
        }

        int targetLineIndex = clamp(currentLineIndex + direction, 0, lines.size() - 1);
        VisualLine targetLine = lines.get(targetLineIndex);
        int target = getTextIndexAtLineX(targetLine, preferredCaretX);

        caretPosition = target;
        caretLineHint = targetLineIndex;
        if (!extendSelection || !selectable) {
            selectionAnchor = target;
        }
        ensureCaretVisible();
        notifySelectionChanged();
    }

    private boolean multilineKey(int keycode) {
        if (keycode != Input.Keys.ENTER && keycode != Input.Keys.NUMPAD_ENTER) {
            return false;
        }

        TextFieldEvent event = dispatchEvent(EventType.ENTER, null);
        if (!event.isDefaultPrevented() && multiline && editable) {
            replaceUserInput("\n", EditType.OTHER);
            ensureCaretVisible();
        }

        breakHistoryMerge();
        resetCursorBlink();
        return true;
    }


    private static final class SingleLineChunk {
        private int start;
        private int end;
        private String text;
        private float width;
        private float prefixWidth;
        private float inkTop;
    }

    private static final class HtmlImagePlacement {
        private final HtmlText.InlineImage image;
        private final int paragraphStart;
        private final float x;
        private final float relativeTop;
        private final float width;
        private final float height;
        private float absoluteTop;

        private HtmlImagePlacement(HtmlText.InlineImage image, int paragraphStart, float x, float relativeTop,
                                   float width, float height) {
            this.image = image;
            this.paragraphStart = paragraphStart;
            this.x = x;
            this.relativeTop = relativeTop;
            this.width = width;
            this.height = height;
            this.absoluteTop = relativeTop;
        }
    }

    private static final class ActiveFloat {
        private final HtmlText.InlineImage image;
        private final float top;
        private final float width;
        private final float height;

        private ActiveFloat(HtmlText.InlineImage image, float top, float width, float height) {
            this.image = image;
            this.top = top;
            this.width = width;
            this.height = height;
        }
    }

    private static final class VisualLine {
        private int start;
        private int end;
        private int paragraphStart;
        private int paragraphEnd;
        private boolean firstInParagraph;
        private TextFormat paragraphFormat;
        private String displayText;
        private float top;
        private float ascent;
        private float descent;
        private float leading;
        private float height;
        private float inkTop;
        private float textWidth;
        private float left;
        private float rightMargin;
        private float alignmentOffset;
        private float floatLeftInset;
        private float floatRightInset;
        private float extraHeight;

        private VisualLine(int start, int end) {
            this.start = start;
            this.end = end;
        }
    }

    private TextFieldEvent dispatchEvent(EventType type) {
        return dispatchEvent(type, null);
    }

    private TextFieldEvent dispatchEvent(EventType type, String inputText) {
        return dispatchEvent(new TextFieldEvent(this, type, inputText));
    }

    private TextFieldEvent dispatchEvent(TextFieldEvent event) {
        EventType type = event.getType();
        if (listener != null) {
            switch (type) {
                case CHANGE: listener.onChange(event); break;
                case TEXT_INPUT: listener.onTextInput(event); break;
                case FOCUS: listener.onFocus(event); break;
                case FOCUS_LOST: listener.onFocusLost(event); break;
                case FOCUS_IN: listener.onFocusIn(event); break;
                case FOCUS_OUT: listener.onFocusOut(event); break;
                case LINK_CLICK: listener.onLinkClick(event); break;
                case ENTER: listener.onEnter(event); break;
                case SELECTION_CHANGED: listener.onSelectionChanged(event); break;
                case COPY: listener.onCopy(event); break;
                case CUT: listener.onCut(event); break;
                case PASTE: listener.onPaste(event); break;
                case SELECT_ALL: listener.onSelectAll(event); break;
                case CLEAR: listener.onClear(event); break;
                case SCROLL: listener.onScroll(event); break;
                default: break;
            }
        }

        List<EventListener> eventHandlers = eventListeners.get(type);
        if (eventHandlers != null) {
            for (EventListener eventHandler : new ArrayList<>(eventHandlers)) {
                eventHandler.handle(event);
            }
        }
        return event;
    }

    private void notifySelectionChanged() {
        if (notifiedCaretPosition == caretPosition && notifiedSelectionAnchor == selectionAnchor) return;
        notifiedCaretPosition = caretPosition;
        notifiedSelectionAnchor = selectionAnchor;
        dispatchEvent(EventType.SELECTION_CHANGED);
    }

    private void notifyScrollChanged() {
        if (Math.abs(notifiedScrollX - scrollX) < 0.01f && Math.abs(notifiedScrollY - scrollY) < 0.01f) {
            return;
        }
        notifiedScrollX = scrollX;
        notifiedScrollY = scrollY;
        dispatchEvent(EventType.SCROLL);
    }

    private void updateFocusState() {
        boolean focused = isFocused();
        if (focused == wasFocused) {
            return;
        }

        wasFocused = focused;
        resetCursorBlink();

        if (focused) {
            dispatchEvent(EventType.FOCUS);
            dispatchEvent(EventType.FOCUS_IN);
        } else {
            pendingHighSurrogate = 0;
            resetKeyRepeat();
            resetModifierState();
            breakHistoryMerge();
            dispatchEvent(EventType.FOCUS_LOST);
            dispatchEvent(EventType.FOCUS_OUT);
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    @Override
    protected void sizeChanged() {
        super.sizeChanged();

        if (lines != null && !updatingSize) {
            rebuildLines();
            if (autoSizeMode != AutoSizeMode.NONE) updateSizeFromText();
            ensureCaretVisible();
        }
    }


    /**
     * Draws the field background, text, selection, caret and inline images.
     */
    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (disposed) return;
        boolean applyTransform = isTransform();
        if (applyTransform) {
            applyTransform(batch, computeTransform());
        }

        try {
            drawBackground(batch, parentAlpha);
            drawChildren(batch, parentAlpha);

            if (getStage() == null || metrics == null) {
                return;
            }

            if (!multiline) {
                drawSingleLine(batch, parentAlpha);
                return;
            }

            if (!lines.isEmpty()) {
                drawClippedMultiline(batch, parentAlpha);
            }
        } finally {
            if (applyTransform) {
                resetTransform(batch);
            }
        }
    }

    private void drawBackground(Batch batch, float parentAlpha) {
        if ((!background || (backgroundColor.a <= 0f && backgroundTexture == null))
            && (!border || borderWidth <= 0f)) {
            return;
        }

        Color actorColor = getColor();

        if (background) {
            if (backgroundColor.a > 0f) {
                renderColor.set(backgroundColor).mul(actorColor);
                renderColor.a *= parentAlpha;
                drawShapeLayer(batch, true, renderColor);
            }

            if (backgroundTexture != null && batch.isDrawing()) {
                Color oldBatchColor = batch.getColor().cpy();
                renderColor.set(actorColor);
                renderColor.a *= parentAlpha;
                batch.setColor(renderColor);
                batch.draw(backgroundTexture, 0f, 0f, getWidth(), getHeight());
                batch.setColor(oldBatchColor);
            }
        }

        if (border && borderWidth > 0f && getWidth() > 0f && getHeight() > 0f) {
            renderColor.set(borderColor).mul(actorColor);
            renderColor.a *= parentAlpha;
            drawShapeLayer(batch, false, renderColor);
        }
    }

    private void drawShapeLayer(Batch batch, boolean fillBackground, Color color) {
        if (shapeRenderer == null) {
            shapeRenderer = new ShapeRenderer();
        }

        boolean batchWasDrawing = batch.isDrawing();
        if (batchWasDrawing) {
            batch.end();
        }

        try {
            shapeRenderer.setProjectionMatrix(batch.getProjectionMatrix());
            shapeRenderer.setTransformMatrix(batch.getTransformMatrix());
            shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
            shapeRenderer.setColor(color);

            if (fillBackground) {
                shapeRenderer.rect(0f, 0f, getWidth(), getHeight());
            } else {
                float width = Math.min(borderWidth, getWidth() * 0.5f);
                float height = Math.min(borderWidth, getHeight() * 0.5f);
                shapeRenderer.rect(0f, 0f, getWidth(), height);
                shapeRenderer.rect(0f, getHeight() - height, getWidth(), height);
                shapeRenderer.rect(0f, height, width, Math.max(0f, getHeight() - height * 2f));
                shapeRenderer.rect(getWidth() - width, height, width, Math.max(0f, getHeight() - height * 2f));
            }

            shapeRenderer.end();
        } finally {
            if (shapeRenderer.isDrawing()) {
                shapeRenderer.end();
            }
            if (batchWasDrawing) {
                batch.begin();
            }
        }
    }

    private void drawMultilineText(Batch batch, float parentAlpha) {
        prepareDrawColor(parentAlpha);
        int argb = Color.argb8888(drawColor);
        int caretLineIndex = getCaretLineIndex();
        int first = clamp(firstLineShowing, 0, Math.max(0, lines.size() - 1));
        int end = Math.min(lines.size(), first + getVisibleLineCount(first) + 1);
        for (int lineIndex = first; lineIndex < end; lineIndex++) {
            VisualLine line = lines.get(lineIndex);
            int endLine = Math.min(maxLength, line.end);
            float localBaseline = getLineBaseline(lineIndex) + scrollY;
            if (localBaseline < -line.height || localBaseline > getHeight() + line.height) continue;
            String lineText = line.displayText;
            float lineX = line.left + line.alignmentOffset - scrollX;
            drawPosition.set(lineX, localBaseline);
            localToScreenCoordinates(drawPosition);
            int selectedStart = Math.max(getSelectionStart(), line.start);
            int selectedEnd = Math.min(getSelectionEnd(), endLine);
            if (selectedEnd > selectedStart && (isFocused() || alwaysShowSelection)) {
                float left = drawPosition.x + getLineOffsetX(line, selectedStart);
                float right = drawPosition.x + getLineOffsetX(line, selectedEnd);
                int selectionColor = isFocused() ? 0x66518FE8 : 0x66808080;
                drawSelectionBackground(left, drawPosition.y, right, lineIndex, selectedStart, selectedEnd, selectionColor);
            }
            TextFormat paragraphFormat = getParagraphFormat(line);
            if (line.firstInParagraph && Boolean.TRUE.equals(paragraphFormat.getBullet())) {
                renderer.drawText("•", font, fontSize, bold, drawPosition.x - getBulletWidth(paragraphFormat), drawPosition.y, argb, false, effects);
            }
            if (hasHtmlImageInRange(line.start, endLine))
                drawLineWithImages(batch, line, lineIndex, argb, parentAlpha);
            else
                drawAlignedLine(line, lineText, argb, paragraphFormat);
            drawMultilineCaret(line, lineIndex, caretLineIndex);
        }
        drawFloatingHtmlImages(batch, parentAlpha);
        if (hasSelection() && (isFocused() || alwaysShowSelection)) drawHtmlImageSelection();
    }

    private void drawLineWithImages(Batch batch, VisualLine line, int lineIndex, int argb, float parentAlpha) {
        int cursor = line.start;
        float localX = getLineLeft(line) + getLineAlignmentOffset(line) - (multiline ? scrollX : scrollX);
        float baseline = getLineBaseline(lineIndex) + (multiline ? scrollY : 0f);
        int end = Math.min(maxLength, line.end);
        while (cursor < end) {
            HtmlText.InlineImage image = getHtmlImageAt(cursor);
            if (image != null && text.charAt(cursor) == '\uFFFC') {
                if (!image.isFloating() || !multiline) {
                    float width = getHtmlImageWidth(image);
                    float height = getHtmlImageHeight(image);
                    float imageX = localX + image.getHorizontalSpace();
                    float imageY = getInlineImageY(image, line, lineIndex, baseline, height);
                    drawHtmlImage(batch, image, imageX, imageY, width, height, parentAlpha);
                    localX += getHtmlImageAdvance(image);
                }
                cursor++;
                continue;
            }
            int segmentEnd = cursor + 1;
            while (segmentEnd < end && getHtmlImageAt(segmentEnd) == null) {
                segmentEnd = GraphemeSegmenter.next(text, segmentEnd);
                if (segmentEnd <= cursor) break;
            }
            if (segmentEnd > end) segmentEnd = end;
            if (segmentEnd <= cursor) segmentEnd = Math.min(end, cursor + 1);
            String segment = displayText.substring(cursor, segmentEnd);
            drawPosition.set(localX, baseline);
            localToScreenCoordinates(drawPosition);
            drawSegment(segment, drawPosition.x, drawPosition.y, argb, effects, cursor);
            localX += measureImageAwareRange(segment, cursor, segment.length());
            cursor = segmentEnd;
        }
    }

    private void drawHtmlImageSelection() {
        int selectionStart = getSelectionStart();
        int selectionEnd = getSelectionEnd();
        int color = isFocused() ? 0x66518FE8 : 0x66808080;
        for (HtmlImagePlacement placement : htmlImagePlacements) {
            int index = placement.image.getIndex();
            if (index < selectionStart || index >= selectionEnd) continue;
            float left = placement.x - scrollX;
            float bottom = getHeight() - TEXT_VERTICAL_PADDING - placement.absoluteTop - placement.height + scrollY;
            drawPosition.set(left, bottom);
            localToScreenCoordinates(drawPosition);
            clipTopRight.set(left + placement.width, bottom + placement.height);
            localToScreenCoordinates(clipTopRight);
            renderer.drawSelection(Math.min(drawPosition.x, clipTopRight.x),
                Math.min(drawPosition.y, clipTopRight.y), Math.max(drawPosition.x, clipTopRight.x),
                Math.max(drawPosition.y, clipTopRight.y), color);
        }
        if (password) return;
        for (HtmlText.InlineImage image : htmlContent.getImages()) {
            int index = image.getIndex();
            if (index < selectionStart || index >= selectionEnd || image.isFloating() && multiline) continue;
            int lineIndex = getVisualLineForIndex(index);
            if (lineIndex < 0 || lineIndex >= lines.size()) continue;
            VisualLine line = lines.get(lineIndex);
            float baseline = getLineBaseline(lineIndex) + (multiline ? scrollY : 0f);
            float left = getLineLeft(line) + getLineAlignmentOffset(line)
                + getLineOffsetX(line, index) - scrollX + image.getHorizontalSpace();
            float height = getHtmlImageHeight(image);
            float bottom = getInlineImageY(image, line, lineIndex, baseline, height);
            drawPosition.set(left, bottom);
            localToScreenCoordinates(drawPosition);
            clipTopRight.set(left + getHtmlImageWidth(image), bottom + height);
            localToScreenCoordinates(clipTopRight);
            renderer.drawSelection(Math.min(drawPosition.x, clipTopRight.x),
                Math.min(drawPosition.y, clipTopRight.y), Math.max(drawPosition.x, clipTopRight.x),
                Math.max(drawPosition.y, clipTopRight.y), color);
        }
    }

    private void drawFloatingHtmlImages(Batch batch, float parentAlpha) {
        for (HtmlImagePlacement placement : htmlImagePlacements) {
            float x = placement.x - scrollX;
            float y = getHeight() - TEXT_VERTICAL_PADDING - placement.absoluteTop - placement.height + scrollY;
            drawHtmlImage(batch, placement.image, x, y, placement.width, placement.height, parentAlpha);
        }
    }

    private void drawHtmlImage(Batch batch, HtmlText.InlineImage image, float x, float y, float width, float height,
                               float parentAlpha) {
        TextureRegion region = htmlContent.getImageRegion(image);
        if (region == null || width <= 0f || height <= 0f) return;
        boolean wasDrawing = batch.isDrawing();
        if (!wasDrawing) batch.begin();
        savedImageBatchColor.set(batch.getColor());
        try {
            renderColor.set(getColor());
            renderColor.a *= parentAlpha;
            batch.setColor(renderColor);
            batch.draw(region, x, y, width, height);
        } finally {
            batch.setColor(savedImageBatchColor);
            if (!wasDrawing) batch.end();
        }
    }

    private void drawAlignedLine(VisualLine line, String lineText, int argb, TextFormat paragraphFormat) {
        if (paragraphFormat.getAlign() != TextFormat.Align.JUSTIFY || lineIndexIsParagraphLast(line)) {
            if(maxLength < line.end)
                drawSegment(loggingSubstring(lineText, 0, Math.max(0, maxLength - line.start)), drawPosition.x, drawPosition.y, argb, effects, line.start);
            else
                drawSegment(lineText, drawPosition.x, drawPosition.y, argb, effects, line.start);
            return;
        }
        int spaces = 0;
        int length = Math.max(0, Math.min(lineText.length(), maxLength - line.start));
        for (int i = 0; i < length; i++) if (lineText.charAt(i) == ' ') spaces++;
        float extra = spaces == 0 ? 0f : Math.max(0f, getWidth() - getLineLeft(line) - 4f - getLineRightMargin(line) - getLineTextWidth(line)) / spaces;
        if (extra <= 0f) {
            drawSegment(loggingSubstring(lineText, 0, length), drawPosition.x, drawPosition.y, argb, effects, line.start);
            return;
        }
        int cursor = 0;
        float x = drawPosition.x;
        while (cursor < length) {
            int next = cursor;
            while (next < length && lineText.charAt(next) != ' ') next++;
            if (next > cursor) {
                String word = loggingSubstring(lineText, cursor, next);
                drawSegment(word, x, drawPosition.y, argb, effects, line.start + cursor);
                x += measureWidth(word, line.start + cursor);
            }
            if (next < length) {
                String space = loggingSubstring(lineText, next, next + 1);
                drawSegment(space, x, drawPosition.y, argb, effects, line.start + next);
                x += measureWidth(space, line.start + next) + extra;
                cursor = next + 1;
            } else cursor = next;
        }
    }

    private boolean lineIndexIsParagraphLast(VisualLine line) {
        return line.end >= getParagraphEnd(line.start);
    }

    private void drawSelectionBackground(float firstX, float baselineY, float secondX, int lineIndex, int selectionStart, int selectionEnd, int argb) {
        float left = Math.min(firstX, secondX);
        float right = Math.max(firstX, secondX);
        if (right <= left) return;
        float top = baselineY + getLineAscent(lineIndex);
        float bottom = top + getLineHeight(lineIndex);
        renderer.drawSelection(left, top, right, bottom, argb);
    }

    private void drawMultilineCaret(VisualLine line, int lineIndex, int caretLineIndex) {
        if (!editable || !isFocused() || hasSelection() || !cursorVisible || lineIndex != caretLineIndex
            || caretPosition < line.start || caretPosition > line.end) return;
        float cursorX = drawPosition.x + getLineOffsetX(line, caretPosition);
        drawCaret(cursorX, drawPosition.y, lineIndex, Color.argb8888(drawColor));
    }

    private void drawCaret(float x, float baselineY, int lineIndex, int argb) {
        renderer.drawCursor(x, baselineY, getLineAscent(lineIndex), getLineDescent(lineIndex), argb);
    }

    private void drawSingleLine(Batch batch, float parentAlpha) {
        prepareDrawColor(parentAlpha);
        VisualLine line = lines.get(0);
        float baseline = getLineBaseline(0);
        drawPosition.set(getLineLeft(line) + getLineAlignmentOffset(line) - scrollX, baseline);
        localToScreenCoordinates(drawPosition);
        drawClippedSingleLine(batch, parentAlpha);
    }

    private boolean canUseSingleLineChunks() {
        return !htmlContent.hasImages() && !multiline && !hasFormatRanges() && !hasTabInRange(0, displayText.length())
            && value(defaultTextFormat.getLetterSpacing()) == 0f;
    }

    private void clearSingleLineChunks() {
        singleLineChunks.clear();
        singleLineChunked = false;
        singleLineChunkWidth = 0f;
        singleLineChunkEditCount = 0;
        singleLineChunkInkTop = metrics == null ? 0f : metrics.getTextTop();
    }

    private void rebuildSingleLineChunks() {
        clearSingleLineChunks();
        if (!canUseSingleLineChunks()) return;
        singleLineChunked = true;
        FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
        float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
        singleLineChunkInkTop = Float.POSITIVE_INFINITY;
        int offset = 0;
        while (offset < displayText.length()) {
            int end = findSingleLineChunkEnd(displayText, offset);
            addSingleLineChunk(offset, displayText.substring(offset, end), face, size);
            offset = end;
        }
        updateSingleLineChunkPrefixes();
        if (singleLineChunks.isEmpty()) singleLineChunkInkTop = renderer.measureFont(face, size).getTextTop();
    }

    private int findSingleLineChunkEnd(CharSequence source, int start) {
        int target = Math.min(source.length(), start + SINGLE_LINE_CHUNK_SIZE);
        int preferredStart = start + SINGLE_LINE_CHUNK_SIZE * 3 / 4;
        int cursor = start;
        int lastBoundary = start;
        int whitespaceBoundary = -1;
        while (cursor < target) {
            int next = GraphemeSegmenter.next(source, cursor);
            if (next > target) break;
            lastBoundary = next;
            if (next >= preferredStart && Character.isWhitespace(Character.codePointAt(source, cursor))) whitespaceBoundary = next;
            cursor = next;
        }
        int end = whitespaceBoundary > start ? whitespaceBoundary : lastBoundary;
        if (end <= start) end = GraphemeSegmenter.next(source, start);
        if (end <= start) {
            throw new IllegalStateException("Single-line chunking did not advance at a grapheme boundary.");
        }
        return end;
    }

    private void addSingleLineChunk(int start, String value, FontManager.FontFace face, float size) {
        if (value.isEmpty()) return;
        FontMetrics measured = renderer.measureText(value, face, size);
        SingleLineChunk chunk = new SingleLineChunk();
        chunk.start = start;
        chunk.end = start + value.length();
        chunk.text = value;
        chunk.width = measured.getWidth();
        chunk.inkTop = measured.getTextTop();
        singleLineChunks.add(chunk);
        singleLineChunkInkTop = Math.min(singleLineChunkInkTop, chunk.inkTop);
    }

    private void updateSingleLineChunkPrefixes() {
        float x = 0f;
        for (SingleLineChunk chunk : singleLineChunks) {
            chunk.prefixWidth = x;
            x += chunk.width;
        }
        singleLineChunkWidth = x;
        if (singleLineChunks.isEmpty()) singleLineChunkInkTop = metrics == null ? 0f : metrics.getTextTop();
    }

    private void updateSingleLineChunks(TextBuffer oldDisplayText, int start, int oldEnd, int insertedLength) {
        if (!canUseSingleLineChunks()) {
            clearSingleLineChunks();
            return;
        }
        if (!singleLineChunked || singleLineChunks.isEmpty() || displayText.isEmpty()) {
            rebuildSingleLineChunks();
            return;
        }
        int startChunk = findSingleLineChunkForOffset(start);
        int endChunk = findSingleLineChunkForOffset(oldEnd);
        int first = Math.max(0, startChunk - 1);
        int last = Math.min(singleLineChunks.size() - 1, endChunk + 1);
        int regionStart = singleLineChunks.get(first).start;
        int regionEnd = singleLineChunks.get(last).end;
        if (start < regionStart || oldEnd > regionEnd) {
            rebuildSingleLineChunks();
            return;
        }
        float oldRegionWidth = singleLineChunks.get(last).prefixWidth + singleLineChunks.get(last).width
            - singleLineChunks.get(first).prefixWidth;
        float oldRegionInkTop = Float.POSITIVE_INFINITY;
        for (int i = first; i <= last; i++) oldRegionInkTop = Math.min(oldRegionInkTop, singleLineChunks.get(i).inkTop);
        float firstPrefixWidth = singleLineChunks.get(first).prefixWidth;
        String prefix = oldDisplayText.substring(regionStart, start);
        String inserted = displayText.substring(start, Math.min(displayText.length(), start + insertedLength));
        String suffix = oldDisplayText.substring(oldEnd, regionEnd);
        String changedRegion = prefix + inserted + suffix;
        List<SingleLineChunk> replacement = new ArrayList<>();
        FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
        float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
        float replacementWidth = 0f;
        float replacementInkTop = Float.POSITIVE_INFINITY;
        int local = 0;
        while (local < changedRegion.length()) {
            int chunkEnd = findSingleLineChunkEnd(changedRegion, local);
            String chunkText = changedRegion.substring(local, chunkEnd);
            FontMetrics measured = renderer.measureText(chunkText, face, size);
            SingleLineChunk chunk = new SingleLineChunk();
            chunk.start = regionStart + local;
            chunk.end = regionStart + chunkEnd;
            chunk.text = chunkText;
            chunk.width = measured.getWidth();
            chunk.prefixWidth = firstPrefixWidth + replacementWidth;
            chunk.inkTop = measured.getTextTop();
            replacementWidth += chunk.width;
            replacementInkTop = Math.min(replacementInkTop, chunk.inkTop);
            replacement.add(chunk);
            local = chunkEnd;
        }
        float widthDelta = replacementWidth - oldRegionWidth;
        int charDelta = insertedLength - (oldEnd - start);
        singleLineChunks.subList(first, last + 1).clear();
        singleLineChunks.addAll(first, replacement);
        for (int i = first + replacement.size(); i < singleLineChunks.size(); i++) {
            SingleLineChunk chunk = singleLineChunks.get(i);
            chunk.start += charDelta;
            chunk.end += charDelta;
            chunk.prefixWidth += widthDelta;
        }
        singleLineChunkWidth += widthDelta;
        if (oldRegionInkTop <= singleLineChunkInkTop + 0.001f) {
            singleLineChunkInkTop = Float.POSITIVE_INFINITY;
            for (SingleLineChunk chunk : singleLineChunks) singleLineChunkInkTop = Math.min(singleLineChunkInkTop, chunk.inkTop);
        } else {
            singleLineChunkInkTop = Math.min(singleLineChunkInkTop, replacementInkTop);
        }
        singleLineChunkEditCount++;
        if ((singleLineChunkEditCount & 255) == 0) updateSingleLineChunkPrefixes();
    }

    private int findSingleLineChunkForOffset(int offset) {
        int low = 0;
        int high = singleLineChunks.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (offset <= singleLineChunks.get(middle).end) high = middle;
            else low = middle + 1;
        }
        return low;
    }

    private float getSingleLineWidthToOffset(int offset) {
        if (offset <= 0 || singleLineChunks.isEmpty()) return 0f;
        if (offset >= displayText.length()) return singleLineChunkWidth;
        int index = findSingleLineChunkForOffset(offset);
        SingleLineChunk chunk = singleLineChunks.get(index);
        if (offset >= chunk.end) return chunk.prefixWidth + chunk.width;
        int localOffset = clamp(offset - chunk.start, 0, chunk.text.length());
        FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
        float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
        return chunk.prefixWidth + renderer.measureTextOffsetAtBoundary(chunk.text, face, size, localOffset);
    }

    private int getSingleLineTextIndexAtX(float targetX) {
        if (singleLineChunks.isEmpty() || targetX <= 0f) return 0;
        int low = 0;
        int high = singleLineChunks.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            SingleLineChunk chunk = singleLineChunks.get(middle);
            if (targetX <= chunk.prefixWidth + chunk.width) high = middle;
            else low = middle + 1;
        }
        SingleLineChunk chunk = singleLineChunks.get(low);
        if (targetX >= chunk.prefixWidth + chunk.width && low == singleLineChunks.size() - 1) return text.length();
        FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
        float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
        float localX = Math.max(0f, targetX - chunk.prefixWidth);
        int rawOffset = renderer.getTextOffsetAtCoordDirect(chunk.text, face, size, localX);
        int localOffset = getNearestGraphemeOffsetAtCoord(chunk.text, rawOffset, localX, face, size);
        return chunk.start + localOffset;
    }

    private void updateSingleLineVisualLine() {
        if (lines.isEmpty()) lines.add(new VisualLine(0, displayText.length()));
        VisualLine line = lines.get(0);
        line.start = 0;
        line.end = displayText.length();
        line.paragraphStart = 0;
        line.paragraphEnd = text.length();
        line.firstInParagraph = true;
        line.paragraphFormat = resolveParagraphFormat(0, text.length());
        line.displayText = "";
        cacheVisualLine(line, 0f);
        contentLinesHeight = line.height;
        maximumLineWidth = line.textWidth;
        maximumLineWidthDirty = false;
        firstLineShowing = 0;
        scrollY = 0f;
        refreshFirstLineMetrics();
        caretLineHint = 0;
        updateSizeFromText();
        invalidateHierarchy();
    }

    private void drawSingleLineChunks(int argb) {
        if (singleLineChunks.isEmpty()) return;
        float visibleStart = scrollX;
        float visibleEnd = scrollX + getWidth();
        int first = findSingleLineChunkForX(visibleStart);
        int last = findSingleLineChunkForX(visibleEnd);
        first = Math.max(0, first - 1);
        last = Math.min(singleLineChunks.size() - 1, last + 1);
        for (int i = first; i <= last; i++) {
            SingleLineChunk chunk = singleLineChunks.get(i);
            if(chunk.start > maxLength) break;
            if(chunk.end >= maxLength) {
                if(maxLength - chunk.start > 0 && Character.isHighSurrogate(chunk.text.charAt(maxLength - chunk.start - 1)))
                    drawSegment(chunk.text.substring(0, maxLength - chunk.start - 1), drawPosition.x + chunk.prefixWidth, drawPosition.y, argb, effects, chunk.start);
                else
                    drawSegment(chunk.text.substring(0, maxLength - chunk.start), drawPosition.x + chunk.prefixWidth, drawPosition.y, argb, effects, chunk.start);
            }
            else
                drawSegment(chunk.text, drawPosition.x + chunk.prefixWidth, drawPosition.y, argb, effects, chunk.start);
        }
    }

    private int findSingleLineChunkForX(float x) {
        int low = 0;
        int high = singleLineChunks.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            SingleLineChunk chunk = singleLineChunks.get(middle);
            if (x <= chunk.prefixWidth + chunk.width) high = middle;
            else low = middle + 1;
        }
        return low;
    }

    private void drawSingleLineText(Batch batch, float parentAlpha) {
        int argb = Color.argb8888(drawColor);
        drawPlaceholder(parentAlpha);
        VisualLine line = lines.get(0);
        TextFormat paragraphFormat = getParagraphFormat(line);
        if (Boolean.TRUE.equals(paragraphFormat.getBullet())) {
            renderer.drawText("•", font, fontSize, bold, drawPosition.x - getBulletWidth(paragraphFormat), drawPosition.y, argb, false, effects);
        }
        if (hasSelection() && (isFocused() || alwaysShowSelection)) {
            int start = getSelectionStart();
            int end = getSelectionEnd();
            float selectionStartX = drawPosition.x + getLineOffsetX(lines.get(0), start);
            float selectionEndX = drawPosition.x + getLineOffsetX(lines.get(0), end);
            int selectionColor = isFocused() ? 0x66518FE8 : 0x66808080;
            drawSelectionBackground(selectionStartX, drawPosition.y, selectionEndX, 0, start, end, selectionColor);
        }
        if (hasHtmlImageInRange(0, displayText.length())) drawLineWithImages(batch, line, 0, argb, parentAlpha);
        else if (singleLineChunked) drawSingleLineChunks(argb);
        else drawSegment(displayText.substring(0, Math.min(maxLength, displayText.length())), drawPosition.x, drawPosition.y, argb, effects, 0);
        if (hasSelection() && (isFocused() || alwaysShowSelection)) drawHtmlImageSelection();
        if (editable && isFocused() && !hasSelection() && cursorVisible) {
            float cursorX = drawPosition.x + getLineOffsetX(lines.get(0), caretPosition);
            drawCaret(cursorX, drawPosition.y, 0, argb);
        }
    }

    private void drawPlaceholder(float parentAlpha) {
        if (placeholder.isEmpty() || !text.isEmpty() || lines.isEmpty()) return;

        VisualLine line = lines.get(0);
        TextFormat format = getParagraphFormat(line);
        FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
        float size = format.getSize() == null ? fontSize : format.getSize();
        float x = getLineLeft(line) - scrollX;
        float available = Math.max(0f, getWidth() - getLineLeft(line) - getLineRightMargin(line) - 4f);
        float width = renderer.measureText(placeholder, face, size).getWidth();
        if (format.getAlign() == TextFormat.Align.CENTER) x += Math.max(0f, (available - width) * 0.5f);
        else if (format.getAlign() == TextFormat.Align.RIGHT) x += Math.max(0f, available - width);

        float baseline = getLineBaseline(0) + (multiline ? scrollY : 0f);
        drawPosition.set(x, baseline);
        localToScreenCoordinates(drawPosition);

        Color color = drawColor.set(placeholderColor).mul(getColor());
        color.a *= parentAlpha;
        int argb = Color.argb8888(color);
        boolean drawBold = format.getBold() == null ? bold : format.getBold();
        boolean italic = Boolean.TRUE.equals(format.getItalic());
        boolean drawUnderline = format.getUnderline() == null ? underline : format.getUnderline();
        boolean drawStrikethrough = format.getStrikethrough() == null ? strikethrough : format.getStrikethrough();
        renderer.drawText(placeholder, face, size, drawBold, italic, drawPosition.x, drawPosition.y,
            argb, drawUnderline, drawStrikethrough, effects);
    }

    private void prepareDrawColor(float parentAlpha) {
        effects.prepare(getColor(), parentAlpha, drawColor);
        drawColor.set(fontColor).mul(getColor());
        drawColor.a *= parentAlpha;
    }

    private void drawClippedMultiline(Batch batch, float parentAlpha) {
        boolean batchWasDrawing = batch.isDrawing();
        if (batchWasDrawing) {
            batch.end();
        }

        boolean oldScissorEnabled = Gdx.gl.glIsEnabled(GL20.GL_SCISSOR_TEST);
        savedScissor.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_SCISSOR_BOX, savedScissor);

        int oldX = savedScissor.get(0);
        int oldY = savedScissor.get(1);
        int oldWidth = savedScissor.get(2);
        int oldHeight = savedScissor.get(3);

        try {
            clipBottomLeft.set(0f, 0f);
            clipTopRight.set(getWidth(), getHeight());
            localToScreenCoordinates(clipBottomLeft);
            localToScreenCoordinates(clipTopRight);

            float scaleX = Gdx.graphics.getBackBufferWidth() / (float) Gdx.graphics.getWidth();
            float scaleY = Gdx.graphics.getBackBufferHeight() / (float) Gdx.graphics.getHeight();

            int clipX = Math.round(Math.min(clipBottomLeft.x, clipTopRight.x) * scaleX);
            int clipRight = Math.round(Math.max(clipBottomLeft.x, clipTopRight.x) * scaleX);
            int clipTop = getHeight() > 0f
                ? Math.round(Math.min(clipBottomLeft.y, clipTopRight.y) * scaleY)
                : 0;
            int clipBottom = getHeight() > 0f
                ? Math.round(Math.max(clipBottomLeft.y, clipTopRight.y) * scaleY)
                : Gdx.graphics.getBackBufferHeight();

            int clipY = getHeight() > 0f
                ? Gdx.graphics.getBackBufferHeight() - clipBottom
                : 0;
            int clipWidth = Math.max(0, clipRight - clipX);
            int clipHeight = Math.max(0, clipBottom - clipTop);

            if (oldScissorEnabled) {
                int right = Math.min(clipX + clipWidth, oldX + oldWidth);
                int top = Math.max(clipY, oldY);
                int bottom = Math.min(clipY + clipHeight, oldY + oldHeight);
                clipX = Math.max(clipX, oldX);
                clipY = top;
                clipWidth = Math.max(0, right - clipX);
                clipHeight = Math.max(0, bottom - clipY);
            }

            if (clipWidth <= 0 || clipHeight <= 0) {
                return;
            }

            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
            Gdx.gl.glScissor(clipX, clipY, clipWidth, clipHeight);
            prepareDrawColor(parentAlpha);
            drawPlaceholder(parentAlpha);
            drawMultilineText(batch, parentAlpha);

        } finally {
            if (oldScissorEnabled) {
                Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
                Gdx.gl.glScissor(oldX, oldY, oldWidth, oldHeight);
            } else {
                Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
            }

            if (batchWasDrawing) {
                batch.begin();
            }
        }
    }

    private void drawClippedSingleLine(Batch batch, float parentAlpha) {
        boolean batchWasDrawing = batch.isDrawing();
        if (batchWasDrawing) {
            batch.end();
        }

        boolean oldScissorEnabled = Gdx.gl.glIsEnabled(GL20.GL_SCISSOR_TEST);
        savedScissor.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_SCISSOR_BOX, savedScissor);

        int oldX = savedScissor.get(0);
        int oldY = savedScissor.get(1);
        int oldWidth = savedScissor.get(2);
        int oldHeight = savedScissor.get(3);

        try {
            clipBottomLeft.set(0f, 0f);
            clipTopRight.set(getWidth(), getHeight());
            localToScreenCoordinates(clipBottomLeft);
            localToScreenCoordinates(clipTopRight);

            float scaleX = Gdx.graphics.getBackBufferWidth() / (float) Gdx.graphics.getWidth();
            float scaleY = Gdx.graphics.getBackBufferHeight() / (float) Gdx.graphics.getHeight();

            int clipX = Math.round(Math.min(clipBottomLeft.x, clipTopRight.x) * scaleX);
            int clipRight = Math.round(Math.max(clipBottomLeft.x, clipTopRight.x) * scaleX);
            int clipTop = getHeight() > 0f
                ? Math.round(Math.min(clipBottomLeft.y, clipTopRight.y) * scaleY)
                : 0;
            int clipBottom = getHeight() > 0f
                ? Math.round(Math.max(clipBottomLeft.y, clipTopRight.y) * scaleY)
                : Gdx.graphics.getBackBufferHeight();

            int clipY = getHeight() > 0f
                ? Gdx.graphics.getBackBufferHeight() - clipBottom
                : 0;
            int clipWidth = Math.max(0, clipRight - clipX);
            int clipHeight = Math.max(0, clipBottom - clipTop);

            if (oldScissorEnabled) {
                int right = Math.min(clipX + clipWidth, oldX + oldWidth);
                int top = Math.max(clipY, oldY);
                int bottom = Math.min(clipY + clipHeight, oldY + oldHeight);
                clipX = Math.max(clipX, oldX);
                clipY = top;
                clipWidth = Math.max(0, right - clipX);
                clipHeight = Math.max(0, bottom - clipY);
            }

            if (clipWidth <= 0 || clipHeight <= 0) {
                return;
            }

            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
            Gdx.gl.glScissor(clipX, clipY, clipWidth, clipHeight);
            drawSingleLineText(batch, parentAlpha);
        } finally {
            if (oldScissorEnabled) {
                Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
                Gdx.gl.glScissor(oldX, oldY, oldWidth, oldHeight);
            } else {
                Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
            }

            if (batchWasDrawing) {
                batch.begin();
            }
        }
    }

    /**
     * Updates caret blinking, key repeat and focus-related state.
     */
    @Override
    public void act(float delta) {
        if (disposed) return;
        super.act(delta);

        updateFocusState();
        notifySelectionChanged();
        notifyScrollChanged();

        if (!isFocused()) {
            return;
        }

        synchronizeModifierState();
        cursorBlinkTime += delta;

        if (cursorBlinkTime >= CURSOR_BLINK_INTERVAL) {
            cursorBlinkTime %= CURSOR_BLINK_INTERVAL;
            cursorVisible = !cursorVisible;
        }

        if (repeatingKeycode == -1) {
            return;
        }

        if (!Gdx.input.isKeyPressed(repeatingKeycode)) {
            resetKeyRepeat();
            return;
        }

        keyRepeatTimer += delta;
        float interval = keyRepeatStarted ? KEY_REPEAT_INTERVAL : KEY_REPEAT_DELAY;

        if (keyRepeatTimer >= interval) {
            keyRepeatTimer -= interval;
            keyRepeatStarted = true;
            handleKeyDown(repeatingKeycode);
        }
    }

    /**
     * Updates the Stage reference and keeps keyboard focus state in sync.
     */
    @Override
    public void setStage(Stage stage) {
        if (disposed && stage != null) throw new IllegalStateException("This TextField has been disposed");
        Stage previousStage = getStage();

        if (previousStage == stage) {
            return;
        }

        if (previousStage != null) {
            previousStage.getRoot().removeCaptureListener(outsideFocusListener);
            resetKeyRepeat();
            updateFocusState();

            if (previousStage.getKeyboardFocus() == this) {
                previousStage.setKeyboardFocus(null);
                updateFocusState();
            }
        }

        super.setStage(stage);

        if (stage != null) {
            stage.getRoot().addCaptureListener(outsideFocusListener);
            if (focusRequested) {
                stage.setKeyboardFocus(this);
            }
        }
        updateFocusState();
        if (focusRequested && isFocused()) {
            focusRequested = false;
        }
    }

    private boolean isInsideField(Actor actor) {
        while (actor != null) {
            if (actor == this) {
                return true;
            }

            actor = actor.getParent();
        }

        return false;
    }

    private void drawSegment(String value, float x, float y, int argb, TextFilters effects, int absoluteStart) {
        if (value.isEmpty()) return;
        int absoluteEnd = absoluteStart + value.length();
        if (textFormats.isEmpty() && !htmlContent.hasLinkStateFormats()
            && !hasTabInRange(absoluteStart, absoluteEnd)) {
            FontManager.FontFace face = defaultTextFormat.getFont() == null ? font : fonts.getFont(defaultTextFormat.getFont());
            float size = defaultTextFormat.getSize() == null ? fontSize : defaultTextFormat.getSize();
            boolean segmentBold = defaultTextFormat.getBold() == null ? bold : defaultTextFormat.getBold();
            boolean segmentItalic = Boolean.TRUE.equals(defaultTextFormat.getItalic());
            boolean segmentUnderline = defaultTextFormat.getUnderline() == null ? underline : defaultTextFormat.getUnderline();
            boolean segmentStrikethrough = defaultTextFormat.getStrikethrough() == null ? strikethrough : defaultTextFormat.getStrikethrough();
            int color = defaultTextFormat.getColor() == null ? argb : (argb & 0xFF000000) | (defaultTextFormat.getColor() & 0x00FFFFFF);
            drawTextWithLetterSpacing(value, face, size, segmentBold, segmentItalic,
                value(defaultTextFormat.getLetterSpacing()), x, y, color, segmentUnderline,
                segmentStrikethrough, effects);
            return;
        }
        int cursor = absoluteStart;
        float drawX = x;
        while (cursor < absoluteEnd) {
            TextFormat format = resolveFormat(cursor);
            FontManager.FontFace face = format.getFont() == null ? font : fonts.getFont(format.getFont());
            float size = format.getSize() == null ? fontSize : format.getSize();
            boolean segmentBold = format.getBold() == null ? bold : format.getBold();
            boolean segmentItalic = Boolean.TRUE.equals(format.getItalic());
            boolean segmentUnderline = format.getUnderline() == null ? underline : format.getUnderline();
            boolean segmentStrikethrough = format.getStrikethrough() == null ? strikethrough : format.getStrikethrough();
            int color = format.getColor() == null ? argb : (argb & 0xFF000000) | (format.getColor() & 0x00FFFFFF);
            float spacing = value(format.getLetterSpacing());
            int localCursor = cursor - absoluteStart;
            int segmentEnd = absoluteStart + GraphemeSegmenter.next(value, localCursor);
            while (segmentEnd < absoluteEnd && displayText.charAt(segmentEnd) != '\t' && resolveFormat(segmentEnd).equals(format)) {
                segmentEnd = absoluteStart + GraphemeSegmenter.next(value, segmentEnd - absoluteStart);
            }
            if (displayText.charAt(cursor) == '\t') {
                drawX += getTabAdvance(drawX - x, format, face, size);
                cursor = segmentEnd;
                continue;
            }
            int tab = displayText.indexOf('\t', cursor);
            if (tab >= 0 && tab < segmentEnd) segmentEnd = tab;
            String segment = displayText.substring(cursor, segmentEnd);
            if (!segment.isEmpty()) {
                drawTextWithLetterSpacing(segment, face, size, segmentBold, segmentItalic,
                    spacing, drawX, y, color, segmentUnderline, segmentStrikethrough, effects);
                drawX += measureWidth(segment, cursor);
            }
            cursor = segmentEnd;
        }
    }

    private void drawTextWithLetterSpacing(String value, FontManager.FontFace face, float size,
                                           boolean segmentBold, boolean segmentItalic, float spacing,
                                           float x, float y, int color, boolean segmentUnderline,
                                           boolean segmentStrikethrough, TextFilters effects) {
        if (spacing == 0f) {
            renderer.drawText(value, face, size, segmentBold, segmentItalic, x, y, color,
                segmentUnderline, segmentStrikethrough, effects);
            return;
        }
        int[] boundaries = GraphemeSegmenter.boundaries(value);
        renderer.drawText(value, face, size, segmentBold, segmentItalic, spacing, boundaries,
            x, y, color, segmentUnderline, segmentStrikethrough, effects);
    }

    private void resetCursorBlink() {
        cursorBlinkTime = 0f;
        cursorVisible = true;
    }

    private int getWordStart(int position) {
        if (text.isEmpty()) {
            return 0;
        }

        int index = GraphemeSegmenter.snap(text, clamp(position, 0, text.length()), false);
        if (index >= text.length() || !isWordCharacter(text.codePointAt(index))) {
            return index;
        }

        while (index > 0) {
            int previous = GraphemeSegmenter.previous(text, index);
            if (!isWordCharacter(text.codePointAt(previous))) break;
            index = previous;
        }

        return index;
    }

    private int getWordEnd(int position) {
        if (text.isEmpty()) {
            return 0;
        }

        int index = GraphemeSegmenter.snap(text, clamp(position, 0, text.length()), false);
        if (index >= text.length() || !isWordCharacter(text.codePointAt(index))) {
            return Math.min(text.length(), GraphemeSegmenter.next(text, index));
        }

        while (index < text.length() && isWordCharacter(text.codePointAt(index))) {
            index = GraphemeSegmenter.next(text, index);
        }

        return index;
    }

    private boolean handleKeyDown(int keycode) {
        boolean control = isShortcutModifierPressed();
        boolean shift = isShiftPressed();

        if (keycode == Input.Keys.ESCAPE) {
            unfocus();
            return true;
        }

        if (control) {
            switch (keycode) {
                case Input.Keys.A:
                    selectAll();
                    resetCursorBlink();
                    breakHistoryMerge();
                    return true;
                case Input.Keys.C:
                    copySelection();
                    breakHistoryMerge();
                    return true;
                case Input.Keys.X:
                    if (editable) cutSelection();
                    return true;
                case Input.Keys.V:
                    if (editable) pasteFromClipboard();
                    return true;
                case Input.Keys.Z:
                    if (editable) undo();
                    return true;
                case Input.Keys.Y:
                    if (editable) redo();
                    return true;
            }
        }

        if (multilineKey(keycode)) {
            return true;
        }

        if (keycode == Input.Keys.TAB) {
            moveFocusByTab(shift);
            breakHistoryMerge();
            return true;
        }

        if (control && keycode == Input.Keys.HOME) {
            moveCaret(0, shift);
            caretLineHint = 0;
            ensureCaretVisible();
            breakHistoryMerge();
            resetCursorBlink();
            return true;
        }

        if (control && keycode == Input.Keys.END) {
            moveCaret(text.length(), shift);
            caretLineHint = getVisualLineForIndex(caretPosition);
            ensureCaretVisible();
            breakHistoryMerge();
            resetCursorBlink();
            return true;
        }

        if (keycode == Input.Keys.PAGE_UP || keycode == Input.Keys.PAGE_DOWN) {
            moveCaretPage(keycode == Input.Keys.PAGE_UP ? -1 : 1, shift);
            breakHistoryMerge();
            resetCursorBlink();
            return true;
        }

        switch (keycode) {
            case Input.Keys.UP:
                if (multiline) {
                    moveCaretVertical(-1, shift);
                }
                breakHistoryMerge();
                resetCursorBlink();
                return true;
            case Input.Keys.DOWN:
                if (multiline) {
                    moveCaretVertical(1, shift);
                }
                breakHistoryMerge();
                resetCursorBlink();
                return true;
            case Input.Keys.LEFT:
                if (control) {
                    moveCaret(findPreviousWord(caretPosition), shift);
                } else {
                    moveCaretHorizontal(-1, shift);
                }
                breakHistoryMerge();
                resetCursorBlink();
                return true;
            case Input.Keys.RIGHT:
                if (control) {
                    moveCaret(findNextWord(caretPosition), shift);
                } else {
                    moveCaretHorizontal(1, shift);
                }
                breakHistoryMerge();
                resetCursorBlink();
                return true;
            case Input.Keys.HOME:
                if (multiline) {
                    int currentLineIndex = getCaretLineIndex();
                    VisualLine current = lines.get(currentLineIndex);
                    moveCaret(current.start, shift);
                    caretLineHint = currentLineIndex;
                } else {
                    moveCaret(0, shift);
                }
                ensureCaretVisible();
                breakHistoryMerge();
                resetCursorBlink();
                return true;
            case Input.Keys.END:
                if (multiline) {
                    int currentLineIndex = getCaretLineIndex();
                    VisualLine current = lines.get(currentLineIndex);
                    moveCaret(current.end, shift);
                    caretLineHint = currentLineIndex;
                } else {
                    moveCaret(text.length(), shift);
                }
                ensureCaretVisible();
                breakHistoryMerge();
                resetCursorBlink();
                return true;
            case Input.Keys.BACKSPACE:
                if (editable) {
                    deleteBackward(control);
                } else {
                    breakHistoryMerge();
                }
                resetCursorBlink();
                return true;
            case Input.Keys.FORWARD_DEL:
                if (editable) {
                    deleteForward(control);
                } else {
                    breakHistoryMerge();
                }
                resetCursorBlink();
                return true;
        }

        return false;
    }

    private void moveCaretPage(int direction, boolean extendSelection) {
        if (!multiline || lines.isEmpty()) {
            return;
        }
        int currentLine = getCaretLineIndex();
        VisualLine source = lines.get(currentLine);
        float pageHeight = Math.max(getLineHeight(currentLine), getHeight() - TEXT_VERTICAL_PADDING * 2f);
        float sourceTop = getLineTop(currentLine);
        float targetTop = sourceTop + (direction < 0 ? -pageHeight : pageHeight);
        int targetLine = getLineIndexAtScrollOffset(targetTop);
        if (targetLine == currentLine && lines.size() > 1) {
            targetLine = clamp(currentLine + (direction < 0 ? -1 : 1), 0, lines.size() - 1);
        }
        float targetX = preferredCaretX >= 0f
            ? preferredCaretX
            : getLineOffsetX(source, clamp(caretPosition, source.start, source.end));
        VisualLine target = lines.get(targetLine);
        caretPosition = getTextIndexAtLineX(target, targetX);
        caretLineHint = targetLine;
        if (!extendSelection || !selectable) {
            selectionAnchor = caretPosition;
        }
        preferredCaretX = targetX;
        ensureCaretVisible();
        notifySelectionChanged();
    }

    private void moveFocusByTab(boolean backwards) {
        Stage stage = getStage();
        if (stage == null) {
            return;
        }
        List<TextField> fields = new ArrayList<>();
        collectTabFields(stage.getRoot(), fields);
        if (fields.isEmpty()) {
            return;
        }
        fields.sort((first, second) -> {
            if (first.tabIndex < 0 && second.tabIndex < 0) {
                return 0;
            }
            if (first.tabIndex < 0) {
                return 1;
            }
            if (second.tabIndex < 0) {
                return -1;
            }
            return Integer.compare(first.tabIndex, second.tabIndex);
        });
        int currentIndex = fields.indexOf(this);
        int direction = backwards ? -1 : 1;
        TextField next = null;
        if (currentIndex < 0) {
            int index = backwards ? fields.size() - 1 : 0;
            for (int step = 0; step < fields.size(); step++) {
                TextField candidate = fields.get(index);
                if (candidate.tabEnabled) {
                    next = candidate;
                    break;
                }
                index = (index + direction + fields.size()) % fields.size();
            }
        } else {
            for (int step = 1; step <= fields.size(); step++) {
                int index = (currentIndex + direction * step + fields.size()) % fields.size();
                TextField candidate = fields.get(index);
                if (candidate.tabEnabled) {
                    next = candidate;
                    break;
                }
            }
        }
        TextField previous = stage.getKeyboardFocus() instanceof TextField
            ? (TextField)stage.getKeyboardFocus() : null;
        stage.setKeyboardFocus(next);
        if (previous != null) {
            previous.updateFocusState();
        }
        if (next != null) {
            next.updateFocusState();
        }
    }

    private void collectTabFields(Actor actor, List<TextField> fields) {
        if (actor == null || !actor.isVisible()) {
            return;
        }
        if (actor instanceof TextField) {
            TextField field = (TextField)actor;
            if (field.getStage() == getStage()) {
                fields.add(field);
            }
            return;
        }
        if (actor instanceof Group) {
            Group group = (Group)actor;
            for (Actor child : group.getChildren()) {
                collectTabFields(child, fields);
            }
        }
    }

    private boolean isRepeatableKey(int keycode) {
        switch (keycode) {
            case Input.Keys.UP:
            case Input.Keys.DOWN:
            case Input.Keys.LEFT:
            case Input.Keys.RIGHT:
            case Input.Keys.HOME:
            case Input.Keys.END:
            case Input.Keys.PAGE_UP:
            case Input.Keys.PAGE_DOWN:
            case Input.Keys.BACKSPACE:
            case Input.Keys.FORWARD_DEL:
                return true;
            case Input.Keys.ENTER:
            case Input.Keys.NUMPAD_ENTER:
                return multiline;
            default:
                return false;
        }
    }

    private void resetKeyRepeat() {
        repeatingKeycode = -1;
        keyRepeatTimer = 0f;
        keyRepeatStarted = false;
    }

    private void copySelection() {
        TextFieldEvent event = dispatchEvent(EventType.COPY);
        if (event.isDefaultPrevented() || !hasSelection() || password || Gdx.app == null) return;
        int selectionStart = getSelectionStart();
        int selectionEnd = getSelectionEnd();
        String selected = text.substring(selectionStart, selectionEnd);
        writeClipboard(selected, useRichTextClipboard ? createRichClipboardData(selectionStart, selectionEnd) : null);
    }

    private void cutSelection() {
        TextFieldEvent event = dispatchEvent(EventType.CUT);
        if (event.isDefaultPrevented() || !editable || !hasSelection() || password || Gdx.app == null) {
            breakHistoryMerge();
            return;
        }
        int selectionStart = getSelectionStart();
        int selectionEnd = getSelectionEnd();
        String selected = text.substring(selectionStart, selectionEnd);
        writeClipboard(selected, useRichTextClipboard ? createRichClipboardData(selectionStart, selectionEnd) : null);
        replaceSelection("", EditType.OTHER);
    }

    private void pasteFromClipboard() {
        if (!editable || Gdx.app == null) return;
        TextFieldEvent event = dispatchEvent(EventType.PASTE);
        if (event.isDefaultPrevented()) return;
        String value = Gdx.app.getClipboard().getContents();
        if (value == null) value = "";
        RichClipboardData rich = useRichTextClipboard ? readRichClipboard(value) : null;
        if (rich != null) pasteRichClipboard(rich);
        else if (!value.isEmpty()) replaceUserInput(value, EditType.OTHER);
        else breakHistoryMerge();
    }

    private void writeClipboard(String plainText, RichClipboardData rich) {
        sharedRichClipboard = rich;
        Gdx.app.getClipboard().setContents(plainText);
        if (rich != null && richTextClipboardAdapter != null && !rich.htmlText.isEmpty()) {
            try {
                richTextClipboardAdapter.setContents(plainText, rich.htmlText);
            } catch (RuntimeException exception) {
                if (Gdx.app != null) Gdx.app.error("TextField", "Failed to write rich text clipboard", exception);
            }
        }
    }

    private RichClipboardData createRichClipboardData(int start, int end) {
        String selected = text.substring(start, end);
        TextFormatRange copiedFormats = new TextFormatRange();
        if (!selected.isEmpty()) {
            copiedFormats.apply(0, selected.length(), getClipboardDefaultFormat());
        }
        copyFormatRanges(textFormats, copiedFormats, start, end);
        copiedFormats = resolveClipboardLinks(copiedFormats);
        TextFormatRange copiedHover = htmlContent.copyHoverFormats(start, end);
        TextFormatRange copiedActive = htmlContent.copyActiveFormats(start, end);
        List<HtmlText.InlineImage> copiedImages = new ArrayList<>();
        for (HtmlText.InlineImage image : htmlContent.getImages()) {
            if (image.getIndex() >= start && image.getIndex() < end) {
                copiedImages.add(image.withIndex(image.getIndex() - start).withSource(htmlContent.resolveUrl(image.getSource())));
            }
        }
        String html = richTextClipboardAdapter == null ? ""
            : htmlContent.serialize(selected, copiedFormats, null, copiedImages);
        return new RichClipboardData(selected, html, copiedFormats, copiedHover, copiedActive, copiedImages);
    }

    private TextFormat getClipboardDefaultFormat() {
        TextFormat format = defaultTextFormat.copy();
        if (format.getFont() == null) format.setFont(font.getKey());
        if (format.getSize() == null) format.setSize(fontSize);
        if (format.getColor() == null) format.setColor(Color.argb8888(fontColor));
        if (format.getBold() == null) format.setBold(bold);
        if (format.getItalic() == null) format.setItalic(false);
        if (format.getUnderline() == null) format.setUnderline(underline);
        if (format.getStrikethrough() == null) format.setStrikethrough(strikethrough);
        if (format.getLetterSpacing() == null) format.setLetterSpacing(0f);
        if (format.getAlign() == null) format.setAlign(TextFormat.Align.LEFT);
        if (format.getLeftMargin() == null) format.setLeftMargin(0f);
        if (format.getRightMargin() == null) format.setRightMargin(0f);
        if (format.getIndent() == null) format.setIndent(0f);
        if (format.getLeading() == null) format.setLeading(0f);
        if (format.getBlockIndent() == null) format.setBlockIndent(0f);
        if (format.getBullet() == null) format.setBullet(false);
        if (format.getTabStops() == null) format.setTabStops(new float[0]);
        return format;
    }

    private TextFormatRange resolveClipboardLinks(TextFormatRange source) {
        TextFormatRange result = new TextFormatRange();
        for (TextFormatRange.Range range : source.getRanges()) {
            TextFormat format = range.getFormat();
            if (format.getUrl() != null) format.setUrl(htmlContent.resolveUrl(format.getUrl()));
            result.apply(range.getStart(), range.getEnd(), format);
        }
        return result;
    }

    private static void copyFormatRanges(TextFormatRange source, TextFormatRange target, int start, int end) {
        copyFormatRanges(source, target, start, end, 0);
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

    private RichClipboardData readRichClipboard(String plainText) {
        if (richTextClipboardAdapter != null) {
            try {
                RichTextClipboardContent content = richTextClipboardAdapter.getContents();
                if (content != null && !content.getHtmlText().isEmpty()
                    && (plainText.isEmpty()
                    || normalizeClipboardText(content.getPlainText()).equals(normalizeClipboardText(plainText)))) {
                    HtmlText parsed = htmlContent.createParser(getHtmlBaseFontSize()).parseText(content.getHtmlText());
                    return createRichClipboardData(parsed);
                }
            } catch (RuntimeException exception) {
                if (Gdx.app != null) Gdx.app.error("TextField", "Failed to read rich text clipboard", exception);
            }
        }
        RichClipboardData shared = sharedRichClipboard;
        if (shared != null && normalizeClipboardText(shared.text).equals(normalizeClipboardText(plainText))) {
            return shared;
        }
        return null;
    }

    private RichClipboardData createRichClipboardData(HtmlText parsed) {
        String value = parsed.getText();
        TextFormatRange formats = parsed.getTextFormats();
        List<HtmlText.InlineImage> images = parsed.getImages();
        List<HtmlText.InlineImage> resolvedImages = new ArrayList<>(images.size());
        for (HtmlText.InlineImage image : images) {
            resolvedImages.add(image.withSource(htmlContent.resolveUrl(image.getSource())));
        }
        return new RichClipboardData(value, "", formats, parsed.getHoverTextFormats(),
            parsed.getActiveTextFormats(), resolvedImages);
    }

    private static String normalizeClipboardText(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n');
    }

    private void pasteRichClipboard(RichClipboardData rich) {
        int insertionStart = getSelectionStart();
        int replacedEnd = getSelectionEnd();
        String previousSelection = text.substring(insertionStart, replacedEnd);
        int previousLength = text.length();
        EditState previousState = captureEditState();
        if (!replaceUserInput(rich.text, EditType.OTHER)) return;
        int insertedLength = clamp(text.length() - (previousLength - (replacedEnd - insertionStart)),
            0, text.length() - insertionStart);
        if (insertedLength <= 0) return;
        int insertedEnd = insertionStart + insertedLength;
        String inserted = text.substring(insertionStart, insertedEnd);
        String normalizedSource = normalizeClipboardText(rich.text);
        if (!multiline) normalizedSource = normalizedSource.replace('\n', ' ');
        if (!normalizedSource.startsWith(inserted)) return;
        boolean textUnchanged = previousSelection.equals(inserted);
        if (textUnchanged) {
            addUndoState(previousState);
            redoHistory.clear();
            breakHistoryMerge();
            htmlContent.invalidateSource();
            htmlContent.removeImagesInRange(insertionStart, replacedEnd);
        }

        textFormats.delete(insertionStart, insertedEnd);
        copyFormatRanges(rich.formats, textFormats, 0, insertedLength, insertionStart);
        htmlContent.replaceLinkFormats(insertionStart, insertedEnd, rich.hoverFormats,
            rich.activeFormats, insertedLength);
        List<HtmlText.InlineImage> insertedImages = new ArrayList<>();
        for (HtmlText.InlineImage image : rich.images) {
            int relativeIndex = image.getIndex();
            int absoluteIndex = insertionStart + relativeIndex;
            if (relativeIndex >= insertedLength || absoluteIndex >= text.length()
                || text.charAt(absoluteIndex) != '\uFFFC') continue;
            insertedImages.add(image.withIndex(absoluteIndex));
        }
        htmlContent.addImages(insertedImages);
        htmlContent.loadImages();
        htmlContent.pruneImageResources();
        htmlImageLayoutDirty = true;
        updateMetrics();
        ensureCaretVisible();
    }

    /**
     * Restores the previous edit, when one is available.
     */
    public void undo() {
        if (undoHistory.isEmpty()) {
            breakHistoryMerge();
            return;
        }
        EditState state = undoHistory.remove(undoHistory.size() - 1);
        EditState redoState = captureEditState();
        redoState.copyChangeFrom(state);
        redoHistory.add(redoState);
        restoreEditState(state, true);
        breakHistoryMerge();
    }

    /**
     * Reapplies the most recently undone edit, when one is available.
     */
    public void redo() {
        if (redoHistory.isEmpty()) {
            breakHistoryMerge();
            return;
        }
        EditState state = redoHistory.remove(redoHistory.size() - 1);
        EditState undoState = captureEditState();
        undoState.copyChangeFrom(state);
        addUndoState(undoState);
        restoreEditState(state, false);
        breakHistoryMerge();
    }

    private EditState captureEditState() {
        List<SingleLineChunk> chunks = null;
        if (singleLineChunked && !multiline) {
            chunks = new ArrayList<>(singleLineChunks.size());
            for (SingleLineChunk source : singleLineChunks) {
                SingleLineChunk copy = new SingleLineChunk();
                copy.start = source.start;
                copy.end = source.end;
                copy.text = source.text;
                copy.width = source.width;
                copy.prefixWidth = source.prefixWidth;
                copy.inkTop = source.inkTop;
                chunks.add(copy);
            }
        }
        return new EditState(text.copy(), displayText.copy(), caretPosition, selectionAnchor, caretLineHint,
            textFormats.copy(), htmlContent.captureState(), tabCount, singleLineChunked, singleLineChunkWidth,
            singleLineChunkInkTop, singleLineChunkEditCount, chunks);
    }

    private void restoreEditState(EditState state, boolean undoDirection) {
        boolean changed = !text.sharesContentWith(state.text);
        if (hoveredLinkIndex >= 0) updateLinkCursor(false);
        hoveredLinkIndex = -1;
        activeLinkIndex = -1;
        pressedLinkIndex = -1;
        pressedLinkUrl = null;
        pressedLinkTarget = null;
        htmlContent.restoreState(state.htmlState);
        htmlImageLayoutDirty = true;
        boolean incremental = changed && state.changeStart >= 0
            && state.beforeEnd >= state.changeStart && state.afterEnd >= state.changeStart;
        if (incremental) {
            int start = clamp(state.changeStart, 0, text.length());
            int currentEnd = clamp(undoDirection ? state.afterEnd : state.beforeEnd, start, text.length());
            int targetEnd = clamp(undoDirection ? state.beforeEnd : state.afterEnd, start, state.text.length());
            TextBuffer oldText = text.copy();
            TextBuffer oldDisplayText = password ? displayText.copy() : oldText;
            int oldParagraphStart = getParagraphStart(start);
            int oldRegionEnd = getParagraphEnd(currentEnd);
            String replacement = state.text.substring(start, targetEnd);
            text = state.text.copy();
            displayText = state.displayText.copy();
            textFormats.set(state.formats);
            updateTextIncremental(oldText, oldDisplayText, start, currentEnd, replacement,
                oldParagraphStart, oldRegionEnd);
        } else {
            text = state.text.copy();
            displayText = state.displayText.copy();
            textFormats.set(state.formats);
            tabCount = state.tabCount;
            if (!multiline && state.singleLineChunked && state.singleLineChunks != null) {
                singleLineChunks.clear();
                for (SingleLineChunk source : state.singleLineChunks) {
                    SingleLineChunk copy = new SingleLineChunk();
                    copy.start = source.start;
                    copy.end = source.end;
                    copy.text = source.text;
                    copy.width = source.width;
                    copy.prefixWidth = source.prefixWidth;
                    copy.inkTop = source.inkTop;
                    singleLineChunks.add(copy);
                }
                singleLineChunked = true;
                singleLineChunkWidth = state.singleLineChunkWidth;
                singleLineChunkInkTop = state.singleLineChunkInkTop;
                singleLineChunkEditCount = state.singleLineChunkEditCount;
                updateSingleLineVisualLine();
                refreshFirstLineMetrics();
            } else {
                updateMetrics();
            }
        }
        caretPosition = GraphemeSegmenter.snapNearest(text, clamp(state.caretPosition, 0, text.length()));
        selectionAnchor = GraphemeSegmenter.snapNearest(text, clamp(state.selectionAnchor, 0, text.length()));
        caretLineHint = state.caretLineHint >= 0 && state.caretLineHint < lines.size()
            ? state.caretLineHint
            : getVisualLineForIndex(caretPosition);
        preferredCaretX = -1f;
        resetCursorBlink();
        ensureCaretVisible();
        if (changed) {
            dispatchEvent(EventType.CHANGE);
        }
        notifySelectionChanged();
    }

    private void addUndoState(EditState state) {
        undoHistory.add(state);
        if (undoHistory.size() > MAX_UNDO_STEPS) {
            undoHistory.remove(0);
        }
    }

    private void extendUndoChange(EditType type, int start, int end, int insertedLength) {
        if (undoHistory.isEmpty()) return;
        EditState state = undoHistory.get(undoHistory.size() - 1);
        if (state.changeStart < 0) return;
        if (type == EditType.TYPING && start == state.afterEnd && end == start) {
            state.afterEnd += insertedLength;
        } else if (type == EditType.BACKSPACE && end == state.afterEnd && start < end) {
            state.changeStart = start;
            state.afterEnd = start;
        } else if (type == EditType.DELETE && start == state.afterEnd && end > start) {
            state.beforeEnd += end - start;
        } else {
            state.clearChange();
        }
    }

    private boolean canMergeEdit(EditType type, int start, int end, String value, long now) {
        if (type == EditType.NONE || type != lastEditType || caretPosition != selectionAnchor
            || caretPosition != lastEditCaret || now - lastEditTime > HISTORY_MERGE_TIMEOUT) {
            return false;
        }

        if (type == EditType.TYPING) {
            return start == end && !value.isEmpty() && !value.equals("\n")
                && GraphemeSegmenter.next(value, 0) == value.length();
        }

        if (type == EditType.BACKSPACE) {
            return value.isEmpty() && end == caretPosition && start < end;
        }

        if (type == EditType.DELETE) {
            return value.isEmpty() && start == caretPosition && end > start;
        }

        return false;
    }

    private void clearHistory() {
        undoHistory.clear();
        redoHistory.clear();
        breakHistoryMerge();
    }

    private void breakHistoryMerge() {
        lastEditType = EditType.NONE;
        lastEditCaret = -1;
        lastEditTime = 0L;
    }

    private enum EditType {
        NONE,
        TYPING,
        BACKSPACE,
        DELETE,
        OTHER
    }

    private static final class RichClipboardData {
        private final String text;
        private final String htmlText;
        private final TextFormatRange formats;
        private final TextFormatRange hoverFormats;
        private final TextFormatRange activeFormats;
        private final List<HtmlText.InlineImage> images;

        private RichClipboardData(String text, String htmlText, TextFormatRange formats,
                                  TextFormatRange hoverFormats, TextFormatRange activeFormats,
                                  List<HtmlText.InlineImage> images) {
            this.text = text == null ? "" : text;
            this.htmlText = htmlText == null ? "" : htmlText;
            this.formats = formats == null ? new TextFormatRange() : formats.copy();
            this.hoverFormats = hoverFormats == null ? new TextFormatRange() : hoverFormats.copy();
            this.activeFormats = activeFormats == null ? new TextFormatRange() : activeFormats.copy();
            this.images = new ArrayList<>();
            if (images != null) {
                for (HtmlText.InlineImage image : images) this.images.add(image.withIndex(image.getIndex()));
            }
        }
    }

    private static final class EditState {
        private final TextBuffer text;
        private final TextBuffer displayText;
        private final int caretPosition;
        private final int selectionAnchor;
        private final int caretLineHint;
        private final TextFormatRange formats;
        private final HtmlContent.State htmlState;
        private final int tabCount;
        private final boolean singleLineChunked;
        private final float singleLineChunkWidth;
        private final float singleLineChunkInkTop;
        private final int singleLineChunkEditCount;
        private final List<SingleLineChunk> singleLineChunks;
        private int changeStart = -1;
        private int beforeEnd = -1;
        private int afterEnd = -1;

        private EditState(TextBuffer text, TextBuffer displayText, int caretPosition, int selectionAnchor,
                          int caretLineHint, TextFormatRange formats, HtmlContent.State htmlState,
                          int tabCount, boolean singleLineChunked, float singleLineChunkWidth,
                          float singleLineChunkInkTop, int singleLineChunkEditCount,
                          List<SingleLineChunk> singleLineChunks) {
            this.text = text;
            this.displayText = displayText;
            this.caretPosition = caretPosition;
            this.selectionAnchor = selectionAnchor;
            this.caretLineHint = caretLineHint;
            this.formats = formats;
            this.htmlState = htmlState;
            this.tabCount = tabCount;
            this.singleLineChunked = singleLineChunked;
            this.singleLineChunkWidth = singleLineChunkWidth;
            this.singleLineChunkInkTop = singleLineChunkInkTop;
            this.singleLineChunkEditCount = singleLineChunkEditCount;
            this.singleLineChunks = singleLineChunks;
        }

        private void setChange(int start, int beforeEnd, int afterEnd) {
            this.changeStart = start;
            this.beforeEnd = beforeEnd;
            this.afterEnd = afterEnd;
        }

        private void copyChangeFrom(EditState source) {
            setChange(source.changeStart, source.beforeEnd, source.afterEnd);
        }

        private void clearChange() {
            changeStart = -1;
            beforeEnd = -1;
            afterEnd = -1;
        }

        private boolean hasSelection() {
            return caretPosition != selectionAnchor;
        }
    }

    /**
     * Returns whether this field has released its resources.
     *
     * @return {@code true} after this field has been disposed.
     */
    public boolean isDisposed() {
        return disposed;
    }

    /**
     * Releases resources owned by this field and detaches it from its parent.
     * The shared text renderer and font manager remain alive until {@link Text#dispose()} is called.
     * Repeated calls have no effect.
     */
    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;

        TextRenderer fieldRenderer = renderer;
        RuntimeException failure = null;
        focusRequested = false;

        Stage stage = getStage();
        if (stage != null) {
            failure = cleanup(failure, () -> stage.getRoot().removeCaptureListener(outsideFocusListener));
            if (stage.getKeyboardFocus() == this) {
                failure = cleanup(failure, () -> stage.setKeyboardFocus(null));
                failure = cleanup(failure, this::updateFocusState);
            }
        }

        failure = cleanup(failure, this::remove);
        setVisible(false);
        setTouchable(Touchable.disabled);
        clearListeners();
        clearActions();
        eventListeners.clear();
        listener = null;

        failure = cleanup(failure, this::clearHtmlState);
        failure = cleanup(failure, htmlContent::dispose);
        failure = cleanup(failure, this::clearHistory);

        text.clear();
        displayText = text;
        textFormats.clear();
        defaultTextFormat.clear();
        lines.clear();
        singleLineChunks.clear();
        htmlImageProvider = null;
        richTextClipboardAdapter = null;

        pendingHighSurrogate = 0;
        resetKeyRepeat();
        resetModifierState();

        failure = cleanup(failure, effects::dispose);
        ShapeRenderer oldShapeRenderer = shapeRenderer;
        shapeRenderer = null;
        if (oldShapeRenderer != null) failure = cleanup(failure, oldShapeRenderer::dispose);

        try {
            if (Text.unregisterField(this) && fieldRenderer != null) {
                failure = cleanup(failure, fieldRenderer::clearFieldCaches);
            }
        } catch (RuntimeException exception) {
            failure = appendFailure(failure, exception);
        }

        fonts = null;
        renderer = null;
        font = null;
        metrics = null;
        backgroundTexture = null;

        if (failure != null) throw failure;
    }

    private static RuntimeException cleanup(RuntimeException failure, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            return appendFailure(failure, exception);
        }
        return failure;
    }

    private static RuntimeException appendFailure(RuntimeException failure, RuntimeException exception) {
        if (failure == null) return exception;
        failure.addSuppressed(exception);
        return failure;
    }

}
