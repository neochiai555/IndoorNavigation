package ips.eval;

/**
 * Pass/fail bounds of the benchmark. Applied to the pooled 1 Hz error samples of every building
 * and of all walks together.
 */
public record BenchmarkCriteria(double maxMedianError, double maxP90Error, double minFloorAccuracy,
                                double minTransitionRecall, int minWalks) {

    public static BenchmarkCriteria defaults() {
        return new BenchmarkCriteria(3.0, 6.0, 0.95, 0.90, 500);
    }
}
