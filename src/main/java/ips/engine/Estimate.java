package ips.engine;

/**
 * Engine output at time t.
 *
 * @param spread weighted standard deviation (m) of the particles on the estimated floor
 * @param floorConfidence fraction of particle weight on the estimated floor
 */
public record Estimate(double t, double x, double y, int floor, double spread, double floorConfidence, double heading) {}
