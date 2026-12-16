package ips.building;

import java.util.ArrayList;
import java.util.List;

/**
 * Uniform-grid spatial index of the walls of one floor. Immutable after construction and safe to
 * share between threads.
 */
public final class WallIndex {
    private static final double CELL = 4.0;

    private final Wall[] walls;
    private final double minX, minY;
    private final int nx, ny;
    private final int[][] cells;

    public WallIndex(List<Wall> wallList, double minX, double minY, double maxX, double maxY) {
        this.walls = wallList.toArray(new Wall[0]);
        this.minX = minX;
        this.minY = minY;
        this.nx = Math.max(1, (int) Math.ceil((maxX - minX) / CELL));
        this.ny = Math.max(1, (int) Math.ceil((maxY - minY) / CELL));
        List<List<Integer>> tmp = new ArrayList<>(nx * ny);
        for (int i = 0; i < nx * ny; i++) tmp.add(new ArrayList<>());
        for (int i = 0; i < walls.length; i++) {
            Wall w = walls[i];
            int cx0 = cx(Math.min(w.x1(), w.x2()) - 1e-6), cx1 = cx(Math.max(w.x1(), w.x2()) + 1e-6);
            int cy0 = cy(Math.min(w.y1(), w.y2()) - 1e-6), cy1 = cy(Math.max(w.y1(), w.y2()) + 1e-6);
            for (int gx = cx0; gx <= cx1; gx++) {
                for (int gy = cy0; gy <= cy1; gy++) {
                    // conservative: keep the wall if it touches the (slightly inflated) cell box
                    // border cells extend to infinity, matching the clamping of queries
                    double bx0 = gx == 0 ? Double.NEGATIVE_INFINITY : minX + gx * CELL - 0.01;
                    double by0 = gy == 0 ? Double.NEGATIVE_INFINITY : minY + gy * CELL - 0.01;
                    double bx1 = gx == nx - 1 ? Double.POSITIVE_INFINITY : minX + (gx + 1) * CELL + 0.01;
                    double by1 = gy == ny - 1 ? Double.POSITIVE_INFINITY : minY + (gy + 1) * CELL + 0.01;
                    if (segmentTouchesBox(w, bx0, by0, bx1, by1)) {
                        tmp.get(gy * nx + gx).add(i);
                    }
                }
            }
        }
        cells = new int[nx * ny][];
        for (int i = 0; i < cells.length; i++) {
            List<Integer> l = tmp.get(i);
            cells[i] = new int[l.size()];
            for (int k = 0; k < l.size(); k++) cells[i][k] = l.get(k);
        }
    }

    private int cx(double x) { return Math.max(0, Math.min(nx - 1, (int) Math.floor((x - minX) / CELL))); }

    private int cy(double y) { return Math.max(0, Math.min(ny - 1, (int) Math.floor((y - minY) / CELL))); }

    private static boolean segmentTouchesBox(Wall w, double x0, double y0, double x1, double y1) {
        // Liang-Barsky clip
        double t0 = 0, t1 = 1;
        double dx = w.x2() - w.x1(), dy = w.y2() - w.y1();
        double[] p = {-dx, dx, -dy, dy};
        double[] q = {w.x1() - x0, x1 - w.x1(), w.y1() - y0, y1 - w.y1()};
        for (int i = 0; i < 4; i++) {
            if (p[i] == 0) {
                if (q[i] < 0) return false;
            } else {
                double t = q[i] / p[i];
                if (p[i] < 0) t0 = Math.max(t0, t);
                else t1 = Math.min(t1, t);
            }
        }
        return t0 <= t1;
    }

    /** True if the segment (ax,ay)-(bx,by) crosses any wall. */
    public boolean crossesAny(double ax, double ay, double bx, double by) {
        int cx0 = cx(Math.min(ax, bx)), cx1 = cx(Math.max(ax, bx));
        int cy0 = cy(Math.min(ay, by)), cy1 = cy(Math.max(ay, by));
        if ((cx1 - cx0 + 1) * (cy1 - cy0 + 1) > 16) {
            for (Wall w : walls) if (Geometry.crosses(w, ax, ay, bx, by)) return true;
            return false;
        }
        for (int gx = cx0; gx <= cx1; gx++) {
            for (int gy = cy0; gy <= cy1; gy++) {
                for (int idx : cells[gy * nx + gx]) {
                    if (Geometry.crosses(walls[idx], ax, ay, bx, by)) return true;
                }
            }
        }
        return false;
    }

    /** Distance from a point to the nearest wall, searched up to {@code maxRange} (returns maxRange if none). */
    public double nearestWallDistance(double x, double y, double maxRange) {
        int cx0 = cx(x - maxRange), cx1 = cx(x + maxRange);
        int cy0 = cy(y - maxRange), cy1 = cy(y + maxRange);
        double best = maxRange;
        for (int gx = cx0; gx <= cx1; gx++) {
            for (int gy = cy0; gy <= cy1; gy++) {
                for (int idx : cells[gy * nx + gx]) {
                    Wall w = walls[idx];
                    best = Math.min(best, Geometry.pointSegmentDistance(x, y, w.x1(), w.y1(), w.x2(), w.y2()));
                }
            }
        }
        return best;
    }

    /** All indexed walls (used by brute-force ray casting, where every crossing must be counted once). */
    public Wall[] walls() { return walls; }
}
