package ips.sim;

import ips.building.Building;
import ips.building.Connector;
import ips.core.Rng;
import ips.core.Vec2;
import java.util.ArrayList;
import java.util.List;

/** Ordered list of motion primitives that a walker executes. */
public record Itinerary(int startFloor, Vec2 start, List<Motion> motions) {

    public sealed interface Motion permits Walk, Stairs, Ride, Pause {}

    /** Walk along a planned polyline on one floor, starting and ending at rest. */
    public record Walk(int floor, List<Vec2> path) implements Motion {}

    /** Walk a straight stair flight from one floor to the adjacent one. */
    public record Stairs(String connectorId, int fromFloor, Vec2 from, int toFloor, Vec2 to, int steps) implements Motion {}

    /** Ride an elevator (standing still) between floors. */
    public record Ride(String connectorId, int fromFloor, int toFloor, Vec2 at) implements Motion {}

    /** Stand still. */
    public record Pause(double seconds) implements Motion {}

    /** Riser height used to derive the number of stair steps. */
    public static final double RISER = 0.17;

    /**
     * Random multi-leg itinerary: initial standstill, 4-6 legs, some of which change floor via
     * stairs or elevator, short pauses, final standstill.
     */
    public static Itinerary random(Building b, Rng rng) {
        int floor = rng.nextInt(b.floorCount());
        NavGrid g0 = NavGrid.forFloor(b, floor);
        Vec2 pos = g0.randomMainPoint(rng);
        Vec2 start = pos;
        int startFloor = floor;
        List<Motion> m = new ArrayList<>();
        m.add(new Pause(rng.uniform(3.0, 4.0)));
        int legs = 4 + rng.nextInt(3);
        for (int leg = 0; leg < legs; leg++) {
            if (b.floorCount() > 1 && rng.chance(0.45)) {
                int target;
                if (rng.chance(0.7)) {
                    target = floor == 0 ? 1 : floor == b.floorCount() - 1 ? floor - 1 : (rng.chance(0.5) ? floor + 1 : floor - 1);
                } else {
                    do {
                        target = rng.nextInt(b.floorCount());
                    } while (target == floor);
                }
                Connector elevator = nearest(b, Connector.Type.ELEVATOR, floor, target, pos);
                boolean useElevator;
                if (Math.abs(target - floor) == 1) useElevator = elevator != null && rng.chance(0.4);
                else useElevator = elevator != null && rng.chance(0.7);
                if (useElevator) {
                    Connector.Stop st = elevator.stopOn(floor);
                    Vec2 at = new Vec2(st.x(), st.y());
                    List<Vec2> path = RoutePlanner.plan(NavGrid.forFloor(b, floor), pos, at);
                    if (path == null) throw new IllegalStateException("elevator " + elevator.id() + " unreachable");
                    m.add(new Walk(floor, path));
                    m.add(new Pause(rng.uniform(2.0, 6.0)));
                    m.add(new Ride(elevator.id(), floor, target, at));
                    m.add(new Pause(rng.uniform(1.0, 2.0)));
                    pos = at;
                    floor = target;
                } else {
                    int dir = target > floor ? 1 : -1;
                    while (floor != target) {
                        Connector s = nearest(b, Connector.Type.STAIRS, floor, floor + dir, pos);
                        if (s == null) throw new IllegalStateException("no stairs " + floor + "->" + (floor + dir));
                        Connector.Stop a = s.stopOn(floor), z = s.stopOn(floor + dir);
                        Vec2 entry = new Vec2(a.x(), a.y()), exit = new Vec2(z.x(), z.y());
                        List<Vec2> path = RoutePlanner.plan(NavGrid.forFloor(b, floor), pos, entry);
                        if (path == null) throw new IllegalStateException("stairs " + s.id() + " unreachable");
                        m.add(new Walk(floor, path));
                        double rise = Math.abs(b.floor(floor + dir).elevation() - b.floor(floor).elevation());
                        m.add(new Stairs(s.id(), floor, entry, floor + dir, exit, (int) Math.round(rise / RISER)));
                        pos = exit;
                        floor += dir;
                    }
                }
            }
            // walk to a random goal on the current floor
            NavGrid g = NavGrid.forFloor(b, floor);
            List<Vec2> path = null;
            for (int tries = 0; tries < 50 && path == null; tries++) {
                Vec2 goal = g.randomMainPoint(rng);
                if (goal.dist(pos) < 12) continue;
                path = RoutePlanner.plan(g, pos, goal);
            }
            if (path == null) throw new IllegalStateException("no reachable goal on floor " + floor);
            m.add(new Walk(floor, path));
            pos = path.get(path.size() - 1);
            if (rng.chance(0.5)) m.add(new Pause(rng.uniform(1.0, 4.0)));
        }
        m.add(new Pause(1.5));
        return new Itinerary(startFloor, start, m);
    }

    private static Connector nearest(Building b, Connector.Type type, int from, int to, Vec2 pos) {
        Connector best = null;
        double bd = Double.MAX_VALUE;
        for (Connector c : b.connectors()) {
            if (c.type() != type || !c.links(from, to)) continue;
            Connector.Stop s = c.stopOn(from);
            double d = StrictMath.hypot(s.x() - pos.x(), s.y() - pos.y());
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }
}
