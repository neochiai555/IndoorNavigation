package ips.engine;

import ips.core.Atmosphere;

/**
 * Barometric floor-change detector.
 *
 * <p>Pressure is converted to altitude (ISA), smoothed (one pole, 1 s) and differenced over 2 s
 * to get vertical speed. The detector tracks the altitude of the current level. When the
 * smoothed altitude has moved more than 0.8 m away from the level a transition starts; when the
 * altitude has been stable (|v| < 0.1 m/s for 1 s) and differs from the level by more than half
 * the smallest floor gap, an {@link Event} is emitted. If at least 4 steps were detected during
 * the transition it is classified STAIRS, otherwise ELEVATOR. While no transition is in progress
 * the level slowly follows the altitude, absorbing weather drift.
 */
public final class FloorChangeDetector {
    public enum Mode { STAIRS, ELEVATOR }

    public record Event(double t, double deltaH, Mode mode, int stepsDuringTransition) {}

    private static final double TAU = 1.0;
    private static final double SPEED_WINDOW = 2.0;
    private static final int HIST = 128;

    private final double minFloorGap;
    private double h = Double.NaN, level = Double.NaN, lastT = Double.NaN, firstT = Double.NaN;
    private final double[] histT = new double[HIST], histH = new double[HIST];
    private int histN, histHead;
    private double v;
    private boolean inTransition;
    private int transitionSteps;
    private double stableTime;
    private double lastStepT = Double.NEGATIVE_INFINITY;

    public FloorChangeDetector(double minFloorGap) { this.minFloorGap = minFloorGap; }

    public void onStep(double t) {
        lastStepT = t;
        if (inTransition) transitionSteps++;
    }

    /** Feeds a pressure sample; returns an event when a floor change has completed, else null. */
    public Event onBaro(double t, double hPa) {
        double alt = Atmosphere.altitudeOf(hPa, Atmosphere.SEA_LEVEL_HPA);
        if (Double.isNaN(h)) {
            h = alt;
            firstT = t;
            lastT = t;
            push(t, h);
            return null;
        }
        double dt = Math.max(1e-3, t - lastT);
        lastT = t;
        h += dt / (TAU + dt) * (alt - h);
        push(t, h);
        v = speed(t);
        if (Double.isNaN(level)) {
            if (t - firstT >= 1.0) level = h;
            return null;
        }
        stableTime = Math.abs(v) < 0.1 ? stableTime + dt : 0;
        double off = h - level;
        if (!inTransition) {
            if (Math.abs(off) > 0.8) {
                inTransition = true;
                transitionSteps = 0;
            } else if (stableTime > 0) {
                level += dt / 20.0 * off; // weather drift tracking
            }
            return null;
        }
        if (stableTime >= 1.0) {
            inTransition = false;
            if (Math.abs(off) > 0.5 * minFloorGap) {
                Mode mode = transitionSteps >= 4 ? Mode.STAIRS : Mode.ELEVATOR;
                return new Event(t, off, mode, transitionSteps);
            }
        }
        return null;
    }

    /** After an event the caller reports the elevation change it actually applied (NaN = unknown). */
    public void confirmLevel(double appliedDelta) {
        if (Double.isNaN(appliedDelta)) level = h;
        else level += appliedDelta;
    }

    private void push(double t, double val) {
        histT[histHead] = t;
        histH[histHead] = val;
        histHead = (histHead + 1) % HIST;
        histN = Math.min(HIST, histN + 1);
    }

    private double speed(double t) {
        // oldest sample at least SPEED_WINDOW old
        for (int k = 1; k < histN; k++) {
            int idx = Math.floorMod(histHead - 1 - k, HIST);
            if (t - histT[idx] >= SPEED_WINDOW - 1e-9) {
                return (h - histH[idx]) / (t - histT[idx]);
            }
        }
        return 0;
    }

    public double verticalSpeed() { return v; }

    /** True while the user seems to be climbing stairs (vertical motion plus recent steps). */
    public boolean onStairs(double t) { return Math.abs(v) > 0.12 && t - lastStepT < 1.5; }

    public boolean inTransition() { return inTransition; }

    public double altitude() { return h; }
}
