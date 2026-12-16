package ips.cli;

import static ips.testing.Assert.*;

import ips.testing.Test;
import java.nio.file.Files;
import java.nio.file.Path;

public class MainTest {
    @Test
    public void runWritesASelfContainedHtmlView() throws Exception {
        Path dir = Files.createTempDirectory("ips-cli");
        Path html = dir.resolve("walk.html");
        assertEquals(0, Main.run(new String[] {"run", "--building", "mall", "--seed", "3", "--html", html.toString()}), "exit code");
        String s = Files.readString(html);
        assertFalse(s.contains("/*__DATA__*/null"), "data embedded");
        assertTrue(s.contains("\"truth\":[[") && s.contains("\"est\":[["), "paths present");
        assertFalse(s.contains("http://") && s.contains("<script src"), "no external resources");
    }

    @Test
    public void simulateThenLocateFromTheTraceFile() throws Exception {
        Path dir = Files.createTempDirectory("ips-cli");
        Path trace = dir.resolve("t.txt"), est = dir.resolve("e.csv");
        assertEquals(0, Main.run(new String[] {"simulate", "--building", "carpark", "--seed", "4", "--out", trace.toString()}), "simulate");
        assertEquals(0, Main.run(new String[] {"locate", "--building", "carpark", "--trace", trace.toString(), "--seed", "4", "--out", est.toString()}), "locate");
        assertTrue(Files.readAllLines(est).size() > 100, "estimates written");
    }

    @Test
    public void exportedPlanCanDriveAWalk() throws Exception {
        Path dir = Files.createTempDirectory("ips-cli");
        assertEquals(0, Main.run(new String[] {"export-plans", "--out", dir.toString()}), "export");
        assertEquals(0, Main.run(new String[] {"replay-check", "--plan", dir.resolve("hospital.plan").toString(), "--seed", "2"}), "replay from a plan file");
    }

    @Test
    public void badArgumentsAreRejected() throws Exception {
        assertEquals(2, Main.run(new String[] {"frobnicate"}), "unknown command");
        assertThrows(IllegalArgumentException.class, () -> {
            try {
                Main.run(new String[] {"run", "--building", "mall"});
            } catch (IllegalArgumentException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, "missing seed");
    }
}
