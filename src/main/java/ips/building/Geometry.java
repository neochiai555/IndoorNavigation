package ips.building;

/** Plan-view geometric predicates. */
public final class Geometry {
    private Geometry() {}

    /**
     * True if segment AB properly crosses segment CD (each segment's endpoints lie strictly on
     * opposite sides of the other's supporting line). Touching and collinear overlap do not count;
     * with continuous random motion these cases have probability zero.
     */
    public static boolean segmentsCross(double ax, double ay, double bx, double by,
                                        double cx, double cy, double dx, double dy) {
        double rx = bx - ax, ry = by - ay;
        double d1 = rx * (cy - ay) - ry * (cx - ax);
        double d2 = rx * (dy - ay) - ry * (dx - ax);
        if ((d1 > 0 && d2 > 0) || (d1 < 0 && d2 < 0) || d1 == 0 || d2 == 0) return false;
        double sx = dx - cx, sy = dy - cy;
        double d3 = sx * (ay - cy) - sy * (ax - cx);
        double d4 = sx * (by - cy) - sy * (bx - cx);
        return (d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0);
    }

    public static boolean crosses(Wall w, double ax, double ay, double bx, double by) {
        return segmentsCross(ax, ay, bx, by, w.x1(), w.y1(), w.x2(), w.y2());
    }

    public static double pointSegmentDistance(double px, double py, double ax, double ay, double bx, double by) {
        double vx = bx - ax, vy = by - ay;
        double len2 = vx * vx + vy * vy;
        double t = len2 == 0 ? 0 : ((px - ax) * vx + (py - ay) * vy) / len2;
        t = Math.max(0, Math.min(1, t));
        double cx = ax + t * vx - px, cy = ay + t * vy - py;
        return Math.sqrt(cx * cx + cy * cy);
    }
}
