package ips.eval;

import ips.building.AccessPoint;
import ips.building.Building;
import ips.building.Material;
import ips.building.PlanBuilder;
import ips.building.RadioPropagation;
import ips.building.RayCaster;
import ips.core.Atmosphere;
import ips.core.Quat;
import ips.core.Rng;
import ips.core.Stats;
import ips.sim.MagneticField;
import ips.sim.Scenario;
import ips.sim.SensorConfig;
import ips.sim.SensorSimulator;
import ips.sim.TruePath;
import ips.sim.WorldModel;
import ips.trace.SensorTrace;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks of the simulator's sensor, radio and magnetic models against closed-form reference
 * values. Printed by {@code ips check-models}; the same properties are asserted by unit tests.
 */
public final class ModelChecks {
    private ModelChecks() {}

    public record Check(String name, double expected, double actual, double tolerance) {
        public boolean pass() { return Math.abs(expected - actual) <= tolerance; }
    }

    /** Two-floor 40 x 20 m test building: one 12 dB wall at x = 20, 15 dB slab, AP at phone height. */
    public static Building referenceBuilding() {
        PlanBuilder p = new PlanBuilder("reference").geomag(20, 44).pathLossExponent(2.0);
        Material concrete = p.material("concrete", 12);
        for (int f = 0; f < 2; f++) {
            p.floor("F" + f, 4.0 * f, 4.0, 15, 0, 0, 40, 20);
            p.wall(f, 20, 0, 20, 20, concrete);
        }
        p.ap("A", 0, 10, 10, Building.PHONE_HEIGHT, -40);
        return p.build();
    }

    public static List<Check> run() {
        List<Check> out = new ArrayList<>();
        // --- barometer: International Standard Atmosphere
        out.add(new Check("ISA pressure at 0 m (hPa)", 1013.25, Atmosphere.pressureAt(0, 1013.25), 1e-9));
        out.add(new Check("ISA pressure at 1000 m (hPa, table 898.75)", 898.75, Atmosphere.pressureAt(1000, 1013.25), 0.05));
        out.add(new Check("ISA altitude round trip at 123.4 m", 123.4,
                Atmosphere.altitudeOf(Atmosphere.pressureAt(123.4, 1013.25), 1013.25), 1e-9));
        out.add(new Check("Pressure gradient near sea level (hPa/m, = rho g / 100)", -1.225 * 9.80665 / 100,
                Atmosphere.pressureAt(1, 1013.25) - Atmosphere.pressureAt(0, 1013.25), 0.002));

        // --- magnetic dipole closed forms: on axis 2k m / r^3, equatorial -k m / r^3
        double[] axis = MagneticField.dipole(0, 0, 100, 0, 0, 2, 4);
        out.add(new Check("Dipole on-axis Bz, m=100 A m^2, r=2 m (uT)", 2 * 0.1 * 100 / 8, axis[2], 1e-12));
        double[] eq = MagneticField.dipole(0, 0, 100, 2, 0, 0, 4);
        out.add(new Check("Dipole equatorial Bz, m=100 A m^2, r=2 m (uT)", -0.1 * 100 / 8, eq[2], 1e-12));
        Building ref = referenceBuilding();
        double[] bf = new double[3];
        new MagneticField(ref).at(5, 5, 1.2, bf);
        out.add(new Check("Field without steel = geomagnetic |B| (uT)", Math.hypot(20, 44),
                Math.sqrt(bf[0] * bf[0] + bf[1] * bf[1] + bf[2] * bf[2]), 1e-12));

        // --- Wi-Fi: log-distance + multi-wall, exact
        AccessPoint ap = ref.accessPoints().get(0);
        out.add(new Check("RSSI at 10 m, no wall, n=2 (dBm) = -40 - 20 log10(10)", -60,
                RadioPropagation.nominalRssi(ref, ap, 0, 0, 10), 1e-9));
        out.add(new Check("Wall loss through one 12 dB wall (dB)", 12,
                RayCaster.castFromAp(ref, ap, 0, 30, 10).lossDb(), 1e-12));
        out.add(new Check("RSSI 20 m away behind the wall (dBm) = -40 - 20 log10(20) - 12", -40 - 20 * StrictMath.log10(20) - 12,
                RadioPropagation.nominalRssi(ref, ap, 0, 30, 10), 1e-9));
        out.add(new Check("Slab loss one floor up, same x/y (dB)", 15, RayCaster.castFromAp(ref, ap, 1, 10, 10).lossDb(), 1e-12));
        // ensemble over every AP x floor field of the mall (~34k independent lattice values)
        Building mallB = ips.building.BuildingLibrary.get("mall");
        WorldModel shadowOnly = new WorldModel(mallB, 0, 0, 4.0);
        Rng r = new Rng(7);
        double[] s = new double[60000];
        int nAp = mallB.accessPoints().size();
        for (int i = 0; i < s.length; i++) {
            s[i] = shadowOnly.shadow(r.nextInt(nAp), r.nextInt(mallB.floorCount()), r.uniform(0, 120), r.uniform(0, 80));
        }
        out.add(new Check("Shadowing std, bilinear of iid N(0,4^2) -> 4 * 2/3 (dB)", 4.0 * 2 / 3, Stats.std(s), 0.25));

        // --- IMU derived from truth (noiseless)
        Building mall = ips.building.BuildingLibrary.get("mall");
        Scenario sc = Scenario.create(mall, 42, SensorConfig.noiseless(), new WorldModel(mall, 0, 0, 0));
        SensorTrace tr = sc.trace();
        TruePath tp = sc.truth();
        double maxDev = 0;
        for (int i = 1; i < 100; i++) {
            double ax = tr.acc()[3 * i], ay = tr.acc()[3 * i + 1], az = tr.acc()[3 * i + 2];
            maxDev = Math.max(maxDev, Math.abs(Math.sqrt(ax * ax + ay * ay + az * az) - SensorSimulator.G));
        }
        out.add(new Check("Standing still: |accelerometer| - g (m/s^2)", 0, maxDev, 1e-9));
        Quat q = new Quat(tp.qw()[0], tp.qx()[0], tp.qy()[0], tp.qz()[0]);
        double maxYaw = 0;
        for (int i = 0; i < tp.size() - 1; i++) {
            q = q.mul(Quat.fromRotationVector(tr.gyro()[3 * i] * tp.dt(), tr.gyro()[3 * i + 1] * tp.dt(), tr.gyro()[3 * i + 2] * tp.dt())).normalize();
            Quat qt = new Quat(tp.qw()[i + 1], tp.qx()[i + 1], tp.qy()[i + 1], tp.qz()[i + 1]);
            maxYaw = Math.max(maxYaw, Math.abs(ips.core.Angles.diff(q.yaw(), qt.yaw())));
        }
        out.add(new Check("Integrated noiseless gyro vs true yaw, whole walk (deg)", 0, Math.toDegrees(maxYaw), 1e-6));

        // --- noise statistics (default config, first 2 s standing still: 100 samples x 3 axes)
        Scenario noisy = Scenario.create(mall, 42);
        double[] dev = new double[300];
        for (int i = 0; i < 100; i++) {
            for (int k = 0; k < 3; k++) dev[3 * i + k] = noisy.trace().acc()[3 * i + k] - tr.acc()[3 * i + k];
        }
        // remove the per-axis bias before measuring white noise
        double[] white = new double[300];
        for (int k = 0; k < 3; k++) {
            double m = 0;
            for (int i = 0; i < 100; i++) m += dev[3 * i + k] / 100;
            for (int i = 0; i < 100; i++) white[3 * i + k] = dev[3 * i + k] - m;
        }
        out.add(new Check("Accelerometer white-noise std (m/s^2)", SensorConfig.defaults().accNoise(), Stats.std(white), 0.02));
        return out;
    }
}
