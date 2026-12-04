package io.github.alexanderkorolkov.text;

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction;

/**
 * A scene2d.ui Action that can be attached only to a {@link TextField} from this library.
 * This makes the TextField type out chars over time, and can use an optional speed.
 * <br>
 * This is one of the few parts of this library with no direct equivalent in ActionScript's TextField code.
 */
public class TypingAction extends TemporalAction {
    protected TextField field;
    protected float speed;

    /**
     * Creates a TypingAction with speed 0.2f . It will place 5 chars every second.
     * This can only be attached to a {@link TextField} from this library.
     * It cannot be attached to anything from scene2d.ui .
     */
    public TypingAction() {
        super();
        speed = 0.2f;
    }

    /**
     * Creates a TypingAction with the given speed in seconds per char.
     * This can only be attached to a {@link TextField} from this library.
     * It cannot be attached to anything from scene2d.ui .
     *
     * @param speed in seconds per char; defaults to 0.2f if not specified
     */
    public TypingAction(float speed) {
        super();
        this.speed = speed;
    }

    @Override
    protected void begin() {
        super.begin();
        field = (TextField)target;
        setDuration(field.getLength() * speed);
    }

    @Override
    protected void update(float percent) {
        field.setMaxLength((int)(field.getLength() * percent));
    }
}
