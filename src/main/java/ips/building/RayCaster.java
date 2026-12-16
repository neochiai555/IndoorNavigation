package ips.building;

/**
 * Casts a straight 3-D ray between two points of a building and accumulates the Wi-Fi attenuation
 * of every wall and floor slab it passes through.
 *
 * <p>The ray is split by storey: for each floor between the two end floors the ray is clipped to
 * that floor's height band and the clipped plan-view segment is intersected with that floor's
 * walls. Every slab between the two end floors adds its slab loss.
 */
public final class RayCaster {
    private RayCaster() {}

    public record Result(double lossDb, int walls, int slabs, double distance3d) {}

    public static Result cast(Building b, int fa, double xa, double ya, double za,
                              int fr, double xr, double yr, double zr) {
        int lo = Math.min(fa, fr), hi = Math.max(fa, fr);
        double loss = 0;
        int walls = 0;
        double dz = zr - za;
        for (int k = lo; k <= hi; k++) {
            double t0, t1;
            if (lo == hi || Math.abs(dz) < 1e-12) {
                t0 = 0;
                t1 = 1;
            } else {
                Floor f = b.floor(k);
                double bandLo = k == lo ? Double.NEGATIVE_INFINITY : f.elevation();
                double bandHi = k == hi ? Double.POSITIVE_INFINITY : f.elevation() + f.height();
                double ta = (bandLo - za) / dz, tb = (bandHi - za) / dz;
                t0 = Math.max(0, Math.min(ta, tb));
                t1 = Math.min(1, Math.max(ta, tb));
                if (t1 <= t0) continue;
            }
            double sx = xa + (xr - xa) * t0, sy = ya + (yr - ya) * t0;
            double ex = xa + (xr - xa) * t1, ey = ya + (yr - ya) * t1;
            for (Wall w : b.floor(k).wallIndex().walls()) {
                if (Geometry.crosses(w, sx, sy, ex, ey)) {
                    loss += w.material().wifiDb();
                    walls++;
                }
            }
        }
        int slabs = 0;
        for (int k = lo + 1; k <= hi; k++) {
            loss += b.floor(k).slabDb();
            slabs++;
        }
        double dx = xr - xa, dy = yr - ya;
        return new Result(loss, walls, slabs, Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    /** Ray from an access point to a phone held at {@link Building#PHONE_HEIGHT} on floor fr. */
    public static Result castFromAp(Building b, AccessPoint ap, int fr, double xr, double yr) {
        return cast(b, ap.floor(), ap.x(), ap.y(), b.absZ(ap.floor(), ap.heightAboveFloor()),
                fr, xr, yr, b.absZ(fr, Building.PHONE_HEIGHT));
    }
}
