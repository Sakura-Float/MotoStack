// MotoFreeformEnhance by L3FeL. See NOTICE.md.
package io.github.motofreeformenhance;

import static io.github.motofreeformenhance.OverflowMenu.sMenuWindow;
import static io.github.motofreeformenhance.OverflowMenu.sMenuClosing;
import android.view.View;

final class CaptionAnimation {
    private CaptionAnimation() {}
    // ---------------------------------------------------------------- miuix-derived timing

    /** spring(dampingRatio = 0.82, stiffness = 362.5) from miuix ListPopup.FractionAnimationSpec. */
    private static final SpringInterpolator MENU_IN = new SpringInterpolator(0.82f, 0.33f, CaptionAnimation.MENU_IN_MS);
    /** DecelerateEasing(1.5) = 1 - (1-t)^1.5, used by miuix for every exit transition. */
    static final android.view.animation.Interpolator DECEL_15 =
            t -> 1f - (float) Math.pow(1f - Math.max(0f, Math.min(1f, t)), 1.5f);

    /** Spring needs ~3/(damping*omega) to settle; anything longer is dead time at the end. */
    private static final long MENU_IN_MS = 200L;
    static final long MENU_OUT_MS = 200L;

    /** ListPopup scales from 0.15 + 0.85f, so the pill visibly grows out of the button. */
    private static final float MENU_IN_SCALE = 0.15f;
    static final float MENU_OUT_SCALE = 0.8f;

    /** The one animator that owns the pill's scale and alpha, so enter and exit cannot overlap. */
    private static android.animation.ValueAnimator sMenuAnim;

    /**
     * Enter: the pill fades in while growing out of the button — the exact mirror of the exit.
     *
     * <p>Runs on the next frame: right after addView() the pill has no measured size, so the pivot
     * would be (0,0) and it would appear to grow from the corner.
     */
    static void animateOpen(View menu) {
        menu.setAlpha(0f);
        menu.setScaleX(MENU_IN_SCALE);
        menu.setScaleY(MENU_IN_SCALE);
        menu.post(() -> {
            // A fast second tap can dismiss the pill before this frame runs; starting the enter
            // animation then would fight the exit and leave the window on screen forever.
            if (sMenuWindow != menu || sMenuClosing) {
                return;
            }
            if (menu.getWidth() <= 0) {
                menu.setAlpha(1f);
                menu.setScaleX(1f);
                menu.setScaleY(1f);
                return;
            }
            // Origin at the top centre, i.e. directly under the dots button.
            menu.setPivotX(menu.getWidth() / 2f);
            menu.setPivotY(0f);
            startMenuAnim(menu, MENU_IN_SCALE, 1f, 0f, 1f, MENU_IN_MS, MENU_IN, null);
        });
    }

    /**
     * Drives scale and alpha from a single animator.
     *
     * <p>Deliberately one animator for both properties: the previous version ran a
     * ViewPropertyAnimator for scale plus two separate ValueAnimators for alpha and the clip, and
     * dismissing only cancelled the ViewPropertyAnimator — the leftover alpha animator kept pulling
     * alpha back toward 1 while the exit pushed it to 0, which is what made it flicker.
     */
    static void startMenuAnim(View menu, float fromScale, float toScale,
                                      float fromAlpha, float toAlpha, long duration,
                                      android.view.animation.Interpolator interpolator,
                                      Runnable onDone) {
        if (sMenuAnim != null) {
            sMenuAnim.cancel();
            sMenuAnim = null;
        }
        android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(duration);
        anim.setInterpolator(interpolator);
        // Put the pill on its own hardware layer while it transforms: without this the window's
        // drop shadow is re-composited every frame and can trail the alpha, which reads as flicker.
        menu.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        anim.addUpdateListener(a -> {
            float p = (Float) a.getAnimatedValue();
            float scale = fromScale + (toScale - fromScale) * p;
            menu.setScaleX(scale);
            menu.setScaleY(scale);
            menu.setAlpha(fromAlpha + (toAlpha - fromAlpha) * p);
        });
        final boolean[] cancelled = {false};
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(android.animation.Animator a) {
                cancelled[0] = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                // end also fires on cancel(), which must not tear the window down.
                if (cancelled[0]) {
                    return;
                }
                if (sMenuAnim == a) {
                    sMenuAnim = null;
                }
                // Drop the layer once the transform is over, so the pill is not left composited
                // offscreen while it sits idle.
                menu.setLayerType(View.LAYER_TYPE_NONE, null);
                if (onDone != null) {
                    onDone.run();
                }
            }
        });
        sMenuAnim = anim;
        anim.start();
    }
    /** spring(dampingRatio = 0.8, stiffness = 600) from miuix SinkFeedback. */
    static final SpringInterpolator SINK_SPRING = new SpringInterpolator(0.8f, 0.2565f, CaptionAnimation.SINK_MS);
    static final long SINK_MS = 160L;
    /** SinkFeedback default: a compact surface presses down to 0.94. */
    static final float SINK_SCALE = 0.94f;

    /**
     * Port of miuix {@code SinkFeedback}: the surface dips when pressed and springs back on release.
     *
     * <p>Returns without consuming the event, so the existing click handling keeps working.
     */
    static void attachSink(View target) {
        target.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN -> sinkTo(v, SINK_SCALE);
                case android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                        sinkTo(v, 1f);
                default -> {
                }
            }
            return false;
        });
    }

    private static void sinkTo(View view, float scale) {
        if (Math.abs(view.getScaleX() - scale) < 0.001f) {
            return;
        }
        view.setPivotX(view.getWidth() / 2f);
        view.setPivotY(view.getHeight() / 2f);
        view.animate()
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(SINK_MS)
                .setInterpolator(SINK_SPRING)
                .start();
    }
}
