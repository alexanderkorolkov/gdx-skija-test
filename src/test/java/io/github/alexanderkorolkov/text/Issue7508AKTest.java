/*
 * Copyright (c) 2024 See AUTHORS file.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import java.lang.management.ManagementFactory;
/*
[MEMORY] text size: 100000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2898224 bytes.
[MEMORY] ThreadMXBean reports label uses
11299320 bytes.
[MEMORY] Java heap:
11826712, Native heap: 11826712
[MEMORY] Java heap:
6317808, Native heap: 6317808
[MEMORY] Java heap:
7619920, Native heap: 7619920
[MEMORY] Java heap:
9084808, Native heap: 9084808
[MEMORY] Java heap:
10386920, Native heap: 10386920
[MEMORY] Java heap:
11688992, Native heap: 11688992
[MEMORY] Java heap:
13153840, Native heap: 13153840
[MEMORY] Java heap:
14455952, Native heap: 14455952
[MEMORY] Java heap:
7503248, Native heap: 7503248
 */

/**
 * Tests <a href="https://github.com/libgdx/libgdx/issues/7508">libGDX issue 7508</a>, using a stress-test for
 * very large Labels, but uses a TextField from this library instead.
 */
public class Issue7508AKTest extends ApplicationAdapter {
  private static final long OFFSET = measureInternal(() -> { });

  /**
   * @return amount of memory allocated while executing provided {@link Runnable}
   */
  private static long measureInternal(final Runnable x) {
    final long now = getCurrentThreadAllocatedBytes();
    x.run();
    return getCurrentThreadAllocatedBytes() - now;
  }

  public static long measure(final Runnable x)
  {
    System.gc();
    final long mi = measureInternal(x);
    return mi - OFFSET;
  }

  @SuppressWarnings("restriction")
  private static long getCurrentThreadAllocatedBytes() {
    return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
            .getThreadAllocatedBytes(Thread.currentThread().getId());
  }

  private Stage stage;

  public Issue7508AKTest() {
  }

  @Override
  public void create() {

    Gdx.app.setLogLevel(Application.LOG_DEBUG);
    StringBuilder stringBuilder = new StringBuilder(100_000);
    for (int i = 0; i < 10_000; i++) {
      stringBuilder.append("aaaaaaaaa\n");
    }

    String text = stringBuilder.toString();
    Gdx.app.log("MEMORY", "text size: " + text.length() + " bytes"); // size is 10 MB

    SpriteBatch batch = new SpriteBatch(1000);

    stage = new Stage(new ScreenViewport(), batch);

    long memory;

    memory = measure(() -> {
      Text.init();
      Text.fonts().register("OpenSans", Gdx.files.internal("OpenSans-standard.ttf"));
      Text.fonts().getFont("OpenSans", 16);
    });

    Gdx.app.log("MEMORY", "ThreadMXBean reports font16 uses\n" + memory + " bytes.");

    if(!Text.isInitialized()) {
      Text.init();
      Text.fonts().register("OpenSans", Gdx.files.internal("OpenSans-standard.ttf"));
    }

    final TextField[] label = new TextField[1];
    memory = measure(() -> {
      label[0] = new TextField();
      label[0].setMultiline(true);
      label[0].setWidth(600);
      label[0].setHeight(500);
      label[0].setFont("OpenSans");
      label[0].setFontSize(16);
      label[0].setText(text);
    });
    Gdx.app.log("MEMORY", "ThreadMXBean reports label uses\n" + memory + " bytes.");

    if(label[0] == null)
       label[0] = new TextField();
    stage.addActor(label[0]);
    stage.act(0.5f);
  }

  @Override
  public void render() {
    ScreenUtils.clear(0.15f, 0.15f, 0.2f, 1f);
    stage.act();
    stage.getViewport().apply(true);
    stage.draw();
    Gdx.app.log("MEMORY", "Java heap:\n" + Gdx.app.getJavaHeap() + ", Native heap: " + Gdx.app.getNativeHeap());
//    Gdx.graphics.setTitle(Gdx.graphics.getFramesPerSecond() + " FPS");
  }

  @Override
  public void dispose() {
    stage.dispose();
  }

  @Override
  public void resize(int width, int height) {
    stage.getViewport().update(width, height);
    if(Text.isInitialized())
      Text.resize(width, height);
  }

  public static void main(String[] args){
    Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
    config.setTitle("Large TextField memory usage test");
    config.setWindowedMode(660, 500);
    config.disableAudio(true);
    config.setForegroundFPS(0);
    config.useVsync(false);
    new Lwjgl3Application(new Issue7508AKTest(), config);
  }
}
