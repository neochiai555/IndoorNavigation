package ips.sim;

import static ips.testing.Assert.*;

import ips.building.Building;
import ips.building.BuildingLibrary;
import ips.testing.Test;
import ips.trace.SensorTrace;
import ips.trace.TraceIO;
import java.nio.file.Files;
import java.nio.file.Path;

public class DeterminismTest {
    @Test
    public void sameSeedSameTrace() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            assertEquals(Scenario.create(b, 77).trace().digest(), Scenario.create(b, 77).trace().digest(), n + " replay");
            assertFalse(Scenario.create(b, 77).trace().digest().equals(Scenario.create(b, 78).trace().digest()), n + " seeds differ");
        }
    }

    @Test
    public void traceFileRoundTripsBitExactly() throws Exception {
        Building b = BuildingLibrary.get("carpark");
        SensorTrace tr = Scenario.create(b, 5).trace();
        Path f = Files.createTempFile("ips-trace", ".txt");
        try {
            TraceIO.write(tr, b, f);
            SensorTrace back = TraceIO.read(f, b);
            assertEquals(tr.digest(), back.digest(), "digest after write/read");
        } finally {
            Files.deleteIfExists(f);
        }
    }
}
