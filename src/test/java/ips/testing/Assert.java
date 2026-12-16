package ips.testing;

/** Minimal assertions. */
public final class Assert {
    private Assert() {}

    public static void assertTrue(boolean c, String msg) {
        if (!c) throw new AssertionError(msg);
    }

    public static void assertFalse(boolean c, String msg) { assertTrue(!c, msg); }

    public static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public static void assertNear(double expected, double actual, double tol, String msg) {
        if (!(Math.abs(expected - actual) <= tol)) {
            throw new AssertionError(msg + ": expected " + expected + " +/- " + tol + " but was " + actual);
        }
    }

    public static void assertLess(double actual, double bound, String msg) {
        if (!(actual < bound)) throw new AssertionError(msg + ": " + actual + " is not < " + bound);
    }

    public static <T extends Throwable> T assertThrows(Class<T> type, Runnable r, String msg) {
        try {
            r.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return type.cast(t);
            throw new AssertionError(msg + ": expected " + type.getSimpleName() + " but got " + t, t);
        }
        throw new AssertionError(msg + ": expected " + type.getSimpleName() + " to be thrown");
    }
}
