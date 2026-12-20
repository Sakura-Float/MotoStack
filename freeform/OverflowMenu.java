// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import static io.github.motofreeformenhance.CaptionHooks.dp;
import static io.github.motofreeformenhance.CaptionAnimation.DECEL_15;
import static io.github.motofreeformenhance.CaptionAnimation.MENU_OUT_MS;
import static io.github.motofreeformenhance.CaptionAnimation.MENU_OUT_SCALE;
import static io.github.motofreeformenhance.CaptionAnimation.animateOpen;
import static io.github.motofreeformenhance.CaptionAnimation.startMenuAnim;
import static io.github.motofreeformenhance.CaptionAnimation.attachSink;
import static io.github.motofreeformenhance.CaptionActions.OP_MINIMIZE;
import static io.github.motofreeformenhance.CaptionActions.OP_MAXIMIZE;
import static io.github.motofreeformenhance.CaptionActions.OP_CLOSE;
import static io.github.motofreeformenhance.CaptionActions.taskOperation;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class OverflowMenu {
    private OverflowMenu() {}
    static final int MENU_ICON_DP = 30;
    static int menuTop(Rect bar, int height, int screenHeight) {
        if (bar.bottom + height <= screenHeight) return bar.bottom;
        return Math.max(0, bar.top - height);
    }

    private static final int MENU_PAD_DP = 6;
    private static final int MENU_GAP_DP = 6;
    /** Corner radius of each action tile. */
    private static final int MENU_TILE_RADIUS_DP = 8;
    // ------------------------------------------------------------------ overflow menu

    /**
     * Opens (or closes) the overflow menu.
     *
     * <p>The pill lives in its own {@code TYPE_APPLICATION_OVERLAY} window rather than inside the
     * caption: the caption surface is only ~79px tall on screen and clips its children, so a menu
     * dropped below the bar would be invisible. {@code FLAG_WATCH_OUTSIDE_TOUCH} dismisses it as
     * soon as anything else is touched.
     */
    static void toggleMenu(Main module, Object decoration, ViewGroup caption,
                                   ActivityManager.RunningTaskInfo info) {
        // While the pill is fading out, ignore taps entirely — reopening here would stack a second
        // pill on top of the closing one.
        if (sMenuClosing) {
            return;
        }
        if (sMenuWindow != null) {
            dismissMenu();
            return;
        }
        if (decoration == null || info == null) {
            return;
        }
        Object targetDecoration = decoration;
        ActivityManager.RunningTaskInfo targetInfo = info;
        Context context = caption.getContext();
        // Recomputed on every open, so the pill always pops out of the button's current position.
        Rect barRect = captionRect(targetDecoration, targetInfo);
        float scale = menuScale(context, barRect);
        LinearLayout menu = new LinearLayout(context);
        menu.setOrientation(LinearLayout.HORIZONTAL);
        menu.setGravity(Gravity.CENTER_VERTICAL);
        boolean dark = context.getResources().getConfiguration().isNightModeActive();
        menu.setBackground(pill(context, scale, dark));
        int pad = Math.round(dp(context, MENU_PAD_DP) * scale);
        menu.setPadding(pad, pad, pad, pad);
        // A subtle shadow only: a heavy one is the main thing that trails behind the fade.
        menu.setElevation(dp(context, 3));
        menu.addView(menuButton(context, OP_MINIMIZE, "minimize", scale, dark));
        menu.addView(menuButton(context, OP_MAXIMIZE, "maximize", scale, dark));
        menu.addView(menuButton(context, OP_CLOSE, "close", scale, dark));

        for (int i = 0; i < menu.getChildCount(); i++) {
            View child = menu.getChildAt(i);
            final int op = (Integer) child.getTag();
            final Object owner = targetDecoration;
            child.setOnClickListener(v -> {
                if (sMenuClosing || sMenuWindow != menu) return;
                try {
                    dismissMenu();
                    taskOperation(owner, op);
                } catch (Throwable t) {
                    module.warn("CAPTION_OP_FAILED op=" + Integer.toHexString(op) + " " + t);
                }
            });
        }
        // FLAG_WATCH_OUTSIDE_TOUCH delivers ACTION_OUTSIDE for any touch that misses the pill, so
        // "touch the window elsewhere" and "start dragging the window" both close it with one hook.
        menu.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_OUTSIDE) {
                dismissMenu();
            }
            return false;
        });

        // Centre the pill horizontally on the real caption rect and keep the entire bar available for dismissal.
        int capHeight = barRect.height();

        WindowManager wm = context.getSystemService(WindowManager.class);
        if (wm == null) {
            return;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        // Put the window in raw display coordinates so lp.x/lp.y are absolute screen pixels; without
        // this the status-bar inset (128px here) is added to y and the pill lands too low.
        fitWholeDisplay(lp);
        placeMenu(lp, context, barRect, capHeight);

        try {
            setTrusted(lp);
        } catch (Throwable ignored) {
        }

        try {
            wm.addView(menu, lp);
            sMenuWindow = menu;
            sMenuWm = wm;
            // Anchor on the same rect restyle() compares against, so a real move dismisses the pill.
            sMenuAnchorBounds = new Rect(barRect);
            sMenuTaskId = targetInfo.taskId;
            // The pill's real width is only known after layout (ImageButton brings its own minimum
            // size), so snap it to the exact centre on the next frame.
            menu.post(() -> {
                if (sMenuClosing || sMenuWindow != menu) return;
                repositionMenu(menu, barRect, capHeight);
                animateOpen(menu);
            });
            module.note("CAPTION_MENU_OPEN task=" + targetInfo.taskId);
        } catch (Throwable t) {
            module.warn("CAPTION_MENU_ADD_FAILED " + t);
        }
    }


    /**
     * Closes the pill.
     *
     * <p>{@code sMenuWindow} deliberately stays set until the exit animation finishes: clearing it
     * immediately let a second tap in the same gesture open a brand new pill while the old one was
     * still fading, and the two overlapping is what looked like a flicker. {@link #sMenuClosing}
     * makes every further call a no-op until the window is actually gone.
     */
    static void dismissMenu() {
        if (sMenuClosing) {
            return;
        }
        View menu = sMenuWindow;
        WindowManager wm = sMenuWm;
        if (menu == null || wm == null) {
            return;
        }
        sMenuClosing = true;
        sMenuAnchorBounds = null;
        sMenuTaskId = -1;
        // Mirror of the enter: shrink back toward the button and fade, then remove. miuix uses
        // tween 200 + DecelerateEasing(1.5) for every exit.
        startMenuAnim(menu, menu.getScaleX(), MENU_OUT_SCALE, menu.getAlpha(), 0f,
                MENU_OUT_MS, DECEL_15, () -> {
                    // Hide first, then remove on the next frame. removeView() while the window is
                    // still visible can expose one un-composited frame, which shows up as a blink.
                    menu.setVisibility(View.GONE);
                    MAIN_HANDLER.postDelayed(() -> {
                        try {
                            wm.removeView(menu);
                        } catch (Throwable ignored) {
                        }
                        sMenuWindow = null;
                        sMenuWm = null;
                        sMenuClosing = false;
                    }, 32L);
                });
        // Safety net: if the animator callback never lands (window detached mid-animation) the
        // closing flag would stick and the pill could never open again.
        MAIN_HANDLER.postDelayed(() -> {
            if (sMenuClosing && sMenuWindow == menu) {
                try {
                    wm.removeView(menu);
                } catch (Throwable ignored) {
                }
                sMenuWindow = null;
                sMenuWm = null;
                sMenuClosing = false;
            }
        }, MENU_OUT_MS + 200L);
    }

    private static final android.os.Handler MAIN_HANDLER =
            new android.os.Handler(android.os.Looper.getMainLooper());

    static View sMenuWindow;
    private static WindowManager sMenuWm;
    /** True while the exit animation runs; blocks reopening until the window is really gone. */
    static boolean sMenuClosing;
    /** Task bounds the open menu was anchored to, so a real move closes it but a no-op relayout does not. */
    static Rect sMenuAnchorBounds;
    /** Task that owns the open menu; only its own relayout may close the pill. */
    static int sMenuTaskId = -1;

    /**
     * Initial placement, before the pill has a measured size. {@link #repositionMenu} snaps it to
     * the exact centre once layout is done.
     */
    private static void placeMenu(WindowManager.LayoutParams lp, Context context, Rect barRect,
                                  int captionHeight) {
        float scale = menuScale(context, barRect);
        int menuWidth = Math.round(dp(context, MENU_WIDTH_DP) * scale);
        int menuHeight = Math.round(dp(context, MENU_HEIGHT_DP) * scale);
        int x = barRect.centerX() - menuWidth / 2;
        // Keep the whole pill inside the bar's span even when the window is narrow.
        x = Math.max(barRect.left, Math.min(barRect.right - menuWidth, x));
        int y;
        // Never let it leave the screen when the window hugs the top edge.
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        y = menuTop(barRect, menuHeight, screenHeight);
        lp.x = x;
        lp.y = y;
    }

    /**
     * The pill is always one third of the window width, so it stays proportional when the window
     * is resized; every inner dimension scales by the same factor.
     */
    private static float menuScale(Context context, Rect barRect) {
        int target = Math.round(barRect.width() / 3f);
        float base = dp(context, MENU_WIDTH_DP);
        if (base <= 0 || target <= 0) {
            return 1f;
        }
        float scale = target / base;
        // Keep the icons legible / hittable at the extremes of the window size range.
        return Math.min(1.5f, Math.max(0.45f, scale));
    }

    /** Re-anchors the pill at its measured size so it is exactly centred on the window. */
    private static void repositionMenu(View menu, Rect barRect, int captionHeight) {
        if (sMenuWm == null || menu.getWidth() <= 0) {
            return;
        }
        try {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) menu.getLayoutParams();
            int width = menu.getWidth();
            int height = menu.getHeight();
            // Centred on the bar, hanging just below it — the pill never overlaps the caption.
            int x = barRect.centerX() - width / 2;
            x = Math.max(barRect.left, Math.min(barRect.right - width, x));
            float scale = menuScale(menu.getContext(), barRect);
            int y;
            int screenHeight = menu.getResources().getDisplayMetrics().heightPixels;
            y = menuTop(barRect, height, screenHeight);
            if (x != lp.x || y != lp.y) {
                lp.x = x;
                lp.y = y;
                sMenuWm.updateViewLayout(menu, lp);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void setTrusted(WindowManager.LayoutParams lp) throws Exception {
        java.lang.reflect.Method trusted = WindowManager.LayoutParams.class
                .getMethod("setTrustedOverlay");
        trusted.setAccessible(true);
        trusted.invoke(lp);
    }

    /** Drops all inset fitting so window coordinates are raw display pixels. */
    private static void fitWholeDisplay(WindowManager.LayoutParams lp) {
        try {
            Method setFitInsetsTypes =
                    WindowManager.LayoutParams.class.getMethod("setFitInsetsTypes", int.class);
            setFitInsetsTypes.setAccessible(true);
            setFitInsetsTypes.invoke(lp, 0);
        } catch (Throwable ignored) {
        }
        try {
            Method sides = WindowManager.LayoutParams.class.getMethod("setFitInsetsSides", int.class);
            sides.setAccessible(true);
            sides.invoke(lp, 0);
        } catch (Throwable ignored) {
        }
        try {
            Field cutout = WindowManager.LayoutParams.class.getField("layoutInDisplayCutoutMode");
            cutout.setInt(lp, 3);
        } catch (Throwable ignored) {
        }
    }

    /** Unscaled size of the three-button row; placeMenu() scales it with the window. */
    static final int MENU_WIDTH_DP = MENU_ICON_DP * 3 + MENU_GAP_DP * 6 + MENU_PAD_DP * 2;
    static final int MENU_HEIGHT_DP = MENU_ICON_DP + MENU_PAD_DP * 2;

    /** Real on-screen bounds of the small window, read through hidden APIs. */
    private static Rect taskBounds(ActivityManager.RunningTaskInfo info) {
        try {
            Method getConfiguration = info.getClass().getMethod("getConfiguration");
            getConfiguration.setAccessible(true);
            Object configuration = getConfiguration.invoke(info);
            Field wcField = configuration.getClass().getField("windowConfiguration");
            wcField.setAccessible(true);
            Object windowConfiguration = wcField.get(configuration);
            Method getBounds = windowConfiguration.getClass().getMethod("getBounds");
            getBounds.setAccessible(true);
            Object bounds = getBounds.invoke(windowConfiguration);
            return bounds instanceof Rect ? (Rect) bounds : new Rect();
        } catch (Throwable ignored) {
            return new Rect();
        }
    }

    /**
     * The caption bar's real on-screen rect.
     *
     * <p>For a windowingScale task {@code windowConfiguration.getBounds()} reports the
     * <b>unscaled</b> logical size (1220x1996 for a window drawn at 854x1397) while its left/top are
     * already real screen coordinates. Scaling the size by {@code getWindowingScale()} gives the
     * rect the user actually sees — verified against SurfaceFlinger's
     * {@code Caption of Task=…} layer.
     */
    static Rect captionRect(Object decoration, ActivityManager.RunningTaskInfo info) {
        Rect logical = taskBounds(info);
        float scale = windowingScale(info);
        if (scale <= 0f) {
            scale = 1f;
        }
        int width = Math.round(logical.width() * scale);
        int height = Math.round(captionHeightPx(decoration, logical, scale));
        if (width <= 0 || height <= 0) {
            return logical;
        }
        return new Rect(logical.left, logical.top, logical.left + width, logical.top + height);
    }

    /** The caption height (113px on this device) scaled the same way the window is. */
    private static int captionHeightPx(Object decoration, Rect logical, float scale) {
        try {
            Field resultField = decoration.getClass().getField("mResult");
            resultField.setAccessible(true);
            Object result = resultField.get(decoration);
            if (result != null) {
                int height = intField(result, "mCaptionHeight");
                if (height > 0) {
                    return Math.round(height * scale);
                }
            }
        } catch (Throwable ignored) {
        }
        return Math.round(113 * scale);
    }

    /** Windowing scale of the task, i.e. 0.7 for Moto's scaled small windows. */
    private static float windowingScale(ActivityManager.RunningTaskInfo info) {
        try {
            Method getConfiguration = info.getClass().getMethod("getConfiguration");
            getConfiguration.setAccessible(true);
            Object configuration = getConfiguration.invoke(info);
            Field wcField = configuration.getClass().getField("windowConfiguration");
            wcField.setAccessible(true);
            Object wc = wcField.get(configuration);
            Method getScale = wc.getClass().getMethod("getWindowingScale");
            getScale.setAccessible(true);
            Object value = getScale.invoke(wc);
            if (value instanceof Float f && f > 0f) {
                return f;
            }
        } catch (Throwable ignored) {
        }
        return 1f;
    }

    private static int intField(Object target, String name) throws Exception {
        Field field = target.getClass().getField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static View menuButton(Context context, int op, String kind, float scale, boolean dark) {
        ImageButton button = new ImageButton(context);
        button.setTag(op);
        button.setScaleType(ImageButton.ScaleType.CENTER);
        // Each action sits in its own pale rounded tile, matching the reference screenshot.
        button.setBackground(tile(context, scale, dark));
        button.setImageDrawable(new GlyphDrawable(context, kind, scale, dark));
        int size = Math.round(dp(context, MENU_ICON_DP) * scale);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        int gap = Math.round(dp(context, MENU_GAP_DP) * scale);
        lp.leftMargin = gap;
        lp.rightMargin = gap;
        button.setLayoutParams(lp);
        attachSink(button);
        return button;
    }

    /** Pale grey rounded square behind each glyph. */
    private static GradientDrawable tile(Context context, float scale, boolean dark) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(context, MENU_TILE_RADIUS_DP) * scale);
        drawable.setColor(dark ? 0xFF39393E : 0xFFF1F1F3);
        return drawable;
    }

    static GradientDrawable pill(Context context, float scale, boolean dark) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        // Fully rounded ends, matching the reference pill.
        drawable.setCornerRadius(dp(context, MENU_ICON_DP) * scale / 2f
                + dp(context, MENU_PAD_DP) * scale);
        drawable.setColor(dark ? 0xFF1C1C1E : 0xFFFFFFFF);
        return drawable;
    }

    /** Icons for the overflow pill: plain dark glyphs on the white pill, no frames. */
    private static final class GlyphDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint stroke = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final String kind;
        private final float size;
        private final float density;

        GlyphDrawable(Context context, String kind, float scale, boolean dark) {
            this.kind = kind;
            this.density = context.getResources().getDisplayMetrics().density;
            this.size = dp(context, MENU_ICON_DP) * scale;
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
            stroke.setStrokeWidth(2.0f * density * scale);
            stroke.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            stroke.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            stroke.setColor(dark ? 0xFFF4F4F6 : 0xFF1F2329);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            Rect b = getBounds();
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float half = size * 0.19f;
            float radius = 2.5f * density;
            switch (kind) {
                case "minimize" -> canvas.drawLine(cx - half, cy, cx + half, cy, stroke);
                case "maximize" -> canvas.drawRoundRect(cx - half, cy - half, cx + half, cy + half,
                        radius, radius, stroke);
                default -> {
                    canvas.drawLine(cx - half, cy - half, cx + half, cy + half, stroke);
                    canvas.drawLine(cx + half, cy - half, cx - half, cy + half, stroke);
                }
            }
        }

        @Override
        public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            stroke.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
