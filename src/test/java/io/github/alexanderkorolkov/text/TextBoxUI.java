package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.Array;
import io.github.alexanderkorolkov.text.filters.TextFilter;
import java.util.Objects;
import java.util.function.Consumer;

public class TextBoxUI extends WidgetGroup {
    private static final float DEFAULT_WIDTH = 180f;
    private static final float DEFAULT_HEIGHT = 32f;

    private final TextField input = new TextField();
    private TextFormat defaultTextFormat = new TextFormat();
    private TextField.EventListener changeListener;
    private boolean editable = true;
    private boolean selectable = true;
    private boolean disabled;

    public TextBoxUI() {
        input.setType(TextFieldType.INPUT);
        input.setAutoSizeMode(TextField.AutoSizeMode.NONE);
        input.setMultiline(false);
        input.setWordWrap(false);
        input.setSelectable(true);
        input.setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        addActor(input);
        setTouchable(Touchable.enabled);
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setDebug(false);
    }

    public TextField getInput() {
        return input;
    }

    public TextBoxUI setText(String text) {
        input.setText(text);
        return this;
    }

    public String getText() {
        return input.getText();
    }

    public int getLength() {
        return input.getLength();
    }

    public TextBoxUI appendText(String text) {
        input.appendText(text);
        return this;
    }

    public TextBoxUI replaceSelectedText(String text) {
        input.replaceSelectedText(text);
        return this;
    }

    public TextBoxUI replaceText(int start, int end, String text) {
        input.replaceText(start, end, text);
        return this;
    }

    public TextBoxUI clearText() {
        input.clearText();
        return this;
    }

    public TextBoxUI setFont(String key) {
        input.setFont(key);
        return this;
    }

    public TextBoxUI setFont(FontManager.FontFace font) {
        input.setFont(Objects.requireNonNull(font, "font"));
        return this;
    }

    public FontManager.FontFace getFont() {
        return input.getFont();
    }

    public String getFontKey() {
        return input.getFontKey();
    }

    public TextBoxUI setFontSize(float size) {
        input.setFontSize(size);
        return this;
    }

    public TextBoxUI setFontColor(Color color) {
        input.setFontColor(Objects.requireNonNull(color, "font color"));
        return this;
    }

    public Color getFontColor() {
        return input.getFontColor();
    }

    public float getFontSize() {
        return input.getFontSize();
    }

    public TextBoxUI setFontBold(boolean bold) {
        input.setFontBold(bold);
        return this;
    }

    public TextBoxUI setFontUnderline(boolean underline) {
        input.setFontUnderline(underline);
        return this;
    }

    public TextBoxUI setFontStrikethrough(boolean strikethrough) {
        input.setFontStrikethrough(strikethrough);
        return this;
    }

    public TextBoxUI setDefaultTextFormat(TextFormat format) {
        defaultTextFormat = new TextFormat(Objects.requireNonNull(format, "text format"));
        input.setDefaultTextFormat(defaultTextFormat);
        return this;
    }

    public TextBoxUI setTextFormat(TextFormat format) {
        input.setTextFormat(Objects.requireNonNull(format, "text format"));
        return this;
    }

    public TextBoxUI setTextFormat(TextFormat format, int start, int end) {
        input.setTextFormat(Objects.requireNonNull(format, "text format"), start, end);
        return this;
    }

    public TextBoxUI setAlign(TextFormat.Align alignment) {
        Objects.requireNonNull(alignment, "alignment");
        defaultTextFormat = new TextFormat(defaultTextFormat).setAlign(alignment);
        input.setDefaultTextFormat(defaultTextFormat);
        return this;
    }

    public TextBoxUI setVerticalAlign(TextFormat.VerticalAlign alignment) {
        Objects.requireNonNull(alignment, "alignment");
        defaultTextFormat = new TextFormat(defaultTextFormat).setVerticalAlign(alignment);
        input.setDefaultTextFormat(defaultTextFormat);
        return this;
    }

    public TextBoxUI setMaxLength(int maxLength) {
        input.setMaxLength(maxLength);
        return this;
    }

    public int getMaxLength() {
        return input.getMaxLength();
    }

    public TextBoxUI setRestrict(String restrict) {
        input.setRestrict(restrict);
        return this;
    }

    public String getRestrict() {
        return input.getRestrict();
    }

    public TextBoxUI setPassword(boolean password) {
        input.setPassword(password);
        return this;
    }

    public TextBoxUI setPasswordMode(boolean password) {
        return setPassword(password);
    }

    public boolean isPassword() {
        return input.isPassword();
    }

    public TextBoxUI setEditable(boolean editable) {
        this.editable = editable;
        input.setEditable(editable && !disabled);
        return this;
    }

    public boolean isEditable() {
        return editable && !disabled;
    }

    public TextBoxUI setSelectable(boolean selectable) {
        this.selectable = selectable;
        input.setSelectable(selectable);
        return this;
    }

    public boolean isSelectable() {
        return selectable;
    }

    public TextBoxUI setDisabled(boolean disabled) {
        this.disabled = disabled;
        input.setEditable(editable && !disabled);
        input.setTouchable(disabled ? Touchable.disabled : Touchable.enabled);
        setTouchable(disabled ? Touchable.disabled : Touchable.enabled);
        if (disabled) input.unfocus();
        return this;
    }

    public boolean isDisabled() {
        return disabled;
    }

    public TextBoxUI setMultiline(boolean multiline) {
        if (!multiline) input.setWordWrap(false);
        input.setMultiline(multiline);
        return this;
    }

    public boolean isMultiline() {
        return input.isMultiline();
    }

    public TextBoxUI setWordWrap(boolean wordWrap) {
        if (wordWrap && !input.isMultiline()) input.setMultiline(true);
        input.setWordWrap(wordWrap);
        return this;
    }

    public boolean isWordWrap() {
        return input.isWordWrap();
    }

    public TextBoxUI setBackground(boolean background) {
        input.setBackground(background);
        return this;
    }

    public boolean isBackground() {
        return input.isBackground();
    }

    public TextBoxUI setBackgroundColor(Color color) {
        input.setBackgroundColor(Objects.requireNonNull(color, "background color"));
        return this;
    }

    public TextBoxUI setBackgroundTexture(TextureRegion texture) {
        input.setBackgroundTexture(texture);
        return this;
    }

    public TextBoxUI setBorder(boolean border) {
        input.setBorder(border);
        return this;
    }

    public boolean isBorder() {
        return input.isBorder();
    }

    public TextBoxUI setBorderColor(Color color) {
        input.setBorderColor(Objects.requireNonNull(color, "border color"));
        return this;
    }

    public TextBoxUI setBorderWidth(float width) {
        input.setBorderWidth(width);
        return this;
    }

    public TextBoxUI setAlwaysShowSelection(boolean alwaysShow) {
        input.setAlwaysShowSelection(alwaysShow);
        return this;
    }

    public TextBoxUI setDoubleClickEnabled(boolean enabled) {
        input.setDoubleClickEnabled(enabled);
        return this;
    }

    public TextBoxUI setTabEnabled(boolean enabled) {
        input.setTabEnabled(enabled);
        return this;
    }

    public TextBoxUI setTabIndex(int index) {
        input.setTabIndex(index);
        return this;
    }

    public TextBoxUI setUseRichTextClipboard(boolean enabled) {
        input.setUseRichTextClipboard(enabled);
        return this;
    }

    public TextBoxUI setRichTextClipboardAdapter(TextField.RichTextClipboardAdapter adapter) {
        input.setRichTextClipboardAdapter(adapter);
        return this;
    }

    public TextBoxUI addFilters(TextFilter... filters) {
        input.addFilters(filters);
        return this;
    }

    public TextBoxUI addFilters(Array<TextFilter> filters) {
        input.addFilters(filters);
        return this;
    }

    public TextBoxUI addFilters(Array<TextFilter> filters, TextFilter... additionalFilters) {
        input.addFilters(filters, additionalFilters);
        return this;
    }

    @SafeVarargs
    public final TextBoxUI addFilters(Array<TextFilter>... filterArrays) {
        input.addFilters(filterArrays);
        return this;
    }

    public TextBoxUI setTextFieldListener(TextField.TextFieldListener listener) {
        input.setTextFieldListener(listener);
        return this;
    }

    public TextField.TextFieldListener getTextFieldListener() {
        return input.getTextFieldListener();
    }

    public TextBoxUI addEventListener(TextField.EventType type, TextField.EventListener listener) {
        input.addEventListener(type, listener);
        return this;
    }

    public TextBoxUI removeEventListener(TextField.EventType type, TextField.EventListener listener) {
        input.removeEventListener(type, listener);
        return this;
    }

    public TextBoxUI onChange(Consumer<String> listener) {
        if (changeListener != null) {
            input.removeEventListener(TextField.EventType.CHANGE, changeListener);
            changeListener = null;
        }
        if (listener != null) {
            changeListener = event -> listener.accept(input.getText());
            input.addEventListener(TextField.EventType.CHANGE, changeListener);
        }
        return this;
    }

    public TextBoxUI addInputListener(InputListener listener) {
        input.addListener(Objects.requireNonNull(listener, "input listener"));
        return this;
    }

    public TextBoxUI focus() {
        if (!disabled) input.focus();
        return this;
    }

    public TextBoxUI unfocus() {
        input.unfocus();
        return this;
    }

    public boolean isFocused() {
        return input.isFocused();
    }

    public TextBoxUI setCaretPosition(int position) {
        input.setCaretPosition(position);
        return this;
    }

    public int getCaretPosition() {
        return input.getCaretPosition();
    }

    public TextBoxUI setSelection(int start, int end) {
        input.setSelection(start, end);
        return this;
    }

    public TextBoxUI selectAll() {
        input.selectAll();
        return this;
    }

    public TextBoxUI clearSelection() {
        input.clearSelection();
        return this;
    }

    public int getSelectionStart() {
        return input.getSelectionStart();
    }

    public int getSelectionEnd() {
        return input.getSelectionEnd();
    }

    public String getSelectedText() {
        return input.getSelectedText();
    }

    public boolean hasSelection() {
        return input.hasSelection();
    }

    public TextBoxUI undo() {
        input.undo();
        return this;
    }

    public TextBoxUI redo() {
        input.redo();
        return this;
    }

    public TextBoxUI setScrollX(float scrollX) {
        input.setScrollX(scrollX);
        return this;
    }

    public TextBoxUI setScrollY(float scrollY) {
        input.setScrollY(scrollY);
        return this;
    }

    public TextBoxUI size(float width, float height) {
        setSize(width, height);
        return this;
    }

    public TextBoxUI position(float x, float y) {
        setPosition(x, y);
        return this;
    }

    public TextBoxUI setPlaceholder(String text) {
        input.setPlaceholder(text);
        return this;
    }

    public TextBoxUI setPlaceholderColor(Color color) {
        input.setPlaceholderColor(color);
        return this;
    }

    public float getTextWidth() {
        return input.getTextWidth();
    }

    public float getTextHeight() {
        return input.getTextHeight();
    }

    @Override
    protected void sizeChanged() {
        super.sizeChanged();
        if (input != null) input.setSize(getWidth(), getHeight());
    }

    @Override
    public void setColor(Color color) {
        super.setColor(color);
        if (input != null && color != null) {
            Color current = input.getColor();
            input.setColor(color.r, color.g, color.b, current.a);
        }
    }

    @Override
    public void setColor(float r, float g, float b, float a) {
        super.setColor(r, g, b, a);
        if (input != null) {
            Color current = input.getColor();
            input.setColor(r, g, b, current.a);
        }
    }

    @Override
    public float getPrefWidth() {
        return getWidth();
    }

    @Override
    public float getPrefHeight() {
        return getHeight();
    }

}
