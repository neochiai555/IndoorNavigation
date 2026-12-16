package ips.building;

import static ips.testing.Assert.*;

import ips.sim.NavGrid;
import ips.testing.Test;

/** Structural sanity of the three made-up buildings. */
public class BuildingLibraryTest {
    @Test
    public void threeMultiFloorBuildings() {
        assertEquals(3, BuildingLibrary.NAMES.size(), "three buildings");
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            assertTrue(b.floorCount() >= 3, n + " has >= 3 floors");
            assertTrue(b.accessPoints().size() >= 4 * b.floorCount(), n + " has APs on every floor");
            assertTrue(!b.steel().isEmpty(), n + " has steel");
            for (int f = 0; f < b.floorCount(); f++) {
                final int ff = f;
                assertTrue(b.accessPoints().stream().anyMatch(a -> a.floor() == ff), n + " floor " + f + " has an AP");
            }
        }
    }

    @Test
    public void accessPointsAreInsideTheBuildingAndNotOnWalls() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            for (AccessPoint a : b.accessPoints()) {
                Floor f = b.floor(a.floor());
                assertTrue(f.inBounds(a.x(), a.y()), n + " AP " + a.id() + " in bounds");
                assertTrue(f.wallIndex().nearestWallDistance(a.x(), a.y(), 1) > 0.2, n + " AP " + a.id() + " not on a wall");
                assertTrue(a.heightAboveFloor() < f.height(), n + " AP below the ceiling");
            }
        }
    }

    @Test
    public void everyConnectorStopIsReachable() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            for (Connector c : b.connectors()) {
                for (Connector.Stop s : c.stops()) {
                    NavGrid g = NavGrid.forFloor(b, s.floor());
                    assertTrue(g.inLargestComponent(s.x(), s.y()), n + " " + c.id() + " stop on floor " + s.floor() + " reachable");
                }
                if (c.type() == Connector.Type.STAIRS) {
                    Connector.Stop a = c.stops().get(0), z = c.stops().get(1);
                    assertTrue(b.floor(a.floor()).canMove(a.x(), a.y(), z.x(), z.y()), n + " " + c.id() + " flight crosses no wall");
                }
            }
            for (int f = 0; f + 1 < b.floorCount(); f++) {
                final int ff = f;
                assertTrue(b.connectors().stream().anyMatch(c -> c.type() == Connector.Type.STAIRS && c.links(ff, ff + 1)),
                        n + " stairs between " + f + " and " + (f + 1));
            }
        }
    }

    @Test
    public void carParkIsMagneticallyHarsherThanTheMall() {
        double mall = moment(BuildingLibrary.get("mall")), car = moment(BuildingLibrary.get("carpark"));
        assertTrue(car > 3 * mall, "total steel moment car park " + car + " vs mall " + mall);
    }

    private static double moment(Building b) {
        double s = 0;
        for (SteelSource m : b.steel()) s += Math.sqrt(m.mx() * m.mx() + m.my() * m.my() + m.mz() * m.mz());
        return s;
    }
}
