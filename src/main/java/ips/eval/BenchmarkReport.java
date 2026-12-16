package ips.eval;

import ips.core.Stats;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Aggregated benchmark statistics, pass/fail verdict and report rendering. */
public final class BenchmarkReport {

    /** Pooled statistics for a group of walks. */
    public record Group(String name, int walks, double hours, double km, double median, double p75, double p90,
                        double p95, double worstWalkMedian, double floorAccuracy, int trueTransitions,
                        int detectedTransitions, int matchedTransitions, int spuriousTransitions, double meanLatency, double stepCountError,
                        int impasses, double medianFirstFix, double magTrusted) {

        public double recall() { return trueTransitions == 0 ? 1 : (double) matchedTransitions / trueTransitions; }

        /** Fraction of detected floor changes that correspond to a real stair flight or elevator ride. */
        public double precision() { return detectedTransitions == 0 ? 1 : 1 - (double) spuriousTransitions / detectedTransitions; }
    }

    private final List<List<WalkResult>> results;
    private final BenchmarkCriteria criteria;
    private final List<Group> groups = new ArrayList<>();
    private final Group overall;
    private final int replayed;
    private final List<String> replayMismatches;
    private final double seconds;
    private final long baseSeed;
    private final int particles, threads;
    private final List<String> failures = new ArrayList<>();

    public BenchmarkReport(List<List<WalkResult>> results, BenchmarkCriteria criteria, int replayed,
                           List<String> replayMismatches, double seconds, long baseSeed, int particles, int threads) {
        this.results = results;
        this.criteria = criteria;
        this.replayed = replayed;
        this.replayMismatches = replayMismatches;
        this.seconds = seconds;
        this.baseSeed = baseSeed;
        this.particles = particles;
        this.threads = threads;
        List<WalkResult> all = new ArrayList<>();
        for (List<WalkResult> rs : results) {
            groups.add(group(rs.get(0).building(), rs));
            all.addAll(rs);
        }
        overall = group("ALL", all);
        for (Group g : groups) check(g);
        check(overall);
        if (all.size() < criteria.minWalks()) failures.add("only " + all.size() + " walks (< " + criteria.minWalks() + ")");
        if (!replayMismatches.isEmpty()) failures.add("replay mismatch: " + replayMismatches);
    }

    private void check(Group g) {
        if (g.median > criteria.maxMedianError()) failures.add(g.name + ": median " + f2(g.median) + " m > " + criteria.maxMedianError());
        if (g.p90 > criteria.maxP90Error()) failures.add(g.name + ": p90 " + f2(g.p90) + " m > " + criteria.maxP90Error());
        if (g.floorAccuracy < criteria.minFloorAccuracy()) failures.add(g.name + ": floor accuracy " + pct(g.floorAccuracy) + " < " + pct(criteria.minFloorAccuracy()));
        if (g.recall() < criteria.minTransitionRecall()) failures.add(g.name + ": transition recall " + pct(g.recall()) + " < " + pct(criteria.minTransitionRecall()));
    }

    static Group group(String name, List<WalkResult> rs) {
        int n = 0;
        for (WalkResult r : rs) n += r.errors().length;
        double[] pooled = new double[n];
        double[] walkMedians = new double[rs.size()];
        double[] firstFix = new double[rs.size()];
        int k = 0, scored = 0, correct = 0, tt = 0, dt = 0, mt = 0, sp = 0, imp = 0;
        double hours = 0, km = 0, lat = 0, stepErr = 0, mag = 0;
        int latN = 0;
        for (int i = 0; i < rs.size(); i++) {
            WalkResult r = rs.get(i);
            System.arraycopy(r.errors(), 0, pooled, k, r.errors().length);
            k += r.errors().length;
            walkMedians[i] = r.medianError();
            firstFix[i] = r.firstFixTime();
            scored += r.floorScored();
            correct += r.floorCorrect();
            tt += r.trueTransitions();
            dt += r.detectedTransitions();
            mt += r.matchedTransitions();
            sp += r.spuriousTransitions();
            imp += r.impasses();
            hours += r.duration() / 3600;
            km += r.pathLength() / 1000;
            stepErr += r.stepCountError();
            mag += r.magTrustedFraction();
            if (!Double.isNaN(r.meanTransitionLatency())) {
                lat += r.meanTransitionLatency() * r.matchedTransitions();
                latN += r.matchedTransitions();
            }
        }
        java.util.Arrays.sort(pooled);
        return new Group(name, rs.size(), hours, km, Stats.percentileSorted(pooled, 50), Stats.percentileSorted(pooled, 75),
                Stats.percentileSorted(pooled, 90), Stats.percentileSorted(pooled, 95), Stats.max(walkMedians),
                scored == 0 ? 1 : (double) correct / scored, tt, dt, mt, sp, latN == 0 ? Double.NaN : lat / latN,
                stepErr / rs.size(), imp, Stats.median(firstFix), mag / rs.size());
    }

    public boolean passed() { return failures.isEmpty(); }

    public List<String> failures() { return failures; }

    public Group overall() { return overall; }

    public List<Group> groups() { return groups; }

    public List<List<WalkResult>> results() { return results; }

    public String markdown() {
        StringBuilder sb = new StringBuilder();
        sb.append("# Benchmark report\n\n");
        sb.append(String.format(Locale.ROOT, "- walks: %d (seeds %d..%d per building), particles: %d, threads: %d, wall time: %.1f s%n",
                overall.walks, baseSeed, baseSeed + results.get(0).size() - 1, particles, threads, seconds));
        sb.append(String.format(Locale.ROOT, "- simulated: %.2f h of walking, %.1f km%n", overall.hours, overall.km));
        sb.append(String.format(Locale.ROOT, "- criteria: median <= %.1f m, p90 <= %.1f m, floor accuracy >= %s, transition recall >= %s, walks >= %d, replay identical%n%n",
                criteria.maxMedianError(), criteria.maxP90Error(), pct(criteria.minFloorAccuracy()),
                pct(criteria.minTransitionRecall()), criteria.minWalks()));
        sb.append("| building | walks | median | p75 | p90 | p95 | worst walk median | floor acc. | transitions (recall / precision) | latency | step count err | first fix | mag trusted | impasses |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        List<Group> rows = new ArrayList<>(groups);
        rows.add(overall);
        for (Group g : rows) {
            sb.append(String.format(Locale.ROOT, "| %s | %d | %.2f m | %.2f m | %.2f m | %.2f m | %.2f m | %s | %d/%d (%s / %s) | %.1f s | %s | %.1f s | %s | %d |%n",
                    g.name, g.walks, g.median, g.p75, g.p90, g.p95, g.worstWalkMedian, pct(g.floorAccuracy),
                    g.matchedTransitions, g.trueTransitions, pct(g.recall()), pct(g.precision()), g.meanLatency,
                    pct(g.stepCountError), g.medianFirstFix, pct(g.magTrusted), g.impasses));
        }
        sb.append(String.format(Locale.ROOT, "%nReplay: %d walks re-run, %d mismatches.%n%n", replayed, replayMismatches.size()));
        sb.append(passed() ? "**RESULT: PASS**\n" : "**RESULT: FAIL**\n");
        for (String f : failures) sb.append("- ").append(f).append('\n');
        return sb.toString();
    }

    public String csv() {
        StringBuilder sb = new StringBuilder("building,seed,duration_s,path_m,median_m,p90_m,max_m,floor_acc,true_steps,detected_steps,true_transitions,detected_transitions,matched_transitions,spurious_transitions,impasses,injected,mag_trusted,first_fix_s,digest\n");
        for (List<WalkResult> rs : results) {
            for (WalkResult r : rs) {
                sb.append(String.format(Locale.ROOT, "%s,%d,%.1f,%.1f,%.3f,%.3f,%.3f,%.4f,%d,%d,%d,%d,%d,%d,%d,%d,%.3f,%.2f,%s%n",
                        r.building(), r.seed(), r.duration(), r.pathLength(), r.medianError(), r.p90Error(), r.maxError(),
                        r.floorAccuracy(), r.trueSteps(), r.detectedSteps(), r.trueTransitions(), r.detectedTransitions(),
                        r.matchedTransitions(), r.spuriousTransitions(), r.impasses(), r.injected(), r.magTrustedFraction(), r.firstFixTime(), r.digest()));
            }
        }
        return sb.toString();
    }

    static String f2(double v) { return String.format(Locale.ROOT, "%.2f", v); }

    static String pct(double v) { return String.format(Locale.ROOT, "%.1f%%", 100 * v); }
}
