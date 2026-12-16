package ips.building;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fluent helper to assemble a {@link Building} in code (used by {@link BuildingLibrary}). */
public final class PlanBuilder {
    private final String name;
    private double groundElevation = 0, gh = 20, gv = 44, exponent = 2.0;
    private final Map<String, Material> materials = new LinkedHashMap<>();
    private final List<Object[]> floorHeaders = new ArrayList<>();
    private final List<List<Wall>> walls = new ArrayList<>();
    private final List<AccessPoint> aps = new ArrayList<>();
    private final List<SteelSource> steel = new ArrayList<>();
    private final List<Connector> connectors = new ArrayList<>();

    public PlanBuilder(String name) { this.name = name; }

    public PlanBuilder groundElevation(double e) { groundElevation = e; return this; }

    public PlanBuilder geomag(double horizontalNorth, double verticalDown) { gh = horizontalNorth; gv = verticalDown; return this; }

    public PlanBuilder pathLossExponent(double n) { exponent = n; return this; }

    public Material material(String n, double db) {
        Material m = new Material(n, db);
        materials.put(n, m);
        return m;
    }

    public int floor(String fname, double elevation, double height, double slabDb,
                     double minX, double minY, double maxX, double maxY) {
        floorHeaders.add(new Object[] {fname, elevation, height, slabDb, minX, minY, maxX, maxY});
        walls.add(new ArrayList<>());
        return floorHeaders.size() - 1;
    }

    public PlanBuilder wall(int f, double x1, double y1, double x2, double y2, Material m) {
        if (StrictMath.hypot(x2 - x1, y2 - y1) > 1e-9) walls.get(f).add(new Wall(f, x1, y1, x2, y2, m));
        return this;
    }

    /**
     * Straight wall from (x1,y1) to (x2,y2) with door gaps. Door centres are given as distances
     * along the wall from its start point.
     */
    public PlanBuilder wallWithDoors(int f, double x1, double y1, double x2, double y2, Material m,
                                     double doorWidth, double... doorCentres) {
        double len = StrictMath.hypot(x2 - x1, y2 - y1);
        double ux = (x2 - x1) / len, uy = (y2 - y1) / len;
        double[] c = doorCentres.clone();
        Arrays.sort(c);
        double pos = 0;
        for (double dc : c) {
            double s = dc - doorWidth / 2, e = dc + doorWidth / 2;
            if (s < pos || e > len) throw new IllegalArgumentException("door outside wall or overlapping");
            wall(f, x1 + ux * pos, y1 + uy * pos, x1 + ux * s, y1 + uy * s, m);
            pos = e;
        }
        wall(f, x1 + ux * pos, y1 + uy * pos, x2, y2, m);
        return this;
    }

    public PlanBuilder rect(int f, double x0, double y0, double x1, double y1, Material m) {
        wall(f, x0, y0, x1, y0, m);
        wall(f, x1, y0, x1, y1, m);
        wall(f, x1, y1, x0, y1, m);
        wall(f, x0, y1, x0, y0, m);
        return this;
    }

    /** Square shaft centred at (cx, cy) with a door of the given width centred on one side (N/S/E/W). */
    public PlanBuilder shaft(int f, double cx, double cy, double size, Material m, char doorSide, double doorWidth) {
        double h = size / 2;
        double x0 = cx - h, x1 = cx + h, y0 = cy - h, y1 = cy + h;
        if (doorSide == 'S') wallWithDoors(f, x0, y0, x1, y0, m, doorWidth, h); else wall(f, x0, y0, x1, y0, m);
        if (doorSide == 'E') wallWithDoors(f, x1, y0, x1, y1, m, doorWidth, h); else wall(f, x1, y0, x1, y1, m);
        if (doorSide == 'N') wallWithDoors(f, x0, y1, x1, y1, m, doorWidth, h); else wall(f, x0, y1, x1, y1, m);
        if (doorSide == 'W') wallWithDoors(f, x0, y0, x0, y1, m, doorWidth, h); else wall(f, x0, y0, x0, y1, m);
        return this;
    }

    public PlanBuilder ap(String id, int f, double x, double y, double h, double tx) {
        aps.add(new AccessPoint(id, f, x, y, h, tx));
        return this;
    }

    public PlanBuilder steel(int f, double x, double y, double h, double mx, double my, double mz) {
        steel.add(new SteelSource(f, x, y, h, mx, my, mz));
        return this;
    }

    public PlanBuilder stairs(String id, int fa, double xa, double ya, int fb, double xb, double yb) {
        connectors.add(new Connector(id, Connector.Type.STAIRS,
                List.of(new Connector.Stop(fa, xa, ya), new Connector.Stop(fb, xb, yb))));
        return this;
    }

    public PlanBuilder elevator(String id, double x, double y, int... floors) {
        List<Connector.Stop> s = new ArrayList<>();
        for (int f : floors) s.add(new Connector.Stop(f, x, y));
        connectors.add(new Connector(id, Connector.Type.ELEVATOR, s));
        return this;
    }

    public Building build() {
        List<Floor> floors = new ArrayList<>();
        for (int i = 0; i < floorHeaders.size(); i++) {
            Object[] h = floorHeaders.get(i);
            floors.add(new Floor(i, (String) h[0], (double) h[1], (double) h[2], (double) h[3],
                    (double) h[4], (double) h[5], (double) h[6], (double) h[7], walls.get(i)));
        }
        return new Building(name, groundElevation, gh, gv, exponent, materials, floors, connectors, aps, steel);
    }
}
