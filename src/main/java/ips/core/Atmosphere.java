package ips.core;

/**
 * International Standard Atmosphere (troposphere) relation between pressure and altitude.
 *
 * <p>{@code p(h) = p0 * (1 - 2.25577e-5 h)^5.25588}, with p in hPa and h in metres.
 */
public final class Atmosphere {
    private Atmosphere() {}

    public static final double SEA_LEVEL_HPA = 1013.25;
    private static final double K = 2.25577e-5;
    private static final double EXP = 5.25588;

    public static double pressureAt(double altitudeM, double seaLevelHpa) {
        return seaLevelHpa * StrictMath.pow(1 - K * altitudeM, EXP);
    }

    public static double altitudeOf(double pressureHpa, double seaLevelHpa) {
        return (1 - StrictMath.pow(pressureHpa / seaLevelHpa, 1 / EXP)) / K;
    }
}
