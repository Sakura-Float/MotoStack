// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import static io.github.motofreeformenhance.CaptionStyle.restyle;
import static io.github.motofreeformenhance.CaptionStyle.hookSetCaptionColor;
import static io.github.motofreeformenhance.ResizeRestriction.hookGeometry;
import android.app.ActivityManager;
import android.content.Context;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Reworks Moto's freeform caption (the top bar of a small window).
 *
 * <p>The bar is <b>not</b> drawn by system_server: it is
 * {@code com.android.wm.shell.windowdecor.CaptionWindowDecoration}, which lives in the SystemUI
 * process and hosts its views in a {@code SurfaceControlViewHost} (that is why {@code dumpsys
 * window} never shows it, only {@code dumpsys SurfaceFlinger} does). Moto loads its own layout,
 * {@code zz_moto_global_freeform_caption_window_decor}, whenever
 * {@code windowConfiguration.isWindowingScale()} is true — which is exactly what
 * {@code key_moto_flags=0x100000} buys us.
 *
 * <p>What this class changes:
 * <ol>
 *   <li><b>Immersive</b> — the caption background becomes fully transparent so the app's own
 *       content shows through; the four icons are tinted by the app's light/dark appearance.</li>
 *   <li><b>"..." overflow</b> — the wide {@code zz_moto_drag_window} handle (a "—" that only
 *       hinted "you can drag here", although the whole bar already drags) becomes a real
 *       {@code ...} button. Tapping it opens a small icon row holding minimise / fullscreen /
 *       close; the three original buttons are hidden.</li>
 *   <li><b>Bottom corners only</b> — resizing is restricted to the left and right <i>bottom</i>
 *       corners; the top corners no longer start a resize.</li>
 * </ol>
 */
final class CaptionHooks {

    private static final String TAG = "MOTOFRAME";
    static final String PKG = "com.android.wm.shell.windowdecor.";

    /** R.id.* of the Moto caption layout (values from the device SystemUI). */
    static final int ID_CAPTION = 0x7f0b020f;
    static final int ID_MINIMIZE = 0x7f0b06af;
    static final int ID_MAXIMIZE = 0x7f0b065e;
    static final int ID_CLOSE = 0x7f0b02d3;
    static final int ID_BACK = 0x7f0b012e;
    static final int ID_DRAG = 0x7f0b0c7d;

    private CaptionHooks() {
    }

    // ------------------------------------------------------------------ installation

    static void install(Main module, ClassLoader loader) {
        try {
            Class<?> caption = Class.forName(PKG + "CaptionWindowDecoration", false, loader);
            hookRelayout(module, caption);
            hookSetCaptionColor(module, caption);
            hookRelayoutParams(module, caption);
        } catch (Throwable t) {
            module.warn("CAPTION_HOOK_FAILED " + t);
        }
        try {
            Class<?> geometry = Class.forName(PKG + "DragResizeWindowGeometry", false, loader);
            hookGeometry(module, geometry);
        } catch (Throwable t) {
            module.warn("GEOMETRY_HOOK_FAILED " + t);
        }
    }

    /**
     * Clears the reserved button strips from the caption's relayout params.
     *
     * <p>{@code updateRelayoutParams} registers two "occluding caption elements" (32dp at the
     * start, 126dp at the end) that carve the stock button areas out of the customisable caption
     * region. With the buttons hidden those strips are dead space: a drag starting there is not
     * treated as a window move at all, which is the "dragging from some spots does nothing / the
     * window jumps" complaint. Clearing the list makes the whole bar draggable.
     */
    private static void hookRelayoutParams(Main module, Class<?> caption) {
        try {
            Method target = null;
            for (Method m : caption.getDeclaredMethods()) {
                if ("updateRelayoutParams".equals(m.getName()) && m.getParameterCount() == 12) {
                    target = m;
                    break;
                }
            }
            if (target == null) {
                module.warn("RELAYOUT_PARAMS_NOT_FOUND");
                return;
            }
            target.setAccessible(true);
            module.hook(target)
                    .setExceptionMode(io.github.libxposfd.api.XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("motoframe.caption.params")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Object params = chain.getArg(0);
                            if (params != null) {
                                Field field = params.getClass().getField("mOccludingCaptionElements");
                                field.setAccessible(true);
                                Object list = field.get(params);
                                if (list instanceof java.util.List<?> l) {
                                    l.clear();
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                        return result;
                    });
            module.note("RELAYOUT_PARAMS_HOOKED");
        } catch (Throwable t) {
            module.warn("RELAYOUT_PARAMS_HOOK_FAILED " + t);
        }
    }

    /**
     * After the original relayout has built (or reused) the caption view tree, restyle it.
     * This runs on every relayout, so the styling survives caption rebuilds.
     */
    private static void hookRelayout(Main module, Class<?> caption) {
        try {
            for (Method m : caption.getDeclaredMethods()) {
                if (!"relayout".equals(m.getName()) || m.getParameterCount() != 3) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                if (!ActivityManager.RunningTaskInfo.class.isAssignableFrom(p[0])) {
                    continue;
                }
                m.setAccessible(true);
                module.hook(m)
                        .setExceptionMode(io.github.libxposfd.api.XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("motoframe.caption.relayout")
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            try {
                                Object self = chain.getThisObject();
                                Object taskInfo = chain.getArg(0);
                                if (self != null && taskInfo instanceof ActivityManager.RunningTaskInfo info) {
                                    restyle(module, self, info);
                                }
                            } catch (Throwable t) {
                                module.warn("CAPTION_RESTYLE_FAILED " + t);
                            }
                            return result;
                        });
                module.note("CAPTION_RELAYOUT_HOOKED " + m);
                return;
            }
            module.warn("CAPTION_RELAYOUT_NOT_FOUND");
        } catch (Throwable t) {
            module.warn("CAPTION_RELAYOUT_HOOK_FAILED " + t);
        }
    }

    // ------------------------------------------------------------------ helpers

    static int dp(View view, int value) {
        return dp(view.getContext(), value);
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
