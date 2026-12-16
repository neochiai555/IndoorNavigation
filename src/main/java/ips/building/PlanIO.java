package ips.building;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reader/writer for the line-oriented {@code .plan} floor-plan format (see docs/PLAN_FORMAT.md).
 * Numbers are written in shortest round-trip form, so parse(write(b)) reproduces b exactly.
 */
public final class PlanIO {
    private PlanIO() {}

    public static final String MAGIC = "ipsplan";
    public static final int VERSION = 1;

    // ------------------------------------------------------------------ writing

    public static String write(Building b) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Indoor positioning floor plan - see docs/PLAN_FORMAT.md\n");
        sb.append(MAGIC).append(' ').append(VERSION).append('\n');
        sb.append("building ").append(b.name()).append('\n');
        sb.append("elevation ").append(num(b.groundElevation())).append('\n');
        sb.append("geomag ").append(num(b.geomagHorizontal())).append(' ').append(num(b.geomagVertical())).append('\n');
        sb.append("pathloss ").append(num(b.pathLossExponent())).append('\n');
        for (Material m : b.materials().values()) {
            sb.append("material ").append(m.name()).append(' ').append(num(m.wifiDb())).append('\n');
        }
        for (Floor f : b.floors()) {
            sb.append('\n');
            sb.append("floor ").append(f.index()).append(' ').append(f.name()).append(' ')
                    .append(num(f.elevation())).append(' ').append(num(f.height())).append(' ')
                    .append(num(f.slabDb())).append(' ')
                    .append(num(f.minX())).append(' ').append(num(f.minY())).append(' ')
                    .append(num(f.maxX())).append(' ').append(num(f.maxY())).append('\n');
            for (Wall w : f.walls()) {
                sb.append("wall ").append(w.floor()).append(' ').append(num(w.x1())).append(' ').append(num(w.y1()))
                        .append(' ').append(num(w.x2())).append(' ').append(num(w.y2())).append(' ')
                        .append(w.material().name()).append('\n');
            }
        }
        sb.append('\n');
        for (AccessPoint ap : b.accessPoints()) {
            sb.append("ap ").append(ap.id()).append(' ').append(ap.floor()).append(' ').append(num(ap.x())).append(' ')
                    .append(num(ap.y())).append(' ').append(num(ap.heightAboveFloor())).append(' ')
                    .append(num(ap.txPower1m())).append('\n');
        }
        sb.append('\n');
        for (SteelSource s : b.steel()) {
            sb.append("steel ").append(s.floor()).append(' ').append(num(s.x())).append(' ').append(num(s.y()))
                    .append(' ').append(num(s.heightAboveFloor())).append(' ').append(num(s.mx())).append(' ')
                    .append(num(s.my())).append(' ').append(num(s.mz())).append('\n');
        }
        sb.append('\n');
        for (Connector c : b.connectors()) {
            if (c.type() == Connector.Type.STAIRS) {
                Connector.Stop a = c.stops().get(0), z = c.stops().get(1);
                sb.append("stairs ").append(c.id()).append(' ').append(a.floor()).append(' ').append(num(a.x()))
                        .append(' ').append(num(a.y())).append(' ').append(z.floor()).append(' ').append(num(z.x()))
                        .append(' ').append(num(z.y())).append('\n');
            } else {
                Connector.Stop a = c.stops().get(0);
                sb.append("elevator ").append(c.id()).append(' ').append(num(a.x())).append(' ').append(num(a.y()));
                for (Connector.Stop s : c.stops()) sb.append(' ').append(s.floor());
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    static String num(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        return Double.toString(d);
    }

    public static void writeFile(Building b, Path path) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(path, write(b), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ reading

    public static Building readFile(Path path) throws IOException {
        return parse(Files.readString(path, StandardCharsets.UTF_8));
    }

    private record FloorHeader(int index, String name, double elev, double height, double slab,
                               double minX, double minY, double maxX, double maxY) {}

    public static Building parse(String text) {
        String name = null;
        double elevation = 0, gh = 20, gv = 44, n = 2.0;
        boolean sawMagic = false;
        Map<String, Material> materials = new LinkedHashMap<>();
        List<FloorHeader> floorHeaders = new ArrayList<>();
        List<List<Wall>> floorWalls = new ArrayList<>();
        List<AccessPoint> aps = new ArrayList<>();
        List<SteelSource> steel = new ArrayList<>();
        List<Connector> connectors = new ArrayList<>();
        // walls may reference floors declared earlier only; collect raw then validate
        String[] lines = text.split("\\R", -1);
        for (int ln = 0; ln < lines.length; ln++) {
            String line = lines[ln];
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] t = line.split("\\s+");
            int lineNo = ln + 1;
            try {
                if (!sawMagic) {
                    if (!t[0].equals(MAGIC)) throw new IllegalArgumentException("expected '" + MAGIC + " " + VERSION + "' header");
                    expect(t, 2);
                    if (Integer.parseInt(t[1]) != VERSION) throw new IllegalArgumentException("unsupported version " + t[1]);
                    sawMagic = true;
                    continue;
                }
                switch (t[0]) {
                    case "building" -> { expect(t, 2); name = t[1]; }
                    case "elevation" -> { expect(t, 2); elevation = d(t[1]); }
                    case "geomag" -> { expect(t, 3); gh = d(t[1]); gv = d(t[2]); }
                    case "pathloss" -> { expect(t, 2); n = d(t[1]); }
                    case "material" -> {
                        expect(t, 3);
                        if (materials.containsKey(t[1])) throw new IllegalArgumentException("duplicate material " + t[1]);
                        materials.put(t[1], new Material(t[1], d(t[2])));
                    }
                    case "floor" -> {
                        expect(t, 10);
                        int idx = Integer.parseInt(t[1]);
                        if (idx != floorHeaders.size()) throw new IllegalArgumentException("floors must be declared in order 0,1,2...");
                        floorHeaders.add(new FloorHeader(idx, t[2], d(t[3]), d(t[4]), d(t[5]), d(t[6]), d(t[7]), d(t[8]), d(t[9])));
                        floorWalls.add(new ArrayList<>());
                    }
                    case "wall" -> {
                        expect(t, 7);
                        int f = Integer.parseInt(t[1]);
                        if (f < 0 || f >= floorWalls.size()) throw new IllegalArgumentException("wall references undeclared floor " + f);
                        Material m = materials.get(t[6]);
                        if (m == null) throw new IllegalArgumentException("unknown material " + t[6]);
                        floorWalls.get(f).add(new Wall(f, d(t[2]), d(t[3]), d(t[4]), d(t[5]), m));
                    }
                    case "ap" -> {
                        expect(t, 7);
                        aps.add(new AccessPoint(t[1], Integer.parseInt(t[2]), d(t[3]), d(t[4]), d(t[5]), d(t[6])));
                    }
                    case "steel" -> {
                        expect(t, 8);
                        steel.add(new SteelSource(Integer.parseInt(t[1]), d(t[2]), d(t[3]), d(t[4]), d(t[5]), d(t[6]), d(t[7])));
                    }
                    case "stairs" -> {
                        expect(t, 8);
                        connectors.add(new Connector(t[1], Connector.Type.STAIRS, List.of(
                                new Connector.Stop(Integer.parseInt(t[2]), d(t[3]), d(t[4])),
                                new Connector.Stop(Integer.parseInt(t[5]), d(t[6]), d(t[7])))));
                    }
                    case "elevator" -> {
                        if (t.length < 6) throw new IllegalArgumentException("elevator needs id x y and >= 2 floors");
                        double x = d(t[2]), y = d(t[3]);
                        List<Connector.Stop> stops = new ArrayList<>();
                        for (int i = 4; i < t.length; i++) stops.add(new Connector.Stop(Integer.parseInt(t[i]), x, y));
                        connectors.add(new Connector(t[1], Connector.Type.ELEVATOR, stops));
                    }
                    default -> throw new IllegalArgumentException("unknown directive '" + t[0] + "'");
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("plan line " + lineNo + ": " + e.getMessage(), e);
            }
        }
        if (!sawMagic) throw new IllegalArgumentException("empty plan");
        if (name == null) throw new IllegalArgumentException("plan has no 'building' line");
        if (floorHeaders.isEmpty()) throw new IllegalArgumentException("plan has no floors");
        List<Floor> floors = new ArrayList<>();
        for (int i = 0; i < floorHeaders.size(); i++) {
            FloorHeader h = floorHeaders.get(i);
            floors.add(new Floor(h.index, h.name, h.elev, h.height, h.slab, h.minX, h.minY, h.maxX, h.maxY, floorWalls.get(i)));
        }
        return new Building(name, elevation, gh, gv, n, materials, floors, connectors, aps, steel);
    }

    private static void expect(String[] t, int n) {
        if (t.length != n) throw new IllegalArgumentException("'" + t[0] + "' expects " + (n - 1) + " values, got " + (t.length - 1));
    }

    private static double d(String s) {
        double v = Double.parseDouble(s);
        if (!Double.isFinite(v)) throw new IllegalArgumentException("non-finite number " + s);
        return v;
    }
}
