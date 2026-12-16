package ips.eval;

import ips.building.Building;
import ips.core.Digest;
import ips.engine.EngineConfig;
import ips.engine.Estimate;
import ips.engine.PositioningEngine;
import ips.sim.Scenario;
import ips.sim.TruePath;
import java.util.ArrayList;
import java.util.List;

/** Simulates one seeded walk, runs the engine on its trace and scores the result against truth. */
public final class WalkRunner {
    private WalkRunner() {}

    public static final double SAMPLE_PERIOD = 1.0;
    public static final double FLOOR_GRACE = 4.0;
    public static final double MATCH_WINDOW = 15.0;

    /** Scenario + engine output + metrics (kept together for the browser view). */
    public record Run(Scenario scenario, PositioningEngine.Result engine, WalkResult result) {}

    public static Run run(Building b, long seed, EngineConfig cfg) {
        Scenario sc = Scenario.create(b, seed);
        PositioningEngine.Result er = PositioningEngine.run(b, sc.trace(), cfg, seed);
        return new Run(sc, er, evaluate(b, seed, sc.truth(), er));
    }

    public static WalkResult evaluate(Building b, long seed, TruePath tp, PositioningEngine.Result er) {
        List<Estimate> est = er.estimates();
        Digest dg = new Digest();
        for (Estimate e : est) dg.add(e.t()).add(e.x()).add(e.y()).add(e.floor()).add(e.spread()).add(e.heading());
        List<TruePath.Transition> trans = mergedTransitions(tp);

        List<Double> errs = new ArrayList<>();
        int scored = 0, correct = 0;
        double first = est.isEmpty() ? Double.NaN : est.get(0).t();
        if (!est.isEmpty()) {
            int k = 0;
            double end = tp.t()[tp.size() - 1];
            for (double ts = Math.ceil(first); ts <= end; ts += SAMPLE_PERIOD) {
                while (k + 1 < est.size() && est.get(k + 1).t() <= ts) k++;
                Estimate e = est.get(k);
                int i = tp.indexAt(ts);
                errs.add(StrictMath.hypot(e.x() - tp.x()[i], e.y() - tp.y()[i]));
                boolean nearTransition = false;
                for (TruePath.Transition tr : trans) {
                    if (ts >= tr.tStart() && ts <= tr.tEnd() + FLOOR_GRACE) nearTransition = true;
                }
                if (!nearTransition) {
                    scored++;
                    if (e.floor() == tp.levelFloor()[i]) correct++;
                }
            }
        }
        // transition matching
        int detected = 0, matched = 0;
        double latency = 0;
        boolean[] used = new boolean[er.floorEvents().size()];
        for (PositioningEngine.FloorEvent fe : er.floorEvents()) if (fe.fromFloor() != fe.toFloor()) detected++;
        for (TruePath.Transition tr : trans) {
            for (int j = 0; j < used.length; j++) {
                PositioningEngine.FloorEvent fe = er.floorEvents().get(j);
                if (used[j] || fe.fromFloor() == fe.toFloor()) continue;
                if (fe.toFloor() == tr.toFloor() && fe.t() >= tr.tStart() && fe.t() <= tr.tEnd() + MATCH_WINDOW) {
                    used[j] = true;
                    matched++;
                    latency += fe.t() - tr.tEnd();
                    break;
                }
            }
        }
        int spurious = 0;
        for (PositioningEngine.FloorEvent fe : er.floorEvents()) {
            if (fe.fromFloor() == fe.toFloor()) continue;
            boolean real = false;
            for (TruePath.Transition tr : tp.transitions()) {
                real |= fe.toFloor() == tr.toFloor() && fe.t() >= tr.tStart() && fe.t() <= tr.tEnd() + MATCH_WINDOW;
            }
            if (!real) spurious++;
        }
        double[] e = new double[errs.size()];
        for (int i = 0; i < e.length; i++) e[i] = errs.get(i);
        return new WalkResult(b.name(), seed, tp.duration(), tp.pathLength(), e, scored, correct,
                tp.stepTimes().size(), er.stepTimes().size(), trans.size(), detected, matched, spurious,
                matched == 0 ? Double.NaN : latency / matched, er.impasses(), er.injected(),
                er.magTrustedFraction(), first, dg.hex());
    }

    /** Consecutive stair flights in the same direction with short gaps count as one floor change. */
    public static List<TruePath.Transition> mergedTransitions(TruePath tp) {
        List<TruePath.Transition> out = new ArrayList<>();
        for (TruePath.Transition tr : tp.transitions()) {
            if (!out.isEmpty()) {
                TruePath.Transition last = out.get(out.size() - 1);
                boolean sameDir = Integer.signum(last.toFloor() - last.fromFloor()) == Integer.signum(tr.toFloor() - tr.fromFloor());
                if (sameDir && last.toFloor() == tr.fromFloor() && tr.tStart() - last.tEnd() < 10.0) {
                    out.set(out.size() - 1, new TruePath.Transition(last.tStart(), tr.tEnd(), last.fromFloor(),
                            tr.toFloor(), last.type(), last.connectorId() + "+" + tr.connectorId()));
                    continue;
                }
            }
            out.add(tr);
        }
        return out;
    }
}
