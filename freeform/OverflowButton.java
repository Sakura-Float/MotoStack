// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import static io.github.motofreeformenhance.CaptionHooks.ID_MINIMIZE;
import static io.github.motofreeformenhance.CaptionHooks.ID_MAXIMIZE;
import static io.github.motofreeformenhance.CaptionHooks.ID_CLOSE;
import static io.github.motofreeformenhance.CaptionHooks.ID_BACK;
import static io.github.motofreeformenhance.CaptionHooks.ID_DRAG;
import static io.github.motofreeformenhance.CaptionHooks.dp;
import static io.github.motofreeformenhance.OverflowMenu.MENU_ICON_DP;
import static io.github.motofreeformenhance.OverflowMenu.toggleMenu;
import static io.github.motofreeformenhance.OverflowMenu.dismissMenu;
import static io.github.motofreeformenhance.CaptionAnimation.DECEL_15;
import static io.github.motofreeformenhance.CaptionAnimation.SINK_SPRING;
import static io.github.motofreeformenhance.CaptionAnimation.SINK_MS;
import static io.github.motofreeformenhance.CaptionAnimation.SINK_SCALE;
import android.app.ActivityManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import java.lang.reflect.Field;

final class OverflowButton {
    private OverflowButton() {}
    private static final int ID_LIVE = ID_DRAG + 1;

    /**
     * Per-caption relayout state, refreshed on every relayout of <em>this</em> decoration and read
     * at tap time.
     *
     * <p>A single global slot cannot be used: with several small windows open each one relayouts
     * independently, so the last one to relayout would win and the pill would open on the wrong
     * window.
     */
    static final class Live {
        Object decoration;
        ActivityManager.RunningTaskInfo info;
        View.OnTouchListener wrapper;
    }

    // ------------------------------------------------------------------ overflow button

    static void installOverflow(Main module, Object decoration, ViewGroup caption,
                                        ActivityManager.RunningTaskInfo info) {
        View drag = caption.findViewById(ID_DRAG);
        if (drag == null) {
            return;
        }
        if (caption.getTag(ID_DRAG) != null) {
            // The view tree was already converted, but the shell re-installs its own drag listener
            // on every relayout, so the wrapper has to be re-applied each time.
            rewrapCaptionTouch(module, decoration, caption, info);
            return;
        }
        caption.setTag(ID_DRAG, "overflow");

        View minimize = caption.findViewById(ID_MINIMIZE);
        View maximize = caption.findViewById(ID_MAXIMIZE);
        View close = caption.findViewById(ID_CLOSE);

        // Hide the three original buttons; they now live inside the overflow menu.
        if (minimize != null) {
            minimize.setVisibility(View.GONE);
        }
        if (maximize != null) {
            maximize.setVisibility(View.GONE);
        }
        if (close != null) {
            close.setVisibility(View.GONE);
        }
        View back = caption.findViewById(ID_BACK);
        if (back != null) {
            back.setVisibility(View.GONE);
        }

        // Collapse the original drag filler to nothing; our dots view takes over the centre slot.
        // Its 4dp/52dp side margins would otherwise shift everything to the left, so they go too —
        // that off-centre drift is why the dots did not sit in the middle of the bar.
        ViewGroup.LayoutParams lp = drag.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams linear) {
            linear.width = 0;
            linear.weight = 0f;
            linear.leftMargin = 0;
            linear.rightMargin = 0;
            linear.setMarginStart(0);
            linear.setMarginEnd(0);
            drag.setLayoutParams(linear);
        }
        drag.setVisibility(View.INVISIBLE);
        drag.setClickable(false);
        // The hidden siblings keep their own margins and widths; clear both so the free space really
        // does span the whole bar and the dots stay centred. Widths are zeroed too, because the
        // shell's double-tap handler can flip these back to VISIBLE mid-gesture and any width they
        // regain would shove the bar's layout sideways.
        enforceHidden(caption);

        // Do NOT swap the button's drawable: Moto's setCaptionColor() and setGeneralCaptionColor()
        // hard-cast every caption button's drawable to VectorDrawable, so a custom Drawable would
        // throw ClassCastException and take SystemUI down. The stock "—" is hidden by tinting it
        // transparent (retint() re-applies this every time Moto re-colours the bar), and the real
        // "..." button is a sibling view we own.
        if (drag instanceof ImageButton button) {
            button.setScaleType(ImageButton.ScaleType.CENTER);
            android.graphics.drawable.Drawable original = button.getDrawable();
            if (original != null) {
                original.setTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            }
        }

        // The dots button sits in the middle of the bar and spans the full bar height, so it is as
        // easy to hit as the old pill was. It deliberately does NOT consume touches: the caption's
        // own drag handler has to keep seeing the stream so a swipe on the button still moves the
        // window. Tap detection happens in the caption wrapper below.
        DotsView dots = new DotsView(caption.getContext());
        dots.setId(ID_DOTS);
        dots.setClickable(false);
        dots.setFocusable(false);
        LinearLayout.LayoutParams dotsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT);
        dotsLp.weight = 1f;
        dots.setLayoutParams(dotsLp);
        dots.setOnTouchListener((v, event) -> false);
        caption.addView(dots);
        // Belt and braces: whatever the sibling layout does, nudge the dots so their drawn glyphs
        // land exactly on the bar's horizontal centre.
        dots.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int barWidth = caption.getWidth();
            if (barWidth <= 0) {
                return;
            }
            float viewCenter = v.getLeft() + v.getWidth() / 2f;
            float offset = barWidth / 2f - viewCenter;
            if (Math.abs(offset - v.getTranslationX()) > 1f) {
                v.setTranslationX(offset);
                module.warn("CAPTION_DOTS_CENTERED offset=" + (int) offset
                        + " bar=" + barWidth + " left=" + v.getLeft() + " w=" + v.getWidth());
            }
        });
        module.note("CAPTION_OVERFLOW_READY task=" + info.taskId);
        rewrapCaptionTouch(module, decoration, caption, info);
    }

    /** Our wrapper currently installed on the caption, or null when none is. */

    /**
     * Keeps the four stock buttons hidden and zero-width.
     *
     * <p>Re-applied on every relayout: Moto's caption listens for a double tap and toggles a
     * "concise caption" mode that flips these buttons back to VISIBLE. If that happens mid-gesture
     * their widths come back and the whole bar re-lays out, which is what makes a drag suddenly
     * jump a little.
     */
    static void enforceHidden(ViewGroup caption) {
        for (int id : new int[]{ID_MINIMIZE, ID_MAXIMIZE, ID_CLOSE, ID_BACK}) {
            View sibling = caption.findViewById(id);
            if (sibling == null) {
                continue;
            }
            if (sibling.getVisibility() != View.GONE) {
                sibling.setVisibility(View.GONE);
            }
            ViewGroup.LayoutParams lp = sibling.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams sl) {
                if (sl.width != 0 || sl.leftMargin != 0 || sl.rightMargin != 0
                        || sl.getMarginStart() != 0 || sl.getMarginEnd() != 0) {
                    sl.width = 0;
                    sl.weight = 0f;
                    sl.leftMargin = 0;
                    sl.rightMargin = 0;
                    sl.setMarginStart(0);
                    sl.setMarginEnd(0);
                    sibling.setLayoutParams(sl);
                }
            }
        }
    }

    /**
     * Wraps the shell's drag listener so one place decides between "tap the dots" and "drag the
     * bar". Every event is still handed to the original listener, so a swipe starting on the
     * button moves the window exactly like a swipe anywhere else on the bar.
     *
     * <p>Re-applied whenever the shell installs its own listener (which happens when the caption
     * view is rebuilt). Geometry is read from this caption's own {@link Live} holder at tap time,
     * never captured in the closure, so the pill always opens at the button's current position
     * and never at another window's.
     */
    private static void rewrapCaptionTouch(Main module, Object decoration, ViewGroup caption,
                                           ActivityManager.RunningTaskInfo info) {
        View dots = caption.findViewById(ID_DOTS);
        View.OnTouchListener current = getTouchListener(caption);
        if (dots == null || current == null) {
            return;
        }
        Object tagged = caption.getTag(ID_LIVE);
        Live live;
        if (tagged instanceof Live existing) {
            live = existing;
        } else {
            live = new Live();
            caption.setTag(ID_LIVE, live);
        }
        // Refresh even when the wrapper is already installed: the window may have moved since.
        live.decoration = decoration;
        live.info = info;
        if (current == live.wrapper) {
            return;
        }
        final View dotsRef = dots;
        final View.OnTouchListener original = current;
        final Live state = live;
        final int slop = android.view.ViewConfiguration.get(caption.getContext())
                .getScaledTouchSlop();
        // The dots view spans the whole bar so its glyphs can be centred; the tappable area is the
        // horizontal band around the bar's midpoint, not the whole view.
        final float hitHalfWidth = dp(caption, MENU_ICON_DP) * 1.2f;
        final float[] down = new float[2];
        final boolean[] tap = {false};
        View.OnTouchListener wrapper = (v, event) -> {
            float x = event.getX();
            float y = event.getY();
            boolean onDots = Math.abs(x - caption.getWidth() / 2f) <= hitHalfWidth
                    && y >= dotsRef.getTop() && y <= dotsRef.getBottom();
            boolean handled = original.onTouch(v, keepInDragBand(caption, event));
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN -> {
                    // Latch dismissal at DOWN so a long press cannot reopen on UP.
                    boolean dismissing = OverflowMenu.sMenuWindow != null;
                    tap[0] = onDots && !dismissing;
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    // Touching anywhere other than the button dismisses an open menu.
                    if (!tap[0]) {
                        dismissMenu();
                    } else {
                        // miuix SinkFeedback on the button itself.
                        sinkDots(dotsRef, SINK_SCALE);
                    }
                }
                case android.view.MotionEvent.ACTION_MOVE -> {
                    if (tap[0] && Math.hypot(event.getRawX() - down[0],
                            event.getRawY() - down[1]) > slop) {
                        // The finger is dragging the window, so this is not a tap. Close the pill
                        // once, on the transition only — doing it on every move event would keep
                        // poking the window manager while the drag is in progress.
                        tap[0] = false;
                        sinkDots(dotsRef, 1f);
                        dismissMenu();
                    }
                }
                case android.view.MotionEvent.ACTION_UP -> {
                    sinkDots(dotsRef, 1f);
                    if (tap[0]) {
                        try {
                            // Read this caption's own latest state: the window may have moved
                            // since the wrapper was installed, and no other window may supply
                            // the geometry.
                            toggleMenu(module, state.decoration, caption, state.info);
                        } catch (Throwable t) {
                            module.warn("CAPTION_MENU_FAILED " + t);
                        }
                    }
                    tap[0] = false;
                }
                default -> {
                    tap[0] = false;
                    sinkDots(dotsRef, 1f);
                }
            }
            return handled;
        };
        state.wrapper = wrapper;
        caption.setOnTouchListener(wrapper);
    }

    /** Animates the dots glyphs' sink factor; the view itself stays put so the dots never drift. */
    private static void sinkDots(View dots, float scale) {
        if (dots instanceof DotsView view) {
            view.animateSink(scale);
        }
    }

    /**
     * Nudges the touch's <b>local</b> X into the shell's draggable band.
     *
     * <p>{@code CaptionWindowDecorViewModel.CaptionTouchEventListener} only starts a window drag
     * when {@code getX()} lies between {@code freeform_resize_corner} (44dp) and
     * {@code width - 44dp}; anywhere outside that strip a drag on the bar does nothing at all.
     * With the stock buttons hidden those strips are dead space, so we clamp the local X while
     * leaving the raw coordinates untouched — the actual move still happens at the real finger
     * position, because the positioner reads {@code getRawX()}.
     */
    private static android.view.MotionEvent keepInDragBand(View caption, android.view.MotionEvent event) {
        if (event.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) {
            return event;
        }
        int width = caption.getWidth();
        if (width <= 0) {
            return event;
        }
        float inset = dp(caption, 44);
        if (width <= inset * 2) {
            return event;
        }
        float x = event.getX();
        float clamped = Math.min(Math.max(x, inset + 1f), width - inset - 1f);
        if (Math.abs(clamped - x) < 0.5f) {
            return event;
        }
        android.view.MotionEvent copy = android.view.MotionEvent.obtain(event);
        // setLocation() changes only the view-local coordinates; getRawX()/getRawY() are preserved.
        copy.setLocation(clamped, event.getY());
        return copy;
    }

    private static View.OnTouchListener getTouchListener(View view) {
        try {
            Field field = View.class.getDeclaredField("mListenerInfo");
            field.setAccessible(true);
            Object info = field.get(view);
            if (info == null) {
                return null;
            }
            Field touch = info.getClass().getDeclaredField("mOnTouchListener");
            touch.setAccessible(true);
            Object value = touch.get(info);
            return value instanceof View.OnTouchListener ? (View.OnTouchListener) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Synthetic id for the injected dots overlay. */
    static final int ID_DOTS = 0x7f0a0bca + 2;

    /**
     * Three dots drawn on canvas. This is a plain View child of the drag button rather than a
     * replacement Drawable, because the shell casts the button's drawable to VectorDrawable.
     */
    static final class DotsView extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint edge = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float radius;
        /** Pressed sink factor, applied to the glyphs only so they never drift out of place. */
        private float sink = 1f;
        private android.animation.ValueAnimator sinkAnim;
        private android.animation.ValueAnimator colorAnim;

        DotsView(Context context) {
            super(context);
            float density = context.getResources().getDisplayMetrics().density;
            radius = 2.0f * density;
            paint.setColor(Color.WHITE);

            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float r = radius * sink;
            float gap = r * 3.4f;
            // In-app themes can diverge from task metadata. Preserve a contrasting edge.
            edge.setColor(Color.red(paint.getColor()) > 128 ? 0xAA161616 : 0xAAFFFFFF);
            for (int i = -1; i <= 1; i++) canvas.drawCircle(cx + i * gap, cy, r * 1.30f, edge);
            canvas.drawCircle(cx - gap, cy, r, paint);
            canvas.drawCircle(cx, cy, r, paint);
            canvas.drawCircle(cx + gap, cy, r, paint);
        }

        /** miuix SinkFeedback, but animating the glyph size instead of the view's scale. */
        void animateSink(float target) {
            if (Math.abs(sink - target) < 0.001f) {
                return;
            }
            if (sinkAnim != null) {
                sinkAnim.cancel();
            }
            sinkAnim = android.animation.ValueAnimator.ofFloat(sink, target);
            sinkAnim.setDuration(SINK_MS);
            sinkAnim.setInterpolator(SINK_SPRING);
            sinkAnim.addUpdateListener(a -> {
                sink = (Float) a.getAnimatedValue();
                invalidate();
            });
            sinkAnim.start();
        }

        /** Crossfades to the new bar-appropriate colour instead of snapping when the app changes. */
        private int targetColor = Color.WHITE;

        void setColor(int color) {
            if (targetColor == color) return;
            targetColor = color;

            if (colorAnim != null) {
                colorAnim.cancel();
            }
            colorAnim = android.animation.ValueAnimator.ofArgb(paint.getColor(), color);
            colorAnim.setDuration(COLOR_FADE_MS);
            colorAnim.setInterpolator(DECEL_15);
            colorAnim.addUpdateListener(a -> {
                paint.setColor((Integer) a.getAnimatedValue());
                invalidate();
            });
            colorAnim.start();
        }
    }

    /** Same 150ms crossfade MIUI uses when a surface swaps between light and dark styling. */
    private static final long COLOR_FADE_MS = 150L;
}
