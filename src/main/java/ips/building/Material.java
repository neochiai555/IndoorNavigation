package ips.building;

/** Wall material with its nominal Wi-Fi attenuation (dB per crossing). */
public record Material(String name, double wifiDb) {
    public Material {
        if (name == null || name.isBlank() || name.contains(" ")) {
            throw new IllegalArgumentException("material name must be a single token");
        }
        if (wifiDb < 0) throw new IllegalArgumentException("attenuation must be >= 0");
    }
}
