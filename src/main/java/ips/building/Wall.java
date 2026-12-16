package ips.building;

/** Full-height vertical wall segment on one floor. */
public record Wall(int floor, double x1, double y1, double x2, double y2, Material material) {
    public double length() { return StrictMath.hypot(x2 - x1, y2 - y1); }
}
