package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import io.github.alexanderkorolkov.text.filters.TextFilter;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;

import java.util.function.Consumer;

public final class InputTextBoxUI extends Group {

    private static final float TEXT_LEFT_OFFSET = 6f;

    private final TextBoxUI textBox;

    private boolean layoutReady;

    public InputTextBoxUI() {
        setDebug(false);

        textBox = new TextBoxUI()
                .setFont("Gentium")
                .setFontSize(13f);
        textBox.setDebug(false);
        addActor(textBox);

        layoutReady = true;
        layoutChildren();
    }

    public InputTextBoxUI size(float width, float height) {
        setSize(width, height);
        return this;
    }

    @Override
    public void setSize(float width, float height) {
        super.setSize(width, height);
        if (layoutReady) layoutChildren();
    }

    @Override
    public void setWidth(float width) {
        super.setWidth(width);
        if (layoutReady) layoutChildren();
    }

    @Override
    public void setHeight(float height) {
        super.setHeight(height);
        if (layoutReady) layoutChildren();
    }

    private void layoutChildren() {
        float width = getWidth();
        float height = getHeight();

        textBox.setSize(Math.max(0f, width - TEXT_LEFT_OFFSET), height - 2f);
        textBox.setPosition(TEXT_LEFT_OFFSET, 0f);
    }

    public TextBoxUI getTextBox() {
        return textBox;
    }

    public TextField getInput() {
        return textBox.getInput();
    }

    public InputTextBoxUI setText(String text) {
        textBox.setText(text);
        return this;
    }

    public String getText() {
        return textBox.getText();
    }

    public int getLength() {
        return textBox.getLength();
    }

    public InputTextBoxUI appendText(String text) {
        textBox.appendText(text);
        return this;
    }

    public InputTextBoxUI replaceSelectedText(String text) {
        textBox.replaceSelectedText(text);
        return this;
    }

    public InputTextBoxUI replaceText(int start, int end, String text) {
        textBox.replaceText(start, end, text);
        return this;
    }

    public InputTextBoxUI clearText() {
        textBox.clearText();
        return this;
    }

    public InputTextBoxUI setFont(String key) {
        textBox.setFont(key);
        return this;
    }

    public InputTextBoxUI setFont(FontManager.FontFace font) {
        textBox.setFont(font);
        return this;
    }

    public FontManager.FontFace getFont() {
        return textBox.getFont();
    }

    public String getFontKey() {
        return textBox.getFontKey();
    }

    public InputTextBoxUI setFontSize(float size) {
        textBox.setFontSize(size);
        return this;
    }

    public float getFontSize() {
        return textBox.getFontSize();
    }

    public InputTextBoxUI setFontColor(Color color) {
        textBox.setFontColor(color);
        return this;
    }

    public Color getFontColor() {
        return textBox.getFontColor();
    }

    public InputTextBoxUI setFontBold(boolean bold) {
        textBox.setFontBold(bold);
        return this;
    }

    public InputTextBoxUI setFontUnderline(boolean underline) {
        textBox.setFontUnderline(underline);
        return this;
    }

    public InputTextBoxUI setFontStrikethrough(boolean strikethrough) {
        textBox.setFontStrikethrough(strikethrough);
        return this;
    }

    public InputTextBoxUI setDefaultTextFormat(TextFormat format) {
        textBox.setDefaultTextFormat(format);
        return this;
    }

    public InputTextBoxUI setTextFormat(TextFormat format) {
        textBox.setTextFormat(format);
        return this;
    }

    public InputTextBoxUI setTextFormat(TextFormat format, int start, int end) {
        textBox.setTextFormat(format, start, end);
        return this;
    }

    public InputTextBoxUI setAlign(TextFormat.Align alignment) {
        textBox.setAlign(alignment);
        return this;
    }

    public InputTextBoxUI setVerticalAlign(TextFormat.VerticalAlign alignment) {
        textBox.setVerticalAlign(alignment);
        return this;
    }

    public InputTextBoxUI setMaxLength(int maxLength) {
        textBox.setMaxLength(maxLength);
        return this;
    }

    public int getMaxLength() {
        return textBox.getMaxLength();
    }

    public InputTextBoxUI setRestrict(String restrict) {
        textBox.setRestrict(restrict);
        return this;
    }

    public String getRestrict() {
        return textBox.getRestrict();
    }

    public InputTextBoxUI setPassword(boolean password) {
        textBox.setPassword(password);
        return this;
    }

    public InputTextBoxUI setPasswordMode(boolean password) {
        textBox.setPasswordMode(password);
        return this;
    }

    public boolean isPassword() {
        return textBox.isPassword();
    }

    public InputTextBoxUI setEditable(boolean editable) {
        textBox.setEditable(editable);
        return this;
    }

    public boolean isEditable() {
        return textBox.isEditable();
    }

    public InputTextBoxUI setSelectable(boolean selectable) {
        textBox.setSelectable(selectable);
        return this;
    }

    public boolean isSelectable() {
        return textBox.isSelectable();
    }

    public InputTextBoxUI setDisabled(boolean disabled) {
        textBox.setDisabled(disabled);
        return this;
    }

    public boolean isDisabled() {
        return textBox.isDisabled();
    }

    public InputTextBoxUI setMultiline(boolean multiline) {
        textBox.setMultiline(multiline);
        return this;
    }

    public boolean isMultiline() {
        return textBox.isMultiline();
    }

    public InputTextBoxUI setWordWrap(boolean wordWrap) {
        textBox.setWordWrap(wordWrap);
        return this;
    }

    public boolean isWordWrap() {
        return textBox.isWordWrap();
    }

    public InputTextBoxUI setBackground(boolean background) {
        textBox.setBackground(background);
        return this;
    }

    public boolean isBackground() {
        return textBox.isBackground();
    }

    public InputTextBoxUI setBackgroundColor(Color color) {
        textBox.setBackgroundColor(color);
        return this;
    }

    public InputTextBoxUI setBackgroundTexture(TextureRegion texture) {
        textBox.setBackgroundTexture(texture);
        return this;
    }

    public InputTextBoxUI setBorder(boolean border) {
        textBox.setBorder(border);
        return this;
    }

    public boolean isBorder() {
        return textBox.isBorder();
    }

    public InputTextBoxUI setBorderColor(Color color) {
        textBox.setBorderColor(color);
        return this;
    }

    public InputTextBoxUI setBorderWidth(float width) {
        textBox.setBorderWidth(width);
        return this;
    }

    public InputTextBoxUI setAlwaysShowSelection(boolean alwaysShow) {
        textBox.setAlwaysShowSelection(alwaysShow);
        return this;
    }

    public InputTextBoxUI setDoubleClickEnabled(boolean enabled) {
        textBox.setDoubleClickEnabled(enabled);
        return this;
    }

    public InputTextBoxUI setTabEnabled(boolean enabled) {
        textBox.setTabEnabled(enabled);
        return this;
    }

    public InputTextBoxUI setTabIndex(int index) {
        textBox.setTabIndex(index);
        return this;
    }

    public InputTextBoxUI setUseRichTextClipboard(boolean enabled) {
        textBox.setUseRichTextClipboard(enabled);
        return this;
    }

    public InputTextBoxUI setRichTextClipboardAdapter(TextField.RichTextClipboardAdapter adapter) {
        textBox.setRichTextClipboardAdapter(adapter);
        return this;
    }

    public InputTextBoxUI addFilters(TextFilter... filters) {
        textBox.addFilters(filters);
        return this;
    }

    public InputTextBoxUI addFilters(Array<TextFilter> filters) {
        textBox.addFilters(filters);
        return this;
    }

    public InputTextBoxUI addFilters(Array<TextFilter> filters, TextFilter... additionalFilters) {
        textBox.addFilters(filters, additionalFilters);
        return this;
    }

    @SafeVarargs
    public final InputTextBoxUI addFilters(Array<TextFilter>... filterArrays) {
        textBox.addFilters(filterArrays);
        return this;
    }

    public InputTextBoxUI setTextFieldListener(TextField.TextFieldListener listener) {
        textBox.setTextFieldListener(listener);
        return this;
    }

    public TextField.TextFieldListener getTextFieldListener() {
        return textBox.getTextFieldListener();
    }

    public InputTextBoxUI addEventListener(TextField.EventType type, TextField.EventListener listener) {
        textBox.addEventListener(type, listener);
        return this;
    }

    public InputTextBoxUI removeEventListener(TextField.EventType type, TextField.EventListener listener) {
        textBox.removeEventListener(type, listener);
        return this;
    }

    public InputTextBoxUI onChange(Consumer<String> listener) {
        textBox.onChange(listener);
        return this;
    }

    public InputTextBoxUI addInputListener(InputListener listener) {
        textBox.addInputListener(listener);
        return this;
    }

    public InputTextBoxUI focus() {
        textBox.focus();
        return this;
    }

    public InputTextBoxUI unfocus() {
        textBox.unfocus();
        return this;
    }

    public boolean isFocused() {
        return textBox.isFocused();
    }

    public InputTextBoxUI setCaretPosition(int position) {
        textBox.setCaretPosition(position);
        return this;
    }

    public int getCaretPosition() {
        return textBox.getCaretPosition();
    }

    public InputTextBoxUI setSelection(int start, int end) {
        textBox.setSelection(start, end);
        return this;
    }

    public InputTextBoxUI selectAll() {
        textBox.selectAll();
        return this;
    }

    public InputTextBoxUI clearSelection() {
        textBox.clearSelection();
        return this;
    }

    public int getSelectionStart() {
        return textBox.getSelectionStart();
    }

    public int getSelectionEnd() {
        return textBox.getSelectionEnd();
    }

    public String getSelectedText() {
        return textBox.getSelectedText();
    }

    public boolean hasSelection() {
        return textBox.hasSelection();
    }

    public InputTextBoxUI undo() {
        textBox.undo();
        return this;
    }

    public InputTextBoxUI redo() {
        textBox.redo();
        return this;
    }

    public InputTextBoxUI setScrollX(float scrollX) {
        textBox.setScrollX(scrollX);
        return this;
    }

    public InputTextBoxUI setScrollY(float scrollY) {
        textBox.setScrollY(scrollY);
        return this;
    }

    public float getTextWidth() {
        return textBox.getTextWidth();
    }

    public float getTextHeight() {
        return textBox.getTextHeight();
    }
}