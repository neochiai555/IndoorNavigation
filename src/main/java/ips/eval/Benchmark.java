package ips.eval;

import ips.building.Building;
import ips.engine.EngineConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/**
 * Runs many seeded walks per building in parallel. Each walk is self-contained and results are
 * stored by (building, index), so the outcome is independent of the thread count and scheduling.
 */
public final class Benchmark {
    private Benchmark() {}

    public static BenchmarkReport run(List<Building> buildings, int walksPerBuilding, long baseSeed, EngineConfig cfg,
                                      int threads, int replayPerBuilding, BenchmarkCriteria criteria,
                                      Consumer<String> progress) throws Exception {
        long start = System.nanoTime();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, threads));
        try {
            List<List<Future<WalkResult>>> futures = new ArrayList<>();
            for (Building b : buildings) {
                List<Future<WalkResult>> fs = new ArrayList<>();
                for (int i = 0; i < walksPerBuilding; i++) {
                    long seed = baseSeed + i;
                    fs.add(pool.submit(() -> WalkRunner.run(b, seed, cfg).result()));
                }
                futures.add(fs);
            }
            List<List<WalkResult>> results = new ArrayList<>();
            int done = 0, total = buildings.size() * walksPerBuilding;
            for (List<Future<WalkResult>> fs : futures) {
                List<WalkResult> rs = new ArrayList<>();
                for (Future<WalkResult> f : fs) {
                    rs.add(f.get());
                    done++;
                    if (progress != null && (done % 50 == 0 || done == total)) progress.accept("  " + done + "/" + total + " walks");
                }
                results.add(rs);
            }
            // replay check: re-run a subset sequentially on this thread and compare digests
            List<String> replayMismatches = new ArrayList<>();
            int replayed = 0;
            for (int bi = 0; bi < buildings.size(); bi++) {
                for (int i = 0; i < Math.min(replayPerBuilding, walksPerBuilding); i++) {
                    WalkResult again = WalkRunner.run(buildings.get(bi), baseSeed + i, cfg).result();
                    replayed++;
                    WalkResult orig = results.get(bi).get(i);
                    if (!again.digest().equals(orig.digest())) {
                        replayMismatches.add(buildings.get(bi).name() + " seed " + (baseSeed + i));
                    }
                }
            }
            double seconds = (System.nanoTime() - start) / 1e9;
            return new BenchmarkReport(results, criteria, replayed, replayMismatches, seconds, baseSeed, cfg.particles(), threads);
        } finally {
            pool.shutdownNow();
        }
    }
}
