package ips.core;

/** Angle helpers (radians). */
public final class Angles {
    private Angles() {}

    public static final double DEG = Math.PI / 180.0;

    /** Wraps an angle to (-pi, pi]. */
    public static double wrap(double a) {
        if (a > -Math.PI && a <= Math.PI) return a;
        double r = a % (2 * Math.PI);
        if (r <= -Math.PI) r += 2 * Math.PI;
        else if (r > Math.PI) r -= 2 * Math.PI;
        return r;
    }

    /** Smallest signed difference a - b, wrapped to (-pi, pi]. */
    public static double diff(double a, double b) { return wrap(a - b); }

    public static double toDeg(double rad) { return rad / DEG; }

    public static double toRad(double deg) { return deg * DEG; }
}
