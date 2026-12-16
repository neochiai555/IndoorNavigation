package ips.sim;

import ips.building.AccessPoint;
import ips.building.Building;
import ips.building.Floor;
import ips.building.RadioPropagation;
import ips.building.RayCaster;
import ips.core.Rng;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hidden "real world" radio properties of a building that the published plan does not capture:
 * per-AP transmit-power and path-loss-exponent deviations and a spatially correlated shadowing
 * field per AP and floor (bilinear value noise on a {@value #SHADOW_GRID} m lattice).
 *
 * <p>Derived from the building name only (not the walk seed): it is a property of the building,
 * identical for every walk.
 */
public final class WorldModel {
    public static final double SHADOW_GRID = 5.0;

    private static final ConcurrentHashMap<Building, WorldModel> CACHE = new ConcurrentHashMap<>();

    private final Building b;
    private final double[] txOffset, exponentDelta;
    /** shadow[ap][floor] = lattice values (dB). */
    private final double[][][] shadow;
    private final int[] gnx, gny;
    private final double shadowSigma;

    public static WorldModel of(Building b) {
        return CACHE.computeIfAbsent(b, bb -> new WorldModel(bb, 2.0, 0.15, 4.0));
    }

    public WorldModel(Building b, double txSigma, double exponentSigma, double shadowSigma) {
        this.b = b;
        this.shadowSigma = shadowSigma;
        Rng rng = Rng.derive(Rng.mix(0, b.name()), "radio-world");
        int na = b.accessPoints().size(), nf = b.floorCount();
        txOffset = new double[na];
        exponentDelta = new double[na];
        shadow = new double[na][nf][];
        gnx = new int[nf];
        gny = new int[nf];
        for (int f = 0; f < nf; f++) {
            Floor fl = b.floor(f);
            gnx[f] = (int) Math.ceil((fl.maxX() - fl.minX()) / SHADOW_GRID) + 1;
            gny[f] = (int) Math.ceil((fl.maxY() - fl.minY()) / SHADOW_GRID) + 1;
        }
        for (int a = 0; a < na; a++) {
            txOffset[a] = rng.gaussian(0, txSigma);
            exponentDelta[a] = rng.gaussian(0, exponentSigma);
            for (int f = 0; f < nf; f++) {
                double[] g = new double[gnx[f] * gny[f]];
                for (int k = 0; k < g.length; k++) g[k] = rng.gaussian(0, shadowSigma);
                shadow[a][f] = g;
            }
        }
    }

    public double txOffset(int ap) { return txOffset[ap]; }

    public double exponentDelta(int ap) { return exponentDelta[ap]; }

    public double shadowSigma() { return shadowSigma; }

    /** Shadowing (dB) of AP {@code ap} at (x, y) on floor f, bilinear in the lattice. */
    public double shadow(int ap, int f, double x, double y) {
        Floor fl = b.floor(f);
        double gx = (x - fl.minX()) / SHADOW_GRID, gy = (y - fl.minY()) / SHADOW_GRID;
        int i = Math.max(0, Math.min(gnx[f] - 2, (int) Math.floor(gx)));
        int j = Math.max(0, Math.min(gny[f] - 2, (int) Math.floor(gy)));
        double u = Math.max(0, Math.min(1, gx - i)), v = Math.max(0, Math.min(1, gy - j));
        double[] g = shadow[ap][f];
        int w = gnx[f];
        return g[j * w + i] * (1 - u) * (1 - v) + g[j * w + i + 1] * u * (1 - v)
                + g[(j + 1) * w + i] * (1 - u) * v + g[(j + 1) * w + i + 1] * u * v;
    }

    /**
     * Mean true RSSI (before fast fading) at receiver (x, y, zAbs) on floor fr.
     */
    public double meanRssi(int apIdx, int fr, double x, double y, double zAbs) {
        AccessPoint ap = b.accessPoints().get(apIdx);
        RayCaster.Result r = RayCaster.cast(b, ap.floor(), ap.x(), ap.y(), b.absZ(ap.floor(), ap.heightAboveFloor()),
                fr, x, y, zAbs);
        double n = b.pathLossExponent() + exponentDelta[apIdx];
        return RadioPropagation.rssi(ap.txPower1m() + txOffset[apIdx], n, r.distance3d(), r.lossDb())
                + shadow(apIdx, fr, x, y);
    }
}
