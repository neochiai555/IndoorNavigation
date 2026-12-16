package ips.trace;

import ips.building.AccessPoint;
import ips.building.Building;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Text trace format, one event per line in time order:
 *
 * <pre>
 * ipstrace 1
 * building mall
 * I t ax ay az gx gy gz mx my mz
 * B t pressure_hPa
 * W t apId:rssi apId:rssi ...
 * </pre>
 *
 * Doubles are written with {@link Double#toString}, which round-trips exactly.
 */
public final class TraceIO {
    private TraceIO() {}

    public static void write(SensorTrace tr, Building b, Path path) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        try (BufferedWriter w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            w.write("ipstrace 1\n");
            w.write("building " + tr.building() + "\n");
            int bi = 0, wi = 0;
            List<WifiScan> scans = tr.scans();
            for (int i = 0; i < tr.imuCount(); i++) {
                double t = tr.imuT()[i];
                while (bi < tr.baroT().length && tr.baroT()[bi] <= t) {
                    w.write("B " + tr.baroT()[bi] + " " + tr.baroP()[bi] + "\n");
                    bi++;
                }
                while (wi < scans.size() && scans.get(wi).t() <= t) writeScan(w, scans.get(wi++), b);
                StringBuilder sb = new StringBuilder("I ").append(t);
                for (int k = 0; k < 3; k++) sb.append(' ').append(tr.acc()[3 * i + k]);
                for (int k = 0; k < 3; k++) sb.append(' ').append(tr.gyro()[3 * i + k]);
                for (int k = 0; k < 3; k++) sb.append(' ').append(tr.mag()[3 * i + k]);
                w.write(sb.append('\n').toString());
            }
            while (bi < tr.baroT().length) {
                w.write("B " + tr.baroT()[bi] + " " + tr.baroP()[bi] + "\n");
                bi++;
            }
            while (wi < scans.size()) writeScan(w, scans.get(wi++), b);
        }
    }

    private static void writeScan(BufferedWriter w, WifiScan s, Building b) throws IOException {
        StringBuilder sb = new StringBuilder("W ").append(s.t());
        for (int k = 0; k < s.size(); k++) {
            sb.append(' ').append(b.accessPoints().get(s.apIndex()[k]).id()).append(':').append(s.rssi()[k]);
        }
        w.write(sb.append('\n').toString());
    }

    public static SensorTrace read(Path path, Building b) throws IOException {
        Map<String, Integer> apIdx = new HashMap<>();
        List<AccessPoint> aps = b.accessPoints();
        for (int i = 0; i < aps.size(); i++) apIdx.put(aps.get(i).id(), i);
        DoubleList t = new DoubleList(), acc = new DoubleList(), gyro = new DoubleList(), mag = new DoubleList();
        DoubleList bt = new DoubleList(), bp = new DoubleList();
        List<WifiScan> scans = new ArrayList<>();
        String building = null;
        try (BufferedReader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line = r.readLine();
            if (line == null || !line.trim().equals("ipstrace 1")) throw new IOException("not an ipstrace v1 file");
            int ln = 1;
            while ((line = r.readLine()) != null) {
                ln++;
                if (line.isBlank()) continue;
                String[] p = line.trim().split("\\s+");
                try {
                    switch (p[0]) {
                        case "building" -> building = p[1];
                        case "I" -> {
                            if (p.length != 11) throw new IOException("IMU line needs 10 values");
                            t.add(Double.parseDouble(p[1]));
                            for (int k = 0; k < 3; k++) acc.add(Double.parseDouble(p[2 + k]));
                            for (int k = 0; k < 3; k++) gyro.add(Double.parseDouble(p[5 + k]));
                            for (int k = 0; k < 3; k++) mag.add(Double.parseDouble(p[8 + k]));
                        }
                        case "B" -> {
                            bt.add(Double.parseDouble(p[1]));
                            bp.add(Double.parseDouble(p[2]));
                        }
                        case "W" -> {
                            int n = p.length - 2;
                            int[] idx = new int[n], rssi = new int[n];
                            for (int k = 0; k < n; k++) {
                                String[] kv = p[2 + k].split(":");
                                Integer ai = apIdx.get(kv[0]);
                                if (ai == null) throw new IOException("unknown AP id " + kv[0]);
                                idx[k] = ai;
                                rssi[k] = Integer.parseInt(kv[1]);
                            }
                            scans.add(new WifiScan(Double.parseDouble(p[1]), idx, rssi));
                        }
                        default -> throw new IOException("unknown record type " + p[0]);
                    }
                } catch (RuntimeException e) {
                    throw new IOException("trace line " + ln + ": " + e.getMessage(), e);
                }
            }
        }
        return new SensorTrace(building == null ? b.name() : building, t.toArray(), acc.toArray(), gyro.toArray(),
                mag.toArray(), bt.toArray(), bp.toArray(), scans);
    }

    /** Minimal growable double array. */
    public static final class DoubleList {
        private double[] a = new double[1024];
        private int n;

        public void add(double v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }

        public int size() { return n; }

        public double get(int i) { return a[i]; }

        public double[] toArray() { return java.util.Arrays.copyOf(a, n); }
    }
}
