package ips.building;

/**
 * Wi-Fi access point as published in the floor plan.
 *
 * @param txPower1m nominal RSSI (dBm) at 1 m distance in free space
 * @param heightAboveFloor mounting height above the floor slab (m)
 */
public record AccessPoint(String id, int floor, double x, double y, double heightAboveFloor, double txPower1m) {
    public AccessPoint {
        if (id == null || id.isBlank() || id.contains(" ")) throw new IllegalArgumentException("bad AP id");
    }
}
