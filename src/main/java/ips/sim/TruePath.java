package ips.sim;

import java.util.List;

/**
 * Ground truth of one walk sampled at a fixed rate.
 *
 * <p>{@code z} is the absolute phone height above building ground including the gait bob,
 * {@code zBase} excludes the bob. {@code floor} is the floor whose walls constrain the walker at
 * that instant (the departure floor while on stairs or in an elevator) and {@code levelFloor} is
 * the floor nearest to the phone height (the "true floor" for evaluation).
 */
public record TruePath(double dt, double[] t, double[] x, double[] y, double[] z, double[] zBase,
                       int[] floor, int[] levelFloor, double[] qw, double[] qx, double[] qy, double[] qz,
                       double[] walkHeading, List<Double> stepTimes, List<Transition> transitions,
                       double pathLength) {

    /** A floor change: [tStart, tEnd] is the vertical movement interval. */
    public record Transition(double tStart, double tEnd, int fromFloor, int toFloor, String type, String connectorId) {}

    public int size() { return t.length; }

    public double duration() { return t[t.length - 1] - t[0]; }

    /** Index of the sample at or just before time ts. */
    public int indexAt(double ts) {
        int i = (int) Math.floor((ts - t[0]) / dt + 1e-9);
        return Math.max(0, Math.min(t.length - 1, i));
    }
}
