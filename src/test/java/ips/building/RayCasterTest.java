package ips.building;

import static ips.testing.Assert.*;

import ips.eval.ModelChecks;
import ips.testing.Test;

/** Ray casting against hand-computed wall and slab counts. */
public class RayCasterTest {
    private final Building ref = ModelChecks.referenceBuilding();
    private final AccessPoint ap = ref.accessPoints().get(0); // (10, 10) floor 0, wall at x = 20

    @Test
    public void sameSideHasNoLoss() {
        RayCaster.Result r = RayCaster.castFromAp(ref, ap, 0, 15, 3);
        assertEquals(0, r.walls(), "walls");
        assertEquals(0, r.slabs(), "slabs");
        assertNear(Math.hypot(5, 7), r.distance3d(), 1e-12, "distance");
    }

    @Test
    public void oneWallOneCrossing() {
        RayCaster.Result r = RayCaster.castFromAp(ref, ap, 0, 35, 18);
        assertEquals(1, r.walls(), "walls");
        assertNear(12, r.lossDb(), 1e-12, "loss");
    }

    @Test
    public void rayToUpperFloorBehindWallCountsWallOnTheRightStorey() {
        // AP at z = 1.2 (floor 0), receiver at z = 5.2 (floor 1), wall at x = 20.
        // The ray reaches z = 4 (slab) at t = 2.8/4 = 0.7 -> x = 10 + 0.7*20 = 24 > 20:
        // the wall is crossed on floor 0, then the slab.
        RayCaster.Result r = RayCaster.castFromAp(ref, ap, 1, 30, 10);
        assertEquals(1, r.walls(), "one wall (on floor 0)");
        assertEquals(1, r.slabs(), "one slab");
        assertNear(27, r.lossDb(), 1e-12, "12 + 15 dB");
        // Receiver at x = 14: slab crossed at x = 12.8, no wall anywhere.
        RayCaster.Result r2 = RayCaster.castFromAp(ref, ap, 1, 14, 10);
        assertEquals(0, r2.walls(), "no wall");
        assertNear(15, r2.lossDb(), 1e-12, "slab only");
    }

    @Test
    public void lossIsSymmetric() {
        RayCaster.Result a = RayCaster.cast(ref, 0, 5, 5, 1.2, 1, 35, 15, 6.0);
        RayCaster.Result b = RayCaster.cast(ref, 1, 35, 15, 6.0, 0, 5, 5, 1.2);
        assertNear(a.lossDb(), b.lossDb(), 1e-12, "reciprocity");
    }

    @Test
    public void nominalRssiFollowsLogDistance() {
        double r1 = RadioPropagation.nominalRssi(ref, ap, 0, 11, 10); // 1 m
        double r10 = RadioPropagation.nominalRssi(ref, ap, 0, 10, 0.0 + 0); // 10 m
        assertNear(-40, r1, 1e-12, "1 m reference");
        assertNear(-60, r10, 1e-12, "10 m, n = 2");
    }
}
