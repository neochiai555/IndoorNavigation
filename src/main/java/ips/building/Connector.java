package ips.building;

import java.util.List;

/**
 * Vertical connection between floors.
 *
 * <p>STAIRS: exactly two stops on consecutive floors; the plan-view straight segment between the
 * bottom stop and the top stop is the flight. ELEVATOR: two or more stops at the same x/y.
 */
public record Connector(String id, Type type, List<Stop> stops) {

    public enum Type { STAIRS, ELEVATOR }

    public record Stop(int floor, double x, double y) {}

    public Connector {
        stops = List.copyOf(stops);
        if (type == Type.STAIRS) {
            if (stops.size() != 2) throw new IllegalArgumentException("stairs " + id + " need 2 stops");
            if (Math.abs(stops.get(0).floor() - stops.get(1).floor()) != 1) {
                throw new IllegalArgumentException("stairs " + id + " must join consecutive floors");
            }
        } else if (stops.size() < 2) {
            throw new IllegalArgumentException("elevator " + id + " needs >= 2 stops");
        }
    }

    public Stop stopOn(int floor) {
        for (Stop s : stops) if (s.floor() == floor) return s;
        return null;
    }

    public boolean serves(int floor) { return stopOn(floor) != null; }

    public boolean links(int a, int b) { return a != b && serves(a) && serves(b); }

    /** Distance in plan view from (x, y) to this connector's footprint (flight segment or shaft point). */
    public double footprintDistance(double x, double y) {
        Stop a = stops.get(0), b = stops.get(stops.size() - 1);
        if (type == Type.ELEVATOR) return StrictMath.hypot(x - a.x(), y - a.y());
        return Geometry.pointSegmentDistance(x, y, a.x(), a.y(), b.x(), b.y());
    }
}
