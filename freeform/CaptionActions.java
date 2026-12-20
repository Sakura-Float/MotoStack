// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import java.lang.reflect.Method;

final class CaptionActions {
    private CaptionActions() {}
    /** taskOperation() bit flags, read out of CaptionWindowDecoration#taskOperation. */
    static final int OP_MINIMIZE = 0x80000;
    static final int OP_MAXIMIZE = 0x100000;
    static final int OP_CLOSE = 0x200000;

    // ------------------------------------------------------------------ native operations

    /** Calls the shell's own taskOperation so the system transitions stay intact. */
    static void taskOperation(Object decoration, int op) throws Exception {
        Method m = decoration.getClass().getDeclaredMethod("taskOperation", int.class);
        m.setAccessible(true);
        m.invoke(decoration, op);
    }
}
