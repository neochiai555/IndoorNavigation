package ips.engine;

import static ips.testing.Assert.*;

import ips.building.BuildingLibrary;
import ips.core.Angles;
import ips.core.Quat;
import ips.core.Stats;
import ips.sim.Scenario;
import ips.sim.TruePath;
import ips.testing.Test;
import ips.trace.SensorTrace;

public class AttitudeFilterTest {
    /** Runs the filter over a walk; returns |phone forward heading error| (deg) per sample after calibration. */
    static double[] headingErrors(Scenario sc) {
        SensorTrace tr = sc.trace();
        TruePath tp = sc.truth();
        AttitudeFilter f = new AttitudeFilter(EngineConfig.defaults(), sc.building().geomagHorizontal(), sc.building().geomagVertical());
        double[] a = new double[3], g = new double[3], m = new double[3];
        java.util.List<Double> err = new java.util.ArrayList<>();
        for (int i = 0; i < tr.imuCount(); i++) {
            for (int k = 0; k < 3; k++) {
                a[k] = tr.acc()[3 * i + k];
                g[k] = tr.gyro()[3 * i + k];
                m[k] = tr.mag()[3 * i + k];
            }
            if (i < 100) {
                f.addCalibrationSample(a, g, m);
                if (i == 99) f.finishCalibration();
                continue;
            }
            f.update(a, g, m, 0.02);
            Quat q = new Quat(tp.qw()[i], tp.qx()[i], tp.qy()[i], tp.qz()[i]);
            err.add(Math.abs(Angles.toDeg(Angles.diff(f.heading(), q.forwardHeading()))));
        }
        return err.stream().mapToDouble(Double::doubleValue).toArray();
    }

    @Test
    public void headingIsAccurateInTheHospital() {
        double[] med = new double[5];
        for (int s = 0; s < 5; s++) med[s] = Stats.median(headingErrors(Scenario.create(BuildingLibrary.get("hospital"), s + 1)));
        assertLess(Stats.median(med), 5, "median phone heading error (deg)");
    }

    @Test
    public void tiltFromCalibrationIsAccurate() {
        Scenario sc = Scenario.create(BuildingLibrary.get("mall"), 6);
        AttitudeFilter f = new AttitudeFilter(EngineConfig.defaults(), 20, 44);
        double[] a = new double[3], g = new double[3], m = new double[3];
        for (int i = 0; i < 100; i++) {
            for (int k = 0; k < 3; k++) {
                a[k] = sc.trace().acc()[3 * i + k];
                g[k] = sc.trace().gyro()[3 * i + k];
                m[k] = sc.trace().mag()[3 * i + k];
            }
            f.addCalibrationSample(a, g, m);
        }
        f.finishCalibration();
        TruePath tp = sc.truth();
        Quat q = new Quat(tp.qw()[50], tp.qx()[50], tp.qy()[50], tp.qz()[50]);
        assertNear(q.pitch(), f.attitude().pitch(), Angles.toRad(1.0), "pitch");
        assertNear(q.roll(), f.attitude().roll(), Angles.toRad(1.0), "roll");
    }

    @Test
    public void magnetometerGateRejectsADistortedField() {
        EngineConfig cfg = EngineConfig.defaults();
        AttitudeFilter f = new AttitudeFilter(cfg, 20, 44);
        double[] up = {0, 0, 9.80665}, still = {0, 0, 0};
        // phone level and facing east (yaw 0): the field (north + down) seen in the body frame
        double[] clean = Quat.IDENTITY.rotateInverse(new double[] {0, 20, -44});
        for (int i = 0; i < 100; i++) f.addCalibrationSample(up, still, clean);
        f.finishCalibration();
        assertTrue(f.initialYawTrusted(), "clean field trusted at calibration");
        for (int i = 0; i < 100; i++) f.update(up, still, clean, 0.02);
        assertTrue(f.magTrusted(), "clean field trusted while running");
        double[] distorted = {clean[0] + 15, clean[1], clean[2] - 10};
        for (int i = 0; i < 100; i++) f.update(up, still, distorted, 0.02);
        assertFalse(f.magTrusted(), "15 uT anomaly must be rejected");
    }

    @Test
    public void zeroRateUpdateLearnsGyroBiasWhileStill() {
        AttitudeFilter f = new AttitudeFilter(EngineConfig.defaults(), 20, 44);
        double[] up = {0, 0, 9.80665}, m = Quat.IDENTITY.rotateInverse(new double[] {0, 20, -44});
        for (int i = 0; i < 100; i++) f.addCalibrationSample(up, new double[3], m);
        f.finishCalibration();
        double[] biased = {0, 0, 0.01};
        for (int i = 0; i < 50 * 30; i++) f.update(up, biased, m, 0.02);
        assertNear(0.01, f.gyroBias()[2], 0.001, "z bias learned");
    }
}
