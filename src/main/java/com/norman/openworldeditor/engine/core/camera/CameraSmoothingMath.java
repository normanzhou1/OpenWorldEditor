package com.norman.openworldeditor.engine.core.camera;

/**
 * Frame-rate-independent exponential smoothing helpers for camera motion and wheel dolly budgets.
 */
public final class CameraSmoothingMath {

    private static final double SNAP_EPSILON = 1.0e-4;

    private CameraSmoothingMath() {
    }

    /**
     * Exponential blend factor {@code 1 - exp(-dt / tau)} clamped to {@code [0, 1]}.
     */
    public static double expAlpha(double dtSeconds, double tauSeconds) {
        if (dtSeconds <= 0.0 || !Double.isFinite(dtSeconds)) {
            return 0.0;
        }
        if (tauSeconds <= 0.0 || !Double.isFinite(tauSeconds)) {
            return 1.0;
        }
        double alpha = 1.0 - Math.exp(-dtSeconds / tauSeconds);
        return Math.max(0.0, Math.min(1.0, alpha));
    }

    /**
     * Consumes a smooth fraction of a remaining budget (e.g. pending wheel dolly distance),
     * snapping cleanly to {@code remaining} once the residual falls below {@value #SNAP_EPSILON}.
     */
    public static double consumeBudget(double remaining, double dtSeconds, double tauSeconds) {
        if (remaining == 0.0 || !Double.isFinite(remaining)) {
            return 0.0;
        }
        double step = remaining * expAlpha(dtSeconds, tauSeconds);
        if (Math.abs(remaining - step) < SNAP_EPSILON) {
            return remaining;
        }
        return step;
    }

    /**
     * Asymmetric exponential approach using {@code accelTau} when accelerating/reversing and
     * {@code decelTau} when settling toward zero or lower magnitude.
     */
    public static double approachAxis(
            double current,
            double target,
            double dtSeconds,
            double accelTau,
            double decelTau) {
        double tau = Math.abs(target) > Math.abs(current) || (target * current < 0.0)
                ? accelTau
                : decelTau;
        double alpha = expAlpha(dtSeconds, tau);
        return current + (target - current) * alpha;
    }
}
