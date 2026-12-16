package ips.building;

/**
 * Magnetic point dipole representing steel (columns, elevator cabs, cars, MRI magnet).
 * Used by the simulator only; the engine ignores it.
 *
 * @param mx dipole moment components in A*m^2 (world ENU)
 */
public record SteelSource(int floor, double x, double y, double heightAboveFloor, double mx, double my, double mz) {}
