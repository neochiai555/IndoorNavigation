package ips.trace;

/**
 * One Wi-Fi scan: the access points heard (indices into {@code Building.accessPoints()}) and their
 * integer RSSI in dBm.
 */
public record WifiScan(double t, int[] apIndex, int[] rssi) {
    public WifiScan {
        if (apIndex.length != rssi.length) throw new IllegalArgumentException("length mismatch");
    }

    public int size() { return apIndex.length; }
}
