package ips.sim;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.core.Angles;
import ips.core.Rng;
import ips.testing.Test;

/** Ground-truth walker: geometry, gait and floor-transition consistency. */
public class WalkerTest {
    private static final int SEEDS = 12;

    @Test
    public void truePathNeverCrossesAWall() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            for (long s = 1; s <= SEEDS; s++) {
                TruePath tp = Scenario.create(b, s).truth();
                for (int i = 1; i < tp.size(); i++) {
                    if (tp.floor()[i] != tp.floor()[i - 1]) continue;
                    assertTrue(b.floor(tp.floor()[i]).canMove(tp.x()[i - 1], tp.y()[i - 1], tp.x()[i], tp.y()[i]),
                            n + " seed " + s + " crosses a wall at t=" + tp.t()[i]);
                }
            }
        }
    }

    @Test
    public void stepsMatchDistanceOverStepLength() {
        Building b = BuildingLibrary.get("hospital");
        for (long s = 1; s <= SEEDS; s++) {
            Scenario sc = Scenario.create(b, s);
            TruePath tp = sc.truth();
            double stairDist = 0;
            int stairSteps = 0;
            for (Itinerary.Motion m : sc.itinerary().motions()) {
                if (m instanceof Itinerary.Stairs st) {
                    stairDist += st.from().dist(st.to());
                    stairSteps += st.steps();
                }
            }
            double expected = (tp.pathLength() - stairDist) / sc.profile().stepLength() + stairSteps;
            // phase starts at a random fraction of a step for every motion: allow 1 step per motion
            assertNear(expected, tp.stepTimes().size(), sc.itinerary().motions().size() + 2, "seed " + s + " step count");
        }
    }

    @Test
    public void speedAndTurnRateArePlausible() {
        Building b = BuildingLibrary.get("mall");
        for (long s = 1; s <= SEEDS; s++) {
            Scenario sc = Scenario.create(b, s);
            TruePath tp = sc.truth();
            double vmax = sc.profile().walkSpeed();
            for (int i = 1; i < tp.size(); i++) {
                double v = Math.hypot(tp.x()[i] - tp.x()[i - 1], tp.y()[i] - tp.y()[i - 1]) / tp.dt();
                assertTrue(v <= vmax + 1e-6, "seed " + s + " speed " + v + " > " + vmax);
                double turn = Math.abs(Angles.diff(tp.walkHeading()[i], tp.walkHeading()[i - 1])) / tp.dt();
                assertTrue(turn < 12, "seed " + s + " heading rate " + turn + " rad/s at t=" + tp.t()[i]);
            }
        }
    }

    @Test
    public void walksStartStandingStillForCalibration() {
        for (String n : BuildingLibrary.NAMES) {
            TruePath tp = Scenario.create(BuildingLibrary.get(n), 7).truth();
            for (int i = 1; i < 150; i++) {
                assertNear(tp.x()[0], tp.x()[i], 0, n + " still x during first 3 s");
                assertNear(tp.y()[0], tp.y()[i], 0, n + " still y during first 3 s");
            }
        }
    }

    @Test
    public void floorTransitionsAgreeWithAltitude() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            int total = 0;
            for (long s = 1; s <= SEEDS; s++) {
                TruePath tp = Scenario.create(b, s).truth();
                for (TruePath.Transition tr : tp.transitions()) {
                    total++;
                    int i0 = tp.indexAt(tr.tStart()), i1 = tp.indexAt(tr.tEnd());
                    assertEquals(tr.fromFloor(), tp.levelFloor()[i0], n + " level at transition start");
                    assertEquals(tr.toFloor(), tp.levelFloor()[i1], n + " level at transition end");
                    assertNear(b.absZ(tr.toFloor(), Building.PHONE_HEIGHT), tp.zBase()[i1], 1e-9, n + " arrives at phone height");
                }
                // between transitions the base altitude is constant
                for (int i = 1; i < tp.size(); i++) {
                    if (tp.zBase()[i] != tp.zBase()[i - 1]) {
                        boolean inside = false;
                        for (TruePath.Transition tr : tp.transitions()) inside |= tp.t()[i] >= tr.tStart() - 1e-9 && tp.t()[i] <= tr.tEnd() + 1e-9;
                        assertTrue(inside, n + " seed " + s + " altitude changes outside a transition at " + tp.t()[i]);
                    }
                }
            }
            assertTrue(total >= SEEDS / 2, n + " walks include floor changes (" + total + ")");
        }
    }

    @Test
    public void bothStairsAndElevatorsAreUsed() {
        int stairs = 0, lifts = 0;
        for (String n : BuildingLibrary.NAMES) {
            for (long s = 1; s <= SEEDS; s++) {
                for (TruePath.Transition tr : Scenario.create(BuildingLibrary.get(n), s).truth().transitions()) {
                    if (tr.type().equals("STAIRS")) stairs++;
                    else lifts++;
                }
            }
        }
        assertTrue(stairs > 10 && lifts > 10, "stairs " + stairs + ", elevators " + lifts);
    }

    @Test
    public void routePlannerAvoidsWalls() {
        Building b = BuildingLibrary.get("hospital");
        Rng r = new Rng(9);
        for (int f = 0; f < b.floorCount(); f++) {
            NavGrid g = NavGrid.forFloor(b, f);
            for (int k = 0; k < 20; k++) {
                var a = g.randomMainPoint(r);
                var z = g.randomMainPoint(r);
                var path = RoutePlanner.plan(g, a, z);
                assertTrue(path != null, "reachable");
                for (int i = 1; i < path.size(); i++) {
                    assertTrue(b.floor(f).canMove(path.get(i - 1).x(), path.get(i - 1).y(), path.get(i).x(), path.get(i).y()), "segment crosses a wall");
                }
                assertTrue(RoutePlanner.length(path) >= a.dist(z) - 1e-9, "no shorter than straight line");
            }
        }
    }
}
