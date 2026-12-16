package ips.eval;

import ips.core.Stats;

/**
 * Metrics of one evaluated walk.
 *
 * @param errors horizontal errors (m) sampled at 1 Hz from the engine's first estimate to the end
 * @param floorScored number of 1 Hz samples used for floor accuracy (samples within 4 s of a
 *     true floor transition are excluded)
 * @param spuriousTransitions detected floor changes that match no true stair flight or elevator ride
 *     (an intermediate floor of a multi-flight climb is not spurious)
 * @param digest SHA-256 over every engine estimate; identical for identical replays
 */
public record WalkResult(String building, long seed, double duration, double pathLength, double[] errors,
                         int floorScored, int floorCorrect, int trueSteps, int detectedSteps,
                         int trueTransitions, int detectedTransitions, int matchedTransitions, int spuriousTransitions,
                         double meanTransitionLatency, int impasses, int injected, double magTrustedFraction,
                         double firstFixTime, String digest) {

    public double medianError() { return Stats.median(errors); }

    public double p90Error() { return Stats.percentile(errors, 90); }

    public double maxError() { return Stats.max(errors); }

    public double floorAccuracy() { return floorScored == 0 ? 1 : (double) floorCorrect / floorScored; }

    public double stepCountError() { return trueSteps == 0 ? 0 : Math.abs(detectedSteps - trueSteps) / (double) trueSteps; }
}
