package ips.engine;

import ips.building.Building;
import ips.building.Floor;
import ips.building.RadioPropagation;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/**
 * Engine-side radio map: nominal multi-wall RSSI of every AP precomputed on a 1 m lattice of
 * every floor (phone height), looked up with bilinear interpolation. Built once per building,
 * immutable and shared by all walks. Uses only published plan data.
 */
public final class RadioMap {
    public static final double SPACING = 1.0;
    public static final float FLOOR_DBM = -120f;

    private static final ConcurrentHashMap<Building, RadioMap> CACHE = new ConcurrentHashMap<>();

    private final int nAp, nFloor;
    private final int[] nx, ny;
    private final double[] ox, oy;
    private final float[][][] grid; // [ap][floor][j * nx + i]

    public static RadioMap of(Building b) { return CACHE.computeIfAbsent(b, RadioMap::new); }

    private RadioMap(Building b) {
        nAp = b.accessPoints().size();
        nFloor = b.floorCount();
        nx = new int[nFloor];
        ny = new int[nFloor];
        ox = new double[nFloor];
        oy = new double[nFloor];
        for (int f = 0; f < nFloor; f++) {
            Floor fl = b.floor(f);
            ox[f] = fl.minX();
            oy[f] = fl.minY();
            nx[f] = (int) Math.ceil((fl.maxX() - fl.minX()) / SPACING) + 1;
            ny[f] = (int) Math.ceil((fl.maxY() - fl.minY()) / SPACING) + 1;
        }
        grid = new float[nAp][][];
        IntStream.range(0, nAp).parallel().forEach(a -> {
            float[][] g = new float[nFloor][];
            for (int f = 0; f < nFloor; f++) {
                float[] v = new float[nx[f] * ny[f]];
                for (int j = 0; j < ny[f]; j++) {
                    for (int i = 0; i < nx[f]; i++) {
                        double x = ox[f] + i * SPACING, y = oy[f] + j * SPACING;
                        double r = RadioPropagation.nominalRssi(b, b.accessPoints().get(a), f, x, y);
                        v[j * nx[f] + i] = (float) Math.max(FLOOR_DBM, r);
                    }
                }
                g[f] = v;
            }
            grid[a] = g;
        });
    }

    public double predict(int ap, int f, double x, double y) {
        double gx = (x - ox[f]) / SPACING, gy = (y - oy[f]) / SPACING;
        int w = nx[f];
        int i = Math.max(0, Math.min(w - 2, (int) Math.floor(gx)));
        int j = Math.max(0, Math.min(ny[f] - 2, (int) Math.floor(gy)));
        double u = Math.max(0, Math.min(1, gx - i)), v = Math.max(0, Math.min(1, gy - j));
        float[] g = grid[ap][f];
        int k = j * w + i;
        return g[k] * (1 - u) * (1 - v) + g[k + 1] * u * (1 - v) + g[k + w] * (1 - u) * v + g[k + w + 1] * u * v;
    }

    /** Raw lattice value at node (i, j) of floor f. */
    public double node(int ap, int f, int i, int j) { return grid[ap][f][j * nx[f] + i]; }

    public int apCount() { return nAp; }
}
