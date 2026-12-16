package ips.sim;

import ips.core.Angles;
import ips.core.Rng;

/**
 * Per-walk biomechanical and phone-holding parameters. Drawn at random per seed and never shown
 * to the engine.
 */
public record WalkerProfile(
        double stepLength,      // m, level walking
        double cadence,         // steps per second, level walking
        double stairCadence,    // steps per second on stairs
        double legLength,       // m, drives vertical bob amplitude
        double bobDamping,      // fraction of body bob reaching the hand-held phone
        double phoneYawOffset,  // rad, phone forward axis vs walking direction
        double phonePitch,      // rad, texting pose (negative = top of phone tilted up)
        double swayRoll,        // rad amplitude at half cadence
        double swayPitch,       // rad amplitude at cadence
        double swayYaw) {       // rad amplitude at half cadence

    public static WalkerProfile random(Rng r) {
        return new WalkerProfile(
                r.uniform(0.62, 0.80),
                r.uniform(1.65, 2.0),
                r.uniform(1.5, 1.8),
                r.uniform(0.85, 1.0),
                r.uniform(0.55, 0.75),
                r.gaussian(0, 4 * Angles.DEG),
                -r.uniform(15, 35) * Angles.DEG,
                r.uniform(1.5, 3.0) * Angles.DEG,
                r.uniform(1.0, 2.5) * Angles.DEG,
                r.uniform(1.0, 3.0) * Angles.DEG);
    }

    public double walkSpeed() { return stepLength * cadence; }

    /** Peak-to-peak vertical displacement of the phone per step (inverted pendulum, damped by the arm). */
    public double bobHeight(double effectiveStep) {
        return bobDamping * effectiveStep * effectiveStep / (8 * legLength);
    }
}
