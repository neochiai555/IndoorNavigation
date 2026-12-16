package ips.sim;

import ips.building.Building;
import ips.core.Rng;
import ips.trace.SensorTrace;

/** One fully simulated walk: walker profile, itinerary, ground truth and sensor trace, all from one seed. */
public record Scenario(Building building, long seed, WalkerProfile profile, Itinerary itinerary,
                       TruePath truth, SensorTrace trace) {

    public static Scenario create(Building b, long seed) {
        return create(b, seed, SensorConfig.defaults(), WorldModel.of(b));
    }

    public static Scenario create(Building b, long seed, SensorConfig cfg, WorldModel world) {
        WalkerProfile profile = WalkerProfile.random(Rng.derive(seed, "profile"));
        Itinerary it = Itinerary.random(b, Rng.derive(seed, "itinerary"));
        TruePath truth = Walker.simulate(b, it, profile, Rng.derive(seed, "walker"));
        SensorTrace trace = SensorSimulator.simulate(b, truth, world, cfg, seed);
        return new Scenario(b, seed, profile, it, truth, trace);
    }
}
