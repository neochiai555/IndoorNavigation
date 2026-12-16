package ips.sim;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.building.RadioPropagation;
import ips.core.Atmosphere;
import ips.core.Stats;
import ips.eval.ModelChecks;
import ips.testing.Test;
import ips.trace.SensorTrace;
import ips.trace.WifiScan;

/** Session 2: noise models against analytic reference values. */
public class SensorModelTest {
    @Test
    public void allAnalyticReferenceChecksPass() {
        for (ModelChecks.Check c : ModelChecks.run()) {
            assertTrue(c.pass(), c.name() + ": expected " + c.expected() + " got " + c.actual());
        }
    }

    @Test
    public void dipolesSuperpose() {
        double[] a = MagneticField.dipole(10, 0, 0, 1, 2, 0.5, 1 + 4 + 0.25);
        double[] b = MagneticField.dipole(0, -5, 3, 1, 2, 0.5, 1 + 4 + 0.25);
        double[] ab = MagneticField.dipole(10, -5, 3, 1, 2, 0.5, 1 + 4 + 0.25);
        for (int k = 0; k < 3; k++) assertNear(a[k] + b[k], ab[k], 1e-12, "linear in the moment");
        // inverse-cube decay
        double[] near = MagneticField.dipole(0, 0, 100, 0, 0, 1, 1), far = MagneticField.dipole(0, 0, 100, 0, 0, 2, 4);
        assertNear(8, near[2] / far[2], 1e-12, "1/r^3");
    }

    @Test
    public void steelDistortsTheCarParkButFarFieldIsEarth() {
        Building b = BuildingLibrary.get("carpark");
        MagneticField f = new MagneticField(b);
        double[] out = new double[3];
        f.at(10.6, 12, 1.5, out); // 0.6 m from a reinforced column
        double near = Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
        assertTrue(Math.abs(near - b.geomagMagnitude()) > 20, "strong anomaly next to a column: " + near);
        f.at(-200, -200, 1.2, out);
        assertNear(b.geomagMagnitude(), Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]), 0.05, "far field");
    }

    @Test
    public void barometerSeesOneFloorAsTheElevationStep() {
        Building b = BuildingLibrary.get("mall");
        Scenario sc = Scenario.create(b, 3, SensorConfig.noiseless(), new WorldModel(b, 0, 0, 0));
        SensorTrace tr = sc.trace();
        TruePath tp = sc.truth();
        assertTrue(!tp.transitions().isEmpty(), "walk has a floor change");
        TruePath.Transition t = tp.transitions().get(0);
        int k0 = (int) Math.floor(t.tStart() * 10) - 5, k1 = (int) Math.ceil(t.tEnd() * 10) + 5;
        double dh = Atmosphere.altitudeOf(tr.baroP()[k1], 1013.25) - Atmosphere.altitudeOf(tr.baroP()[k0], 1013.25);
        double expected = b.floor(t.toFloor()).elevation() - b.floor(t.fromFloor()).elevation();
        // sea-level pressure offset of the simulated weather changes the scale by < 1 %
        assertNear(expected, dh, 0.06 * Math.abs(expected), "altitude change across the transition");
    }

    @Test
    public void wifiScansAreQuantisedAndAboveSensitivity() {
        Scenario sc = Scenario.create(BuildingLibrary.get("hospital"), 11);
        int heard = 0;
        for (WifiScan s : sc.trace().scans()) {
            for (int r : s.rssi()) {
                assertTrue(r >= RadioPropagation.SENSITIVITY_DBM, "sensitivity cut");
                assertTrue(r < -20, "plausible RSSI");
            }
            heard += s.size();
        }
        double period = sc.truth().duration() / sc.trace().scans().size();
        assertNear(2.0, period, 0.1, "scan period");
        assertTrue(heard > 3 * sc.trace().scans().size(), "several APs per scan");
    }

    @Test
    public void wifiWithoutHiddenWorldEqualsNominalModel() {
        Building b = BuildingLibrary.get("mall");
        Scenario sc = Scenario.create(b, 4, SensorConfig.noiseless(), new WorldModel(b, 0, 0, 0));
        TruePath tp = sc.truth();
        int checked = 0;
        for (WifiScan s : sc.trace().scans()) {
            int i = tp.indexAt(s.t());
            if (tp.floor()[i] != tp.levelFloor()[i] || Math.abs(tp.zBase()[i] - b.absZ(tp.floor()[i], Building.PHONE_HEIGHT)) > 1e-9) continue;
            for (int k = 0; k < s.size(); k++) {
                double nominal = RadioPropagation.nominalRssi(b, b.accessPoints().get(s.apIndex()[k]), tp.floor()[i], tp.x()[i], tp.y()[i]);
                assertNear(nominal, s.rssi()[k], 0.5 + 1e-9, "rounded nominal RSSI");
                checked++;
            }
        }
        assertTrue(checked > 100, "checked " + checked);
    }

    @Test
    public void wifiResidualStatisticsMatchTheNoiseBudget() {
        // residual = measured - nominal: shadowing (~2.7 dB) + tx offset (2 dB) + exponent (~0.15*10log10 d) + fading (2.5 dB)
        Building b = BuildingLibrary.get("hospital");
        java.util.List<Double> res = new java.util.ArrayList<>();
        for (long seed = 1; seed <= 4; seed++) {
            Scenario sc = Scenario.create(b, seed);
            TruePath tp = sc.truth();
            for (WifiScan s : sc.trace().scans()) {
                int i = tp.indexAt(s.t());
                if (tp.floor()[i] != tp.levelFloor()[i]) continue;
                for (int k = 0; k < s.size(); k++) {
                    double nominal = RadioPropagation.nominalRssi(b, b.accessPoints().get(s.apIndex()[k]), tp.floor()[i], tp.x()[i], tp.y()[i]);
                    if (nominal > -80) res.add(s.rssi()[k] - nominal); // away from the cut-off bias
                }
            }
        }
        double[] r = res.stream().mapToDouble(Double::doubleValue).toArray();
        assertNear(0, Stats.mean(r), 1.5, "residual mean");
        assertTrue(Stats.std(r) > 3 && Stats.std(r) < 7, "residual std " + Stats.std(r));
    }

    @Test
    public void gyroBiasIsVisibleWhileStandingStill() {
        Building b = BuildingLibrary.get("mall");
        Scenario noisy = Scenario.create(b, 8);
        Scenario clean = Scenario.create(b, 8, SensorConfig.noiseless(), WorldModel.of(b));
        double[] m = new double[3];
        for (int i = 0; i < 100; i++) for (int k = 0; k < 3; k++) m[k] += (noisy.trace().gyro()[3 * i + k] - clean.trace().gyro()[3 * i + k]) / 100;
        double sigma = SensorConfig.defaults().gyroBiasSigma();
        for (int k = 0; k < 3; k++) assertTrue(Math.abs(m[k]) < 5 * sigma, "bias within 5 sigma: " + m[k]);
    }
}
