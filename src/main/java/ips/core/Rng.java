package ips.core;

import java.nio.charset.StandardCharsets;

/**
 * Deterministic pseudo random generator (xoshiro256**), seeded through SplitMix64.
 *
 * <p>Every consumer obtains its own named stream via {@link #derive(long, String)} so that adding a
 * random draw in one component never shifts the sequence seen by another one. Gaussian samples use
 * Box-Muller with {@link StrictMath}, so sequences are bit-identical on every JVM.
 */
public final class Rng {
    private long s0, s1, s2, s3;
    private double spareGaussian;
    private boolean hasSpare;

    public Rng(long seed) {
        long[] sm = {seed};
        s0 = splitMix(sm);
        s1 = splitMix(sm);
        s2 = splitMix(sm);
        s3 = splitMix(sm);
        if ((s0 | s1 | s2 | s3) == 0) s0 = 0x9E3779B97F4A7C15L;
    }

    /** Creates an independent stream identified by {@code seed} and a stream name. */
    public static Rng derive(long seed, String stream) {
        return new Rng(mix(seed, stream));
    }

    /** Mixes a seed with a stream name into a new 64-bit seed (FNV-1a + SplitMix finaliser). */
    public static long mix(long seed, String stream) {
        long h = 0xcbf29ce484222325L;
        for (byte b : stream.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xff);
            h *= 0x100000001b3L;
        }
        long[] sm = {seed ^ h};
        splitMix(sm);
        return splitMix(sm);
    }

    private static long splitMix(long[] state) {
        long z = (state[0] += 0x9E3779B97F4A7C15L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public long nextLong() {
        long result = Long.rotateLeft(s1 * 5, 7) * 9;
        long t = s1 << 17;
        s2 ^= s0;
        s3 ^= s1;
        s1 ^= s2;
        s0 ^= s3;
        s2 ^= t;
        s3 = Long.rotateLeft(s3, 45);
        return result;
    }

    /** Uniform in [0, 1). */
    public double nextDouble() { return (nextLong() >>> 11) * 0x1.0p-53; }

    public double uniform(double lo, double hi) { return lo + (hi - lo) * nextDouble(); }

    /** Uniform integer in [0, n). */
    public int nextInt(int n) {
        if (n <= 0) throw new IllegalArgumentException("n must be positive");
        return (int) (((nextLong() >>> 32) * n) >>> 32);
    }

    public boolean chance(double p) { return nextDouble() < p; }

    /** Standard normal sample. */
    public double gaussian() {
        if (hasSpare) {
            hasSpare = false;
            return spareGaussian;
        }
        double u1;
        do {
            u1 = nextDouble();
        } while (u1 <= 1e-300);
        double u2 = nextDouble();
        double r = StrictMath.sqrt(-2.0 * StrictMath.log(u1));
        double th = 2 * Math.PI * u2;
        spareGaussian = r * StrictMath.sin(th);
        hasSpare = true;
        return r * StrictMath.cos(th);
    }

    public double gaussian(double mean, double sigma) { return mean + sigma * gaussian(); }
}
