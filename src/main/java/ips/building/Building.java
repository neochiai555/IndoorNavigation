package ips.building;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A complete published floor plan. Immutable. */
public final class Building {
    /** Height of a hand-held phone above the floor (m); shared assumption of simulator and engine. */
    public static final double PHONE_HEIGHT = 1.2;

    private final String name;
    private final double groundElevation;
    private final double geomagHorizontal, geomagVertical;
    private final double pathLossExponent;
    private final Map<String, Material> materials;
    private final List<Floor> floors;
    private final List<Connector> connectors;
    private final List<AccessPoint> accessPoints;
    private final List<SteelSource> steel;

    public Building(String name, double groundElevation, double geomagHorizontal, double geomagVertical,
                    double pathLossExponent, Map<String, Material> materials, List<Floor> floors,
                    List<Connector> connectors, List<AccessPoint> accessPoints, List<SteelSource> steel) {
        this.name = name;
        this.groundElevation = groundElevation;
        this.geomagHorizontal = geomagHorizontal;
        this.geomagVertical = geomagVertical;
        this.pathLossExponent = pathLossExponent;
        this.materials = Collections.unmodifiableMap(new LinkedHashMap<>(materials));
        List<Floor> sorted = new ArrayList<>(floors);
        sorted.sort((a, b) -> Integer.compare(a.index(), b.index()));
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).index() != i) throw new IllegalArgumentException("floors must be numbered 0..n-1");
            if (i > 0 && sorted.get(i).elevation() <= sorted.get(i - 1).elevation()) {
                throw new IllegalArgumentException("floor elevations must increase");
            }
        }
        this.floors = List.copyOf(sorted);
        this.connectors = List.copyOf(connectors);
        this.accessPoints = List.copyOf(accessPoints);
        this.steel = List.copyOf(steel);
        for (Connector c : this.connectors) {
            for (Connector.Stop s : c.stops()) {
                if (s.floor() < 0 || s.floor() >= this.floors.size()) {
                    throw new IllegalArgumentException("connector " + c.id() + " references missing floor");
                }
            }
        }
        for (AccessPoint ap : this.accessPoints) {
            if (ap.floor() < 0 || ap.floor() >= this.floors.size()) {
                throw new IllegalArgumentException("AP " + ap.id() + " references missing floor");
            }
        }
    }

    public String name() { return name; }
    public double groundElevation() { return groundElevation; }
    /** Horizontal geomagnetic component pointing to +y (north), microtesla. */
    public double geomagHorizontal() { return geomagHorizontal; }
    /** Vertical geomagnetic component pointing down, microtesla. */
    public double geomagVertical() { return geomagVertical; }
    public double geomagMagnitude() { return StrictMath.hypot(geomagHorizontal, geomagVertical); }
    public double pathLossExponent() { return pathLossExponent; }
    public Map<String, Material> materials() { return materials; }
    public List<Floor> floors() { return floors; }
    public Floor floor(int i) { return floors.get(i); }
    public int floorCount() { return floors.size(); }
    public List<Connector> connectors() { return connectors; }
    public List<AccessPoint> accessPoints() { return accessPoints; }
    public List<SteelSource> steel() { return steel; }

    /** Absolute height (above building ground) of a point {@code h} metres above floor {@code f}. */
    public double absZ(int floor, double heightAboveFloor) { return floors.get(floor).elevation() + heightAboveFloor; }

    /** Floor whose phone-height level is closest to absolute height z. */
    public int nearestFloor(double z) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (Floor f : floors) {
            double d = Math.abs(f.elevation() + PHONE_HEIGHT - z);
            if (d < bd) {
                bd = d;
                best = f.index();
            }
        }
        return best;
    }

    public int wallCount() {
        int n = 0;
        for (Floor f : floors) n += f.walls().size();
        return n;
    }
}
