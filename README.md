# gdx-skija-test

High-quality text rendering and input for libGDX using Skija.

The name of this project is likely to change. This project is alpha-quality at this point, but still functions better
in some ways than the TextField from scene2d.ui in libGDX.

The API of this project is modeled closely after ActionScript 3.0's TextField. You can consult
https://airsdk.dev/reference/actionscript/3.0/flash/text/TextField.html for its generally-applicable documentation.
Most usage of this library goes through TextField. Initial setup is handled through the Text class, and is typically
done before creating any TextField. You must call `Text.init()` before any other Text methods; then you can register
fonts and use the rest of the library. That looks like this:

```java
        Text.init();
        Text.fonts().register("Gentium", Gdx.files.internal("Gentium.ttf"));
```

Text is also how resizing the displayed area is handled:

```java
    // In your ApplicationListener/ApplicationAdapter/Game class:
    public void resize(int width, int height) {
        Text.resize(width, height);
        // Then the rest of the resize logic you usually have, like this:
        stage.getViewport().update(width, height, true);
    }
```

A TextField is a normal scene2d.ui widget, and is typically placed in a Table, ScrollPane, or other scene2d.ui layout
structure. It does not use Skin or any styles. The code to create a TextField is easy enough to guess:

```java
TextField aktField = new TextField();
aktField.setFont("Gentium"); // should have been registered with Text.fonts(), as above
aktField.setFontSize(16f);
aktField.setWidth(200);
aktField.setHeight(20);
aktField.setText("Hello, World!");

```

One of the few additions this makes to ActionScript's API is TypingAction, a scene2d.ui Action that can be applied only
to a TextField from this library. This allows a simple typing-over-time effect to be easily added to any TextField that
has existing contents. This is similar to the typing-over-time effect in typing-label or TextraTypist. This is a normal
Action, so it is added with `addAction()` to a TextField:

```java
myTextField.addAction(new TypingAction());
```

# Get (alpha)

This project uses Skija for rendering, and Skija primarily works on desktop, with some possibility of Android as well.
If you target any platforms other than desktop, this library is unlikely to be useful for you at this point.

You will need both this library and the appropriate Skija platform-specific libraries for your application. This
currently uses Skija 0.145.0 ; Skija updates often, and it is recommended to have a `skijaVersion` in your
`gradle.properties` file that stores this version. This also uses libGDX 1.14.2 and ICU 79.1, but these should be
automatically added as dependencies when you depend on this library.

Currently, this project is published via JitPack. You can get the latest version from the JitPack page, here:
https://jitpack.io/#alexanderkorolkov/gdx-skija-test . Any release (when there is one) or recent commit could work.

```gradle
    /// akTextFieldVersion should be defined in gradle.properties with a commit from JitPack, such as:
    /// akTextFieldVersion=4018982f25
    api "com.github.alexanderkorolkov:gdx-skija-test:$akTextFieldVersion"
    //// skijaVersion should be defined in gradle.properties with:
    //// skijaVersion=0.145.0
    api "io.github.humbleui:skija-windows-x64:$skijaVersion"
    //api "io.github.humbleui:skija-windows-arm64:$skijaVersion" //not needed with libGDX 1.14.2, but may be used later
    api "io.github.humbleui:skija-linux-x64:$skijaVersion"
    api "io.github.humbleui:skija-linux-arm64:$skijaVersion"
    api "io.github.humbleui:skija-macos-x64:$skijaVersion"
    api "io.github.humbleui:skija-macos-arm64:$skijaVersion"

```

# License

This project is available under the [Apache License 2.0](LICENSE).