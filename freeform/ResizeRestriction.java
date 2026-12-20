// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import static io.github.motofreeformenhance.CaptionHooks.PKG;
import java.lang.reflect.Method;

final class ResizeRestriction {
    private ResizeRestriction() {}
    /** Ctrl types produced by DragResizeWindowGeometry$TaskCorners. */
    private static final int CTRL_LEFT_TOP = 5;
    private static final int CTRL_RIGHT_TOP = 6;

    /** Quadrant bits used by the mIncreaseResizeBounds fallback in calculateCtrlType. */
    private static final int QUADRANT_TOP = 4;
    private static final int QUADRANT_BOTTOM = 8;
    // ------------------------------------------------------------------ corner restriction

    /**
     * Kills the two top corners so only the left and right bottom corners can start a resize.
     *
     * <p>Two entry points have to be covered:
     * <ul>
     *   <li>{@code TaskCorners#calculateCornersCtrlType} returns 5 (left-top) / 6 (right-top) /
     *       9 (left-bottom) / 10 (right-bottom); returning 0 means "not a resize handle".</li>
     *   <li>{@code DragResizeWindowGeometry#calculateCtrlType} falls back to a quadrant test when
     *       {@code mIncreaseResizeBounds} is set (which is the case for scaled small windows, since
     *       the geometry is built with {@code isWindowingScale()}). That path returns a bit mask
     *       where bit 4 means "top half" — it never consults the corner rects at all, so it has to
     *       be filtered separately.</li>
     * </ul>
     */
    static void hookGeometry(Main module, Class<?> geometry) {
        try {
            // Dex inner classes are not always reported by getDeclaredClasses(), so load by name.
            Class<?> corners = Class.forName(PKG + "DragResizeWindowGeometry$TaskCorners", false,
                    geometry.getClassLoader());
            Method m = corners.getDeclaredMethod("calculateCornersCtrlType",
                    float.class, float.class);
            m.setAccessible(true);
            module.hook(m)
                    .setExceptionMode(io.github.libxposfd.api.XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("motoframe.geometry.corners")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (result instanceof Integer ctrl
                                && (ctrl == CTRL_LEFT_TOP || ctrl == CTRL_RIGHT_TOP)) {
                            return 0;
                        }
                        return result;
                    });
            module.note("TASK_CORNERS_HOOKED");
        } catch (Throwable t) {
            module.warn("TASK_CORNERS_HOOK_FAILED " + t);
        }

        // Quadrant fallback used when mIncreaseResizeBounds is true (scaled small windows).
        try {
            Method m = null;
            for (Method candidate : geometry.getDeclaredMethods()) {
                if ("calculateCtrlType".equals(candidate.getName())
                        && candidate.getParameterCount() == 4
                        && candidate.getParameterTypes()[0] == float.class
                        && candidate.getParameterTypes()[1] == float.class
                        && candidate.getParameterTypes()[2] == boolean.class
                        && candidate.getParameterTypes()[3] == boolean.class) {
                    m = candidate;
                    break;
                }
            }
            if (m == null) {
                module.warn("CALC_CTRL_TYPE_NOT_FOUND");
                return;
            }
            m.setAccessible(true);
            module.hook(m)
                    .setExceptionMode(io.github.libxposfd.api.XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("motoframe.geometry.ctrl")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (!(result instanceof Integer ctrl) || ctrl == 0) {
                            return result;
                        }
                        int topMask = ctrl & QUADRANT_TOP;
                        int bottomMask = ctrl & QUADRANT_BOTTOM;
                        // Anything anchored in the top half is not a resize handle for us.
                        if (topMask != 0 && bottomMask == 0) {
                            return 0;
                        }
                        // The quadrant path never produced a top-corner hit we want to keep, so
                        // also drop the pure top-corner constants coming from the corners path.
                        if (ctrl == CTRL_LEFT_TOP || ctrl == CTRL_RIGHT_TOP) {
                            return 0;
                        }
                        return result;
                    });
            module.note("CALC_CTRL_TYPE_HOOKED");
        } catch (Throwable t) {
            module.warn("CALC_CTRL_TYPE_HOOK_FAILED " + t);
        }

        // Edges must not resize either. Without this, a drag that starts near the left or right
        // end of the caption is taken as an edge-resize instead of a move, which is exactly the
        // "the window jumps when I drag from some spots on the bar" symptom.
        try {
            Method m = geometry.getDeclaredMethod("calculateEdgeResizeCtrlType",
                    float.class, float.class);
            m.setAccessible(true);
            module.hook(m)
                    .setExceptionMode(io.github.libxposfd.api.XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("motoframe.geometry.edges")
                    .intercept(chain -> 0);
            module.note("EDGE_RESIZE_HOOKED");
        } catch (Throwable t) {
            module.warn("EDGE_RESIZE_HOOK_FAILED " + t);
        }
    }
}
