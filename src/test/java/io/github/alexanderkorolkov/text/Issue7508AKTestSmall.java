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
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import java.lang.management.ManagementFactory;
/*
With the default GC, this allocates constantly, but never uses more than 12MB of RAM.
It reliably gets over 900 FPS.

[MEMORY] text size: 1000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2898040 bytes.
[MEMORY] ThreadMXBean reports label uses
823464 bytes.
[MEMORY] Java heap:
5010000, Native heap: 5010000
[MEMORY] Java heap:
5010000, Native heap: 5010000
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5177824, Native heap: 5177824
[MEMORY] Java heap:
5345616, Native heap: 5345616
[MEMORY] Java heap:
5345616, Native heap: 5345616

...
 [MEMORY] Java heap:
11663232, Native heap: 11663232
[MEMORY] Java heap:
3443112, Native heap: 3443112
*/

/*
With ZGC, this reliably gets 700 or higher FPS.
It allocates every frame, going up to using 1.5GMB of RAM before dropping below 59MB.

[MEMORY] text size: 1000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2391888 bytes.
[MEMORY] ThreadMXBean reports label uses
929752 bytes.
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
[MEMORY] Java heap:
58720256, Native heap: 58720256
...
[MEMORY] Java heap:
1541406720, Native heap: 1541406720
[MEMORY] Java heap:
58720256, Native heap: 58720256
 */

/*
With the default GC but a single-line TextField (multiline disabled), this gets reliably over 1400 FPS,
but still allocates a little every frame.

[MEMORY] text size: 1000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2283640 bytes.
[MEMORY] ThreadMXBean reports label uses
740624 bytes.
[MEMORY] Java heap:
4757160, Native heap: 4757160
[MEMORY] Java heap:
4864696, Native heap: 4864696
[MEMORY] Java heap:
4864696, Native heap: 4864696
[MEMORY] Java heap:
4864696, Native heap: 4864696
...
[MEMORY] Java heap:
12102992, Native heap: 12102992
[MEMORY] Java heap:
12102992, Native heap: 12102992
[MEMORY] Java heap:
4002056, Native heap: 4002056
[MEMORY] Java heap:
4002056, Native heap: 4002056

 */
/**
 * Tests <a href="https://github.com/libgdx/libgdx/issues/7508">libGDX issue 7508</a>, using a stress-test for
 * very large Labels, but uses a TextField from this library instead.
 */
public class Issue7508AKTestSmall extends ApplicationAdapter {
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

  public Issue7508AKTestSmall() {
  }

  @Override
  public void create() {

    Gdx.app.setLogLevel(Application.LOG_DEBUG);
    StringBuilder stringBuilder = new StringBuilder(1000);
    for (int i = 0; i < 100; i++) {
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
    TextField.keysCreated = 0;
    ScreenUtils.clear(0.15f, 0.15f, 0.2f, 1f);
    stage.act();
    stage.getViewport().apply(true);
    stage.draw();
    Gdx.app.log("MEMORY", "Java heap: " + Gdx.app.getJavaHeap() + ", Native heap: " + Gdx.app.getNativeHeap() +
            ", TextLayoutCache Keys created this frame: " + TextField.keysCreated);
    Gdx.graphics.setTitle(Gdx.graphics.getFramesPerSecond() + " FPS");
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
    new Lwjgl3Application(new Issue7508AKTestSmall(), config);
  }
}
