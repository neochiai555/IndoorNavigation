package ips.core;

import java.util.Arrays;

/** Small descriptive statistics helpers. */
public final class Stats {
    private Stats() {}

    public static double mean(double[] v) {
        if (v.length == 0) return Double.NaN;
        double s = 0;
        for (double d : v) s += d;
        return s / v.length;
    }

    /** Sample standard deviation (n-1). */
    public static double std(double[] v) {
        if (v.length < 2) return 0;
        double m = mean(v), s = 0;
        for (double d : v) s += (d - m) * (d - m);
        return Math.sqrt(s / (v.length - 1));
    }

    /** Percentile with linear interpolation, p in [0, 100]. */
    public static double percentile(double[] v, double p) {
        if (v.length == 0) return Double.NaN;
        double[] s = v.clone();
        Arrays.sort(s);
        return percentileSorted(s, p);
    }

    public static double percentileSorted(double[] s, double p) {
        if (s.length == 0) return Double.NaN;
        double pos = (p / 100.0) * (s.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = Math.min(lo + 1, s.length - 1);
        double f = pos - lo;
        return s[lo] * (1 - f) + s[hi] * f;
    }

    public static double median(double[] v) { return percentile(v, 50); }

    public static double max(double[] v) {
        double m = Double.NEGATIVE_INFINITY;
        for (double d : v) m = Math.max(m, d);
        return m;
    }
}
