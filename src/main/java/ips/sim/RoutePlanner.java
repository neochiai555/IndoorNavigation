package ips.sim;

import ips.core.Vec2;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/** A* on a {@link NavGrid} (8-connected, no corner cutting) followed by line-of-sight smoothing. */
public final class RoutePlanner {
    private RoutePlanner() {}

    private record Node(double f, long seq, int cell) {}

    /**
     * Shortest smoothed path from {@code from} to {@code to} on one floor, or null if unreachable.
     * The returned polyline starts at {@code from} and ends at {@code to} exactly; both must be free.
     */
    public static List<Vec2> plan(NavGrid g, Vec2 from, Vec2 to) {
        int s = g.cellOf(from.x(), from.y()), e = g.cellOf(to.x(), to.y());
        if (s < 0 || e < 0 || !g.free[s] || !g.free[e]) return null;
        if (g.component[s] != g.component[e]) return null;
        int n = g.free.length;
        double[] gs = new double[n];
        Arrays.fill(gs, Double.POSITIVE_INFINITY);
        int[] came = new int[n];
        boolean[] closed = new boolean[n];
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> a.f != b.f ? Double.compare(a.f, b.f) : Long.compare(a.seq, b.seq));
        long seq = 0;
        gs[s] = 0;
        came[s] = -1;
        open.add(new Node(h(g, s, e), seq++, s));
        final double diag = Math.sqrt(2);
        while (!open.isEmpty()) {
            Node cur = open.poll();
            int c = cur.cell;
            if (closed[c]) continue;
            if (c == e) break;
            closed[c] = true;
            int ci = c % g.nx, cj = c / g.nx;
            for (int dj = -1; dj <= 1; dj++) {
                for (int di = -1; di <= 1; di++) {
                    if (di == 0 && dj == 0) continue;
                    int ni = ci + di, nj = cj + dj;
                    if (ni < 0 || nj < 0 || ni >= g.nx || nj >= g.ny) continue;
                    int nc = nj * g.nx + ni;
                    if (!g.free[nc] || closed[nc]) continue;
                    if (di != 0 && dj != 0 && (!g.free[cj * g.nx + ni] || !g.free[nj * g.nx + ci])) continue;
                    double ng = gs[c] + (di != 0 && dj != 0 ? diag : 1.0);
                    if (ng < gs[nc]) {
                        gs[nc] = ng;
                        came[nc] = c;
                        open.add(new Node(ng + h(g, nc, e), seq++, nc));
                    }
                }
            }
        }
        if (Double.isInfinite(gs[e])) return null;
        List<Vec2> raw = new ArrayList<>();
        for (int c = e; c != -1; c = came[c]) raw.add(g.center(c));
        Collections.reverse(raw);
        raw.set(0, from);
        raw.set(raw.size() - 1, to);
        if (raw.size() == 1) raw.add(to);
        return smooth(g, raw);
    }

    private static double h(NavGrid g, int a, int b) {
        int dx = Math.abs(a % g.nx - b % g.nx), dy = Math.abs(a / g.nx - b / g.nx);
        return Math.max(dx, dy) + (Math.sqrt(2) - 1) * Math.min(dx, dy);
    }

    /** Greedy string pulling: keep the farthest point visible from the current anchor. */
    static List<Vec2> smooth(NavGrid g, List<Vec2> raw) {
        List<Vec2> out = new ArrayList<>();
        out.add(raw.get(0));
        int i = 0;
        while (i < raw.size() - 1) {
            int best = i + 1;
            for (int j = i + 2; j < raw.size(); j++) {
                Vec2 a = raw.get(i), b = raw.get(j);
                if (g.lineFree(a.x(), a.y(), b.x(), b.y())) best = j;
                else if (j - best > 12) break; // visibility lost for a while: stop searching
            }
            out.add(raw.get(best));
            i = best;
        }
        return out;
    }

    public static double length(List<Vec2> path) {
        double l = 0;
        for (int i = 1; i < path.size(); i++) l += path.get(i).dist(path.get(i - 1));
        return l;
    }
}
