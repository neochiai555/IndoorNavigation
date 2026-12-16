package ips.trace;

import ips.core.Digest;
import java.util.List;

/**
 * Everything a phone would record during one walk. This is the complete interface between the
 * simulator and the positioning engine.
 *
 * <p>IMU arrays are flattened: sample i of the accelerometer is {@code acc[3i..3i+2]} in m/s^2
 * (body frame FLU, specific force), gyro in rad/s, magnetometer in microtesla. Barometer in hPa.
 */
public record SensorTrace(String building, double[] imuT, double[] acc, double[] gyro, double[] mag,
                          double[] baroT, double[] baroP, List<WifiScan> scans) {

    public SensorTrace {
        int n = imuT.length;
        if (acc.length != 3 * n || gyro.length != 3 * n || mag.length != 3 * n) {
            throw new IllegalArgumentException("IMU array sizes inconsistent");
        }
        if (baroT.length != baroP.length) throw new IllegalArgumentException("baro sizes inconsistent");
        scans = List.copyOf(scans);
    }

    public int imuCount() { return imuT.length; }

    public double duration() { return imuT.length == 0 ? 0 : imuT[imuT.length - 1] - imuT[0]; }

    public String digest() {
        Digest d = new Digest();
        for (double v : imuT) d.add(v);
        for (double v : acc) d.add(v);
        for (double v : gyro) d.add(v);
        for (double v : mag) d.add(v);
        for (double v : baroT) d.add(v);
        for (double v : baroP) d.add(v);
        for (WifiScan s : scans) {
            d.add(s.t());
            for (int i = 0; i < s.size(); i++) d.add(s.apIndex()[i]).add(s.rssi()[i]);
        }
        return d.hex();
    }
}
