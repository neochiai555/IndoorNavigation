package ips.engine;

import ips.core.Angles;

/**
 * Tunable engine parameters. Defaults are generic textbook values, not fitted to any particular
 * simulated walker.
 */
public record EngineConfig(
        int particles,
        double calibrationSeconds,
        // attitude
        double accelGain, double magGain, double magMagnitudeTol, double magDipTolRad, double magStabilityUt,
        // steps
        double weinbergK, double stairStepLength, double stepPeakThreshold, double stepValleyThreshold,
        double stepMinInterval, double stepMinPeakToPeak,
        // particle filter
        double headingNoise, double stepLengthNoise, double headingBiasWalk, double scaleWalk,
        double initHeadingSigmaTrusted,
        // Wi-Fi
        double wifiSigma, double wifiCap, double wifiMissingWeight, double wifiTemper, double maxInjection,
        // floors
        double connectorSigma, double connectorSnapRadius,
        // augmented MCL: inject when wFast / wSlow drops below this ratio
        double injectionThreshold,
        // per-step magnetic heading measurement inside the particle filter (0 = off)
        double magHeadingSigma,
        // position estimate: false = weighted mean of the floor, true = densest cluster
        boolean clusterEstimate,
        // weight of an injected particle relative to the average (< 1: must earn its weight)
        double injectedWeight,
        // switch the reported cluster only if the new one has this many times the weight of the current one
        double clusterHysteresis,
        // fraction of particles whose heading bias is re-seeded from a persistently disagreeing compass (0 = off)
        double headingRecoveryFraction) {

    public static EngineConfig defaults() {
        return new EngineConfig(
                1000,
                2.0,
                0.5, 0.05, 0.08, 6 * Angles.DEG, 1.5,
                0.47, 0.28, 0.7, -0.4, 0.3, 1.5,
                4 * Angles.DEG, 0.08, 0.6 * Angles.DEG, 0.006,
                12 * Angles.DEG,
                6.0, 3.0, 0.5, 1.0, 0.08,
                4.0, 6.0,
                1.0,      // injection threshold (Thrun's augmented MCL)
                0.5,      // magnetic heading sigma in the particle filter (rad, ~29 deg)
                true,     // densest-cluster estimate
                0.3,      // injected particle weight
                1.0,      // no cluster hysteresis (did not help)
                0.3);     // heading recovery fraction
    }

    public EngineConfig withParticles(int n) {
        return new EngineConfig(n, calibrationSeconds, accelGain, magGain, magMagnitudeTol, magDipTolRad,
                magStabilityUt, weinbergK, stairStepLength, stepPeakThreshold, stepValleyThreshold, stepMinInterval,
                stepMinPeakToPeak,
                headingNoise, stepLengthNoise, headingBiasWalk, scaleWalk, initHeadingSigmaTrusted, wifiSigma, wifiCap,
                wifiMissingWeight, wifiTemper, maxInjection, connectorSigma, connectorSnapRadius, injectionThreshold,
                magHeadingSigma, clusterEstimate, injectedWeight, clusterHysteresis,
                headingRecoveryFraction);
    }
}
