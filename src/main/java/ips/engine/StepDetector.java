package ips.engine;

/**
 * Orientation-independent step detector on {@code |a| - g}.
 *
 * <p>The signal is low-passed (one pole, 3 Hz). A step is a local maximum above the peak
 * threshold, preceded since the last step by a valley below the valley threshold, at least
 * {@code stepMinInterval} after the previous step, with a peak-to-valley swing of at least
 * {@code stepMinPeakToPeak} (rejects the single smooth bumps of an elevator ride). Step length follows Weinberg:
 * {@code L = K * (max - min)^(1/4)}.
 */
public final class StepDetector {
    public static final double G = 9.80665;

    private final EngineConfig cfg;
    private final double alpha;
    private double lp, prev, prevT;
    private boolean rising, primed;
    private double valleyMin = Double.POSITIVE_INFINITY;
    private double lastStepT = Double.NEGATIVE_INFINITY;
    private int count;

    /** Result of the last detected step. */
    private double lastLength, lastPeakToPeak;

    public StepDetector(EngineConfig cfg, double sampleRate) {
        this.cfg = cfg;
        double tau = 1.0 / (2 * Math.PI * 3.0);
        double dt = 1.0 / sampleRate;
        this.alpha = dt / (tau + dt);
    }

    /** Feeds one accelerometer sample; returns true when a step is detected (at the previous sample). */
    public boolean update(double t, double[] acc) {
        double s = Math.sqrt(acc[0] * acc[0] + acc[1] * acc[1] + acc[2] * acc[2]) - G;
        if (!primed) {
            lp = s;
            prev = s;
            prevT = t;
            primed = true;
            return false;
        }
        lp += alpha * (s - lp);
        boolean step = false;
        if (lp < prev && rising) {
            // prev was a local maximum
            double peak = prev;
            if (peak > cfg.stepPeakThreshold() && valleyMin < cfg.stepValleyThreshold()
                    && peak - valleyMin >= cfg.stepMinPeakToPeak()
                    && prevT - lastStepT >= cfg.stepMinInterval()) {
                lastPeakToPeak = peak - valleyMin;
                lastLength = cfg.weinbergK() * Math.sqrt(Math.sqrt(lastPeakToPeak));
                lastStepT = prevT;
                valleyMin = Double.POSITIVE_INFINITY;
                count++;
                step = true;
            }
        }
        rising = lp > prev;
        valleyMin = Math.min(valleyMin, lp);
        prev = lp;
        prevT = t;
        return step;
    }

    public double lastLength() { return lastLength; }

    public double lastPeakToPeak() { return lastPeakToPeak; }

    public double lastStepTime() { return lastStepT; }

    public int count() { return count; }
}
