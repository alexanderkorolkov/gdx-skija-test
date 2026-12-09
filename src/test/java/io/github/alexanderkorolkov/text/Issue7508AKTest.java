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
With the default GC, this allocates constantly, but never uses more than 15MB of RAM.
It reliably gets over 93 FPS.

[MEMORY] text size: 100000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2283640 bytes.
[MEMORY] ThreadMXBean reports label uses
9716800 bytes.
[MEMORY] Java heap:
9689104, Native heap: 9689104
[MEMORY] Java heap:
11199216, Native heap: 11199216
[MEMORY] Java heap:
12742136, Native heap: 12742136
[MEMORY] Java heap:
13857288, Native heap: 13857288
[MEMORY] Java heap:
7030624, Native heap: 7030624
[MEMORY] Java heap:
8027224, Native heap: 8027224
[MEMORY] Java heap:
9166200, Native heap: 9166200
[MEMORY] Java heap:
10162800, Native heap: 10162800
[MEMORY] Java heap:
11159400, Native heap: 11159400
[MEMORY] Java heap:
12156000, Native heap: 12156000
[MEMORY] Java heap:
13294976, Native heap: 13294976
[MEMORY] Java heap:
14335392, Native heap: 14335392
[MEMORY] Java heap:
7213776, Native heap: 7213776
 */

/*
Eliminating lambda creation for drawClipped() only reduces the allocation a nearly-insignificant amount.

[MEMORY] text size: 100000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2283576 bytes.
[MEMORY] ThreadMXBean reports label uses
9868368 bytes.
[MEMORY] Java heap:
9664512, Native heap: 9664512
[MEMORY] Java heap:
11174632, Native heap: 11174632
[MEMORY] Java heap:
12717640, Native heap: 12717640
[MEMORY] Java heap:
13832880, Native heap: 13832880
[MEMORY] Java heap:
7241696, Native heap: 7241696
[MEMORY] Java heap:
8239544, Native heap: 8239544
[MEMORY] Java heap:
9237424, Native heap: 9237424
[MEMORY] Java heap:
10377840, Native heap: 10377840
[MEMORY] Java heap:
11375688, Native heap: 11375688
[MEMORY] Java heap:
12373568, Native heap: 12373568
[MEMORY] Java heap:
13513984, Native heap: 13513984
[MEMORY] Java heap:
14555680, Native heap: 14555680
[MEMORY] Java heap:
7286792, Native heap: 7286792
 */

/*
With the default GC and heavy cache optimizations, this allocates constantly, but never uses more than 30MB of RAM.
(Usually, it caps at 22MB, but once it hit 30MB for some reason...) It reliably gets over 110 FPS.
[MEMORY] text size: 100000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2325480 bytes.
[MEMORY] ThreadMXBean reports label uses
6022976 bytes.
[MEMORY] Java heap:
11998872, Native heap: 11998872
[MEMORY] Java heap:
6548376, Native heap: 6548376
[MEMORY] Java heap:
7565032, Native heap: 7565032
[MEMORY] Java heap:
8188248, Native heap: 8188248
[MEMORY] Java heap:
8844248, Native heap: 8844248
[MEMORY] Java heap:
9467432, Native heap: 9467432
[MEMORY] Java heap:
10123432, Native heap: 10123432
[MEMORY] Java heap:
10746648, Native heap: 10746648
[MEMORY] Java heap:
11402648, Native heap: 11402648
[MEMORY] Java heap:
12025832, Native heap: 12025832
[MEMORY] Java heap:
12684000, Native heap: 12684000
[MEMORY] Java heap:
13307216, Native heap: 13307216
[MEMORY] Java heap:
13963216, Native heap: 13963216
[MEMORY] Java heap:
6357784, Native heap: 6357784
[MEMORY] Java heap:
6928536, Native heap: 6928536
 */

/*
With ZGC, this reliably gets 78 or higher FPS.
It allocates every frame, going up to using 1.5GB of RAM before dropping below 70MB.

[MEMORY] text size: 100000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2391888 bytes.
[MEMORY] ThreadMXBean reports label uses
12597872 bytes.
[MEMORY] Java heap:
65011712, Native heap: 65011712
[MEMORY] Java heap:
67108864, Native heap: 67108864
[MEMORY] Java heap:
69206016, Native heap: 69206016
[MEMORY] Java heap:
69206016, Native heap: 69206016
[MEMORY] Java heap:
71303168, Native heap: 71303168
[MEMORY] Java heap:
73400320, Native heap: 73400320
[MEMORY] Java heap:
73400320, Native heap: 73400320
[MEMORY] Java heap:
75497472, Native heap: 75497472
[MEMORY] Java heap:
77594624, Native heap: 77594624
[MEMORY] Java heap:
77594624, Native heap: 77594624
[MEMORY] Java heap:
79691776, Native heap: 79691776
[MEMORY] Java heap:
81788928, Native heap: 81788928
...
[MEMORY] Java heap:
1539309568, Native heap: 1539309568
[MEMORY] Java heap:
69206016, Native heap: 69206016
 */

/*
With the default GC and multiline disabled (so this shows one long line), this reliably gets over 1200 FPS, but still
allocates constantly.
[MEMORY] text size: 100000 bytes
[MEMORY] ThreadMXBean reports font16 uses
2284936 bytes.
[MEMORY] ThreadMXBean reports label uses
1209720 bytes.
[MEMORY] Java heap:
5495952, Native heap: 5495952
[MEMORY] Java heap:
5606688, Native heap: 5606688
[MEMORY] Java heap:
5606688, Native heap: 5606688
[MEMORY] Java heap:
5715352, Native heap: 5715352
...
[MEMORY] Java heap:
12301488, Native heap: 12301488
[MEMORY] Java heap:
4371672, Native heap: 4371672
[MEMORY] Java heap:
4392544, Native heap: 4392544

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
    new Lwjgl3Application(new Issue7508AKTest(), config);
  }
}
