package ips.core;

/** Immutable 2-D vector in metres (plan view, x = east, y = north). */
public record Vec2(double x, double y) {

    public static final Vec2 ZERO = new Vec2(0, 0);

    public Vec2 add(Vec2 o) { return new Vec2(x + o.x, y + o.y); }

    public Vec2 sub(Vec2 o) { return new Vec2(x - o.x, y - o.y); }

    public Vec2 scale(double s) { return new Vec2(x * s, y * s); }

    public double dot(Vec2 o) { return x * o.x + y * o.y; }

    public double cross(Vec2 o) { return x * o.y - y * o.x; }

    public double norm() { return Math.sqrt(x * x + y * y); }

    public double dist(Vec2 o) {
        double dx = x - o.x, dy = y - o.y;
        return Math.sqrt(dx * dx + dy * dy);
    }

    public Vec2 unit() {
        double n = norm();
        return n == 0 ? ZERO : new Vec2(x / n, y / n);
    }

    /** Linear interpolation: t=0 gives this, t=1 gives o. */
    public Vec2 lerp(Vec2 o, double t) { return new Vec2(x + (o.x - x) * t, y + (o.y - y) * t); }

    public static Vec2 polar(double r, double angle) {
        return new Vec2(r * StrictMath.cos(angle), r * StrictMath.sin(angle));
    }

    public double angle() { return StrictMath.atan2(y, x); }
}
