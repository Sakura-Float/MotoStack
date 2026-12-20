package io.github.motofreeformenhance;

import android.view.animation.Interpolator;

/** Underdamped spring response, normalized to reach the end at the requested duration. */
final class SpringInterpolator implements Interpolator {
    private final double damping;
    private final double omega;
    private final double duration;
    private final double peak;

    SpringInterpolator(float damping, float responseSeconds, long durationMs) {
        this.damping = damping;
        omega = 2 * Math.PI / responseSeconds;
        duration = durationMs / 1000.0;
        peak = position(duration);
    }

    private double position(double time) {
        double ratio = Math.sqrt(1 - damping * damping);
        double angle = omega * ratio * time;
        double decay = Math.exp(-damping * omega * time);
        return 1 - decay * (Math.cos(angle) + damping / ratio * Math.sin(angle));
    }

    @Override public float getInterpolation(float input) {
        if (input <= 0) return 0;
        if (input >= 1) return 1;
        return (float) (position(input * duration) / peak);
    }
}
