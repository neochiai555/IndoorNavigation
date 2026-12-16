package ips.sim;

import ips.building.Building;
import ips.building.Floor;
import ips.core.Rng;
import ips.core.Vec2;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Occupancy grid of one floor for the simulated walker: a cell is free if it is inside the bounds
 * and at least {@link #CLEARANCE} metres from every wall. Immutable after construction.
 */
public final class NavGrid {
    public static final double CELL = 0.25;
    public static final double CLEARANCE = 0.4;

    private static final ConcurrentHashMap<Building, NavGrid[]> CACHE = new ConcurrentHashMap<>();

    final Floor floor;
    final int nx, ny;
    final double ox, oy;
    final boolean[] free;
    final int[] component;
    final int largestComponent;
    private final int[] largestCells;

    public static NavGrid forFloor(Building b, int floor) {
        return CACHE.computeIfAbsent(b, bb -> {
            NavGrid[] g = new NavGrid[bb.floorCount()];
            for (int i = 0; i < g.length; i++) g[i] = new NavGrid(bb.floor(i));
            return g;
        })[floor];
    }

    NavGrid(Floor f) {
        this.floor = f;
        this.ox = f.minX();
        this.oy = f.minY();
        this.nx = (int) Math.floor((f.maxX() - f.minX()) / CELL);
        this.ny = (int) Math.floor((f.maxY() - f.minY()) / CELL);
        this.free = new boolean[nx * ny];
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                double x = ox + (i + 0.5) * CELL, y = oy + (j + 0.5) * CELL;
                boolean inside = x - f.minX() >= CLEARANCE && f.maxX() - x >= CLEARANCE
                        && y - f.minY() >= CLEARANCE && f.maxY() - y >= CLEARANCE;
                free[j * nx + i] = inside && f.wallIndex().nearestWallDistance(x, y, CLEARANCE + 0.01) >= CLEARANCE;
            }
        }
        // 4-connected components
        component = new int[nx * ny];
        java.util.Arrays.fill(component, -1);
        int comp = 0, bestComp = -1, bestSize = 0;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int s = 0; s < free.length; s++) {
            if (!free[s] || component[s] >= 0) continue;
            int size = 0;
            component[s] = comp;
            q.add(s);
            while (!q.isEmpty()) {
                int c = q.poll();
                size++;
                int ci = c % nx, cj = c / nx;
                int[] nb = {ci > 0 ? c - 1 : -1, ci < nx - 1 ? c + 1 : -1, cj > 0 ? c - nx : -1, cj < ny - 1 ? c + nx : -1};
                for (int n : nb) {
                    if (n >= 0 && free[n] && component[n] < 0) {
                        component[n] = comp;
                        q.add(n);
                    }
                }
            }
            if (size > bestSize) {
                bestSize = size;
                bestComp = comp;
            }
            comp++;
        }
        largestComponent = bestComp;
        largestCells = new int[bestSize];
        int k = 0;
        for (int s = 0; s < free.length; s++) if (component[s] == bestComp) largestCells[k++] = s;
    }

    public int cellOf(double x, double y) {
        int i = (int) Math.floor((x - ox) / CELL), j = (int) Math.floor((y - oy) / CELL);
        if (i < 0 || j < 0 || i >= nx || j >= ny) return -1;
        return j * nx + i;
    }

    public Vec2 center(int cell) {
        return new Vec2(ox + (cell % nx + 0.5) * CELL, oy + (cell / nx + 0.5) * CELL);
    }

    public boolean isFree(double x, double y) {
        int c = cellOf(x, y);
        return c >= 0 && free[c];
    }

    public boolean inLargestComponent(double x, double y) {
        int c = cellOf(x, y);
        return c >= 0 && free[c] && component[c] == largestComponent;
    }

    /** Nearest free cell of the largest component to (x, y) within maxDist, or -1. */
    public int nearestMainCell(double x, double y, double maxDist) {
        int ci = (int) Math.floor((x - ox) / CELL), cj = (int) Math.floor((y - oy) / CELL);
        int r = (int) Math.ceil(maxDist / CELL);
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int j = Math.max(0, cj - r); j <= Math.min(ny - 1, cj + r); j++) {
            for (int i = Math.max(0, ci - r); i <= Math.min(nx - 1, ci + r); i++) {
                int c = j * nx + i;
                if (!free[c] || component[c] != largestComponent) continue;
                Vec2 p = center(c);
                double d = StrictMath.hypot(p.x() - x, p.y() - y);
                if (d < bd && d <= maxDist) {
                    bd = d;
                    best = c;
                }
            }
        }
        return best;
    }

    /** Uniformly random point (cell centre) in the largest connected free region. */
    public Vec2 randomMainPoint(Rng rng) {
        return center(largestCells[rng.nextInt(largestCells.length)]);
    }

    /** True if every point of the segment (sampled every 5 cm) lies in a free cell. */
    public boolean lineFree(double ax, double ay, double bx, double by) {
        double len = StrictMath.hypot(bx - ax, by - ay);
        int n = Math.max(1, (int) Math.ceil(len / 0.05));
        for (int k = 0; k <= n; k++) {
            double t = (double) k / n;
            if (!isFree(ax + (bx - ax) * t, ay + (by - ay) * t)) return false;
        }
        return true;
    }

    public int nx() { return nx; }
    public int ny() { return ny; }
    public Floor floor() { return floor; }
}
