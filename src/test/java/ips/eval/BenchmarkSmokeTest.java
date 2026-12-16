package ips.eval;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.engine.EngineConfig;
import ips.testing.Test;
import java.util.ArrayList;
import java.util.List;

/** A small version of the 510-walk benchmark (seeds disjoint from the full run) as a regression gate. */
public class BenchmarkSmokeTest {
    @Test
    public void tenWalksPerBuildingMeetTheBounds() throws Exception {
        List<Building> bs = new ArrayList<>();
        for (String n : BuildingLibrary.NAMES) bs.add(BuildingLibrary.get(n));
        BenchmarkCriteria c = new BenchmarkCriteria(3.0, 6.0, 0.95, 0.85, 30);
        BenchmarkReport r = Benchmark.run(bs, 10, 5000, EngineConfig.defaults(), Runtime.getRuntime().availableProcessors(), 1, c, null);
        assertTrue(r.passed(), "bounds: " + r.failures() + "\n" + r.markdown());
        assertTrue(r.overall().stepCountError() < 0.03, "step count error " + r.overall().stepCountError());
    }

    @Test
    public void reportRendersAndCountsWalks() throws Exception {
        BenchmarkReport r = Benchmark.run(List.of(BuildingLibrary.get("hospital")), 2, 7000, EngineConfig.defaults(), 2, 0,
                new BenchmarkCriteria(3, 6, 0.95, 0.5, 500), null);
        assertFalse(r.passed(), "fewer than 500 walks must fail the walk-count criterion");
        assertTrue(r.markdown().contains("| hospital | 2 |"), "table row");
        assertEquals(3, r.csv().split("\n").length, "csv header + 2 rows");
    }
}
