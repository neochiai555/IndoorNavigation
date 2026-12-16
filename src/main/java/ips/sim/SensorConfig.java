package ips.sim;

import ips.core.Angles;

/** Noise model parameters for the simulated phone sensors (typical consumer MEMS values). */
public record SensorConfig(
        double accNoise,          // m/s^2, white, per sample
        double accBiasSigma,      // m/s^2, per-axis constant bias
        double gyroNoise,         // rad/s, white, per sample
        double gyroBiasSigma,     // rad/s, per-axis turn-on bias
        double gyroBiasWalk,      // rad/s/sqrt(s), bias random walk
        double magNoise,          // uT, white
        double magHardIronSigma,  // uT, residual hard-iron per axis
        double baroRate,          // Hz
        double baroNoise,         // hPa, white
        double baroDriftSigma,    // hPa/s, slope of weather drift
        double wifiPeriod,        // s between scans
        double wifiJitter,        // s, uniform +/- jitter of the scan period
        double wifiFading,        // dB, fast fading std
        double wifiMissProb) {    // probability an audible AP is missing from a scan

    public static SensorConfig defaults() {
        return new SensorConfig(
                0.12, 0.05,
                0.01, 0.25 * Angles.DEG, 0.002 * Angles.DEG,
                0.5, 1.0,
                10.0, 0.025, 0.5 / 3600.0,
                2.0, 0.15, 2.5, 0.08);
    }

    /** All noise and biases set to zero (for analytic reference checks). */
    public static SensorConfig noiseless() {
        return new SensorConfig(0, 0, 0, 0, 0, 0, 0, 10.0, 0, 0, 2.0, 0, 0, 0);
    }
}
