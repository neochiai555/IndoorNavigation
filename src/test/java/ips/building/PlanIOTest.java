package ips.building;

import static ips.testing.Assert.*;

import ips.testing.Test;
import java.nio.file.Files;
import java.nio.file.Path;

public class PlanIOTest {
    @Test
    public void libraryBuildingsRoundTripExactly() {
        for (String n : BuildingLibrary.NAMES) {
            Building b = BuildingLibrary.get(n);
            String text = PlanIO.write(b);
            Building back = PlanIO.parse(text);
            assertEquals(text, PlanIO.write(back), n + ": write(parse(write(b))) == write(b)");
            assertEquals(b.wallCount(), back.wallCount(), n + " walls");
            assertEquals(b.steel(), back.steel(), n + " steel (records compare by value)");
            assertEquals(b.accessPoints(), back.accessPoints(), n + " APs");
            assertEquals(b.connectors(), back.connectors(), n + " connectors");
            for (int f = 0; f < b.floorCount(); f++) assertEquals(b.floor(f).walls(), back.floor(f).walls(), n + " floor " + f + " walls");
        }
    }

    @Test
    public void shippedPlanFilesMatchTheLibrary() throws Exception {
        for (String n : BuildingLibrary.NAMES) {
            Path p = Path.of("data/buildings/" + n + ".plan");
            if (!Files.exists(p)) continue; // only checked when run from the repo root
            assertEquals(PlanIO.write(BuildingLibrary.get(n)), PlanIO.write(PlanIO.readFile(p)), p + " is stale; run export-plans");
        }
    }

    @Test
    public void handWrittenPlanParses() {
        String text = """
                ipsplan 1
                building tiny   # comment
                geomag 20 44
                pathloss 2
                material wall 5
                floor 0 G 0 3 10 0 0 10 10
                wall 0 5 0 5 10 wall
                floor 1 L1 3 3 10 0 0 10 10
                ap A 0 1 1 2.5 -40
                stairs S 0 1 5 1 4 5
                elevator E 8 8 0 1
                """;
        Building b = PlanIO.parse(text);
        assertEquals("tiny", b.name(), "name");
        assertEquals(2, b.floorCount(), "floors");
        assertEquals(1, b.floor(0).walls().size(), "walls");
        assertEquals(2, b.connectors().size(), "connectors");
        assertTrue(b.connectors().get(1).links(0, 1), "elevator links floors");
    }

    @Test
    public void errorsReportTheLineNumber() {
        String bad = "ipsplan 1\nbuilding x\nmaterial m 3\nfloor 0 G 0 3 10 0 0 10 10\nwall 0 1 2 3 m\n";
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> PlanIO.parse(bad), "short wall line");
        assertTrue(e.getMessage().contains("line 5"), "message names line 5: " + e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> PlanIO.parse("ipsplan 1\nbuilding x\nfloor 0 G 0 3 10 0 0 10 10\nwall 0 1 2 3 4 nope\n"), "unknown material");
        assertThrows(IllegalArgumentException.class, () -> PlanIO.parse("ipsplan 2\n"), "version");
        assertThrows(IllegalArgumentException.class, () -> PlanIO.parse("ipsplan 1\nbuilding x\nfloor 1 G 0 3 10 0 0 10 10\n"), "floors out of order");
        assertThrows(IllegalArgumentException.class, () -> PlanIO.parse("ipsplan 1\nbuilding x\nfloor 0 G 0 3 10 0 0 10 10\nfloor 1 G 3 3 10 0 0 10 10\nstairs S 0 1 1 0 2 2\n"), "stairs on the same floor");
    }
}
