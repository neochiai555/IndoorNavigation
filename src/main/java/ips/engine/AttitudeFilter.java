package ips.engine;

import ips.core.Angles;
import ips.core.Quat;

/**
 * Complementary (Mahony-style) attitude filter.
 *
 * <ol>
 *   <li>Calibration while the user stands still: gyro bias = mean rate, roll/pitch from mean
 *       gravity, yaw from the tilt-compensated mean magnetic field.
 *   <li>Propagation: quaternion integration of bias-corrected gyro.
 *   <li>Tilt correction: proportional feedback on {@code a_measured x up_estimated}.
 *   <li>Yaw correction: rotate about world z towards magnetic north, only while the field passes
 *       magnitude, dip-angle and stability gates (steel nearby distorts it).
 *   <li>Zero-angular-rate update of the gyro bias while the phone is still.
 * </ol>
 */
public final class AttitudeFilter {
    public static final double G = 9.80665;

    private final EngineConfig cfg;
    private final double expectedField, expectedDip;

    private Quat q = Quat.IDENTITY;
    private final double[] bias = new double[3];
    private boolean initialized;
    private boolean initialYawTrusted;

    // calibration accumulators
    private int calN;
    private final double[] calAcc = new double[3], calGyro = new double[3], calMag = new double[3];
    private double calAccSq;

    // gating state
    private double magNormEma = Double.NaN, magVarEma;
    private boolean magTrusted;
    private double stillTime;
    private double accVarEma, gyroEma;
    private long magTrustedSamples, samples;
    private double lastMagYawError;

    public AttitudeFilter(EngineConfig cfg, double geomagHorizontal, double geomagVertical) {
        this.cfg = cfg;
        this.expectedField = StrictMath.hypot(geomagHorizontal, geomagVertical);
        this.expectedDip = StrictMath.atan2(geomagVertical, geomagHorizontal);
    }

    public void addCalibrationSample(double[] acc, double[] gyro, double[] mag) {
        for (int k = 0; k < 3; k++) {
            calAcc[k] += acc[k];
            calGyro[k] += gyro[k];
            calMag[k] += mag[k];
        }
        calAccSq += acc[0] * acc[0] + acc[1] * acc[1] + acc[2] * acc[2];
        calN++;
    }

    /** Finishes calibration; returns true if the phone was still enough to trust the gyro bias. */
    public boolean finishCalibration() {
        double[] a = new double[3], m = new double[3];
        for (int k = 0; k < 3; k++) {
            a[k] = calAcc[k] / calN;
            m[k] = calMag[k] / calN;
        }
        double meanNorm2 = a[0] * a[0] + a[1] * a[1] + a[2] * a[2];
        double accVar = calAccSq / calN - meanNorm2;
        boolean still = accVar < 0.1;
        for (int k = 0; k < 3; k++) bias[k] = still ? calGyro[k] / calN : 0;
        double roll = StrictMath.atan2(a[1], a[2]);
        double pitch = StrictMath.atan2(-a[0], Math.sqrt(a[1] * a[1] + a[2] * a[2]));
        Quat level = Quat.fromEuler(roll, pitch, 0);
        double[] mw = level.rotate(m);
        double yaw = Angles.wrap(Math.PI / 2 - StrictMath.atan2(mw[1], mw[0]));
        q = Quat.fromEuler(roll, pitch, yaw);
        double norm = Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
        double dip = StrictMath.atan2(-mw[2], StrictMath.hypot(mw[0], mw[1]));
        initialYawTrusted = Math.abs(norm - expectedField) < cfg.magMagnitudeTol() * expectedField
                && Math.abs(dip - expectedDip) < cfg.magDipTolRad();
        initialized = true;
        return still;
    }

    public void update(double[] acc, double[] gyro, double[] mag, double dt) {
        samples++;
        double wx = gyro[0] - bias[0], wy = gyro[1] - bias[1], wz = gyro[2] - bias[2];
        double an = Math.sqrt(acc[0] * acc[0] + acc[1] * acc[1] + acc[2] * acc[2]);

        // stillness detection for zero-rate bias update
        double dev = an - G;
        accVarEma += 0.05 * (dev * dev - accVarEma);
        double rate = Math.sqrt(wx * wx + wy * wy + wz * wz);
        gyroEma += 0.05 * (rate - gyroEma);
        if (accVarEma < 0.02 && gyroEma < 0.05) stillTime += dt;
        else stillTime = 0;
        if (stillTime > 1.0) {
            for (int k = 0; k < 3; k++) bias[k] += 0.01 * (gyro[k] - bias[k]);
        }

        // tilt correction
        if (an > 0.8 * G && an < 1.2 * G) {
            double[] up = q.rotateInverse(new double[] {0, 0, 1});
            double ax = acc[0] / an, ay = acc[1] / an, az = acc[2] / an;
            double ex = ay * up[2] - az * up[1];
            double ey = az * up[0] - ax * up[2];
            double ez = ax * up[1] - ay * up[0];
            wx += cfg.accelGain() * ex;
            wy += cfg.accelGain() * ey;
            wz += cfg.accelGain() * ez;
        }
        q = q.mul(Quat.fromRotationVector(wx * dt, wy * dt, wz * dt)).normalize();

        // magnetometer yaw correction (gated)
        double mn = Math.sqrt(mag[0] * mag[0] + mag[1] * mag[1] + mag[2] * mag[2]);
        if (Double.isNaN(magNormEma)) magNormEma = mn;
        double d = mn - magNormEma;
        magNormEma += 0.1 * d;
        magVarEma += 0.1 * (d * d - magVarEma);
        double[] mw = q.rotate(mag);
        double dip = StrictMath.atan2(-mw[2], StrictMath.hypot(mw[0], mw[1]));
        magTrusted = Math.abs(mn - expectedField) < cfg.magMagnitudeTol() * expectedField
                && Math.abs(dip - expectedDip) < cfg.magDipTolRad()
                && Math.sqrt(magVarEma) < cfg.magStabilityUt();
        lastMagYawError = Angles.wrap(Math.PI / 2 - StrictMath.atan2(mw[1], mw[0]));
        if (magTrusted) {
            magTrustedSamples++;
            double corr = cfg.magGain() * lastMagYawError * dt;
            q = Quat.fromAxisAngle(0, 0, 1, corr).mul(q).normalize();
        }
    }

    /** Applies a world-frame yaw rotation (used for a one-off heading reset). */
    public void rotateYaw(double delta) { q = Quat.fromAxisAngle(0, 0, 1, delta).mul(q).normalize(); }

    public Quat attitude() { return q; }

    /** Heading of the phone's forward axis projected on the horizontal plane. */
    public double heading() { return q.forwardHeading(); }

    public boolean initialized() { return initialized; }

    public boolean initialYawTrusted() { return initialYawTrusted; }

    public boolean magTrusted() { return magTrusted; }

    /** Yaw error that the current magnetometer reading implies (rad), regardless of gating. */
    public double magYawError() { return lastMagYawError; }

    public double magTrustedFraction() { return samples == 0 ? 0 : (double) magTrustedSamples / samples; }

    public double[] gyroBias() { return bias.clone(); }
}
