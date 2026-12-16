package ips.cli;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.building.PlanIO;
import ips.engine.EngineConfig;
import ips.engine.Estimate;
import ips.engine.PositioningEngine;
import ips.eval.Benchmark;
import ips.eval.BenchmarkCriteria;
import ips.eval.BenchmarkReport;
import ips.eval.ModelChecks;
import ips.eval.WalkResult;
import ips.eval.WalkRunner;
import ips.sim.Scenario;
import ips.trace.SensorTrace;
import ips.trace.TraceIO;
import ips.viz.HtmlExporter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Command-line runner. Run without arguments for usage. */
public final class Main {
    private Main() {}

    static final String USAGE = """
            usage: java -jar build/ips.jar <command> [options]

            commands:
              export-plans  [--out DIR]                       write the built-in buildings as .plan files
              simulate      (--building NAME | --plan FILE) --seed N --out TRACE
                                                              simulate one walk and write its sensor trace
              locate        (--building NAME | --plan FILE) --trace TRACE [--seed N] [--out CSV]
                                                              run the engine on a trace file (no ground truth needed)
              run           (--building NAME | --plan FILE) --seed N [--html FILE] [--particles N]
                                                              simulate + locate + score one walk
              bench         [--walks-per-building N] [--seed N] [--buildings a,b,c] [--threads N]
                            [--particles N] [--replay N] [--report FILE.md] [--csv FILE.csv]
                                                              seeded benchmark; exit code 1 if a bound fails
              replay-check  (--building NAME | --plan FILE) --seed N
                                                              run a walk twice and compare digests
              check-models                                    sensor/radio/magnetic models vs analytic references

            buildings: mall, carpark, hospital
            """;

    public static void main(String[] args) throws Exception {
        int code = run(args);
        if (code != 0) System.exit(code);
    }

    static int run(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help")) {
            System.out.print(USAGE);
            return args.length == 0 ? 2 : 0;
        }
        Map<String, String> o = options(args);
        return switch (args[0]) {
            case "export-plans" -> exportPlans(o);
            case "simulate" -> simulate(o);
            case "locate" -> locate(o);
            case "run" -> runOne(o);
            case "bench" -> bench(o);
            case "replay-check" -> replayCheck(o);
            case "check-models" -> checkModels();
            default -> {
                System.err.println("unknown command: " + args[0]);
                System.err.print(USAGE);
                yield 2;
            }
        };
    }

    static Map<String, String> options(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            if (!args[i].startsWith("--")) throw new IllegalArgumentException("unexpected argument " + args[i]);
            String k = args[i].substring(2);
            if (i + 1 >= args.length || args[i + 1].startsWith("--")) throw new IllegalArgumentException("--" + k + " needs a value");
            m.put(k, args[++i]);
        }
        return m;
    }

    static Building building(Map<String, String> o) throws Exception {
        if (o.containsKey("plan")) return PlanIO.readFile(Path.of(o.get("plan")));
        if (o.containsKey("building")) return BuildingLibrary.get(o.get("building"));
        throw new IllegalArgumentException("need --building NAME or --plan FILE");
    }

    static long seed(Map<String, String> o) {
        String s = o.get("seed");
        if (s == null) throw new IllegalArgumentException("need --seed N");
        return Long.parseLong(s);
    }

    static EngineConfig config(Map<String, String> o) {
        EngineConfig c = EngineConfig.defaults();
        if (o.containsKey("particles")) c = c.withParticles(Integer.parseInt(o.get("particles")));
        return c;
    }

    static int exportPlans(Map<String, String> o) throws Exception {
        Path dir = Path.of(o.getOrDefault("out", "data/buildings"));
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            Path p = dir.resolve(n + ".plan");
            PlanIO.writeFile(b, p);
            System.out.printf(Locale.ROOT, "%s: %d floors, %d walls, %d APs, %d connectors, %d steel sources -> %s%n",
                    n, b.floorCount(), b.wallCount(), b.accessPoints().size(), b.connectors().size(), b.steel().size(), p);
        }
        return 0;
    }

    static int simulate(Map<String, String> o) throws Exception {
        Building b = building(o);
        long seed = seed(o);
        Scenario sc = Scenario.create(b, seed);
        Path out = Path.of(required(o, "out"));
        TraceIO.write(sc.trace(), b, out);
        System.out.printf(Locale.ROOT, "%s seed %d: %.0f s, %.0f m, %d true steps, %d floor changes, %d IMU samples, %d Wi-Fi scans -> %s%n",
                b.name(), seed, sc.truth().duration(), sc.truth().pathLength(), sc.truth().stepTimes().size(),
                sc.truth().transitions().size(), sc.trace().imuCount(), sc.trace().scans().size(), out);
        System.out.println("trace digest " + sc.trace().digest());
        return 0;
    }

    static int locate(Map<String, String> o) throws Exception {
        Building b = building(o);
        SensorTrace tr = TraceIO.read(Path.of(required(o, "trace")), b);
        long seed = o.containsKey("seed") ? seed(o) : 0;
        PositioningEngine.Result r = PositioningEngine.run(b, tr, config(o), seed);
        System.out.printf(Locale.ROOT, "%d estimates, %d steps, %d floor events%n", r.estimates().size(), r.stepTimes().size(), r.floorEvents().size());
        for (PositioningEngine.FloorEvent fe : r.floorEvents()) {
            System.out.printf(Locale.ROOT, "  t=%.1f s floor %s -> %s (%s)%n", fe.t(), b.floor(fe.fromFloor()).name(), b.floor(fe.toFloor()).name(), fe.mode());
        }
        if (!r.estimates().isEmpty()) {
            Estimate e = r.estimates().get(r.estimates().size() - 1);
            System.out.printf(Locale.ROOT, "final estimate: x=%.2f y=%.2f floor %s (spread %.1f m)%n", e.x(), e.y(), b.floor(e.floor()).name(), e.spread());
        }
        if (o.containsKey("out")) {
            StringBuilder sb = new StringBuilder("t,x,y,floor,spread,floor_confidence,heading_rad\n");
            for (Estimate e : r.estimates()) {
                sb.append(String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%d,%.3f,%.4f,%.4f%n", e.t(), e.x(), e.y(), e.floor(), e.spread(), e.floorConfidence(), e.heading()));
            }
            write(Path.of(o.get("out")), sb.toString());
            System.out.println("estimates -> " + o.get("out"));
        }
        return 0;
    }

    static int runOne(Map<String, String> o) throws Exception {
        Building b = building(o);
        long seed = seed(o);
        WalkRunner.Run run = WalkRunner.run(b, seed, config(o));
        WalkResult r = run.result();
        System.out.printf(Locale.ROOT, "%s seed %d: %.0f s, %.0f m walked%n", b.name(), seed, r.duration(), r.pathLength());
        System.out.printf(Locale.ROOT, "  error median %.2f m, p90 %.2f m, max %.2f m; floor accuracy %.1f%%%n",
                r.medianError(), r.p90Error(), r.maxError(), 100 * r.floorAccuracy());
        System.out.printf(Locale.ROOT, "  steps %d detected / %d true; floor changes %d matched / %d true / %d detected%n",
                r.detectedSteps(), r.trueSteps(), r.matchedTransitions(), r.trueTransitions(), r.detectedTransitions());
        System.out.println("  digest " + r.digest());
        if (o.containsKey("html")) {
            HtmlExporter.write(run, Path.of(o.get("html")));
            System.out.println("  view -> " + o.get("html"));
        }
        return 0;
    }

    static int bench(Map<String, String> o) throws Exception {
        int walks = Integer.parseInt(o.getOrDefault("walks-per-building", "170"));
        long seed = Long.parseLong(o.getOrDefault("seed", "1000"));
        int threads = Integer.parseInt(o.getOrDefault("threads", String.valueOf(Runtime.getRuntime().availableProcessors())));
        int replay = Integer.parseInt(o.getOrDefault("replay", "3"));
        List<Building> bs = new ArrayList<>();
        for (String n : o.getOrDefault("buildings", String.join(",", BuildingLibrary.NAMES)).split(",")) {
            bs.add(n.endsWith(".plan") ? PlanIO.readFile(Path.of(n)) : BuildingLibrary.get(n.trim()));
        }
        System.out.printf(Locale.ROOT, "benchmark: %d buildings x %d walks, seeds %d..%d, %d threads%n",
                bs.size(), walks, seed, seed + walks - 1, threads);
        BenchmarkReport rep = Benchmark.run(bs, walks, seed, config(o), threads, replay, BenchmarkCriteria.defaults(), System.out::println);
        String md = rep.markdown();
        System.out.println();
        System.out.println(md);
        if (o.containsKey("report")) write(Path.of(o.get("report")), md);
        if (o.containsKey("csv")) write(Path.of(o.get("csv")), rep.csv());
        return rep.passed() ? 0 : 1;
    }

    static int replayCheck(Map<String, String> o) throws Exception {
        Building b = building(o);
        long seed = seed(o);
        EngineConfig cfg = config(o);
        WalkRunner.Run a = WalkRunner.run(b, seed, cfg), c = WalkRunner.run(b, seed, cfg);
        String ta = a.scenario().trace().digest(), tc = c.scenario().trace().digest();
        System.out.println("trace digest   run 1: " + ta);
        System.out.println("trace digest   run 2: " + tc);
        System.out.println("engine digest  run 1: " + a.result().digest());
        System.out.println("engine digest  run 2: " + c.result().digest());
        boolean same = ta.equals(tc) && a.result().digest().equals(c.result().digest());
        System.out.println(same ? "IDENTICAL" : "DIFFERENT");
        return same ? 0 : 1;
    }

    static int checkModels() {
        boolean ok = true;
        for (ModelChecks.Check c : ModelChecks.run()) {
            ok &= c.pass();
            System.out.printf(Locale.ROOT, "%-4s %-70s expected %12.6f  actual %12.6f  (tol %.1e)%n",
                    c.pass() ? "OK" : "FAIL", c.name(), c.expected(), c.actual(), c.tolerance());
        }
        return ok ? 0 : 1;
    }

    static String required(Map<String, String> o, String k) {
        String v = o.get(k);
        if (v == null) throw new IllegalArgumentException("need --" + k);
        return v;
    }

    static void write(Path p, String s) throws Exception {
        Path parent = p.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(p, s, StandardCharsets.UTF_8);
    }
}
