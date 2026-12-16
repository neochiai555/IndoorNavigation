package ips.engine;

import static ips.testing.Assert.*;

import ips.testing.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** The engine may only see the published plan and the sensor trace - never simulator truth. */
public class EngineIsolationTest {
    @Test
    public void engineDoesNotImportSimulatorOrEvaluation() throws Exception {
        Path dir = Path.of("src/main/java/ips/engine");
        if (!Files.isDirectory(dir)) throw new AssertionError("run tests from the repository root");
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> p.toString().endsWith(".java")).toList();
        }
        assertTrue(files.size() >= 7, "engine sources found");
        for (Path p : files) {
            for (String line : Files.readAllLines(p)) {
                String l = line.trim();
                if (!l.startsWith("import")) continue;
                assertFalse(l.contains("ips.sim") || l.contains("ips.eval") || l.contains("ips.viz") || l.contains("ips.cli"),
                        p.getFileName() + " imports forbidden package: " + l);
            }
        }
    }

    @Test
    public void engineDoesNotReadSteelSources() throws Exception {
        try (Stream<Path> s = Files.list(Path.of("src/main/java/ips/engine"))) {
            for (Path p : s.toList()) {
                String src = Files.readString(p);
                assertFalse(src.contains(".steel()") || src.contains("SteelSource"), p.getFileName() + " uses simulator-only steel data");
            }
        }
    }
}
