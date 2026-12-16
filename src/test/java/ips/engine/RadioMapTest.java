package ips.engine;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.building.RadioPropagation;
import ips.core.Rng;
import ips.testing.Test;

public class RadioMapTest {
    @Test
    public void latticeNodesEqualTheNominalModel() {
        Building b = BuildingLibrary.get("hospital");
        RadioMap m = RadioMap.of(b);
        Rng r = new Rng(1);
        for (int k = 0; k < 300; k++) {
            int a = r.nextInt(b.accessPoints().size()), f = r.nextInt(b.floorCount());
            int i = r.nextInt(101), j = r.nextInt(61);
            double expected = Math.max(RadioMap.FLOOR_DBM, RadioPropagation.nominalRssi(b, b.accessPoints().get(a), f, i, j));
            assertNear(expected, m.node(a, f, i, j), 1e-4, "node value");
            assertNear(m.node(a, f, i, j), m.predict(a, f, i, j), 1e-4, "predict at a node");
        }
    }

    @Test
    public void bilinearBetweenNodes() {
        Building b = BuildingLibrary.get("mall");
        RadioMap m = RadioMap.of(b);
        double mid = m.predict(0, 0, 30.5, 40.5);
        double avg = (m.node(0, 0, 30, 40) + m.node(0, 0, 31, 40) + m.node(0, 0, 30, 41) + m.node(0, 0, 31, 41)) / 4;
        assertNear(avg, mid, 1e-4, "cell centre = average of corners");
    }
}
