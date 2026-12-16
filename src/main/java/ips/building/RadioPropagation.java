package ips.building;

/**
 * Multi-wall log-distance propagation model:
 * {@code RSSI = P1m - 10 n log10(max(d, 1 m)) - sum(wall losses) - sum(slab losses)}.
 */
public final class RadioPropagation {
    private RadioPropagation() {}

    /** Receiver sensitivity: weaker signals are not reported by a scan (dBm). */
    public static final double SENSITIVITY_DBM = -92.0;

    public static double rssi(double txPower1m, double exponent, double distance3d, double obstructionDb) {
        return txPower1m - 10 * exponent * StrictMath.log10(Math.max(distance3d, 1.0)) - obstructionDb;
    }

    /** Nominal RSSI predicted from the published plan (what the engine can know). */
    public static double nominalRssi(Building b, AccessPoint ap, int floor, double x, double y) {
        RayCaster.Result r = RayCaster.castFromAp(b, ap, floor, x, y);
        return rssi(ap.txPower1m(), b.pathLossExponent(), r.distance3d(), r.lossDb());
    }
}
