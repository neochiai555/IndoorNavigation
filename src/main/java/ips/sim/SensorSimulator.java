package ips.sim;

import ips.building.Building;
import ips.building.RadioPropagation;
import ips.core.Atmosphere;
import ips.core.Quat;
import ips.core.Rng;
import ips.trace.SensorTrace;
import ips.trace.WifiScan;
import java.util.ArrayList;
import java.util.List;

/**
 * Synthesises phone sensor readings from ground truth.
 *
 * <ul>
 *   <li>Accelerometer: specific force {@code R^T (a - g)} where a is the second difference of the
 *       true 3-D phone position, + constant bias + white noise.
 *   <li>Gyroscope: body rate from consecutive true attitudes ({@code log(q_i^-1 q_i+1) / dt}), +
 *       turn-on bias + bias random walk + white noise.
 *   <li>Magnetometer: {@link MagneticField} at the true position rotated into the body, +
 *       hard-iron residual + white noise.
 *   <li>Barometer: ISA pressure at true altitude, random sea-level pressure, linear weather drift,
 *       white noise.
 *   <li>Wi-Fi: {@link WorldModel} mean RSSI (ray-cast multi-wall + hidden deviations + shadowing) +
 *       fast fading, rounded to integer dBm, cut at sensitivity, random misses.
 * </ul>
 */
public final class SensorSimulator {
    private SensorSimulator() {}

    public static final double G = 9.80665;

    public static SensorTrace simulate(Building b, TruePath tp, WorldModel world, SensorConfig cfg, long seed) {
        int n = tp.size();
        double dt = tp.dt();
        double[] acc = new double[3 * n], gyro = new double[3 * n], mag = new double[3 * n];
        Rng imu = Rng.derive(seed, "imu");
        double[] accBias = {imu.gaussian(0, cfg.accBiasSigma()), imu.gaussian(0, cfg.accBiasSigma()), imu.gaussian(0, cfg.accBiasSigma())};
        double[] gyroBias = {imu.gaussian(0, cfg.gyroBiasSigma()), imu.gaussian(0, cfg.gyroBiasSigma()), imu.gaussian(0, cfg.gyroBiasSigma())};
        double[] hardIron = {imu.gaussian(0, cfg.magHardIronSigma()), imu.gaussian(0, cfg.magHardIronSigma()), imu.gaussian(0, cfg.magHardIronSigma())};
        MagneticField field = new MagneticField(b);
        double[] fw = new double[3], fb = new double[3], bw = new double[3], bb = new double[3];
        double walkStep = cfg.gyroBiasWalk() * Math.sqrt(dt);
        for (int i = 0; i < n; i++) {
            Quat q = new Quat(tp.qw()[i], tp.qx()[i], tp.qy()[i], tp.qz()[i]);
            // specific force
            if (i > 0 && i < n - 1) {
                fw[0] = (tp.x()[i + 1] - 2 * tp.x()[i] + tp.x()[i - 1]) / (dt * dt);
                fw[1] = (tp.y()[i + 1] - 2 * tp.y()[i] + tp.y()[i - 1]) / (dt * dt);
                fw[2] = (tp.z()[i + 1] - 2 * tp.z()[i] + tp.z()[i - 1]) / (dt * dt) + G;
            } else {
                fw[0] = 0;
                fw[1] = 0;
                fw[2] = G;
            }
            q.rotateInverse(fw, fb);
            for (int k = 0; k < 3; k++) acc[3 * i + k] = fb[k] + accBias[k] + cfg.accNoise() * imu.gaussian();
            // body rate (forward difference, so integrating it reproduces the next attitude)
            double[] w;
            if (i < n - 1) {
                Quat qn = new Quat(tp.qw()[i + 1], tp.qx()[i + 1], tp.qy()[i + 1], tp.qz()[i + 1]);
                w = q.conj().mul(qn).toRotationVector();
                for (int k = 0; k < 3; k++) w[k] /= dt;
            } else {
                w = new double[3]; // last sample: walks always end standing still
            }
            for (int k = 0; k < 3; k++) {
                gyroBias[k] += walkStep * imu.gaussian();
                gyro[3 * i + k] = w[k] + gyroBias[k] + cfg.gyroNoise() * imu.gaussian();
            }
            // magnetometer
            field.at(tp.x()[i], tp.y()[i], tp.z()[i], bw);
            q.rotateInverse(bw, bb);
            for (int k = 0; k < 3; k++) mag[3 * i + k] = bb[k] + hardIron[k] + cfg.magNoise() * imu.gaussian();
        }

        // barometer
        Rng baro = Rng.derive(seed, "baro");
        double seaLevel = Atmosphere.SEA_LEVEL_HPA + baro.gaussian(0, 3.0);
        double drift = baro.gaussian(0, cfg.baroDriftSigma());
        int nb = (int) Math.floor(tp.duration() * cfg.baroRate()) + 1;
        double[] bt = new double[nb], bp = new double[nb];
        for (int k = 0; k < nb; k++) {
            double t = tp.t()[0] + k / cfg.baroRate();
            int i = tp.indexAt(t);
            double alt = b.groundElevation() + tp.z()[i];
            bt[k] = t;
            bp[k] = Atmosphere.pressureAt(alt, seaLevel) + drift * (t - tp.t()[0]) + cfg.baroNoise() * baro.gaussian();
        }

        // Wi-Fi
        Rng wr = Rng.derive(seed, "wifi");
        List<WifiScan> scans = new ArrayList<>();
        double ts = tp.t()[0] + wr.uniform(0.3, 1.0);
        double tEnd = tp.t()[n - 1];
        int na = b.accessPoints().size();
        while (ts <= tEnd) {
            int i = tp.indexAt(ts);
            double zb = tp.zBase()[i];
            int fr = floorContaining(b, zb);
            int[] idx = new int[na], rs = new int[na];
            int c = 0;
            for (int a = 0; a < na; a++) {
                double mean = world.meanRssi(a, fr, tp.x()[i], tp.y()[i], zb);
                double fading = cfg.wifiFading() * wr.gaussian();
                boolean miss = wr.chance(cfg.wifiMissProb());
                int r = (int) Math.round(mean + fading);
                if (r < RadioPropagation.SENSITIVITY_DBM || miss) continue;
                idx[c] = a;
                rs[c] = r;
                c++;
            }
            scans.add(new WifiScan(ts, java.util.Arrays.copyOf(idx, c), java.util.Arrays.copyOf(rs, c)));
            ts += cfg.wifiPeriod() + wr.uniform(-cfg.wifiJitter(), cfg.wifiJitter());
        }
        return new SensorTrace(b.name(), tp.t().clone(), acc, gyro, mag, bt, bp, scans);
    }

    /** Storey whose height band contains absolute height z. */
    public static int floorContaining(Building b, double z) {
        for (int k = b.floorCount() - 1; k >= 0; k--) if (z >= b.floor(k).elevation()) return k;
        return 0;
    }
}
