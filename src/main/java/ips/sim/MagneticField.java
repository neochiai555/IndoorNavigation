package ips.sim;

import ips.building.Building;
import ips.building.SteelSource;

/**
 * True magnetic flux density inside a building: geomagnetic field plus point dipoles for steel.
 *
 * <p>{@code B(r) = mu0/(4 pi) * (3 (m . r^) r^ - m) / |r|^3}; with mu0/(4 pi) = 1e-7 T m/A and the
 * result in microtesla this is {@code 0.1 * (...) } for m in A m^2 and r in metres.
 */
public final class MagneticField {
    /** mu0 / (4 pi) expressed so that B comes out in microtesla. */
    public static final double K_UT = 0.1;
    private static final double MIN_R = 0.3;
    private static final double NEGLIGIBLE_UT = 0.02;

    private final double ex, ey, ez;
    private final double[] sx, sy, sz, mx, my, mz, cutoff2;

    public MagneticField(Building b) {
        ex = 0;
        ey = b.geomagHorizontal();
        ez = -b.geomagVertical();
        int n = b.steel().size();
        sx = new double[n];
        sy = new double[n];
        sz = new double[n];
        mx = new double[n];
        my = new double[n];
        mz = new double[n];
        cutoff2 = new double[n];
        for (int i = 0; i < n; i++) {
            SteelSource s = b.steel().get(i);
            sx[i] = s.x();
            sy[i] = s.y();
            sz[i] = b.absZ(s.floor(), s.heightAboveFloor());
            mx[i] = s.mx();
            my[i] = s.my();
            mz[i] = s.mz();
            double m = Math.sqrt(s.mx() * s.mx() + s.my() * s.my() + s.mz() * s.mz());
            double rc = StrictMath.cbrt(2 * K_UT * m / NEGLIGIBLE_UT);
            cutoff2[i] = rc * rc;
        }
    }

    /** Field (microtesla, world ENU) at absolute position (x, y, z). */
    public void at(double x, double y, double z, double[] out) {
        double bx = ex, by = ey, bz = ez;
        for (int i = 0; i < sx.length; i++) {
            double rx = x - sx[i], ry = y - sy[i], rz = z - sz[i];
            double r2 = rx * rx + ry * ry + rz * rz;
            if (r2 > cutoff2[i]) continue;
            r2 = Math.max(r2, MIN_R * MIN_R);
            double[] d = dipole(mx[i], my[i], mz[i], rx, ry, rz, r2);
            bx += d[0];
            by += d[1];
            bz += d[2];
        }
        out[0] = bx;
        out[1] = by;
        out[2] = bz;
    }

    /** Field of a single dipole with moment m at offset r (microtesla). */
    public static double[] dipole(double mx, double my, double mz, double rx, double ry, double rz, double r2) {
        double r = Math.sqrt(r2);
        double ux = rx / r, uy = ry / r, uz = rz / r;
        double mdotu = mx * ux + my * uy + mz * uz;
        double k = K_UT / (r2 * r);
        return new double[] {k * (3 * mdotu * ux - mx), k * (3 * mdotu * uy - my), k * (3 * mdotu * uz - mz)};
    }
}
