package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import io.github.alexanderkorolkov.text.filters.TextShadow;

import static com.badlogic.gdx.utils.Align.left;

/**
 * Compares TextField and TextArea from scene2d.ui with TextField from this library.
 */
public class VerticalFormatFieldTest extends ApplicationAdapter {
    ScreenViewport viewport;
    Stage stage;
    Skin skin;
    InputTextBoxUI newsInfoTextBox;
    @Override
    public void create() {
        SpriteBatch batch = new SpriteBatch(1000);
        viewport = new ScreenViewport();
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
        skin = new Skin(Gdx.files.internal("uiskin.json"));
        stage = new Stage(viewport, batch);
        stage.setDebugAll(true);

        Text.init();
        Text.fonts().register("Gentium", Gdx.files.internal("Gentium.ttf"));
        TextShadow shadow = new TextShadow(new Color(0f, 0f, 0f, 1f), -1f, 1f, 1f);
        String text = "Emoji: '🎉'";
        String longText =
                "ABC DEFGHI JKLMNO PQRSTUV WXY abc defghi jklmno pqrstuv wxy ABC DEFGHI JKLMNO PQRSTUV WXY abc defghi jklmno pqrstuv wxy " +
                        "ABC DEFGHI JKLMNO PQRSTUV WXY abc defghi jklmno pqrstuv wxy ABC DEFGHI JKLMNO PQRSTUV WXY abc defghi jklmno pqrstuv wxy " +
                        "ABC DEFGHI JKLMNO PQRSTUV WXY abc defghi jklmno pqrstuv wxy ABC DEFGHI JKLMNO PQRSTUV WXY abc defghi jklmno pqrstuv wxy ";

        newsInfoTextBox = new InputTextBoxUI()
                .size(289f, 180f)
                .setFont("Gentium").setFontSize(12f).setFontColor(new Color(0xA6A296FF))
                .setMultiline(true).setWordWrap(true)
                .setText(longText)
                .setEditable(false);

        newsInfoTextBox.getTextBox().setVerticalAlign(TextFormat.VerticalAlign.TOP);
        newsInfoTextBox.setPosition(7f, stage.getHeight() - 180f - 189f);
        stage.addActor(newsInfoTextBox);
        Gdx.input.setInputProcessor(stage);
    }

    @Override
    public void render() {
        ScreenUtils.clear(Color.DARK_GRAY);

        // Should change vertical alignment format about every half-second.
        // Does not currently do anything.
        switch ((int)(System.currentTimeMillis() >>> 9) & 3){
            case 0:  newsInfoTextBox.getTextBox().setVerticalAlign(TextFormat.VerticalAlign.BOTTOM); break;
            case 2:  newsInfoTextBox.getTextBox().setVerticalAlign(TextFormat.VerticalAlign.TOP); break;
            default: newsInfoTextBox.getTextBox().setVerticalAlign(TextFormat.VerticalAlign.CENTER); break;
        }

        stage.act();
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
        Text.resize(width, height);
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("AKT vs. scene2d.ui TextField");
        config.setWindowedMode(600, 600);
        config.disableAudio(true);
        config.setForegroundFPS(60);
        config.useVsync(true);
        new Lwjgl3Application(new VerticalFormatFieldTest(), config);
    }

}