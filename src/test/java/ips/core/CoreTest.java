package ips.core;

import static ips.testing.Assert.*;

import ips.testing.Test;

public class CoreTest {
    @Test
    public void rngIsDeterministicPerSeedAndStream() {
        Rng a = Rng.derive(42, "x"), b = Rng.derive(42, "x"), c = Rng.derive(42, "y"), d = Rng.derive(43, "x");
        boolean diffC = false, diffD = false;
        for (int i = 0; i < 1000; i++) {
            long va = a.nextLong();
            assertEquals(va, b.nextLong(), "same seed+stream must match");
            diffC |= va != c.nextLong();
            diffD |= va != d.nextLong();
        }
        assertTrue(diffC && diffD, "different stream or seed must differ");
    }

    @Test
    public void gaussianHasUnitMoments() {
        Rng r = new Rng(1);
        double[] v = new double[200_000];
        for (int i = 0; i < v.length; i++) v[i] = r.gaussian();
        // standard errors: mean 1/sqrt(n) = 0.0022, std ~ 0.0016
        assertNear(0, Stats.mean(v), 0.01, "mean");
        assertNear(1, Stats.std(v), 0.01, "std");
    }

    @Test
    public void uniformAndNextIntStayInRange() {
        Rng r = new Rng(5);
        int[] hist = new int[7];
        for (int i = 0; i < 70_000; i++) {
            double u = r.nextDouble();
            assertTrue(u >= 0 && u < 1, "nextDouble range");
            hist[r.nextInt(7)]++;
        }
        for (int h : hist) assertNear(10_000, h, 400, "nextInt roughly uniform");
    }

    @Test
    public void anglesWrap() {
        assertNear(Math.PI, Angles.wrap(Math.PI), 1e-15, "pi stays");
        assertNear(-Math.PI + 0.1, Angles.wrap(Math.PI + 0.1), 1e-12, "wrap above");
        assertNear(0.5, Angles.wrap(0.5 + 6 * Math.PI), 1e-12, "multiple turns");
        assertNear(-0.2, Angles.diff(0.1, 0.3), 1e-12, "diff");
        assertNear(0.2, Angles.diff(-Math.PI + 0.1, Math.PI - 0.1), 1e-12, "diff across the cut");
    }

    @Test
    public void quaternionEulerRoundTripAndRotation() {
        Quat q = Quat.fromEuler(0.1, -0.3, 2.0);
        assertNear(0.1, q.roll(), 1e-12, "roll");
        assertNear(-0.3, q.pitch(), 1e-12, "pitch");
        assertNear(2.0, q.yaw(), 1e-12, "yaw");
        // body x axis of a pure yaw rotation points along the yaw angle
        double[] v = Quat.fromEuler(0, 0, Math.PI / 2).rotate(new double[] {1, 0, 0});
        assertNear(0, v[0], 1e-12, "x");
        assertNear(1, v[1], 1e-12, "y");
        double[] back = q.rotateInverse(q.rotate(new double[] {0.3, -1.2, 4}));
        assertNear(-1.2, back[1], 1e-12, "inverse rotation");
        // rotation vector round trip
        double[] rv = Quat.fromRotationVector(0.2, -0.1, 0.05).toRotationVector();
        assertNear(-0.1, rv[1], 1e-12, "rotation vector");
        assertNear(2.0, q.forwardHeading(), 0.05, "forward heading close to yaw for small tilt");
    }

    @Test
    public void percentilesInterpolate() {
        double[] v = {5, 1, 3, 2, 4};
        assertNear(3, Stats.median(v), 0, "median");
        assertNear(1.4, Stats.percentile(v, 10), 1e-12, "p10");
        assertNear(5, Stats.percentile(v, 100), 0, "p100");
    }

    @Test
    public void atmosphereMatchesStandardTable() {
        assertNear(1013.25, Atmosphere.pressureAt(0, 1013.25), 1e-9, "sea level");
        assertNear(898.75, Atmosphere.pressureAt(1000, 1013.25), 0.05, "1000 m");
        assertNear(795.0, Atmosphere.pressureAt(2000, 1013.25), 0.1, "2000 m");
        assertNear(57.0, Atmosphere.altitudeOf(Atmosphere.pressureAt(57.0, 1000), 1000), 1e-9, "inverse");
    }

    @Test
    public void digestDependsOnEveryBit() {
        String a = new Digest().add(1.0).add(2).hex();
        String b = new Digest().add(1.0).add(2).hex();
        String c = new Digest().add(Math.nextUp(1.0)).add(2).hex();
        assertEquals(a, b, "same input");
        assertFalse(a.equals(c), "one ulp must change the digest");
    }
}
