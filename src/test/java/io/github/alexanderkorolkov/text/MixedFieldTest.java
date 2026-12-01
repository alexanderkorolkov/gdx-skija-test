package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.CpuSpriteBatch;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import static com.badlogic.gdx.utils.Align.left;

/**
 * Compares TextField and TextArea from scene2d.ui with TextField from this library.
 */
public class MixedFieldTest extends ApplicationAdapter {
    ScreenViewport viewport;
    Stage stage;
    io.github.alexanderkorolkov.text.TextField aktField;
    io.github.alexanderkorolkov.text.TextField aktArea;
    TextField s2dField;
    TextArea s2dArea;
    Skin skin;

    @Override
    public void create() {
        CpuSpriteBatch batch = new CpuSpriteBatch(1000);
        viewport = new ScreenViewport();
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
        skin = new Skin(Gdx.files.internal("uiskin.json"));
        stage = new Stage(viewport, batch);
        stage.setDebugAll(true);

        Text.init();
        Text.fonts().register("Gentium", Gdx.files.internal("Gentium.ttf"));
        String text = "Emoji: '🎉'";
        String longText =
                "ABCDEFGHIJKLMNOPQRSTUVWXYabcdefghijklmnopqrstuvwxyABCDEFGHIJKLMNOPQRSTUVWXYabcdefghijklmnopqrstuvwxy";
//                "[*]Локус контроля[*] - свойство " +
//                "личности приписывать " +
//                "свои неудачи и успехи " +
//                "либо внешним факторам " +
//                "(погода, везение, другие " +
//                "люди, судьба-злодейка), " +
//                "либо внутренним (я сам, " +
//                "моё отношение, мои" +
//                "действия)";
        aktField = new io.github.alexanderkorolkov.text.TextField();
        aktField.setFont("Gentium");
        aktField.setFontSize(16f);
        aktField.setWidth(500);
        aktField.setHeight(48);
        aktField.setText(text);

        s2dField = new TextField(text,
                skin
        );
        s2dField.setWidth(500);
        s2dField.setPasswordMode(false);
        s2dField.setHeight(48);
        s2dField.setAlignment(left);

        s2dArea = new TextArea(longText, s2dField.getStyle());

        aktArea = new io.github.alexanderkorolkov.text.TextField();
        aktArea.setMultiline(true);
        aktArea.setFont("Gentium");
        aktArea.setFontSize(16f);
        aktArea.setWidth(200);
        aktArea.setText(longText);

        ScrollPane aktPane = new ScrollPane(aktArea, skin);
        aktPane.setScrollingDisabled(true, false);
        aktPane.setFadeScrollBars(false);
        aktPane.setSize(200, 100);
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
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("TextraLabel UI test");
        config.setWindowedMode(600, 600);
        config.disableAudio(true);
        config.setForegroundFPS(60);
        config.useVsync(true);
        new Lwjgl3Application(new MixedFieldTest(), config);
    }

}