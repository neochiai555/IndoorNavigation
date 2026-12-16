package ips.building;

import static ips.testing.Assert.*;

import ips.core.Rng;
import ips.testing.Test;
import java.util.ArrayList;
import java.util.List;

public class GeometryTest {
    @Test
    public void properCrossings() {
        assertTrue(Geometry.segmentsCross(0, 0, 2, 2, 0, 2, 2, 0), "X crossing");
        assertFalse(Geometry.segmentsCross(0, 0, 1, 1, 2, 2, 3, 3), "collinear disjoint");
        assertFalse(Geometry.segmentsCross(0, 0, 1, 0, 0, 1, 1, 1), "parallel");
        assertFalse(Geometry.segmentsCross(0, 0, 1, 0, 2, -1, 2, 1), "no reach");
        assertFalse(Geometry.segmentsCross(0, 0, 1, 0, 1, -1, 1, 1), "touching endpoint does not count");
    }

    @Test
    public void pointSegmentDistance() {
        assertNear(1, Geometry.pointSegmentDistance(0, 1, -1, 0, 1, 0), 1e-12, "perpendicular");
        assertNear(Math.sqrt(2), Geometry.pointSegmentDistance(2, 1, 0, 0, 1, 0), 1e-12, "beyond the end");
    }

    @Test
    public void wallIndexAgreesWithBruteForce() {
        Rng r = new Rng(3);
        Material m = new Material("m", 1);
        List<Wall> walls = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            double x = r.uniform(0, 60), y = r.uniform(0, 40);
            walls.add(new Wall(0, x, y, x + r.uniform(-8, 8), y + r.uniform(-8, 8), m));
        }
        WallIndex idx = new WallIndex(walls, 0, 0, 60, 40);
        for (int k = 0; k < 20_000; k++) {
            double ax = r.uniform(0, 60), ay = r.uniform(0, 40);
            double len = k % 10 == 0 ? 30 : 1.5;
            double bx = ax + r.uniform(-len, len), by = ay + r.uniform(-len, len);
            boolean brute = false;
            for (Wall w : walls) brute |= Geometry.crosses(w, ax, ay, bx, by);
            assertEquals(brute, idx.crossesAny(ax, ay, bx, by), "index vs brute force at query " + k);
        }
    }
}
