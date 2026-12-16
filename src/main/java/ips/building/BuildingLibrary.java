package ips.building;

import ips.core.Rng;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Three made-up multi-floor buildings, generated deterministically in code:
 *
 * <ul>
 *   <li><b>mall</b> - 3 floors, 120 x 80 m: wide central corridor, glass shop fronts, two open
 *       staircases and a central elevator; mild magnetic distortion.
 *   <li><b>carpark</b> - 4 levels, 90 x 60 m: open deck with a grid of steel-reinforced columns,
 *       parked cars, two stair cores and an elevator; strong magnetic distortion, sparse Wi-Fi.
 *   <li><b>hospital</b> - 4 floors, 100 x 60 m: ring corridor, many small drywall rooms, a
 *       lead-lined MRI suite with a strong magnet, stair cores at both ends, elevator bank.
 * </ul>
 */
public final class BuildingLibrary {
    private BuildingLibrary() {}

    public static final List<String> NAMES = List.of("mall", "carpark", "hospital");

    private static final ConcurrentHashMap<String, Building> CACHE = new ConcurrentHashMap<>();

    public static Building get(String name) {
        return CACHE.computeIfAbsent(name, n -> switch (n) {
            case "mall" -> mall();
            case "carpark" -> carpark();
            case "hospital" -> hospital();
            default -> throw new IllegalArgumentException("unknown building '" + n + "', known: " + NAMES);
        });
    }

    /** Field induced in steel is roughly aligned with the geomagnetic field (north and down). */
    private static double[] induced(double magnitude, double gh, double gv) {
        double n = StrictMath.hypot(gh, gv);
        return new double[] {0, round1(magnitude * gh / n), round1(-magnitude * gv / n)};
    }

    private static double round1(double v) { return Math.round(v * 10) / 10.0; }

    // ------------------------------------------------------------------------------------ mall

    static Building mall() {
        PlanBuilder p = new PlanBuilder("mall").groundElevation(35).geomag(20, 44).pathLossExponent(2.0);
        Material ext = p.material("exterior", 20);
        Material glass = p.material("glass", 3);
        Material brick = p.material("brick", 8);
        Material dry = p.material("drywall", 4);
        Material metal = p.material("metal", 15);
        String[] names = {"G", "L1", "L2"};
        for (int f = 0; f < 3; f++) {
            p.floor(names[f], 5.0 * f, 5.0, 18, 0, 0, 120, 80);
            p.rect(f, 0, 0, 120, 80, ext);
            // shop fronts with 4 m doors, one per 15 m shop
            double[] doors = new double[8];
            for (int i = 0; i < 8; i++) doors[i] = 7.5 + 15 * i;
            p.wallWithDoors(f, 0, 30, 120, 30, glass, 4, doors);
            if (f == 2) {
                // food court: north frontage open between x=30 and x=90
                p.wallWithDoors(f, 0, 50, 30, 50, glass, 4, 7.5, 22.5);
                p.wallWithDoors(f, 90, 50, 120, 50, glass, 4, 7.5, 22.5);
            } else {
                p.wallWithDoors(f, 0, 50, 120, 50, glass, 4, doors);
            }
            for (int i = 1; i < 8; i++) {
                double x = 15 * i;
                boolean merged = f == 1 && (i == 3 || i == 6); // department stores on L1
                if (!merged) p.wall(f, x, 0, x, 30, brick);
                boolean foodCourt = f == 2 && x > 30 && x < 90;
                if (!foodCourt) p.wall(f, x, 50, x, 80, brick);
            }
            // stockrooms at the back of every shop
            for (int i = 0; i < 8; i++) {
                double x0 = 15 * i;
                p.wallWithDoors(f, x0, 8, x0 + 15, 8, dry, 1.4, 12);
                if (!(f == 2 && x0 >= 30 && x0 < 90)) p.wallWithDoors(f, x0, 72, x0 + 15, 72, dry, 1.4, 3);
            }
            // central elevator shaft, door facing south
            p.shaft(f, 60, 40, 2.6, metal, 'S', 1.4);
            // access points: corridor + shops, shifted per floor to break vertical symmetry
            double s = 3 * f;
            double[] cx = {10, 35, 85, 110};
            for (int i = 0; i < cx.length; i++) {
                p.ap("M" + f + "C" + i, f, cx[i] + s, i % 2 == 0 ? 36 : 44, 3.0, i % 2 == 0 ? -37 : -39);
            }
            p.ap("M" + f + "E", f, 60 + s, 34, 3.0, -38);
            p.ap("M" + f + "S0", f, 22 + s, 15, 3.0, -38);
            p.ap("M" + f + "S1", f, 67 + s, 15, 3.0, -40);
            p.ap("M" + f + "N0", f, 37 - s, 65, 3.0, -38);
            p.ap("M" + f + "N1", f, 97 - s, 65, 3.0, -36);
            // steel: elevator cab and structural columns along the shop fronts
            double[] cab = induced(380, 20, 44);
            p.steel(f, 60, 40, 1.0, cab[0], cab[1], cab[2]);
            for (int i = 1; i < 8; i++) {
                double[] col = induced(120 + 20 * (i % 3), 20, 44);
                p.steel(f, 15 * i, 30.3, 1.5, col[0], col[1], col[2]);
                p.steel(f, 15 * i, 49.7, 1.5, col[0], col[1], col[2]);
            }
        }
        // open staircases in the corridor (west and east), switchback between levels
        p.stairs("SW01", 0, 18, 34, 1, 28, 34);
        p.stairs("SW12", 1, 28, 37, 2, 18, 37);
        p.stairs("SE01", 0, 102, 46, 1, 92, 46);
        p.stairs("SE12", 1, 92, 43, 2, 102, 43);
        p.elevator("E1", 60, 40, 0, 1, 2);
        return p.build();
    }

    // --------------------------------------------------------------------------------- carpark

    static Building carpark() {
        PlanBuilder p = new PlanBuilder("carpark").groundElevation(12).geomag(20, 44).pathLossExponent(2.1);
        Material parapet = p.material("parapet", 4);
        Material concrete = p.material("concrete", 12);
        Material column = p.material("column", 10);
        Material metal = p.material("metal", 15);
        Rng rng = Rng.derive(20240611L, "carpark-layout");
        for (int f = 0; f < 4; f++) {
            p.floor("P" + f, 3.2 * f, 3.2, 22, 0, 0, 90, 60);
            p.rect(f, 0, 0, 90, 60, parapet);
            p.wall(f, 16, 30, 74, 30, concrete); // ramp spine
            for (int gx = 1; gx <= 8; gx++) {
                for (int gy = 1; gy <= 4; gy++) {
                    double x = 10 * gx, y = 12 * gy;
                    p.rect(f, x - 0.3, y - 0.3, x + 0.3, y + 0.3, column);
                    double[] m = induced(260, 20, 44);
                    p.steel(f, x, y, 1.5, m[0], m[1], m[2]);
                }
            }
            // stair core A (south-west) and B (north-east)
            p.wall(f, 2, 2, 14, 2, concrete);
            p.wall(f, 14, 2, 14, 9, concrete);
            p.wallWithDoors(f, 2, 9, 14, 9, concrete, 1.6, 10.25);
            p.wall(f, 2, 2, 2, 9, concrete);
            p.wall(f, 76, 58, 88, 58, concrete);
            p.wall(f, 76, 51, 76, 58, concrete);
            p.wall(f, 88, 51, 88, 58, concrete);
            p.wallWithDoors(f, 76, 51, 88, 51, concrete, 1.6, 1.75);
            // elevator next to core A, door facing north
            p.shaft(f, 18.5, 5.5, 2.6, metal, 'N', 1.4);
            double[] cab = induced(420, 20, 44);
            p.steel(f, 18.5, 5.5, 1.0, cab[0], cab[1], cab[2]);
            // parked cars: random dipoles in the bays
            double[] bays = {6, 18, 42, 54};
            for (int c = 0; c < 30; c++) {
                double y = bays[rng.nextInt(4)] + rng.uniform(-1.5, 1.5);
                double x = rng.uniform(22, 86);
                double mag = rng.uniform(100, 300);
                double az = rng.uniform(-Math.PI, Math.PI), el = rng.uniform(-0.6, 0.6);
                p.steel(f, round1(x), round1(y), 0.6,
                        round1(mag * StrictMath.cos(el) * StrictMath.cos(az)),
                        round1(mag * StrictMath.cos(el) * StrictMath.sin(az)),
                        round1(mag * StrictMath.sin(el)));
            }
            double s = 3 * f;
            p.ap("P" + f + "A", f, 22 + s, 15, 2.6, -38);
            p.ap("P" + f + "B", f, 67 - s, 15, 2.6, -38);
            p.ap("P" + f + "C", f, 22 + s, 45, 2.6, -38);
            p.ap("P" + f + "D", f, 67 - s, 45, 2.6, -38);
            p.ap("P" + f + "E", f, 45 + s, 34, 2.6, -40);
        }
        p.stairs("SA01", 0, 4, 4, 1, 11, 4);
        p.stairs("SA12", 1, 11, 7, 2, 4, 7);
        p.stairs("SA23", 2, 4, 4, 3, 11, 4);
        p.stairs("SB01", 0, 86, 56, 1, 79, 56);
        p.stairs("SB12", 1, 79, 53, 2, 86, 53);
        p.stairs("SB23", 2, 86, 56, 3, 79, 56);
        p.elevator("L1", 18.5, 5.5, 0, 1, 2, 3);
        return p.build();
    }

    // -------------------------------------------------------------------------------- hospital

    static Building hospital() {
        PlanBuilder p = new PlanBuilder("hospital").groundElevation(60).geomag(20, 44).pathLossExponent(2.2);
        Material ext = p.material("exterior", 18);
        Material concrete = p.material("concrete", 12);
        Material dry = p.material("drywall", 5);
        Material lead = p.material("lead", 35);
        Material metal = p.material("metal", 15);
        for (int f = 0; f < 4; f++) {
            p.floor(f == 0 ? "Ground" : "Level" + f, 4.0 * f, 4.0, 20, 0, 0, 100, 60);
            p.rect(f, 0, 0, 100, 60, ext);
            // perimeter patient rooms (4 m wide) south and north, doors onto the ring corridor
            double[] doors = new double[23];
            doors[0] = 4;
            for (int i = 0; i < 21; i++) doors[i + 1] = 8 + 4 * i + 2;
            doors[22] = 96;
            p.wallWithDoors(f, 0, 8, 100, 8, dry, 1.2, doors);
            p.wallWithDoors(f, 0, 52, 100, 52, dry, 1.2, doors);
            for (int i = 0; i <= 21; i++) {
                double x = 8 + 4 * i;
                p.wall(f, x, 0, x, 8, dry);
                p.wall(f, x, 52, x, 60, dry);
            }
            // west and east ends: room / stair core / room
            p.wallWithDoors(f, 8, 8, 8, 52, dry, 1.4, 7, 25, 36);   // doors at y=15, 33, 44
            p.wallWithDoors(f, 92, 8, 92, 52, dry, 1.4, 7, 18, 36); // doors at y=15, 26, 44
            p.wall(f, 0, 22, 8, 22, concrete);
            p.wall(f, 0, 36, 8, 36, concrete);
            p.wall(f, 92, 22, 100, 22, concrete);
            p.wall(f, 92, 36, 100, 36, concrete);
            // inner block x 11..89, y 11..49 with central corridor y 28..32
            p.wallWithDoors(f, 11, 11, 11, 49, concrete, 4, 19);
            p.wallWithDoors(f, 89, 11, 89, 49, concrete, 4, 19);
            for (int i = 0; i < 6; i++) {
                double x0 = 11 + 13 * i;
                boolean mri = f == 0 && i == 4;
                Material sm = mri ? lead : dry;
                p.wallWithDoors(f, x0, 11, x0 + 13, 11, sm, 1.4, 3);
                p.wallWithDoors(f, x0, 28, x0 + 13, 28, sm, 1.4, 6.5);
                boolean lobby = i == 3;
                p.wallWithDoors(f, x0, 32, x0 + 13, 32, dry, lobby ? 2.4 : 1.4, 6.5);
                p.wallWithDoors(f, x0, 49, x0 + 13, 49, dry, 1.4, 10);
                if (i > 0) {
                    boolean leadPartition = f == 0 && (i == 4 || i == 5);
                    p.wall(f, x0, 11, x0, 28, leadPartition ? lead : dry);
                    p.wall(f, x0, 32, x0, 49, dry);
                }
            }
            // elevator bank in the lobby (inner north room 3: x 50..63)
            p.shaft(f, 53.5, 45, 2.6, metal, 'S', 1.4);
            p.shaft(f, 59.5, 45, 2.6, metal, 'S', 1.4);
            double[] cab = induced(400, 20, 44);
            p.steel(f, 53.5, 45, 1.0, cab[0], cab[1], cab[2]);
            p.steel(f, 59.5, 45, 1.0, cab[0], cab[1], cab[2]);
            // steel bed frames in every other patient room
            for (int i = 0; i < 21; i += 2) {
                double[] bed = induced(60, 20, 44);
                p.steel(f, 10 + 4 * i, 4, 0.6, bed[0], bed[1], bed[2]);
                p.steel(f, 10 + 4 * i, 56, 0.6, bed[0], bed[1], bed[2]);
            }
            double s = f % 2 == 0 ? 0 : 5;
            p.ap("H" + f + "S0", f, 20 + s, 9.5, 2.8, -38);
            p.ap("H" + f + "S1", f, 50 + s, 9.5, 2.8, -38);
            p.ap("H" + f + "S2", f, 80 + s, 9.5, 2.8, -38);
            p.ap("H" + f + "N0", f, 20 - s, 50.5, 2.8, -38);
            p.ap("H" + f + "N1", f, 50 - s, 50.5, 2.8, -38);
            p.ap("H" + f + "N2", f, 80 - s, 50.5, 2.8, -38);
            p.ap("H" + f + "W", f, 9.5, 30 + s / 2, 2.8, -38);
            p.ap("H" + f + "E", f, 90.5, 30 - s / 2, 2.8, -38);
            p.ap("H" + f + "C0", f, 30 + s, 30, 2.8, -39);
            p.ap("H" + f + "C1", f, 70 - s, 30, 2.8, -39);
        }
        // MRI magnet on the ground floor (inner south room 4: x 63..76)
        p.steel(0, 69.5, 19.5, 1.0, 0, 0, 20000);
        // stair cores
        p.stairs("SW01", 0, 1.5, 24.5, 1, 6.5, 24.5);
        p.stairs("SW12", 1, 6.5, 27.5, 2, 1.5, 27.5);
        p.stairs("SW23", 2, 1.5, 24.5, 3, 6.5, 24.5);
        p.stairs("SE01", 0, 98.5, 33.5, 1, 93.5, 33.5);
        p.stairs("SE12", 1, 93.5, 30.5, 2, 98.5, 30.5);
        p.stairs("SE23", 2, 98.5, 33.5, 3, 93.5, 33.5);
        p.elevator("LA", 53.5, 45, 0, 1, 2, 3);
        p.elevator("LB", 59.5, 45, 0, 1, 2, 3);
        return p.build();
    }
}
