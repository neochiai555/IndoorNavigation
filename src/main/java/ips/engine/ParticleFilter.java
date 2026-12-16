package ips.engine;

import ips.building.Building;
import ips.building.Connector;
import ips.building.Floor;
import ips.building.RadioPropagation;
import ips.core.Angles;
import ips.core.Rng;
import ips.trace.WifiScan;

/**
 * Floor-plan constrained particle filter.
 *
 * <p>State per particle: position (x, y), floor, heading bias (phone-vs-walking offset plus slow
 * gyro drift) and step-length scale. Particles that walk through a wall or out of the floor die.
 * Wi-Fi scans reweight with a robust Gaussian likelihood against the {@link RadioMap};
 * barometric floor events move particles between floors through connectors. Augmented-MCL
 * injection from a Wi-Fi candidate grid recovers from a lost or wrong-floor state.
 */
public final class ParticleFilter {
    private final Building b;
    private final EngineConfig cfg;
    private final RadioMap map;
    private final Rng rng;
    private final int n;

    final double[] x, y, dpsi, scale, w;
    final int[] floor;
    private final double[] ox, oy;
    private final boolean[] dead;
    private final double[] ll;

    // Wi-Fi candidate grid (2 m) for initialisation and injection
    private final double[] cx, cy;
    private final int[] cf;

    private boolean initialized;
    private int lastClusterFloor = -1;
    private double lastClusterX, lastClusterY;
    private double wSlow = Double.NaN, wFast = Double.NaN;
    private int scansSeen;
    private int impasses, injected, resamples, headingReseeds;

    public ParticleFilter(Building b, EngineConfig cfg, RadioMap map, Rng rng) {
        this.b = b;
        this.cfg = cfg;
        this.map = map;
        this.rng = rng;
        this.n = cfg.particles();
        x = new double[n];
        y = new double[n];
        dpsi = new double[n];
        scale = new double[n];
        w = new double[n];
        floor = new int[n];
        ox = new double[n];
        oy = new double[n];
        dead = new boolean[n];
        ll = new double[n];
        int count = 0;
        for (Floor f : b.floors()) {
            count += (int) Math.floor((f.maxX() - f.minX()) / 2) * (int) Math.floor((f.maxY() - f.minY()) / 2);
        }
        cx = new double[count];
        cy = new double[count];
        cf = new int[count];
        int k = 0;
        for (Floor f : b.floors()) {
            int nxc = (int) Math.floor((f.maxX() - f.minX()) / 2), nyc = (int) Math.floor((f.maxY() - f.minY()) / 2);
            for (int j = 0; j < nyc; j++) {
                for (int i = 0; i < nxc; i++) {
                    cx[k] = f.minX() + 1 + 2 * i;
                    cy[k] = f.minY() + 1 + 2 * j;
                    cf[k] = f.index();
                    k++;
                }
            }
        }
    }

    public boolean initialized() { return initialized; }

    // ------------------------------------------------------------------ Wi-Fi likelihood

    /** Log-likelihood of a scan at a hypothesised location (robust, capped Gaussian residuals). */
    double logLikelihood(WifiScan scan, boolean[] heard, int f, double px, double py) {
        double s = cfg.wifiSigma(), cap2 = cfg.wifiCap() * cfg.wifiCap();
        double sum = 0;
        for (int k = 0; k < scan.size(); k++) {
            double r = (scan.rssi()[k] - map.predict(scan.apIndex()[k], f, px, py)) / s;
            sum -= 0.5 * Math.min(r * r, cap2);
        }
        if (cfg.wifiMissingWeight() > 0) {
            for (int a = 0; a < heard.length; a++) {
                if (heard[a]) continue;
                double m = map.predict(a, f, px, py);
                if (m <= RadioPropagation.SENSITIVITY_DBM) continue;
                double r = (m - RadioPropagation.SENSITIVITY_DBM) / s;
                sum -= 0.5 * cfg.wifiMissingWeight() * Math.min(r * r, cap2);
            }
        }
        return sum * cfg.wifiTemper();
    }

    private boolean[] heardMask(WifiScan scan) {
        boolean[] heard = new boolean[map.apCount()];
        for (int a : scan.apIndex()) heard[a] = true;
        return heard;
    }

    /** Draws {@code count} positions from the candidate grid proportionally to the scan likelihood. */
    private double[][] sampleFromScan(WifiScan scan, int count) {
        boolean[] heard = heardMask(scan);
        double[] lc = new double[cx.length];
        double max = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < cx.length; k++) {
            lc[k] = logLikelihood(scan, heard, cf[k], cx[k], cy[k]);
            max = Math.max(max, lc[k]);
        }
        double[] cum = new double[cx.length];
        double tot = 0;
        for (int k = 0; k < cx.length; k++) {
            tot += StrictMath.exp(lc[k] - max);
            cum[k] = tot;
        }
        double[][] out = new double[count][3];
        for (int i = 0; i < count; i++) {
            double u = rng.nextDouble() * tot;
            int lo = 0, hi = cx.length - 1;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (cum[mid] < u) lo = mid + 1;
                else hi = mid;
            }
            Floor f = b.floor(cf[lo]);
            double px = clamp(cx[lo] + rng.uniform(-1, 1), f.minX() + 0.05, f.maxX() - 0.05);
            double py = clamp(cy[lo] + rng.uniform(-1, 1), f.minY() + 0.05, f.maxY() - 0.05);
            out[i][0] = px;
            out[i][1] = py;
            out[i][2] = cf[lo];
        }
        return out;
    }

    // ------------------------------------------------------------------ initialisation

    /**
     * Global initialisation from one scan over all floors.
     *
     * @param headingSigma prior std of the heading bias, or NaN for a uniform prior
     */
    public void initialize(WifiScan scan, double headingSigma) {
        double[][] s = sampleFromScan(scan, n);
        for (int i = 0; i < n; i++) {
            x[i] = s[i][0];
            y[i] = s[i][1];
            floor[i] = (int) s[i][2];
            dpsi[i] = Double.isNaN(headingSigma) ? rng.uniform(-Math.PI, Math.PI) : rng.gaussian(0, headingSigma);
            scale[i] = clamp(rng.gaussian(1, 0.07), 0.75, 1.3);
            w[i] = 1.0 / n;
        }
        initialized = true;
    }

    /** Test hook: put every particle at one known pose. */
    void placeAll(int f, double px, double py, double headingBias) {
        for (int i = 0; i < n; i++) {
            x[i] = px;
            y[i] = py;
            floor[i] = f;
            dpsi[i] = headingBias;
            scale[i] = 1;
            w[i] = 1.0 / n;
        }
        initialized = true;
    }

    // ------------------------------------------------------------------ motion

    /** Propagates every particle by one step of nominal length along heading (+ per-particle bias). */
    public void predict(double stepLength, double heading, boolean stairs) {
        double alive = 0;
        for (int i = 0; i < n; i++) {
            ox[i] = x[i];
            oy[i] = y[i];
            double th = heading + dpsi[i] + cfg.headingNoise() * rng.gaussian();
            double noise = stairs ? 2 * cfg.stepLengthNoise() : cfg.stepLengthNoise();
            double len = stepLength * scale[i] * (1 + noise * rng.gaussian());
            double nx = x[i] + len * StrictMath.cos(th), ny = y[i] + len * StrictMath.sin(th);
            dead[i] = !b.floor(floor[i]).canMove(x[i], y[i], nx, ny);
            if (!dead[i]) {
                x[i] = nx;
                y[i] = ny;
                alive += w[i];
            }
            dpsi[i] = Angles.wrap(dpsi[i] + cfg.headingBiasWalk() * rng.gaussian());
            if (!stairs) scale[i] = clamp(scale[i] + cfg.scaleWalk() * rng.gaussian(), 0.7, 1.35);
        }
        if (alive <= 0) {
            // every hypothesis hit a wall: the map constraint is inconsistent with the motion, move freely
            impasses++;
            for (int i = 0; i < n; i++) {
                double th = heading + dpsi[i] + cfg.headingNoise() * rng.gaussian();
                double nx = ox[i] + stepLength * scale[i] * StrictMath.cos(th);
                double ny = oy[i] + stepLength * scale[i] * StrictMath.sin(th);
                if (b.floor(floor[i]).inBounds(nx, ny)) {
                    x[i] = nx;
                    y[i] = ny;
                }
            }
            return;
        }
        for (int i = 0; i < n; i++) if (dead[i]) w[i] = 0;
        normalize();
        if (neff() < n / 2.0) resample();
    }

    // ------------------------------------------------------------------ Wi-Fi

    public void wifiUpdate(WifiScan scan) {
        if (scan.size() == 0) return;
        boolean[] heard = heardMask(scan);
        double max = Double.NEGATIVE_INFINITY;
        int terms = scan.size();
        for (int a = 0; a < heard.length; a++) if (!heard[a]) terms++;
        double quality = 0;
        for (int i = 0; i < n; i++) {
            ll[i] = logLikelihood(scan, heard, floor[i], x[i], y[i]);
            max = Math.max(max, ll[i]);
            quality += w[i] * StrictMath.exp(ll[i] / Math.max(1, terms));
        }
        for (int i = 0; i < n; i++) w[i] *= StrictMath.exp(ll[i] - max);
        normalize();
        scansSeen++;
        if (Double.isNaN(wSlow)) {
            wSlow = quality;
            wFast = quality;
        } else {
            wSlow += 0.03 * (quality - wSlow);
            wFast += 0.3 * (quality - wFast);
        }
        if (neff() < n / 2.0) resample();
        if (scansSeen >= 3) {
            double frac = Math.min(cfg.maxInjection(), Math.max(0, cfg.injectionThreshold() - wFast / wSlow));
            int k = (int) Math.floor(frac * n);
            if (k > 0) inject(scan, k);
        }
    }

    private void inject(WifiScan scan, int k) {
        double[][] s = sampleFromScan(scan, k);
        double avg = cfg.injectedWeight() / n;
        for (int j = 0; j < k; j++) {
            int i = rng.nextInt(n);
            int donor = rng.nextInt(n);
            x[i] = s[j][0];
            y[i] = s[j][1];
            floor[i] = (int) s[j][2];
            dpsi[i] = dpsi[donor];
            scale[i] = scale[donor];
            w[i] = avg;
        }
        injected += k;
        normalize();
    }

    // ------------------------------------------------------------------ floors

    /** Floor whose elevation best matches {@code elevation(from) + deltaH}. */
    public int targetFloor(int from, double deltaH) {
        int g = from;
        double best = Double.MAX_VALUE;
        for (Floor f : b.floors()) {
            double d = Math.abs(f.elevation() - b.floor(from).elevation() - deltaH);
            if (d < best) {
                best = d;
                g = f.index();
            }
        }
        return g;
    }

    /**
     * Moves every particle to floor {@code g} after a barometric floor change. A particle on
     * another floor is weighted by its distance to the nearest connector able to take it to g
     * (connectors of the detected type preferred) and relocated to that connector's exit if it is
     * too far away. Particles already on g (e.g. Wi-Fi moved them there during the climb) stay
     * but are weighted the same way by their distance to a connector serving g: whoever just
     * changed floor must be near stairs or an elevator.
     */
    public void floorChange(int g, FloorChangeDetector.Mode mode) {
        double snap = cfg.connectorSnapRadius();
        for (int i = 0; i < n; i++) {
            int k = floor[i];
            if (k == g) {
                double best = 0, d0 = Double.MAX_VALUE;
                for (Connector c : b.connectors()) {
                    if (!c.serves(g)) continue;
                    best = Math.max(best, connectorScore(c, mode, x[i], y[i]));
                    d0 = Math.min(d0, c.footprintDistance(x[i], y[i]));
                }
                w[i] *= d0 > snap ? 0.5 * best : best;
                continue;
            }
            int dir = g > k ? 1 : -1;
            Connector bestC = null;
            double bestScore = -1, bestDist = 0;
            for (Connector c : b.connectors()) {
                boolean usable = c.type() == Connector.Type.ELEVATOR ? c.links(k, g) : c.links(k, k + dir);
                if (!usable) continue;
                double d = c.footprintDistance(x[i], y[i]);
                double score = connectorScore(c, mode, x[i], y[i]);
                if (score > bestScore || (score == bestScore && d < bestDist)) {
                    bestScore = score;
                    bestC = c;
                    bestDist = d;
                }
            }
            if (bestC == null) {
                w[i] *= 0.01;
                continue;
            }
            if (bestDist > snap) {
                Connector exitC = bestC;
                if (bestC.type() == Connector.Type.STAIRS && Math.abs(g - k) > 1) exitC = nearestStairsInto(g, dir, x[i], y[i]);
                Connector.Stop st = exitC.stopOn(g);
                Floor fg = b.floor(g);
                x[i] = clamp(st.x() + rng.gaussian(0, 0.7), fg.minX() + 0.05, fg.maxX() - 0.05);
                y[i] = clamp(st.y() + rng.gaussian(0, 0.7), fg.minY() + 0.05, fg.maxY() - 0.05);
                w[i] *= 0.5 * bestScore;
            } else {
                w[i] *= bestScore;
            }
            floor[i] = g;
        }
        normalize();
        resample();
    }

    /** Gaussian proximity score to a connector's footprint, capped at the snap radius, typed. */
    private double connectorScore(Connector c, FloorChangeDetector.Mode mode, double px, double py) {
        double d = Math.min(c.footprintDistance(px, py), cfg.connectorSnapRadius());
        boolean match = (c.type() == Connector.Type.STAIRS) == (mode == FloorChangeDetector.Mode.STAIRS);
        return (match ? 1.0 : 0.15) * StrictMath.exp(-d * d / (2 * cfg.connectorSigma() * cfg.connectorSigma()));
    }

    private Connector nearestStairsInto(int g, int dir, double px, double py) {
        Connector best = null;
        double bd = Double.MAX_VALUE;
        for (Connector c : b.connectors()) {
            if (c.type() != Connector.Type.STAIRS || !c.links(g - dir, g)) continue;
            double d = c.footprintDistance(px, py);
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    /**
     * The heading reference has been rotated by {@code delta} (absolute magnetic heading became
     * available): shift the biases so absolute hypotheses are preserved, then weight them by the
     * prior that the phone points roughly along the walking direction.
     */
    public void reanchorHeading(double delta, double priorSigma) {
        for (int i = 0; i < n; i++) {
            dpsi[i] = Angles.wrap(dpsi[i] - delta);
            double r = dpsi[i] / priorSigma;
            w[i] *= StrictMath.exp(-0.5 * r * r) + 1e-3;
        }
        normalize();
        if (neff() < n / 2.0) resample();
    }

    /**
     * Magnetic heading measurement: over the last step the tilt-compensated magnetometer implied
     * that the absolute heading is the gyro heading plus {@code magOffset}. Particles whose heading
     * bias disagrees are down-weighted (Gaussian, {@code sigma}). Walls and Wi-Fi can outvote a
     * locally distorted field because this is only one likelihood term among several.
     */
    public void headingMeasurement(double magOffset, double sigma) {
        for (int i = 0; i < n; i++) {
            double r = Angles.diff(dpsi[i], magOffset) / sigma;
            w[i] *= StrictMath.exp(-0.5 * r * r) + 1e-4;
        }
        normalize();
        if (neff() < n / 2.0) resample();
    }

    /** Weighted circular mean of the heading biases. */
    public double meanHeadingBias() {
        double s = 0, c = 0;
        for (int i = 0; i < n; i++) {
            s += w[i] * StrictMath.sin(dpsi[i]);
            c += w[i] * StrictMath.cos(dpsi[i]);
        }
        return StrictMath.atan2(s, c);
    }

    /**
     * Heading recovery: the compass has persistently disagreed with the filter's heading, which
     * happens when the filter converged on a wrong (often reversed) heading after an untrusted
     * start. Give a fraction of the particles a heading bias drawn around the compass value;
     * positions are kept and walls / Wi-Fi decide which hypothesis survives.
     */
    public void reseedHeading(double magOffset, double sigma, double fraction) {
        int k = (int) Math.floor(fraction * n);
        for (int j = 0; j < k; j++) {
            int i = rng.nextInt(n);
            dpsi[i] = Angles.wrap(magOffset + sigma * rng.gaussian());
        }
        headingReseeds++;
    }

    public int headingReseeds() { return headingReseeds; }

    // ------------------------------------------------------------------ resampling & estimate

    private void normalize() {
        double s = 0;
        for (double v : w) s += v;
        if (!(s > 0) || Double.isInfinite(s)) {
            java.util.Arrays.fill(w, 1.0 / n);
            return;
        }
        for (int i = 0; i < n; i++) w[i] /= s;
    }

    double neff() {
        double s = 0;
        for (double v : w) s += v * v;
        return 1.0 / s;
    }

    private void resample() {
        resamples++;
        double[] nxA = new double[n], nyA = new double[n], nd = new double[n], ns = new double[n];
        int[] nf = new int[n];
        double step = 1.0 / n, u = rng.nextDouble() * step, c = w[0];
        int j = 0;
        for (int i = 0; i < n; i++) {
            double target = u + i * step;
            while (target > c && j < n - 1) c += w[++j];
            nxA[i] = x[j];
            nyA[i] = y[j];
            nd[i] = dpsi[j];
            ns[i] = scale[j];
            nf[i] = floor[j];
        }
        for (int i = 0; i < n; i++) {
            // small roughening, never through a wall
            double jx = nxA[i] + 0.1 * rng.gaussian(), jy = nyA[i] + 0.1 * rng.gaussian();
            if (b.floor(nf[i]).canMove(nxA[i], nyA[i], jx, jy)) {
                nxA[i] = jx;
                nyA[i] = jy;
            }
            x[i] = nxA[i];
            y[i] = nyA[i];
            dpsi[i] = Angles.wrap(nd[i] + 0.3 * Angles.DEG * rng.gaussian());
            scale[i] = ns[i];
            floor[i] = nf[i];
            w[i] = step;
        }
    }

    public int estimateFloor() {
        double[] fw = new double[b.floorCount()];
        for (int i = 0; i < n; i++) fw[floor[i]] += w[i];
        int best = 0;
        for (int f = 1; f < fw.length; f++) if (fw[f] > fw[best]) best = f;
        return best;
    }

    public Estimate estimate(double t, double heading) {
        int f = estimateFloor();
        double sw = 0, mx = 0, my = 0;
        for (int i = 0; i < n; i++) {
            if (floor[i] != f) continue;
            sw += w[i];
            mx += w[i] * x[i];
            my += w[i] * y[i];
        }
        mx /= sw;
        my /= sw;
        double var = 0, sh = 0, ch = 0;
        for (int i = 0; i < n; i++) {
            if (floor[i] != f) continue;
            var += w[i] * ((x[i] - mx) * (x[i] - mx) + (y[i] - my) * (y[i] - my));
            sh += w[i] * StrictMath.sin(heading + dpsi[i]);
            ch += w[i] * StrictMath.cos(heading + dpsi[i]);
        }
        double ex = mx, ey = my;
        if (cfg.clusterEstimate()) {
            double[] c = densestCluster(f);
            ex = c[0];
            ey = c[1];
        }
        return new Estimate(t, ex, ey, f, Math.sqrt(var / sw), sw, StrictMath.atan2(sh, ch));
    }

    /**
     * Mode-seeking position estimate: the 3 m cell whose 3x3 neighbourhood holds most weight,
     * refined by two mean-shift iterations (6 m radius). Robust to multi-modal clouds, where the
     * plain mean can fall between modes.
     */
    private double[] densestCluster(int f) {
        final double cell = 3.0, radius = 6.0;
        Floor fl = b.floor(f);
        int gx = (int) Math.ceil((fl.maxX() - fl.minX()) / cell), gy = (int) Math.ceil((fl.maxY() - fl.minY()) / cell);
        double[] bins = new double[gx * gy];
        for (int i = 0; i < n; i++) {
            if (floor[i] != f) continue;
            int ix = Math.min(gx - 1, Math.max(0, (int) ((x[i] - fl.minX()) / cell)));
            int iy = Math.min(gy - 1, Math.max(0, (int) ((y[i] - fl.minY()) / cell)));
            bins[iy * gx + ix] += w[i];
        }
        int best = 0;
        double bestW = -1;
        for (int iy = 0; iy < gy; iy++) {
            for (int ix = 0; ix < gx; ix++) {
                double s = neighbourhood(bins, gx, gy, ix, iy);
                if (s > bestW) {
                    bestW = s;
                    best = iy * gx + ix;
                }
            }
        }
        double cx0 = fl.minX() + (best % gx + 0.5) * cell, cy0 = fl.minY() + (best / gx + 0.5) * cell;
        if (cfg.clusterHysteresis() > 1 && lastClusterFloor == f) {
            // keep the previously reported mode unless another one clearly outweighs it
            int px = Math.min(gx - 1, Math.max(0, (int) ((lastClusterX - fl.minX()) / cell)));
            int py = Math.min(gy - 1, Math.max(0, (int) ((lastClusterY - fl.minY()) / cell)));
            double prev = neighbourhood(bins, gx, gy, px, py);
            if (prev > 0 && bestW < cfg.clusterHysteresis() * prev) {
                cx0 = lastClusterX;
                cy0 = lastClusterY;
            }
        }
        for (int it = 0; it < 2; it++) {
            double sw = 0, sx = 0, sy = 0;
            for (int i = 0; i < n; i++) {
                if (floor[i] != f) continue;
                double dx = x[i] - cx0, dy = y[i] - cy0;
                if (dx * dx + dy * dy > radius * radius) continue;
                sw += w[i];
                sx += w[i] * x[i];
                sy += w[i] * y[i];
            }
            if (sw <= 0) break;
            cx0 = sx / sw;
            cy0 = sy / sw;
        }
        lastClusterFloor = f;
        lastClusterX = cx0;
        lastClusterY = cy0;
        return new double[] {cx0, cy0};
    }

    private static double neighbourhood(double[] bins, int gx, int gy, int ix, int iy) {
        double s = 0;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int jx = ix + dx, jy = iy + dy;
                if (jx >= 0 && jy >= 0 && jx < gx && jy < gy) s += bins[jy * gx + jx];
            }
        }
        return s;
    }

    public int impasses() { return impasses; }

    public int injected() { return injected; }

    public int resamples() { return resamples; }

    public int size() { return n; }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
