package ips.eval;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.engine.EngineConfig;
import ips.engine.PositioningEngine;
import ips.sim.Scenario;
import ips.testing.Test;
import ips.trace.SensorTrace;
import ips.trace.TraceIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class ReplayTest {
    @Test
    public void sameSeedReplaysIdentically() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            WalkResult a = WalkRunner.run(b, 123, EngineConfig.defaults()).result();
            WalkResult c = WalkRunner.run(b, 123, EngineConfig.defaults()).result();
            assertEquals(a.digest(), c.digest(), n + " engine digest");
            assertEquals(a.medianError(), c.medianError(), n + " metrics");
        }
    }

    @Test
    public void engineOnTraceFileEqualsEngineInMemory() throws Exception {
        Building b = BuildingLibrary.get("hospital");
        Scenario sc = Scenario.create(b, 9);
        Path f = Files.createTempFile("ips-trace", ".txt");
        try {
            TraceIO.write(sc.trace(), b, f);
            SensorTrace back = TraceIO.read(f, b);
            PositioningEngine.Result mem = PositioningEngine.run(b, sc.trace(), EngineConfig.defaults(), 9);
            PositioningEngine.Result file = PositioningEngine.run(b, back, EngineConfig.defaults(), 9);
            assertEquals(WalkRunner.evaluate(b, 9, sc.truth(), mem).digest(), WalkRunner.evaluate(b, 9, sc.truth(), file).digest(), "digest");
        } finally {
            Files.deleteIfExists(f);
        }
    }

    @Test
    public void benchmarkResultIndependentOfThreadCount() throws Exception {
        List<Building> bs = List.of(BuildingLibrary.get("mall"), BuildingLibrary.get("carpark"));
        BenchmarkCriteria lax = new BenchmarkCriteria(100, 100, 0, 0, 0);
        BenchmarkReport one = Benchmark.run(bs, 3, 900, EngineConfig.defaults(), 1, 0, lax, null);
        BenchmarkReport many = Benchmark.run(bs, 3, 900, EngineConfig.defaults(), 6, 0, lax, null);
        assertEquals(one.csv(), many.csv(), "per-walk CSV identical for 1 and 6 threads");
    }

    @Test
    public void differentEngineSeedChangesOnlyTheEngine() {
        Building b = BuildingLibrary.get("mall");
        Scenario sc = Scenario.create(b, 5);
        String d1 = WalkRunner.evaluate(b, 5, sc.truth(), PositioningEngine.run(b, sc.trace(), EngineConfig.defaults(), 1)).digest();
        String d2 = WalkRunner.evaluate(b, 5, sc.truth(), PositioningEngine.run(b, sc.trace(), EngineConfig.defaults(), 2)).digest();
        assertFalse(d1.equals(d2), "engine RNG seed matters");
    }
}
