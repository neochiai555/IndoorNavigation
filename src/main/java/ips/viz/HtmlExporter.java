package ips.viz;

import ips.building.AccessPoint;
import ips.building.Building;
import ips.building.Connector;
import ips.building.Floor;
import ips.building.Wall;
import ips.engine.Estimate;
import ips.eval.WalkResult;
import ips.eval.WalkRunner;
import ips.sim.TruePath;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Writes a self-contained HTML page (template {@code viewer.html} + embedded JSON) showing the
 * floor plan, the true and the estimated path, a time slider and the error over time. Opens from
 * disk in any browser; no server or network needed.
 */
public final class HtmlExporter {
    private HtmlExporter() {}

    public static void write(WalkRunner.Run run, Path out) throws IOException {
        String template;
        try (InputStream in = HtmlExporter.class.getResourceAsStream("/viewer.html")) {
            if (in == null) throw new IOException("viewer.html resource missing from the classpath");
            template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String html = template.replace("/*__DATA__*/null", json(run));
        Path parent = out.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(out, html, StandardCharsets.UTF_8);
    }

    static String json(WalkRunner.Run run) {
        Building b = run.scenario().building();
        TruePath tp = run.scenario().truth();
        List<Estimate> est = run.engine().estimates();
        WalkResult r = run.result();
        StringBuilder sb = new StringBuilder(1 << 20);
        sb.append("{\"building\":").append(str(b.name())).append(",\"seed\":").append(r.seed());
        sb.append(",\"floors\":[");
        for (Floor f : b.floors()) {
            if (f.index() > 0) sb.append(',');
            sb.append("{\"index\":").append(f.index()).append(",\"name\":").append(str(f.name()))
                    .append(",\"minX\":").append(n(f.minX())).append(",\"minY\":").append(n(f.minY()))
                    .append(",\"maxX\":").append(n(f.maxX())).append(",\"maxY\":").append(n(f.maxY())).append(",\"walls\":[");
            for (int i = 0; i < f.walls().size(); i++) {
                Wall w = f.walls().get(i);
                if (i > 0) sb.append(',');
                sb.append('[').append(n(w.x1())).append(',').append(n(w.y1())).append(',').append(n(w.x2())).append(',')
                        .append(n(w.y2())).append(',').append(n(w.material().wifiDb())).append(']');
            }
            sb.append("]}");
        }
        sb.append("],\"aps\":[");
        for (int i = 0; i < b.accessPoints().size(); i++) {
            AccessPoint a = b.accessPoints().get(i);
            if (i > 0) sb.append(',');
            sb.append('[').append(n(a.x())).append(',').append(n(a.y())).append(',').append(a.floor()).append(',').append(str(a.id())).append(']');
        }
        sb.append("],\"connectors\":[");
        for (int i = 0; i < b.connectors().size(); i++) {
            Connector c = b.connectors().get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"id\":").append(str(c.id())).append(",\"type\":").append(str(c.type().name())).append(",\"stops\":[");
            for (int k = 0; k < c.stops().size(); k++) {
                Connector.Stop s = c.stops().get(k);
                if (k > 0) sb.append(',');
                sb.append('[').append(s.floor()).append(',').append(n(s.x())).append(',').append(n(s.y())).append(']');
            }
            sb.append("]}");
        }
        // truth at 5 Hz: [t, x, y, floor]
        sb.append("],\"truth\":[");
        boolean first = true;
        for (int i = 0; i < tp.size(); i += 10) {
            if (!first) sb.append(',');
            first = false;
            sb.append('[').append(n(tp.t()[i])).append(',').append(n(tp.x()[i])).append(',').append(n(tp.y()[i])).append(',')
                    .append(tp.floor()[i]).append(']');
        }
        sb.append("],\"est\":[");
        for (int i = 0; i < est.size(); i++) {
            Estimate e = est.get(i);
            if (i > 0) sb.append(',');
            sb.append('[').append(n(e.t())).append(',').append(n(e.x())).append(',').append(n(e.y())).append(',')
                    .append(e.floor()).append(',').append(n(e.spread())).append(']');
        }
        // 1 Hz errors with floor correctness: [t, err, floorOk]
        sb.append("],\"errors\":[");
        if (!est.isEmpty()) {
            int k = 0;
            first = true;
            for (double ts = Math.ceil(est.get(0).t()); ts <= tp.t()[tp.size() - 1]; ts += WalkRunner.SAMPLE_PERIOD) {
                while (k + 1 < est.size() && est.get(k + 1).t() <= ts) k++;
                Estimate e = est.get(k);
                int i = tp.indexAt(ts);
                if (!first) sb.append(',');
                first = false;
                sb.append('[').append(n(ts)).append(',').append(n(StrictMath.hypot(e.x() - tp.x()[i], e.y() - tp.y()[i])))
                        .append(',').append(e.floor() == tp.levelFloor()[i] ? 1 : 0).append(']');
            }
        }
        sb.append("],\"transitions\":[");
        for (int i = 0; i < tp.transitions().size(); i++) {
            TruePath.Transition t = tp.transitions().get(i);
            if (i > 0) sb.append(',');
            sb.append('[').append(n(t.tStart())).append(',').append(n(t.tEnd())).append(',').append(t.fromFloor()).append(',')
                    .append(t.toFloor()).append(']');
        }
        sb.append("],\"summary\":{");
        sb.append("\"duration\":").append(n(r.duration())).append(",\"pathLength\":").append(n(r.pathLength()))
                .append(",\"median\":").append(n(r.medianError())).append(",\"p90\":").append(n(r.p90Error()))
                .append(",\"max\":").append(n(r.maxError())).append(",\"floorAccuracy\":").append(n(r.floorAccuracy()))
                .append(",\"trueTransitions\":").append(r.trueTransitions()).append(",\"matched\":").append(r.matchedTransitions())
                .append(",\"trueSteps\":").append(r.trueSteps()).append(",\"detectedSteps\":").append(r.detectedSteps());
        sb.append("}}");
        return sb.toString();
    }

    private static String n(double v) {
        if (!Double.isFinite(v)) return "null";
        return String.format(Locale.ROOT, "%.3f", v);
    }

    private static String str(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '<') sb.append("\\u003c");
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }
}
