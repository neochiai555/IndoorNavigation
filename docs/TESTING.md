# Testing and results

Everything in this document was produced on the development machine (JDK 21, 16 threads) with
the commands shown. All numbers come from simulation of made-up buildings.

```
./build.sh test                                         # 73 unit/integration tests (~20 s)
java -jar build/ips.jar check-models                    # analytic reference checks
java -jar build/ips.jar bench --walks-per-building 170 --seed 1000 --report out/bench.md --csv out/bench.csv
java -jar build/ips.jar replay-check --building mall --seed 7
```

On Windows without bash: `powershell -File build.ps1 test`.

## 1. Test runner

JUnit is not available offline, so `src/test/java/ips/testing` contains a ~100-line runner: an
`@Test` annotation, a few assertions, and discovery of every `*Test` class. `TestRunner` exits
with code 1 on any failure. Tests that read source or data files expect to be run from the
repository root (the build scripts do this).

## 2. Test catalogue

### Session 1: floor plans and walker

| Test | What it proves |
|---|---|
| `CoreTest.*` | RNG determinism per (seed, stream) and independence between streams; Gaussian moments (n = 200 000, mean 0 ± 0.01, std 1 ± 0.01); angle wrapping; quaternion Euler/rotation-vector round trips; percentiles; ISA table values; digest sensitivity to one ulp |
| `GeometryTest.properCrossings / pointSegmentDistance` | segment predicates on hand-made cases (crossing, collinear, parallel, touching) |
| `GeometryTest.wallIndexAgreesWithBruteForce` | the grid index answers exactly like brute force on 20 000 random queries, including walls that extend past the bounds |
| `PlanIOTest.libraryBuildingsRoundTripExactly` | `write(parse(write(b))) == write(b)` and value equality of walls, APs, connectors and steel for all three buildings |
| `PlanIOTest.shippedPlanFilesMatchTheLibrary` | `data/buildings/*.plan` are not stale |
| `PlanIOTest.handWrittenPlanParses / errorsReportTheLineNumber` | hand-written file parses; bad files fail with the line number (wrong arity, unknown material, version, floor order, stairs on one floor) |
| `BuildingLibraryTest.*` | ≥ 3 floors each; APs on every floor, in bounds, not on walls, below the ceiling; every connector stop reachable on the nav grid; stair flights cross no wall; stairs between every pair of adjacent floors; the car park carries > 3× the mall's total steel moment |
| `WalkerTest.truePathNeverCrossesAWall` | 36 walks (12 per building): no 20 ms truth step crosses a wall |
| `WalkerTest.stepsMatchDistanceOverStepLength` | true step count = level distance / step length + stair steps, within ± (number of motions + 2) per walk |
| `WalkerTest.speedAndTurnRateArePlausible` | speed never exceeds the walker profile's walking speed; body turn rate < 12 rad/s |
| `WalkerTest.walksStartStandingStillForCalibration` | the first 3 s are stationary |
| `WalkerTest.floorTransitionsAgreeWithAltitude` | the level floor at the start and end of each transition matches; the walker arrives exactly at phone height; altitude never changes outside a transition |
| `WalkerTest.bothStairsAndElevatorsAreUsed` | > 10 of each across 36 walks |
| `WalkerTest.routePlannerAvoidsWalls` | 80 random A* routes in the hospital: every smoothed segment is wall-free and no shorter than the straight line |

### Session 2: sensor, Wi-Fi and magnetic models vs analytic references

`SensorModelTest.allAnalyticReferenceChecksPass` asserts every row of `ips check-models`.
Current output:

| Check | Expected | Actual | Tol. |
|---|---|---|---|
| ISA pressure at 0 m (hPa) | 1013.25 | 1013.25 | 1e-9 |
| ISA pressure at 1000 m (table value) | 898.75 | 898.7456 | 0.05 |
| ISA altitude round trip at 123.4 m | 123.4 | 123.4 | 1e-9 |
| Pressure gradient near sea level = −ρg/100 (hPa/m) | −0.120131 | −0.120126 | 0.002 |
| Dipole on-axis B<sub>z</sub> = 2·(μ0/4π)·m/r³, m = 100 A·m², r = 2 m (µT) | 2.5 | 2.5 | 1e-12 |
| Dipole equatorial B<sub>z</sub> = −(μ0/4π)·m/r³ (µT) | −1.25 | −1.25 | 1e-12 |
| Field without steel = \|geomagnetic\| (µT) | 48.3322 | 48.3322 | 1e-12 |
| RSSI at 10 m, no wall, n = 2: −40 − 20·log10(10) (dBm) | −60 | −60 | 1e-9 |
| Loss through one 12 dB wall | 12 | 12 | 1e-12 |
| RSSI 20 m behind the wall: −40 − 20·log10(20) − 12 | −78.0206 | −78.0206 | 1e-9 |
| Slab loss one floor up | 15 | 15 | 1e-12 |
| Shadowing std: bilinear interpolation of iid N(0, 4²) gives σ·E[(1−u)²+u²] = 4·2/3 | 2.667 | 2.678 | 0.25 |
| Standing still: \|accelerometer\| − g | 0 | 0 | 1e-9 |
| Integrated noiseless gyro vs true yaw over a whole walk (deg) | 0 | 0 | 1e-6 |
| Accelerometer white-noise std (300 samples) | 0.12 | 0.111 | 0.02 |

Other session-2 tests:

| Test | What it proves |
|---|---|
| `RayCasterTest.*` | hand-computed wall/slab counts. A ray to the floor above crosses the wall on the *lower* storey because the slab is crossed at x = 24 > 20 (t = 2.8/4 = 0.7). Reciprocity. Log-distance values |
| `SensorModelTest.dipolesSuperpose` | the field is linear in the moment and decays as 1/r³ (exact ratio 8) |
| `SensorModelTest.steelDistortsTheCarParkButFarFieldIsEarth` | > 20 µT anomaly 0.6 m from a column; geomagnetic magnitude ± 0.05 µT far away |
| `SensorModelTest.barometerSeesOneFloorAsTheElevationStep` | noiseless pressure → altitude change across a transition equals the floor elevation difference (± 6 %, due to the random sea-level pressure) |
| `SensorModelTest.wifiScansAreQuantisedAndAboveSensitivity` | integer RSSI ≥ −92 dBm, 2.0 s scan period, several APs per scan |
| `SensorModelTest.wifiWithoutHiddenWorldEqualsNominalModel` | with the hidden world zeroed and no fading, every RSSI equals the nominal ray-cast model ± 0.5 dB (rounding) |
| `SensorModelTest.wifiResidualStatisticsMatchTheNoiseBudget` | measured − nominal has mean ≈ 0 and std between 3 and 7 dB (budget: shadowing 2.7, tx 2, fading 2.5, exponent) |
| `SensorModelTest.gyroBiasIsVisibleWhileStandingStill` | the mean gyro offset while still is within 5σ of the configured bias distribution |
| `DeterminismTest.*` | same seed → same trace digest, different seed → different digest; the trace file round trip is bit-exact |

### Session 3: steps, heading, particle filter

| Test | What it proves |
|---|---|
| `StepDetectorTest.stepCountWithinThreePercentOnEveryWalk` | 18 walks, \|detected − true\| ≤ max(3, 3 %) |
| `StepDetectorTest.detectedStepsAlignWithTrueSteps` | ≥ 97 % of true steps have a detection within 0.2 s |
| `StepDetectorTest.noStepsWhileStandingOrRidingAnElevator` | no step in the initial standstill or inside any elevator ride (24 walks) |
| `StepDetectorTest.pureNoiseProducesNoSteps` | 2 minutes of sensor noise → 0 steps |
| `StepDetectorTest.weinbergLengthIsInTheRightRange` | mean Weinberg length within 20 % of the walker's true step |
| `AttitudeFilterTest.headingIsAccurateInTheHospital` | median phone-heading error < 5° over 5 walks |
| `AttitudeFilterTest.tiltFromCalibrationIsAccurate` | roll/pitch from the stationary calibration within 1° |
| `AttitudeFilterTest.magnetometerGateRejectsADistortedField` | a clean field is trusted; a 15 µT anomaly is rejected |
| `AttitudeFilterTest.zeroRateUpdateLearnsGyroBiasWhileStill` | a 0.01 rad/s bias is learned while still |
| `RadioMapTest.*` | lattice nodes equal the nominal model; bilinear at the cell centre = mean of the corners |
| `ParticleFilterTest.particlesNeverPassThroughAWall` | 500 particles, 400 noisy steps drifting towards a door-less wall in a two-room test plan: no particle ends up behind it. If every hypothesis is blocked, that is a counted impasse (the documented fallback), and there must be fewer than 20 |
| `ParticleFilterTest.globalInitialisationFindsFloorAndPositionFromOneScan` | from one exact scan at 4 hospital spots: correct floor and < 3 m |
| `ParticleFilterTest.likelihoodPeaksAtTheTruePosition` | the Wi-Fi likelihood beats 15 m away and the floors above and below |
| `EngineIsolationTest.*` | engine sources import nothing from `ips.sim`, `ips.eval`, `ips.viz` or `ips.cli`, and never touch steel data |

### Session 4: floor changes, benchmark, view, replay

| Test | What it proves |
|---|---|
| `FloorChangeDetectorTest.noFalseEventsFromNoiseAndWeatherDrift` | 5 × 10 minutes of noise + 1.5 hPa/h drift → 0 events |
| `FloorChangeDetectorTest.stairsClimbIsDetectedWithItsHeight` | one STAIRS event, Δh = 4 ± 0.5 m, within 6 s of arrival |
| `FloorChangeDetectorTest.elevatorRideDownTwoFloorsIsOneEvent` | one ELEVATOR event, Δh = −8 ± 0.5 m |
| `FloorChangeDetectorTest.upAndBackIsTwoEvents` | up then down → two events with the right signs |
| `ParticleFilterTest.floorChangeMovesParticlesThroughTheNearestConnector` | near a stair flight: the floor changes and the position is kept. Far from everything: relocated to the elevator |
| `ParticleFilterTest.targetFloorMatchesElevationDifference` | multi-level jumps; cannot go above the top |
| `ReplayTest.sameSeedReplaysIdentically` | engine digest identical across two runs, all buildings |
| `ReplayTest.engineOnTraceFileEqualsEngineInMemory` | trace → file → engine gives the same digest as in memory (the trace is the whole interface) |
| `ReplayTest.benchmarkResultIndependentOfThreadCount` | per-walk CSV (including digests) identical with 1 and 6 threads |
| `ReplayTest.differentEngineSeedChangesOnlyTheEngine` | the engine RNG matters, so the digest is not trivially constant |
| `BenchmarkSmokeTest.tenWalksPerBuildingMeetTheBounds` | 30 walks (seeds 5000+): median ≤ 3 m, p90 ≤ 6 m, floor accuracy ≥ 95 %, transition recall ≥ 85 % (looser than the full bench because of the small sample), step error < 3 % |
| `BenchmarkSmokeTest.reportRendersAndCountsWalks` | the report table and CSV render; < 500 walks fails the walk-count criterion |
| `MainTest.*` | `run --html` writes a self-contained page with embedded data; `simulate` then `locate` from a file; `export-plans` then `replay-check --plan`; bad arguments are rejected |

## 3. Benchmark protocol

* **Metric.** Horizontal distance between the latest engine estimate and the true position,
  sampled at 1 Hz from the engine's first estimate (2 s after start, at the end of calibration)
  to the end of the walk. Nothing is cropped: initial convergence and stair/elevator segments
  count. The start position and floor are **not** given to the engine.
* **Floor accuracy.** Same 1 Hz samples, excluding the movement interval of each true transition
  plus 4 s (reported as latency instead).
* **Transitions.** Recall = true floor changes (consecutive stair flights merged) matched by an
  engine event to the same floor within the movement interval + 15 s. Precision = 1 − engine
  events that match no true stair flight or elevator ride / all engine events.
* **Bounds (stated before the final runs, `BenchmarkCriteria.defaults()`):** median ≤ 3.0 m and
  p90 ≤ 6.0 m (per building and overall), floor accuracy ≥ 95 %, transition recall ≥ 90 %,
  ≥ 500 walks, and replayed walks must be identical. `bench` exits with code 1 if any fails.
* **Seeds.** Design and tuning used seeds 1–60 only ("development"). Seeds 1000–1169 were the
  intended held-out set. Seeds 2000–2169 were added later as a never-inspected set (see §5).

## 4. Results (final engine, 1000 particles)

**Seeds 1000–1169 per building (510 walks, 51.0 h, 197 km), 37 s wall time: PASS**

| building | walks | median | p75 | p90 | p95 | worst walk median | floor acc. | transitions recall / precision | latency | step count err |
|---|---|---|---|---|---|---|---|---|---|---|
| mall | 170 | 1.03 m | 1.60 m | 2.38 m | 3.11 m | 2.05 m | 100.0 % | 385/385 (100 % / 100 %) | 3.2 s | 0.3 % |
| carpark | 170 | 0.91 m | 1.86 m | 5.32 m | 9.85 m | 7.70 m | 100.0 % | 383/383 (100 % / 100 %) | 3.2 s | 0.3 % |
| hospital | 170 | 0.76 m | 1.19 m | 1.80 m | 2.31 m | 2.08 m | 100.0 % | 387/388 (99.7 % / 100 %) | 3.2 s | 0.2 % |
| **ALL** | 510 | **0.89 m** | 1.49 m | **2.53 m** | 4.55 m | 7.70 m | **100.0 %** | 1155/1156 (99.9 % / 100 %) | 3.2 s | 0.2 % |

**Seeds 2000–2169 per building (510 walks, 48.2 h, 189 km, never inspected), 37 s: PASS**

| building | walks | median | p75 | p90 | p95 | worst walk median | floor acc. | transitions recall / precision | latency | step count err |
|---|---|---|---|---|---|---|---|---|---|---|
| mall | 170 | 1.05 m | 1.64 m | 2.46 m | 3.25 m | 2.14 m | 100.0 % | 359/359 (100 % / 100 %) | 3.2 s | 0.2 % |
| carpark | 170 | 0.87 m | 1.68 m | 4.19 m | 8.63 m | 3.87 m | 100.0 % | 352/352 (100 % / 100 %) | 3.2 s | 0.3 % |
| hospital | 170 | 0.77 m | 1.21 m | 1.83 m | 2.37 m | 1.35 m | 100.0 % | 365/365 (100 % / 100 %) | 3.2 s | 0.2 % |
| **ALL** | 510 | **0.89 m** | 1.48 m | **2.46 m** | 3.99 m | 3.87 m | **100.0 %** | 1076/1076 (100 % / 100 %) | 3.2 s | 0.2 % |

**Reading the results.** The median is far below the 3 m target everywhere. The tail is the car
park: open decks give the filter few walls to work with, Wi-Fi is sparse (≈ 6 APs heard per scan)
and the layout is nearly symmetric. Its p95 is 8.6–9.9 m, so about 1 sample in 20 is more than
8 m off. That is the honest weak spot, and the next thing to improve (see §6).

**Determinism.** Each benchmark re-runs 3 walks per building and compares digests (0 mismatches
in both runs). Seeds 2000+ were also re-run in a *separate JVM with 3 threads instead of 16*, and
all 510 per-walk SHA-256 digests in the two CSVs were identical (`diff` of the digest columns
empty). `StrictMath` makes the transcendental functions bit-reproducible across JVMs.

## 5. Tuning history (what changed and why)

Kept for transparency. All comparisons were made on development seeds 1–60, except where noted.

1. **Absolute floor targets** (dev seeds). The first version hopped each particle by the
   barometric Δh *relative to its own floor*. Particles that Wi-Fi had already moved to the new
   floor mid-climb went one floor too far, and transition recall was 10 %. The fix records the
   floor at the start of the climb and targets an absolute floor. Recall went to 100 %.
2. **Connector weighting for particles already on the target floor** (dev seeds). This removed
   bimodal clouds between the two car-park stair cores.
3. **Densest-cluster estimate** instead of the weighted mean: car park p90 6.45 → 5.77 m.
4. **Magnetometer in the attitude filter vs inside the particle filter.** The in-filter heading
   measurement alone was *worse* (car park p90 5.77 m vs 4.72 m), so the attitude-level gated
   correction was kept.
5. **First full run on seeds 1000–1169** (`out/bench-v1-seed1000.md`): median 0.91 m, but car park
   p90 **6.04 m > 6.0 m → FAIL**. The bound was not relaxed.
6. Diagnosis on that run's worst walk (seed 1073, median 11.9 m) found a design gap. After an
   untrusted magnetic start, the filter converged on a *reversed* heading (≈ 165° off), and
   nothing could ever correct it. This led to **heading recovery** (re-seed 30 % of heading biases
   when the trusted compass disagrees > 60° for 10 steps), the in-filter magnetic heading term
   (σ = 0.5 rad), and down-weighted injected particles (0.3). On dev seeds 1–60 the injected
   weight took car park p90 from 5.18 to 4.76 m, and adding the in-filter magnetic term to
   magGain 0.05 was neutral (4.65 vs 4.72 m on seeds 1–40). On seed 1073 the median went from
   11.9 m to 0.6 m. Cluster hysteresis (1.5) was also tried (5.24 m, no gain), so it is off.
7. Because step 6 looked at a held-out walk, seeds 1000–1169 are no longer strictly unseen.
   The fresh range **2000–2169** was therefore run once with the final engine and is reported
   above. It also passes.
8. Other variants measured and rejected (dev seeds 1–40, car park p90). Against the
   attitude-level magnetometer at gain 0.05 (4.72 m): gain 0.02 gave 5.55 m and gain 0.1 gave 5.07 m.
   2000 particles gave 4.51 m at twice the cost. Against the earlier in-filter-only configuration
   (5.5–5.8 m in its baseline runs): σ 0.26 rad gave 4.96 m, σ 0.6 rad 6.49 m, and injection
   threshold 0.8 gave 7.12 m.
9. Metric fix: engine events for the intermediate floor of a multi-flight climb were counted as
   false detections. Every unmatched event inspected on the dev seeds was of this kind. Precision now
   counts only events that match no real flight or ride.

## 6. Known limitations

* The car-park tail (p95 ≈ 9 m). Candidates: magnetic-anomaly fingerprinting (the steel is a
  stable signal), more particles (2000 gave car park p90 −0.2 m on dev seeds at 2× the cost),
  smarter injection.
* The simulator and the engine share structural assumptions: full-height walls, a phone held in
  texting pose, a 3 s standstill at start for calibration, and a phone height of 1.2 m.
  Real-world effects not modelled: phone in pocket or swinging, crowds, multipath beyond log-normal
  shadowing, AP changes, and escalators.
* The engine knows the published floor plan and the nominal AP parameters. Hidden per-AP
  deviations, correlated shadowing and fading are unknown to it, but they are generated by the
  same family of models.
