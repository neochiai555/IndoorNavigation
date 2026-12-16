package ips.engine;

import static ips.testing.Assert.*;

import ips.core.Atmosphere;
import ips.core.Rng;
import ips.testing.Test;
import java.util.ArrayList;
import java.util.List;

public class FloorChangeDetectorTest {
    /** Synthetic 10 Hz barometer: altitude profile + noise 0.025 hPa + drift. */
    private static List<FloorChangeDetector.Event> run(java.util.function.DoubleUnaryOperator altitude, double seconds,
                                                       double[] stepTimes, double driftHpaPerHour, long seed) {
        FloorChangeDetector d = new FloorChangeDetector(4.0);
        Rng r = new Rng(seed);
        List<FloorChangeDetector.Event> ev = new ArrayList<>();
        int si = 0;
        for (int k = 0; k <= seconds * 10; k++) {
            double t = k / 10.0;
            while (stepTimes != null && si < stepTimes.length && stepTimes[si] <= t) d.onStep(stepTimes[si++]);
            double p = Atmosphere.pressureAt(100 + altitude.applyAsDouble(t), 1013.25) + driftHpaPerHour * t / 3600 + 0.025 * r.gaussian();
            FloorChangeDetector.Event e = d.onBaro(t, p);
            if (e != null) {
                ev.add(e);
                d.confirmLevel(Math.round(e.deltaH() / 4.0) * 4.0);
            }
        }
        return ev;
    }

    @Test
    public void noFalseEventsFromNoiseAndWeatherDrift() {
        for (long s = 1; s <= 5; s++) {
            assertEquals(0, run(t -> 0, 600, null, 1.5, s).size(), "10 minutes flat, seed " + s);
        }
    }

    @Test
    public void stairsClimbIsDetectedWithItsHeight() {
        double[] steps = new double[40];
        for (int i = 0; i < steps.length; i++) steps[i] = 20 + i * 0.6;
        List<FloorChangeDetector.Event> ev = run(t -> t < 20 ? 0 : t < 44 ? (t - 20) / 24 * 4 : 4, 80, steps, 0, 3);
        assertEquals(1, ev.size(), "one event");
        assertEquals(FloorChangeDetector.Mode.STAIRS, ev.get(0).mode(), "stairs");
        assertNear(4, ev.get(0).deltaH(), 0.5, "height");
        assertTrue(ev.get(0).t() > 44 && ev.get(0).t() < 50, "detected within 6 s of arrival: " + ev.get(0).t());
    }

    @Test
    public void elevatorRideDownTwoFloorsIsOneEvent() {
        // minimum-jerk 8 m descent in 13 s, no steps
        List<FloorChangeDetector.Event> ev = run(t -> {
            if (t < 30) return 0;
            if (t > 43) return -8;
            double u = (t - 30) / 13;
            return -8 * u * u * u * (10 - 15 * u + 6 * u * u);
        }, 70, null, 0, 4);
        assertEquals(1, ev.size(), "one event");
        assertEquals(FloorChangeDetector.Mode.ELEVATOR, ev.get(0).mode(), "elevator");
        assertNear(-8, ev.get(0).deltaH(), 0.5, "height");
    }

    @Test
    public void upAndBackIsTwoEvents() {
        double[] steps = new double[80];
        for (int i = 0; i < 40; i++) steps[i] = 10 + i * 0.6;
        for (int i = 0; i < 40; i++) steps[40 + i] = 60 + i * 0.6;
        List<FloorChangeDetector.Event> ev = run(t -> t < 10 ? 0 : t < 34 ? (t - 10) / 24 * 4 : t < 60 ? 4 : t < 84 ? 4 - (t - 60) / 24 * 4 : 0,
                110, steps, 0, 5);
        assertEquals(2, ev.size(), "two events");
        assertTrue(ev.get(0).deltaH() > 3 && ev.get(1).deltaH() < -3, "up then down");
    }
}
