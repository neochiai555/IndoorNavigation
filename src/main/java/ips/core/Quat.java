package ips.core;

/**
 * Unit quaternion (w, x, y, z) representing the rotation body -> world.
 *
 * <p>Euler convention: ZYX (yaw about world z, then pitch about y, then roll about x), i.e.
 * {@code R = Rz(yaw) * Ry(pitch) * Rx(roll)}.
 */
public record Quat(double w, double x, double y, double z) {

    public static final Quat IDENTITY = new Quat(1, 0, 0, 0);

    public static Quat fromEuler(double roll, double pitch, double yaw) {
        double cr = StrictMath.cos(roll / 2), sr = StrictMath.sin(roll / 2);
        double cp = StrictMath.cos(pitch / 2), sp = StrictMath.sin(pitch / 2);
        double cy = StrictMath.cos(yaw / 2), sy = StrictMath.sin(yaw / 2);
        return new Quat(
                cr * cp * cy + sr * sp * sy,
                sr * cp * cy - cr * sp * sy,
                cr * sp * cy + sr * cp * sy,
                cr * cp * sy - sr * sp * cy);
    }

    /** Rotation of {@code angle} radians about the (not necessarily unit) axis (ax, ay, az). */
    public static Quat fromAxisAngle(double ax, double ay, double az, double angle) {
        double n = Math.sqrt(ax * ax + ay * ay + az * az);
        if (n == 0 || angle == 0) return IDENTITY;
        double s = StrictMath.sin(angle / 2) / n;
        return new Quat(StrictMath.cos(angle / 2), ax * s, ay * s, az * s);
    }

    /** Quaternion for a rotation vector (axis * angle). */
    public static Quat fromRotationVector(double rx, double ry, double rz) {
        double a = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (a < 1e-12) return new Quat(1, rx / 2, ry / 2, rz / 2).normalize();
        return fromAxisAngle(rx, ry, rz, a);
    }

    public Quat mul(Quat o) {
        return new Quat(
                w * o.w - x * o.x - y * o.y - z * o.z,
                w * o.x + x * o.w + y * o.z - z * o.y,
                w * o.y - x * o.z + y * o.w + z * o.x,
                w * o.z + x * o.y - y * o.x + z * o.w);
    }

    public Quat conj() { return new Quat(w, -x, -y, -z); }

    public Quat normalize() {
        double n = Math.sqrt(w * w + x * x + y * y + z * z);
        return new Quat(w / n, x / n, y / n, z / n);
    }

    /** Rotates vector v (body) into world: q v q*. Result written into out (may alias v). */
    public void rotate(double[] v, double[] out) {
        double vx = v[0], vy = v[1], vz = v[2];
        // t = 2 * cross(q.xyz, v)
        double tx = 2 * (y * vz - z * vy);
        double ty = 2 * (z * vx - x * vz);
        double tz = 2 * (x * vy - y * vx);
        out[0] = vx + w * tx + (y * tz - z * ty);
        out[1] = vy + w * ty + (z * tx - x * tz);
        out[2] = vz + w * tz + (x * ty - y * tx);
    }

    /** Rotates world vector into body frame (inverse rotation). */
    public void rotateInverse(double[] v, double[] out) { conj().rotate(v, out); }

    public double[] rotate(double[] v) {
        double[] o = new double[3];
        rotate(v, o);
        return o;
    }

    public double[] rotateInverse(double[] v) {
        double[] o = new double[3];
        rotateInverse(v, o);
        return o;
    }

    public double roll() {
        return StrictMath.atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y));
    }

    public double pitch() {
        double s = 2 * (w * y - z * x);
        return StrictMath.asin(Math.max(-1, Math.min(1, s)));
    }

    public double yaw() {
        return StrictMath.atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z));
    }

    /** Heading of the body x axis projected on the horizontal plane. */
    public double forwardHeading() {
        // body x axis in world = first column of R
        double fx = 1 - 2 * (y * y + z * z);
        double fy = 2 * (x * y + w * z);
        return StrictMath.atan2(fy, fx);
    }

    /** Rotation vector (axis*angle) of this quaternion, choosing the short path. */
    public double[] toRotationVector() {
        Quat q = w < 0 ? new Quat(-w, -x, -y, -z) : this;
        double s = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        if (s < 1e-12) return new double[] {2 * q.x, 2 * q.y, 2 * q.z};
        double angle = 2 * StrictMath.atan2(s, q.w);
        return new double[] {q.x / s * angle, q.y / s * angle, q.z / s * angle};
    }
}
