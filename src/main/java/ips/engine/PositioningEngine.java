package ips.engine;

import ips.building.Building;
import ips.core.Angles;
import ips.core.Rng;
import ips.trace.SensorTrace;
import ips.trace.WifiScan;
import java.util.ArrayList;
import java.util.List;

/**
 * The positioning engine. Consumes sensor events in time order and produces {@link Estimate}s.
 * Knows only the published floor plan and the sensor stream.
 *
 * <p>Pipeline: calibration (user standing still) -> attitude filter -> step detector (+ heading
 * per step) -> particle filter prediction; Wi-Fi scans -> particle weights; barometer -> floor
 * change detector -> particle floor hops.
 */
public final class PositioningEngine {
    /** A floor change the engine detected. */
    public record FloorEvent(double t, int fromFloor, int toFloor, FloorChangeDetector.Mode mode, double deltaH) {}

    /** Everything produced by one run, for evaluation. */
    public record Result(List<Estimate> estimates, List<Double> stepTimes, List<FloorEvent> floorEvents,
                         int impasses, int injected, double magTrustedFraction, boolean initialYawTrusted) {}

    private final Building b;
    private final EngineConfig cfg;
    private final AttitudeFilter attitude;
    private final StepDetector steps;
    private final FloorChangeDetector floors;
    private final ParticleFilter pf;

    private double t0 = Double.NaN, lastImuT = Double.NaN;
    private boolean calibrated;
    private WifiScan pendingScan;
    private double sumSin, sumCos;
    private double lastHeading;
    private boolean yawAnchored;
    private double magTrustedRun;
    private int transitionFromFloor = -1;
    private double magSin, magCos;
    private int magSamples, stepSamples;
    private int headingDisagreeSteps;

    private final List<Estimate> estimates = new ArrayList<>();
    private final List<Double> stepTimes = new ArrayList<>();
    private final List<FloorEvent> floorEvents = new ArrayList<>();

    public PositioningEngine(Building b, EngineConfig cfg, long seed) {
        this.b = b;
        this.cfg = cfg;
        this.attitude = new AttitudeFilter(cfg, b.geomagHorizontal(), b.geomagVertical());
        this.steps = new StepDetector(cfg, 50.0);
        double gap = Double.MAX_VALUE;
        for (int i = 1; i < b.floorCount(); i++) gap = Math.min(gap, b.floor(i).elevation() - b.floor(i - 1).elevation());
        if (gap == Double.MAX_VALUE) gap = 4.0;
        this.floors = new FloorChangeDetector(gap);
        this.pf = new ParticleFilter(b, cfg, RadioMap.of(b), Rng.derive(seed, "engine"));
    }

    public void onImu(double t, double[] acc, double[] gyro, double[] mag) {
        if (Double.isNaN(t0)) t0 = t;
        double dt = Double.isNaN(lastImuT) ? 0.02 : Math.max(1e-4, t - lastImuT);
        lastImuT = t;
        if (!calibrated) {
            attitude.addCalibrationSample(acc, gyro, mag);
            if (t - t0 >= cfg.calibrationSeconds()) {
                attitude.finishCalibration();
                calibrated = true;
                yawAnchored = attitude.initialYawTrusted();
                if (pendingScan != null) initFilter(pendingScan);
            }
            steps.update(t, acc);
            return;
        }
        attitude.update(acc, gyro, mag, dt);
        double h = attitude.heading();
        sumSin += StrictMath.sin(h);
        sumCos += StrictMath.cos(h);
        lastHeading = h;
        stepSamples++;
        if (attitude.magTrusted()) {
            double e = attitude.magYawError();
            magSin += StrictMath.sin(e);
            magCos += StrictMath.cos(e);
            magSamples++;
        }

        if (cfg.magHeadingSigma() <= 0) {
            // legacy mode (magnetometer corrects the attitude yaw): after an untrusted start,
            // re-anchor the absolute heading on the first stable trustworthy field
            magTrustedRun = attitude.magTrusted() ? magTrustedRun + dt : 0;
            if (!yawAnchored && magTrustedRun >= 2.0) {
                double delta = attitude.magYawError();
                attitude.rotateYaw(delta);
                if (pf.initialized()) pf.reanchorHeading(delta, 20 * Angles.DEG);
                yawAnchored = true;
            }
        }

        if (steps.update(t, acc)) {
            double stepT = steps.lastStepTime();
            stepTimes.add(stepT);
            floors.onStep(stepT);
            double heading = StrictMath.atan2(sumSin, sumCos);
            boolean magOk = magSamples > 0 && magSamples >= 0.7 * stepSamples;
            double magOffset = StrictMath.atan2(magSin, magCos);
            sumSin = 0;
            sumCos = 0;
            magSin = 0;
            magCos = 0;
            magSamples = 0;
            stepSamples = 0;
            if (pf.initialized()) {
                if (magOk && cfg.magHeadingSigma() > 0) pf.headingMeasurement(magOffset, cfg.magHeadingSigma());
                if (magOk && cfg.headingRecoveryFraction() > 0) {
                    boolean disagree = Math.abs(Angles.diff(pf.meanHeadingBias(), magOffset)) > Angles.toRad(60);
                    headingDisagreeSteps = disagree ? headingDisagreeSteps + 1 : 0;
                    if (headingDisagreeSteps >= 10) {
                        pf.reseedHeading(magOffset, Angles.toRad(15), cfg.headingRecoveryFraction());
                        headingDisagreeSteps = 0;
                    }
                }
                boolean stairs = floors.onStairs(t);
                double len = stairs ? cfg.stairStepLength() : steps.lastLength();
                pf.predict(len, heading, stairs);
                emit(t);
            }
        }
    }

    public void onBaro(double t, double hPa) {
        boolean wasInTransition = floors.inTransition();
        FloorChangeDetector.Event ev = floors.onBaro(t, hPa);
        if (!wasInTransition && floors.inTransition() && pf.initialized()) {
            // remember where the climb started: the event is applied relative to this floor
            transitionFromFloor = pf.estimateFloor();
        }
        if (ev == null) return;
        if (!pf.initialized() || transitionFromFloor < 0) {
            floors.confirmLevel(Double.NaN);
            return;
        }
        int from = transitionFromFloor;
        int target = pf.targetFloor(from, ev.deltaH());
        if (target == from) {
            floors.confirmLevel(Double.NaN);
            return;
        }
        pf.floorChange(target, ev.mode());
        floors.confirmLevel(b.floor(target).elevation() - b.floor(from).elevation());
        floorEvents.add(new FloorEvent(t, from, pf.estimateFloor(), ev.mode(), ev.deltaH()));
        transitionFromFloor = -1;
        emit(t);
    }

    public void onWifi(WifiScan scan) {
        if (!pf.initialized()) {
            if (calibrated) initFilter(scan);
            else pendingScan = scan;
            return;
        }
        pf.wifiUpdate(scan);
        emit(scan.t());
    }

    private void initFilter(WifiScan scan) {
        if (scan.size() == 0) return;
        double sigma = attitude.initialYawTrusted() ? cfg.initHeadingSigmaTrusted() : Double.NaN;
        pf.initialize(scan, sigma);
        emit(Math.max(scan.t(), lastImuT));
    }

    private void emit(double t) {
        estimates.add(pf.estimate(t, lastHeading));
    }

    public List<Estimate> estimates() { return estimates; }

    /** Runs the engine over a whole trace, delivering events in time order. */
    public static Result run(Building b, SensorTrace tr, EngineConfig cfg, long seed) {
        PositioningEngine e = new PositioningEngine(b, cfg, seed);
        double[] acc = new double[3], gyro = new double[3], mag = new double[3];
        int bi = 0, wi = 0;
        List<WifiScan> scans = tr.scans();
        for (int i = 0; i < tr.imuCount(); i++) {
            double t = tr.imuT()[i];
            while (bi < tr.baroT().length && tr.baroT()[bi] <= t) {
                e.onBaro(tr.baroT()[bi], tr.baroP()[bi]);
                bi++;
            }
            while (wi < scans.size() && scans.get(wi).t() <= t) e.onWifi(scans.get(wi++));
            for (int k = 0; k < 3; k++) {
                acc[k] = tr.acc()[3 * i + k];
                gyro[k] = tr.gyro()[3 * i + k];
                mag[k] = tr.mag()[3 * i + k];
            }
            e.onImu(t, acc, gyro, mag);
        }
        return new Result(List.copyOf(e.estimates), List.copyOf(e.stepTimes), List.copyOf(e.floorEvents),
                e.pf.impasses(), e.pf.injected(), e.attitude.magTrustedFraction(), e.attitude.initialYawTrusted());
    }
}
