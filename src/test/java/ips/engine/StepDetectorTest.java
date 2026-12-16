package ips.engine;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.core.Rng;
import ips.sim.Scenario;
import ips.sim.TruePath;
import ips.testing.Test;
import ips.trace.SensorTrace;

public class StepDetectorTest {
    private static int detect(SensorTrace tr, java.util.List<Double> times) {
        StepDetector d = new StepDetector(EngineConfig.defaults(), 50);
        double[] a = new double[3];
        for (int i = 0; i < tr.imuCount(); i++) {
            for (int k = 0; k < 3; k++) a[k] = tr.acc()[3 * i + k];
            if (d.update(tr.imuT()[i], a) && times != null) times.add(d.lastStepTime());
        }
        return d.count();
    }

    @Test
    public void stepCountWithinThreePercentOnEveryWalk() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            for (long s = 1; s <= 6; s++) {
                Scenario sc = Scenario.create(b, s);
                int truth = sc.truth().stepTimes().size();
                int got = detect(sc.trace(), null);
                assertTrue(Math.abs(got - truth) <= Math.max(3, 0.03 * truth), n + " seed " + s + ": " + got + " vs " + truth);
            }
        }
    }

    @Test
    public void detectedStepsAlignWithTrueSteps() {
        Scenario sc = Scenario.create(BuildingLibrary.get("mall"), 2);
        java.util.List<Double> det = new java.util.ArrayList<>();
        detect(sc.trace(), det);
        int matched = 0;
        for (double t : sc.truth().stepTimes()) {
            for (double d : det) if (Math.abs(d - t) < 0.2) { matched++; break; }
        }
        assertTrue(matched >= 0.97 * sc.truth().stepTimes().size(), "matched " + matched + " of " + sc.truth().stepTimes().size());
    }

    @Test
    public void noStepsWhileStandingOrRidingAnElevator() {
        int checked = 0;
        for (String n : BuildingLibrary.NAMES) {
            for (long s = 1; s <= 8; s++) {
                Scenario sc = Scenario.create(BuildingLibrary.get(n), s);
                java.util.List<Double> det = new java.util.ArrayList<>();
                detect(sc.trace(), det);
                for (double t : det) assertTrue(t > 3.0, n + " seed " + s + " step during the initial standstill at " + t);
                for (TruePath.Transition tr : sc.truth().transitions()) {
                    if (!tr.type().equals("ELEVATOR")) continue;
                    checked++;
                    for (double t : det) assertFalse(t > tr.tStart() + 0.5 && t < tr.tEnd() - 0.5, n + " seed " + s + " step inside elevator at " + t);
                }
            }
        }
        assertTrue(checked > 3, "elevator rides checked: " + checked);
    }

    @Test
    public void pureNoiseProducesNoSteps() {
        Rng r = new Rng(1);
        StepDetector d = new StepDetector(EngineConfig.defaults(), 50);
        for (int i = 0; i < 50 * 120; i++) d.update(i / 50.0, new double[] {0.12 * r.gaussian(), 0.12 * r.gaussian(), 9.80665 + 0.12 * r.gaussian()});
        assertEquals(0, d.count(), "steps in 2 minutes of sensor noise");
    }

    @Test
    public void weinbergLengthIsInTheRightRange() {
        Scenario sc = Scenario.create(BuildingLibrary.get("hospital"), 3);
        StepDetector d = new StepDetector(EngineConfig.defaults(), 50);
        double sum = 0;
        int n = 0;
        double[] a = new double[3];
        for (int i = 0; i < sc.trace().imuCount(); i++) {
            for (int k = 0; k < 3; k++) a[k] = sc.trace().acc()[3 * i + k];
            if (d.update(sc.trace().imuT()[i], a)) { sum += d.lastLength(); n++; }
        }
        double mean = sum / n;
        assertNear(sc.profile().stepLength(), mean, 0.2 * sc.profile().stepLength(), "mean Weinberg length vs true");
    }
}
