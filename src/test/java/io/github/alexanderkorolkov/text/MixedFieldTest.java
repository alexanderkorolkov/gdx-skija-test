package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.CpuSpriteBatch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import io.github.alexanderkorolkov.text.filters.TextShadow;

import static com.badlogic.gdx.utils.Align.left;

/**
 * Compares TextField and TextArea from scene2d.ui with TextField from this library.
 */
public class MixedFieldTest extends ApplicationAdapter {
    ScreenViewport viewport;
    Stage stage;
    io.github.alexanderkorolkov.text.TextField aktField;
    io.github.alexanderkorolkov.text.TextField aktArea;
    io.github.alexanderkorolkov.text.TextField aktTyping;
    TextField s2dField;
    TextArea s2dArea;
    Skin skin;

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
                "ABCDEFGHIJKLMNOPQRSTUVWXYabcdefghijklmnopqrstuvwxyABCDEFGHIJKLMNOPQRSTUVWXYabcdefghijklmnopqrstuvwxy";
        aktField = new io.github.alexanderkorolkov.text.TextField();
        aktField.setFont("Gentium");
        aktField.setFontSize(16f);
        aktField.addFilters(shadow);
        aktField.setWidth(500);
        aktField.setHeight(48);
        aktField.setText(text);

        s2dField = new TextField(text, skin);
        s2dField.setWidth(500);
        s2dField.setPasswordMode(false);
        s2dField.setHeight(48);
        s2dField.setAlignment(left);

        s2dArea = new TextArea(longText, s2dField.getStyle());

        aktArea = new io.github.alexanderkorolkov.text.TextField();
        aktArea.setMultiline(true);
        aktArea.setFont("Gentium");
        aktArea.setFontSize(24f);
        aktArea.addFilters(shadow);
        aktArea.setWidth(190); // FIXME: change this line and see how it affects the top position shown
        aktArea.setHeight(100);
        aktArea.setText(longText);

        ScrollPane aktPane = new ScrollPane(aktArea, skin);
        aktPane.setScrollingDisabled(true, false);
        aktPane.setFadeScrollBars(false);
        aktPane.setSize(200, 60); // FIXME: this seems to relate to the above setWidth() call

        aktTyping = new io.github.alexanderkorolkov.text.TextField();
        aktTyping.setFont("Gentium");
        aktTyping.setFontSize(16f);
        aktTyping.addFilters(shadow);
        aktTyping.setWidth(500);
        aktTyping.setHeight(48);
        aktTyping.setMaxLength(0);
        aktTyping.setText(text);
        TemporalAction typing = new TemporalAction() {
            @Override
            protected void update(float percent) {
                io.github.alexanderkorolkov.text.TextField tgt = ((io.github.alexanderkorolkov.text.TextField)target);
                tgt.setMaxLength((int)(tgt.getLength() * percent));
            }
        };
        typing.setDuration(10);
        aktTyping.addAction(typing);

        Table table = new Table();
        table.setFillParent(true);
        table.add(new Label("S2Df ", skin)).width(60).height(32);
        table.add(s2dField).width(200).height(s2dField.getStyle().font.getLineHeight() * 2).row();
        table.add(new Label("AKTf ", skin)).width(60).height(32);
        table.add(aktField).width(200).height(48).padTop(16).row();
        table.add(new Label("S2Da ", skin)).width(60).height(32);
        table.add(s2dArea).width(200).height(60).row();
        table.add(new Label("AKTa ", skin)).width(60).height(32);
        table.add(aktPane).width(200).height(60).row();
        table.add(new Label("AKTt ", skin)).width(60).height(32);
        table.add(aktTyping).width(200).height(48).row();
        stage.addActor(table);
        Gdx.input.setInputProcessor(stage);
    }

    @Override
    public void render() {
        ScreenUtils.clear(Color.DARK_GRAY);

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
        new Lwjgl3Application(new MixedFieldTest(), config);
    }

}