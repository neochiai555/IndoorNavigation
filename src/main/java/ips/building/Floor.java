package ips.building;

import java.util.List;

/**
 * One storey. Walls are full height. The walkable area is the bounds rectangle; walls are the only
 * obstacles.
 *
 * @param elevation height of the floor slab top above building ground level (m)
 * @param height slab-to-slab storey height (m)
 * @param slabDb Wi-Fi attenuation of this floor's slab (crossed when a ray passes from the storey
 *     below into this one)
 */
public final class Floor {
    private final int index;
    private final String name;
    private final double elevation, height, slabDb;
    private final double minX, minY, maxX, maxY;
    private final List<Wall> walls;
    private final WallIndex wallIndex;

    public Floor(int index, String name, double elevation, double height, double slabDb,
                 double minX, double minY, double maxX, double maxY, List<Wall> walls) {
        if (maxX <= minX || maxY <= minY) throw new IllegalArgumentException("empty bounds on floor " + index);
        if (height <= 0) throw new IllegalArgumentException("height must be > 0 on floor " + index);
        this.index = index;
        this.name = name;
        this.elevation = elevation;
        this.height = height;
        this.slabDb = slabDb;
        this.minX = minX;
        this.minY = minY;
        this.maxX = maxX;
        this.maxY = maxY;
        this.walls = List.copyOf(walls);
        for (Wall w : this.walls) {
            if (w.floor() != index) throw new IllegalArgumentException("wall on wrong floor");
        }
        this.wallIndex = new WallIndex(this.walls, minX, minY, maxX, maxY);
    }

    public int index() { return index; }
    public String name() { return name; }
    public double elevation() { return elevation; }
    public double height() { return height; }
    public double slabDb() { return slabDb; }
    public double minX() { return minX; }
    public double minY() { return minY; }
    public double maxX() { return maxX; }
    public double maxY() { return maxY; }
    public List<Wall> walls() { return walls; }
    public WallIndex wallIndex() { return wallIndex; }

    public boolean inBounds(double x, double y) {
        return x > minX && x < maxX && y > minY && y < maxY;
    }

    /** True if a straight move stays inside the bounds and crosses no wall. */
    public boolean canMove(double ax, double ay, double bx, double by) {
        return inBounds(bx, by) && !wallIndex.crossesAny(ax, ay, bx, by);
    }
}
