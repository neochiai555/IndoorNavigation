# Architecture

## 1. Overview

```
                +---------------------------+
                |  ips.building             |  floor plans: floors, walls, materials,
                |  (plan model, .plan I/O,  |  stairs/elevators, APs, steel, geomagnetic
                |   geometry, ray casting)  |  reference; segment index; ray caster
                +-------------+-------------+
                              |
            +-----------------+------------------+
            |                                    |
+-----------v------------+          +------------v-------------+
| ips.sim (truth side)   |          | ips.engine (estimate side)|
| NavGrid, Walker,       |  trace   | AttitudeFilter, StepDetector,
| SensorSimulator,       +--------->+ FloorChangeDetector,      |
| WorldModel (hidden     | ips.trace| RadioMap, ParticleFilter, |
| AP offsets, shadowing) |          | PositioningEngine         |
+-----------+------------+          +------------+-------------+
            | truth                              | estimates
            +-----------------+------------------+
                              |
                    +---------v----------+      +------------------+
                    | ips.eval           +----->+ ips.viz          |
                    | WalkRunner,        |      | HtmlExporter     |
                    | Benchmark, metrics |      | (viewer.html)    |
                    +---------+----------+      +------------------+
                              |
                    +---------v----------+
                    | ips.cli.Main       |
                    +--------------------+
```

`ips.core` (vectors, quaternions, RNG, statistics, atmosphere, digest) is used
by everyone.

## 2. Key decisions

### D1 — Java 21, zero dependencies
Typed and compiled, available offline on the target machine, good
multi-threading, and `StrictMath` gives bit-identical transcendental functions
on every JVM (since Java 17 all floating-point arithmetic is strict). There are
no external libraries, so the build is `javac` + `jar` and tests use a small
in-repo runner.

### D2 — Hard boundary between simulator and engine
The engine sees exactly what a phone app would: the published floor plan
(walls, connectors, AP positions with *nominal* transmit power, floor
elevations, geomagnetic reference) and the sensor trace (`ips.trace`). It never
sees:

* the true path, step events or floor transitions;
* sensor biases, walker step length/cadence, phone heading offset;
* steel sources (they are in the plan file for the simulator, the engine ignores them);
* the hidden radio "world": per-AP transmit-power and path-loss-exponent
  deviations, spatially correlated shadowing fields and fast fading.

`EngineIsolationTest` scans the engine sources and fails on any import of
`ips.sim` or `ips.eval`. The CLI can also run the engine on a trace *file*
(`ips locate`), which proves the trace is the whole interface.

### D3 — Coordinates and conventions
* World frame ENU: x = east, y = north (= magnetic north of the made-up
  site), z = up, metres. Floor `k` has an elevation; the phone is 1.2 m above
  the floor.
* Heading = mathematical angle from +x, counter-clockwise, radians.
* Body frame FLU: x forward (top of the phone), y left, z up out of the screen.
  The phone is held in "texting" pose, so body yaw ≈ walking direction plus a
  per-walk unknown offset.
* Attitude = quaternion body→world; Euler ZYX (yaw, pitch, roll).

### D4 — Floor-plan format
A line-oriented text format (`docs/PLAN_FORMAT.md`). It is easy to write by
hand, easy to diff, and needs no JSON library. Buildings in the library are generated
by code (`BuildingLibrary`) and exported to `data/buildings/*.plan`. The writer
uses shortest round-trip number formatting, so `parse(write(b))` equals `b`
exactly, and runs from a file give the same results as runs from the library.
Walls are full-height vertical segments. Doors are gaps between segments.

### D5 — Walker kinematics consistent with the sensors
The simulator first produces a smooth 50 Hz *kinematic* truth (pure-pursuit
along an A* path with speed ramps, vertical bob from an inverted-pendulum gait
model, phone sway). Every sensor is derived *from that truth*:
specific force from second differences of 3-D position, body rates from
consecutive attitude quaternions, magnetometer from the field at the true
position rotated to the body. So the sensors are mutually consistent. For
example, integrating the noiseless gyro reproduces the true yaw. Each one can also be
checked against an analytic reference.

### D6 — Wi-Fi: ray-cast multi-wall model, two parameterisations
`RayCaster` intersects the 3-D AP→receiver ray with every floor it passes
through. For each floor it clips the ray to that floor's height band and counts
the walls crossed by the clipped 2-D segment. Every slab crossed adds the
slab loss. `RadioPropagation` turns this into RSSI with a log-distance model.
* **Simulator truth** = nominal model + hidden per-AP offset/exponent
  deviation + per-AP per-floor correlated shadowing (bilinear value noise,
  5 m correlation) + fast fading + quantisation + sensitivity cut-off + random
  misses.
* **Engine** = nominal model only, precomputed once per building on a 1 m grid
  (`RadioMap`, shared by all walks and immutable).

### D7 — Magnetic field
Geomagnetic reference (horizontal + vertical components) plus a sum of point
dipoles `B = μ0/4π · (3(m·r̂)r̂ − m)/r³` for steel (columns, elevators, parked
cars, MRI). The engine uses the magnetometer only for heading, and only when the
measured field passes magnitude, dip-angle and stability gates. In the
steel-heavy car park the gate is often closed and the filter has to rely on the
gyro, walls and Wi-Fi.

### D8 — Engine pipeline
1. **Calibration** (first 2 s, user standing still): gyro bias, gravity
   direction, initial yaw from tilt-compensated magnetometer (and a flag
   saying whether that yaw is trustworthy).
2. **AttitudeFilter**: Mahony-style complementary quaternion filter. The gyro
   is integrated, the accelerometer corrects tilt (gain 0.5), and the
   magnetometer corrects yaw with a small gain (0.05) only while the gate is
   open (magnitude within ±8 % of the calibrated value, dip within ±6°, EMA
   standard deviation < 1.5 µT). The gyro bias is updated while the phone is
   still.
3. **StepDetector**: |a| − g, one-pole low-pass, peak/valley detection with a
   0.3 s refractory period and a minimum peak-to-peak of 1.5 m/s² (this rejects
   elevator start/stop jerks), Weinberg step length `K·(amax−amin)^¼`. The step
   heading is the circular mean of yaw since the previous step, which cancels
   gait sway.
4. **FloorChangeDetector**: barometric altitude, smoothed, vertical speed.
   It emits an event when the altitude has settled at a level that differs from
   the current level by more than half a floor. If ≥ 4 steps happened during
   the climb the event is tagged STAIRS, otherwise ELEVATOR. It also reports
   "on stairs" (vertical speed while stepping) so the step length switches to
   tread length.
5. **ParticleFilter** (N = 1000): state `(x, y, floor, headingBias,
   stepScale)`.
   * Predict per step. A move that leaves the floor bounds or crosses a wall on
     the particle's floor kills the particle. If *all* particles die, the move
     is repeated without wall constraints (counted as an impasse).
   * Wi-Fi update: capped Gaussian residuals (σ = 6 dB, cap 3σ), including a
     softer term for strong APs that were not heard.
   * Floor event: the engine remembers the floor estimate at the **start** of
     the climb and turns `start floor + Δh` into an **absolute target floor**.
     Hopping each particle relatively was wrong: Wi-Fi often moves part of the
     cloud to the new floor mid-climb, and those particles then went one floor
     too far (transition recall was 10 % in the first version). Every particle
     ends on the target floor and is weighted by its distance to the nearest
     connector of the detected type serving that floor (σ = 4 m). Particles
     more than 6 m away are snapped to that connector's exit. Particles that
     were already on the target floor are weighted the same way, which removes
     bimodal clouds.
   * Magnetic heading measurement: while the gate is open, the difference
     between the compass yaw and each particle's walking heading is scored
     (σ = 0.5 rad). This acts on the per-particle heading bias, which the
     attitude correction cannot reach.
   * Heading recovery: if the trusted compass disagrees with the filter's mean
     heading by > 60° for 10 consecutive steps, 30 % of the particles get their
     heading bias re-drawn around the compass value. This fixes the "converged
     on a reversed heading" failure after an untrusted magnetic start in the
     car park (found on walk carpark/1073).
   * Systematic resampling when Neff < N/2, with a small wall-checked jitter.
   * Augmented MCL: fast/slow averages of the Wi-Fi likelihood trigger
     injection of particles drawn from a Wi-Fi candidate grid (at most 8 % per
     scan). Injected particles get weight 0.3 relative to survivors, so one
     noisy scan cannot take over a correct cloud. This recovers from a wrong
     mode or a wrong floor.
   * Initialisation: global, from the first Wi-Fi scan, over all floors. The
     start position and floor are *not* given to the engine.
6. **Estimate**: floor = weighted mode. Position = **densest cluster** on that
   floor: the 3 m cell whose 3×3 neighbourhood holds the most weight, refined by
   two mean-shift iterations with a 6 m radius. The plain weighted mean of a
   bimodal cloud lands between the modes, often inside a wall. On dev seeds the
   cluster estimate cut car park p90 from 6.45 to 5.77 m. Spread = weighted
   standard deviation.

All tunables live in the `EngineConfig` record. `TESTING.md` §5 lists the
alternatives that were measured and rejected, with their numbers: magnetometer
only inside the particle filter, cluster hysteresis, other gains and
thresholds, and 2000 particles.

### D9 — Determinism
* `Rng` = xoshiro256**, seeded by SplitMix64 from `(seed, streamName)`. Every
  consumer gets its own stream (walker, IMU noise, baro, Wi-Fi, engine), so
  adding a draw in one place never shifts another.
* Hidden radio world is derived from the building name, not the walk seed,
  because it is a property of the building.
* `StrictMath` for all transcendental functions. No iteration over hash-based
  collections in any computation.
* Benchmark walks run on a thread pool, but each walk is self-contained and
  results are stored by index. The output is independent of the thread count.
* `WalkResult.digest` = SHA-256 over the raw bits of every estimate. Replay
  checks compare digests.

### D10 — Evaluation
* Error = horizontal distance between the latest estimate and the true
  position, sampled at 1 Hz from the engine's first estimate to the end of the
  walk. The initial convergence is included and nothing is cropped.
* Floor accuracy at the same samples. Samples within 4 s after a true
  transition ends are reported separately as transition latency, not as floor
  errors.
* Consecutive stair flights in the truth are merged into one floor change. A
  true change counts as recalled if an engine event to the same floor occurs
  during the movement or within 15 s after it. An engine event is
  **spurious** only if it overlaps no real stair flight or elevator ride:
  reaching the intermediate floor of a two-flight climb is correct behaviour,
  not a false detection. Precision = 1 − spurious / detected.
* Step-count error is |detected − true| / true.

### D11 — Browser view
`ips run --html out/walk.html` writes one self-contained HTML file (template
`src/main/resources/viewer.html` with the JSON embedded). It needs no
server and no network. It has floor tabs, walls coloured by material, APs and
connectors, the true and estimated paths, a time slider with markers, and an
error-over-time chart.

## 3. Package / class map

| Package | Classes | Responsibility |
|---|---|---|
| `ips.core` | `Vec2`, `Quat`, `Rng`, `Angles`, `Stats`, `Atmosphere`, `Digest` | math & determinism primitives |
| `ips.building` | `Building`, `Floor`, `Wall`, `Material`, `Connector`, `AccessPoint`, `SteelSource`, `Geometry`, `WallIndex`, `RayCaster`, `RadioPropagation`, `PlanIO`, `BuildingLibrary`, `PlanBuilder` | published floor plan and the geometry shared by both sides |
| `ips.trace` | `SensorTrace`, `WifiScan`, `TraceIO` | the only data passed from the simulator to the engine |
| `ips.sim` | `NavGrid`, `RoutePlanner`, `WalkerProfile`, `Itinerary`, `Walker`, `TruePath`, `MagneticField`, `WorldModel`, `SensorConfig`, `SensorSimulator`, `Scenario` | ground truth and sensor synthesis |
| `ips.engine` | `EngineConfig`, `AttitudeFilter`, `StepDetector`, `FloorChangeDetector`, `RadioMap`, `ParticleFilter`, `PositioningEngine`, `Estimate` | positioning |
| `ips.eval` | `WalkRunner`, `WalkResult`, `Benchmark`, `BenchmarkCriteria`, `BenchmarkReport` | metrics, benchmark, replay |
| `ips.viz` | `HtmlExporter`, `Json` | browser view |
| `ips.cli` | `Main` | command-line runner |

## 4. Extension points
* **Route guidance / return route:** the engine already has the plan. A
  future `ips.guide` can run A* on an engine-side nav grid from the current
  estimate. The trail of estimates gives the return path.
* **New buildings:** write a `.plan` file and pass `--plan file.plan`.
* **New sensors:** add a field to `SensorTrace`, a line type to `TraceIO`, and a
  handler in `PositioningEngine`.
