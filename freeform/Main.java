package io.github.motofreeformenhance;

import android.util.Log;
import io.github.libxposfd.api.XposedModule;

/** Logging bridge for the caption components used by MotoStack. */
public final class Main extends XposedModule {
    void note(String message) { Log.i("MotoStack", message); }
    void warn(String message) { Log.w("MotoStack", message); }
}
