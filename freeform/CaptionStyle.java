// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import static io.github.motofreeformenhance.CaptionHooks.ID_CAPTION;
import static io.github.motofreeformenhance.CaptionHooks.ID_MINIMIZE;
import static io.github.motofreeformenhance.CaptionHooks.ID_MAXIMIZE;
import static io.github.motofreeformenhance.CaptionHooks.ID_CLOSE;
import static io.github.motofreeformenhance.CaptionHooks.ID_BACK;
import static io.github.motofreeformenhance.CaptionHooks.ID_DRAG;
import static io.github.motofreeformenhance.OverflowButton.installOverflow;
import static io.github.motofreeformenhance.OverflowButton.enforceHidden;
import static io.github.motofreeformenhance.OverflowButton.ID_DOTS;
import static io.github.motofreeformenhance.OverflowButton.DotsView;
import static io.github.motofreeformenhance.OverflowMenu.dismissMenu;
import static io.github.motofreeformenhance.OverflowMenu.sMenuWindow;
import static io.github.motofreeformenhance.OverflowMenu.sMenuAnchorBounds;
import static io.github.motofreeformenhance.OverflowMenu.sMenuTaskId;
import static io.github.motofreeformenhance.OverflowMenu.captionRect;
import android.app.ActivityManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class CaptionStyle {
    private CaptionStyle() {}
    // ------------------------------------------------------------------ caption restyle

    /**
     * Applies the immersive background and the overflow button to the live caption view tree.
     *
     * <p>{@code mResult.mRootView} is a {@code WindowDecorLinearLayout}; the caption itself is the
     * child with id {@code R.id.caption}. Both are read reflectively because the whole package is
     * not part of the public SDK.
     */
    static void restyle(Main module, Object decoration, ActivityManager.RunningTaskInfo info) {
        View root = rootView(decoration);
        if (root == null) {
            return;
        }
        View caption = root.findViewById(ID_CAPTION);
        if (!(caption instanceof ViewGroup group)) {
            return;
        }
        // Only touch Moto's scaled small windows; leave desktop-mode and plain freeform alone.
        if (!isWindowingScale(info)) {
            return;
        }
        installOverflow(module, decoration, group, info);
        // The shell's double-tap can restore the stock buttons mid-gesture; keep them collapsed
        // every relayout so the bar's layout never shifts under the finger.
        enforceHidden(group);
        retint(module, decoration, info, null);

        // Once the *owning* window has actually moved or resized, the pill is anchored to a stale
        // spot, so close it. The check must be scoped to the menu's own task: with several small
        // windows open every other window relayouts as well (a tap focuses one and unfocuses the
        // rest), and comparing their rects against this anchor closed the pill the instant it
        // opened.
        if (sMenuWindow != null && sMenuAnchorBounds != null && info.taskId == sMenuTaskId) {
            Rect bounds = captionRect(decoration, info);
            if (!bounds.equals(sMenuAnchorBounds)) {
                dismissMenu();
            }
        }
    }

    private static View rootView(Object decoration) {
        try {
            Field result = decoration.getClass().getField("mResult");
            result.setAccessible(true);
            Object relayoutResult = result.get(decoration);
            if (relayoutResult == null) {
                return null;
            }
            Field root = relayoutResult.getClass().getField("mRootView");
            root.setAccessible(true);
            Object value = root.get(relayoutResult);
            return value instanceof View ? (View) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean isWindowingScale(ActivityManager.RunningTaskInfo info) {
        try {
            // RunningTaskInfo.getConfiguration() and WindowConfiguration.isWindowingScale() are both
            // hidden API, so go through reflection rather than a direct call.
            Method getConfiguration = info.getClass().getMethod("getConfiguration");
            getConfiguration.setAccessible(true);
            Object configuration = getConfiguration.invoke(info);
            if (configuration == null) {
                return false;
            }
            Field windowConfigurationField =
                    configuration.getClass().getField("windowConfiguration");
            windowConfigurationField.setAccessible(true);
            Object windowConfiguration = windowConfigurationField.get(configuration);
            if (windowConfiguration == null) {
                return false;
            }
            Method isWindowingScale = windowConfiguration.getClass()
                    .getMethod("isWindowingScale");
            isWindowingScale.setAccessible(true);
            return Boolean.TRUE.equals(isWindowingScale.invoke(windowConfiguration));
        } catch (Throwable ignored) {
            return false;
        }
    }

    // Moto can reuse the caption and repaint its drawable after relayout.
    // Keep the drawable type: the stock tint path casts it to GradientDrawable.
    private static void makeTransparent(ViewGroup caption) {
        android.graphics.drawable.Drawable bg = caption.getBackground();
        if (bg == null) return;
        if (bg instanceof GradientDrawable gradient) {
            gradient.mutate();
            gradient.setTintList(null);
            gradient.setColor(Color.TRANSPARENT);
            gradient.setStroke(0, Color.TRANSPARENT);
        }
        bg.mutate().setAlpha(0);
        caption.setTag(ID_CAPTION, Boolean.TRUE);
    }

    /**
     * Moto tints the caption icons inside setCaptionColor; with a transparent bar that tint would
     * be invisible against app content, so pick the colour from the app's own appearance.
     */
    static void hookSetCaptionColor(Main module, Class<?> caption) {
        try {
            Method m = null;
            for (Method candidate : caption.getDeclaredMethods()) {
                if ("setCaptionColor".equals(candidate.getName())
                        && candidate.getParameterCount() == 2) {
                    m = candidate;
                    break;
                }
            }
            if (m == null) {
                module.warn("SET_CAPTION_COLOR_NOT_FOUND");
                return;
            }
            m.setAccessible(true);
            module.hook(m)
                    .setExceptionMode(io.github.libxposfd.api.XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("motoframe.caption.color")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self != null) {
                                retint(module, self, chain.getArg(0), chain.getArg(1));
                            }
                        } catch (Throwable t) {
                            module.warn("CAPTION_RETINT_FAILED " + t);
                        }
                        return result;
                    });
            module.note("SET_CAPTION_COLOR_HOOKED");
        } catch (Throwable t) {
            module.warn("SET_CAPTION_COLOR_HOOK_FAILED " + t);
        }
    }

    static void retint(Main module, Object decoration, Object taskInfo, Object colorArg) {
        View root = rootView(decoration);
        if (root == null) {
            return;
        }
        View caption = root.findViewById(ID_CAPTION);
        if (!(caption instanceof ViewGroup group)) return;
        ActivityManager.RunningTaskInfo info =
                taskInfo instanceof ActivityManager.RunningTaskInfo value ? value : null;
        if (info != null ? !isWindowingScale(info) : group.getTag(ID_CAPTION) != Boolean.TRUE) return;
        makeTransparent(group);
        // The Shell's solid caption colour is no longer visible. Prefer the app's appearance.
        int color = dotsColorFor(info, group);
        ColorStateList tint = ColorStateList.valueOf(color);
        for (int id : new int[]{ID_MINIMIZE, ID_MAXIMIZE, ID_CLOSE, ID_BACK}) {
            View v = group.findViewById(id);
            if (v instanceof ImageButton button) {
                android.graphics.drawable.Drawable d = button.getDrawable();
                if (d != null) {
                    d.setTintList(tint);
                }
            }
        }
        // The stock "—" must stay invisible even after Moto re-tints it above, and our own dots
        // take the bar-appropriate colour.
        View drag = group.findViewById(ID_DRAG);
        if (drag instanceof ImageButton button) {
            android.graphics.drawable.Drawable d = button.getDrawable();
            if (d != null) {
                d.setTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            }
        }
        View dots = group.findViewById(ID_DOTS);
        if (dots instanceof DotsView view) {
            view.setColor(color);
        }
    }

    private static int dotsColorFor(ActivityManager.RunningTaskInfo info, View caption) {
        final int darkInk = 0xFF202124;
        // Zero is also the default when the app never reported an appearance.
        if (info != null) {
            try {
                if ((info.getClass().getField("mainAppearance").getInt(info) & 8) != 0) {
                    return darkInk;
                }
            } catch (ReflectiveOperationException ignored) {}
        }
        android.content.res.Configuration config = caption.getResources().getConfiguration();
        if (info != null) {
            try {
                Object value = info.getClass().getMethod("getConfiguration").invoke(info);
                if (value instanceof android.content.res.Configuration taskConfig) config = taskConfig;
            } catch (ReflectiveOperationException ignored) {}
        }
        boolean night = (config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        // Edge-to-edge apps can report the default black status bar even on a white page.
        if (info != null && info.taskDescription != null) {
            int status = info.taskDescription.getStatusBarColor();
            if (Color.alpha(status) == 255 && status != Color.BLACK) {
                return isLight(status) ? darkInk : Color.WHITE;
            }
        }
        return night ? Color.WHITE : darkInk;
    }

    /** Relative luminance test. */
    private static boolean isLight(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        double luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return luminance > 0.5;
    }
}
