package ips.sim;

import ips.building.Building;
import ips.core.Angles;
import ips.core.Quat;
import ips.core.Rng;
import ips.core.Vec2;
import ips.trace.TraceIO.DoubleList;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns an {@link Itinerary} into smooth 50 Hz ground truth.
 *
 * <p>Horizontal motion is a holonomic pure-pursuit of a carrot point 0.5 m ahead on the planned
 * polyline, with acceleration-limited speed ramps (every primitive starts and ends at rest). The
 * gait phase advances at {@code cadence * v / vmax}, so the number of steps equals distance over
 * step length; the phone bobs vertically (inverted-pendulum amplitude) and sways in roll, pitch and
 * yaw with the gait. Elevator rides follow a minimum-jerk altitude profile.
 */
public final class Walker {
    public static final double DT = 0.02;
    static final double LOOKAHEAD = 0.5;
    static final double ACCEL = 1.2;       // m/s^2 speed ramp-up
    static final double DECEL = 1.2;       // m/s^2 speed ramp-down
    static final double TURN_RATE = 1.6;   // rad/s turning in place
    static final double ELEVATOR_ACCEL = 0.5;
    static final double MAX_BODY_RATE = 5.0;    // rad/s

    private final Building b;
    private final WalkerProfile p;
    private final Rng rng;

    // state
    private double t, x, y, zBase, psi, phase, ampl, bob;
    private long ticks;
    private int floor;
    private double ouRoll, ouPitch, ouYaw;
    private double pathLength;
    private final List<Double> steps = new ArrayList<>();
    private final List<TruePath.Transition> transitions = new ArrayList<>();
    private final DoubleList rt = new DoubleList(), rx = new DoubleList(), ry = new DoubleList(), rz = new DoubleList(),
            rzb = new DoubleList(), rqw = new DoubleList(), rqx = new DoubleList(), rqy = new DoubleList(),
            rqz = new DoubleList(), rh = new DoubleList();
    private final DoubleList rFloor = new DoubleList();

    private Walker(Building b, WalkerProfile p, Rng rng) {
        this.b = b;
        this.p = p;
        this.rng = rng;
    }

    public static TruePath simulate(Building b, Itinerary it, WalkerProfile p, Rng rng) {
        Walker w = new Walker(b, p, rng);
        return w.run(it);
    }

    private TruePath run(Itinerary it) {
        floor = it.startFloor();
        x = it.start().x();
        y = it.start().y();
        zBase = b.absZ(floor, Building.PHONE_HEIGHT);
        psi = initialHeading(it);
        phase = rng.uniform(0, 1);
        bob = p.bobHeight(p.stepLength());
        record();
        for (Itinerary.Motion m : it.motions()) {
            switch (m) {
                case Itinerary.Pause pause -> stand(pause.seconds());
                case Itinerary.Walk walk -> {
                    bob = p.bobHeight(p.stepLength());
                    follow(walk.path(), p.walkSpeed(), p.cadence(), zBase, zBase);
                }
                case Itinerary.Stairs st -> {
                    double run = st.from().dist(st.to());
                    double stepLen = run / st.steps();
                    double cadence = p.stairCadence();
                    bob = p.bobHeight(0.65); // climbing moves the body as much as a normal stride
                    double zTo = b.absZ(st.toFloor(), Building.PHONE_HEIGHT);
                    turnTowards(StrictMath.atan2(st.to().y() - st.from().y(), st.to().x() - st.from().x()));
                    double t0 = t;
                    follow(List.of(st.from(), st.to()), stepLen * cadence, cadence, zBase, zTo);
                    floor = st.toFloor();
                    zBase = zTo;
                    transitions.add(new TruePath.Transition(t0, t, st.fromFloor(), st.toFloor(), "STAIRS", st.connectorId()));
                }
                case Itinerary.Ride r -> ride(r);
            }
        }
        int n = rt.size();
        int[] fl = new int[n], lf = new int[n];
        double[] zb = rzb.toArray();
        for (int i = 0; i < n; i++) {
            fl[i] = (int) rFloor.get(i);
            lf[i] = b.nearestFloor(zb[i]);
        }
        return new TruePath(DT, rt.toArray(), rx.toArray(), ry.toArray(), rz.toArray(), zb, fl, lf,
                rqw.toArray(), rqx.toArray(), rqy.toArray(), rqz.toArray(), rh.toArray(),
                List.copyOf(steps), List.copyOf(transitions), pathLength);
    }

    private double initialHeading(Itinerary it) {
        for (Itinerary.Motion m : it.motions()) {
            if (m instanceof Itinerary.Walk w && w.path().size() > 1) {
                Vec2 a = w.path().get(0), c = w.path().get(1);
                return StrictMath.atan2(c.y() - a.y(), c.x() - a.x());
            }
        }
        return rng.uniform(-Math.PI, Math.PI);
    }

    private void tick() {
        t = ++ticks * DT; // exact multiples of DT, no accumulated rounding
        // slow hand tremor / drift (Ornstein-Uhlenbeck, tau = 2 s, sigma = 0.3 deg)
        double a = DT / 2.0, s = 0.3 * Angles.DEG * Math.sqrt(2 * a);
        ouRoll += -a * ouRoll + s * rng.gaussian();
        ouPitch += -a * ouPitch + s * rng.gaussian();
        ouYaw += -a * ouYaw + s * rng.gaussian();
        record();
    }

    private void record() {
        double c = StrictMath.cos(2 * Math.PI * phase);
        double halfPhase = Math.PI * phase;
        double yaw = psi + p.phoneYawOffset() + p.swayYaw() * StrictMath.sin(halfPhase) * ampl + ouYaw;
        double pitch = p.phonePitch() + p.swayPitch() * StrictMath.sin(2 * Math.PI * phase + 0.5) * ampl + ouPitch;
        double roll = p.swayRoll() * StrictMath.sin(halfPhase + 0.3) * ampl + ouRoll;
        Quat q = Quat.fromEuler(roll, pitch, yaw);
        rt.add(t);
        rx.add(x);
        ry.add(y);
        rzb.add(zBase);
        rz.add(zBase - 0.5 * bob * c * ampl);
        rqw.add(q.w());
        rqx.add(q.x());
        rqy.add(q.y());
        rqz.add(q.z());
        rh.add(psi);
        rFloor.add(floor);
    }

    private void stand(double seconds) {
        ampl = 0;
        int n = (int) Math.round(seconds / DT);
        for (int i = 0; i < n; i++) tick();
    }

    private void turnTowards(double target) {
        double delta = Angles.diff(target, psi);
        if (Math.abs(delta) < 10 * Angles.DEG) return;
        double start = psi;
        double dur = Math.max(0.4, Math.abs(delta) / TURN_RATE);
        int n = (int) Math.ceil(dur / DT);
        ampl = 0;
        for (int i = 1; i <= n; i++) {
            double f = 0.5 * (1 - StrictMath.cos(Math.PI * i / n));
            psi = Angles.wrap(start + delta * f);
            tick();
        }
    }

    /** Pure-pursuit walk along a polyline, from rest to rest; zBase interpolates zFrom -> zTo. */
    private void follow(List<Vec2> path, double vmax, double cadence, double zFrom, double zTo) {
        int m = path.size();
        double[] cum = new double[m];
        for (int i = 1; i < m; i++) cum[i] = cum[i - 1] + path.get(i).dist(path.get(i - 1));
        double total = cum[m - 1];
        if (total < 1e-6) return;
        Vec2 end = path.get(m - 1);
        double s = 0;
        int seg = 0;
        Vec2 first = pointAt(path, cum, Math.min(total, LOOKAHEAD));
        turnTowards(StrictMath.atan2(first.y() - y, first.x() - x));
        double v = 0;
        long guard = 0, maxTicks = (long) (4 * total / (vmax * DT)) + 5000;
        while (true) {
            if (guard++ > maxTicks) throw new IllegalStateException("walker stalled at (" + x + ", " + y + ") t=" + t);
            double distEnd = StrictMath.hypot(end.x() - x, end.y() - y);
            double remaining = Math.max(total - s, distEnd);
            if (distEnd < 0.03) break;
            double vTarget = Math.min(vmax, Math.sqrt(2 * DECEL * Math.max(0, remaining - 0.01)));
            vTarget = Math.max(vTarget, 0.05);
            v = v < vTarget ? Math.min(vTarget, v + ACCEL * DT) : vTarget;
            Vec2 carrot = pointAt(path, cum, Math.min(total, s + LOOKAHEAD));
            double dx = carrot.x() - x, dy = carrot.y() - y, d = StrictMath.hypot(dx, dy);
            double stepLen = Math.min(v * DT, d);
            if (d > 1e-9) {
                x += dx / d * stepLen;
                y += dy / d * stepLen;
                // the body turns towards the direction of motion at a bounded rate
                double turn = Angles.diff(StrictMath.atan2(dy, dx), psi);
                psi = Angles.wrap(psi + Math.max(-MAX_BODY_RATE * DT, Math.min(MAX_BODY_RATE * DT, turn)));
            }
            pathLength += stepLen;
            // project onto the path (monotone progress)
            double bestD = Double.MAX_VALUE, bestS = s;
            int bestSeg = seg;
            for (int k = seg; k < Math.min(m - 1, seg + 4); k++) {
                Vec2 a = path.get(k), c = path.get(k + 1);
                double vx = c.x() - a.x(), vy = c.y() - a.y(), l2 = vx * vx + vy * vy;
                double u = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a.x()) * vx + (y - a.y()) * vy) / l2));
                double px = a.x() + u * vx - x, py = a.y() + u * vy - y, dd = px * px + py * py;
                double ss = cum[k] + u * Math.sqrt(l2);
                // the walker is never past its carrot: ignore path parts further ahead (paths that double back)
                if (dd < bestD - 1e-12 && ss >= s - 1e-9 && ss <= s + LOOKAHEAD + 1e-9) {
                    bestD = dd;
                    bestS = ss;
                    bestSeg = k;
                }
            }
            s = Math.max(s, bestS);
            seg = bestSeg;
            // reach the end altitude 5 cm before the end so the last samples are level (no jump)
            double zFrac = s / Math.max(1e-6, total - 0.05);
            zBase = zFrac >= 1 ? zTo : zFrom + (zTo - zFrom) * zFrac;
            ampl = v / vmax;
            double before = phase;
            phase += cadence * ampl * DT;
            tick();
            if (Math.floor(phase) > Math.floor(before)) steps.add(t);
        }
        ampl = 0;
    }

    private static Vec2 pointAt(List<Vec2> path, double[] cum, double s) {
        for (int k = 1; k < path.size(); k++) {
            if (s <= cum[k] || k == path.size() - 1) {
                double segLen = cum[k] - cum[k - 1];
                double u = segLen == 0 ? 0 : Math.max(0, Math.min(1, (s - cum[k - 1]) / segLen));
                return path.get(k - 1).lerp(path.get(k), u);
            }
        }
        return path.get(path.size() - 1);
    }

    private void ride(Itinerary.Ride r) {
        double z0 = zBase, z1 = b.absZ(r.toFloor(), Building.PHONE_HEIGHT);
        double dist = Math.abs(z1 - z0);
        // minimum-jerk profile: peak acceleration = 5.7735 * D / T^2
        double dur = Math.sqrt(5.7735 * dist / ELEVATOR_ACCEL);
        int n = (int) Math.ceil(dur / DT);
        double t0 = t;
        ampl = 0;
        for (int i = 1; i <= n; i++) {
            double u = (double) i / n;
            double sm = u * u * u * (10 - 15 * u + 6 * u * u);
            zBase = z0 + (z1 - z0) * sm;
            if (i == n) floor = r.toFloor();
            tick();
        }
        transitions.add(new TruePath.Transition(t0, t, r.fromFloor(), r.toFloor(), "ELEVATOR", r.connectorId()));
    }
}
