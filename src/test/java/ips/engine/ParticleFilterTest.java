package ips.engine;

import static ips.testing.Assert.*;

import ips.building.AccessPoint;
import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.building.Material;
import ips.building.PlanBuilder;
import ips.building.RadioPropagation;
import ips.core.Rng;
import ips.testing.Test;
import ips.trace.WifiScan;
import java.util.ArrayList;
import java.util.List;

public class ParticleFilterTest {
    private static Building twoRooms() {
        PlanBuilder p = new PlanBuilder("tworooms");
        Material m = p.material("wall", 10);
        p.floor("G", 0, 3, 15, 0, 0, 10, 10);
        p.wall(0, 5, 0, 5, 10, m); // no door
        p.ap("A", 0, 2, 2, 2.5, -40);
        p.ap("B", 0, 8, 8, 2.5, -40);
        return p.build();
    }

    @Test
    public void particlesNeverPassThroughAWall() {
        Building b = twoRooms();
        EngineConfig cfg = EngineConfig.defaults().withParticles(500);
        ParticleFilter pf = new ParticleFilter(b, cfg, RadioMap.of(b), new Rng(1));
        pf.placeAll(0, 2.5, 5, 0);
        Rng r = new Rng(2);
        for (int k = 0; k < 400; k++) {
            double heading = r.chance(0.55) ? 0 : Math.PI; // drift east, towards the wall
            int before = pf.impasses();
            pf.predict(0.7, heading + 0.3 * r.gaussian(), false);
            if (pf.impasses() > before) {
                // every hypothesis hit the wall: the documented fallback moves freely; restart the cloud
                pf.placeAll(0, 2.5, 5, 0);
                continue;
            }
            for (int i = 0; i < pf.size(); i++) assertTrue(pf.x[i] < 5, "particle " + i + " crossed the wall at step " + k);
        }
        assertLess(pf.impasses(), 20, "impasses are rare");
    }

    private static WifiScan exactScan(Building b, int f, double x, double y) {
        List<Integer> idx = new ArrayList<>(), rs = new ArrayList<>();
        for (int a = 0; a < b.accessPoints().size(); a++) {
            AccessPoint ap = b.accessPoints().get(a);
            int r = (int) Math.round(RadioPropagation.nominalRssi(b, ap, f, x, y));
            if (r >= RadioPropagation.SENSITIVITY_DBM) {
                idx.add(a);
                rs.add(r);
            }
        }
        return new WifiScan(0, idx.stream().mapToInt(Integer::intValue).toArray(), rs.stream().mapToInt(Integer::intValue).toArray());
    }

    @Test
    public void globalInitialisationFindsFloorAndPositionFromOneScan() {
        Building b = BuildingLibrary.get("hospital");
        double[][] spots = {{50, 30, 2}, {20, 9.5, 0}, {85, 50, 3}, {9.5, 15, 1}};
        for (double[] s : spots) {
            ParticleFilter pf = new ParticleFilter(b, EngineConfig.defaults(), RadioMap.of(b), new Rng(3));
            pf.initialize(exactScan(b, (int) s[2], s[0], s[1]), Double.NaN);
            Estimate e = pf.estimate(0, 0);
            assertEquals((int) s[2], e.floor(), "floor at " + java.util.Arrays.toString(s));
            assertLess(Math.hypot(e.x() - s[0], e.y() - s[1]), 3.0, "position error at " + java.util.Arrays.toString(s));
        }
    }

    @Test
    public void likelihoodPeaksAtTheTruePosition() {
        Building b = BuildingLibrary.get("mall");
        ParticleFilter pf = new ParticleFilter(b, EngineConfig.defaults(), RadioMap.of(b), new Rng(4));
        WifiScan scan = exactScan(b, 1, 40, 40);
        boolean[] heard = new boolean[b.accessPoints().size()];
        for (int a : scan.apIndex()) heard[a] = true;
        double at = pf.logLikelihood(scan, heard, 1, 40, 40);
        assertTrue(at > pf.logLikelihood(scan, heard, 1, 55, 40), "beats 15 m east");
        assertTrue(at > pf.logLikelihood(scan, heard, 0, 40, 40), "beats the floor below");
        assertTrue(at > pf.logLikelihood(scan, heard, 2, 40, 40), "beats the floor above");
    }

    @Test
    public void floorChangeMovesParticlesThroughTheNearestConnector() {
        Building b = BuildingLibrary.get("mall");
        ParticleFilter pf = new ParticleFilter(b, EngineConfig.defaults(), RadioMap.of(b), new Rng(5));
        pf.placeAll(0, 27, 34, 0); // at the top end of stair flight SW01 (18,34)->(28,34), still on floor 0
        pf.floorChange(pf.targetFloor(0, 5.0), FloorChangeDetector.Mode.STAIRS);
        Estimate e = pf.estimate(0, 0);
        assertEquals(1, e.floor(), "moved up one floor");
        assertLess(Math.hypot(e.x() - 27, e.y() - 34), 1.0, "kept its position near the stairs");
        // far from every connector: relocated to an exit on the new floor
        pf.placeAll(1, 110, 70, 0);
        pf.floorChange(pf.targetFloor(1, -5.0), FloorChangeDetector.Mode.ELEVATOR);
        Estimate e2 = pf.estimate(0, 0);
        assertEquals(0, e2.floor(), "moved down");
        assertLess(Math.hypot(e2.x() - 60, e2.y() - 40), 3.0, "relocated to the elevator");
    }

    @Test
    public void targetFloorMatchesElevationDifference() {
        Building b = BuildingLibrary.get("carpark");
        ParticleFilter pf = new ParticleFilter(b, EngineConfig.defaults().withParticles(10), RadioMap.of(b), new Rng(6));
        assertEquals(3, pf.targetFloor(1, 6.3), "two levels up");
        assertEquals(0, pf.targetFloor(2, -6.6), "two levels down");
        assertEquals(3, pf.targetFloor(3, 3.2), "cannot go above the top");
    }
}
