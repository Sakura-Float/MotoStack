package android.view;

/** Compile-time stub for a hidden framework class; the real class is loaded at runtime. */
public abstract class InputEventReceiver {
    public InputEventReceiver(InputChannel inputChannel, android.os.Looper looper) {
        throw new RuntimeException("stub");
    }

    public final void dispose() {
        throw new RuntimeException("stub");
    }

    public void onInputEvent(InputEvent event) {
    }

    public final void finishInputEvent(InputEvent event, boolean handled) {
        throw new RuntimeException("stub");
    }
}
