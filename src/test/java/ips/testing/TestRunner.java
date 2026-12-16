package ips.testing;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Discovers every class named *Test under the test-classes directory and runs its {@link Test}
 * methods (fresh instance per method). Usage: TestRunner DIR [classNameFilter...]. Exit code 1 if
 * anything fails.
 */
public final class TestRunner {
    public static void main(String[] args) throws IOException {
        Path root = Path.of(args.length > 0 ? args[0] : "build/test-classes");
        List<String> filters = args.length > 1 ? Arrays.asList(args).subList(1, args.length) : List.of();
        List<String> classes = new ArrayList<>();
        try (Stream<Path> s = Files.walk(root)) {
            s.filter(p -> p.toString().endsWith("Test.class") && !p.toString().contains("$"))
                    .map(p -> root.relativize(p).toString().replace('\\', '/').replace('/', '.').replaceAll("\\.class$", ""))
                    .filter(n -> filters.isEmpty() || filters.stream().anyMatch(n::contains))
                    .sorted()
                    .forEach(classes::add);
        }
        int passed = 0, failed = 0;
        List<String> failures = new ArrayList<>();
        long t0 = System.nanoTime();
        for (String cn : classes) {
            Class<?> c;
            try {
                c = Class.forName(cn);
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
            Method[] methods = c.getDeclaredMethods();
            Arrays.sort(methods, Comparator.comparing(Method::getName));
            for (Method m : methods) {
                if (!m.isAnnotationPresent(Test.class)) continue;
                if (!Modifier.isPublic(m.getModifiers()) || m.getParameterCount() != 0) {
                    throw new IllegalStateException(cn + "." + m.getName() + " must be public and take no arguments");
                }
                long s = System.nanoTime();
                String name = c.getSimpleName() + "." + m.getName();
                try {
                    Object inst = c.getDeclaredConstructor().newInstance();
                    m.invoke(inst);
                    passed++;
                    System.out.printf("  PASS %-60s %6.2f s%n", name, (System.nanoTime() - s) / 1e9);
                } catch (InvocationTargetException e) {
                    failed++;
                    Throwable cause = e.getCause();
                    failures.add(name + ": " + cause);
                    System.out.printf("  FAIL %-60s %s%n", name, cause);
                } catch (ReflectiveOperationException e) {
                    failed++;
                    failures.add(name + ": " + e);
                    System.out.printf("  FAIL %-60s %s%n", name, e);
                }
            }
        }
        System.out.printf("%n%d passed, %d failed (%d test classes, %.1f s)%n", passed, failed, classes.size(), (System.nanoTime() - t0) / 1e9);
        for (String f : failures) System.out.println("  - " + f);
        if (failed > 0 || passed == 0) System.exit(1);
    }
}
