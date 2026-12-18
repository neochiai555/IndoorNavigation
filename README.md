# Project IndoorNavigation - Indoor positioning engine + building signal simulator

A pedestrian indoor-positioning engine (step detection, heading, floor-plan-constrained particle
filter, barometric floor-change detection), tested against a deterministic simulator of
multi-floor buildings. The simulator models a walker carrying a phone and produces noisy
accelerometer, gyro, magnetometer, barometer and Wi-Fi traces. Wi-Fi is ray-cast through walls and
floor slabs, and the magnetic field is distorted near steel. Everything runs offline on simulated
data: no phone, camera, GPU, network or cloud.

![Hospital walk: true path (blue) vs estimate (orange), error over time](docs/img/view-hospital.png)

## Results

510 seeded walks per run (170 per building: mall, car park, hospital). That is about 50 hours and
190 km of walking. The engine is not told the start position or floor.

| run | median | p90 | p95 | floor accuracy | floor-change recall | result |
|---|---|---|---|---|---|---|
| seeds 1000–1169 | 0.89 m | 2.53 m | 4.55 m | 100 % | 99.9 % | PASS |
| seeds 2000–2169 (fresh) | 0.89 m | 2.46 m | 3.99 m | 100 % | 100 % | PASS |

Stated bounds: median ≤ 3 m and p90 ≤ 6 m per building, floor accuracy ≥ 95 %, recall ≥ 90 %,
≥ 500 walks, identical replay. The weakest building is the car park: p90 4.2–5.3 m, p95 8.6–9.9 m.
The same seed always gives a bit-identical result (SHA-256 of every estimate), across runs, JVMs and
thread counts. Full tables, the tuning history (including a first held-out run that failed) and
the known limitations are in [docs/TESTING.md](docs/TESTING.md).

## Build and run

Requires only a JDK 21+ (no Maven/Gradle, no dependencies).

```
./build.sh test                       # bash / Git Bash: compile, jar, 73 tests (~20 s)
powershell -File build.ps1 test       # Windows PowerShell equivalent

java -jar build/ips.jar run --building hospital --seed 2001 --html out/walk.html
java -jar build/ips.jar bench --walks-per-building 170 --seed 1000 --report out/bench.md --csv out/bench.csv
java -jar build/ips.jar check-models  # noise models vs analytic references
java -jar build/ips.jar replay-check --building carpark --seed 7
java -jar build/ips.jar simulate --building mall --seed 3 --out out/t.txt
java -jar build/ips.jar locate   --building mall --trace out/t.txt --out out/est.csv
java -jar build/ips.jar export-plans --out data/buildings
```

`run --html` writes one self-contained page: floor tabs, the true vs estimated path with a time
slider, and error over time with floor changes marked. It has light and dark modes and a data
table view. Open it straight from disk.

Any command accepts `--plan FILE.plan` instead of `--building NAME` to use your own floor plan
(format: [docs/PLAN_FORMAT.md](docs/PLAN_FORMAT.md)).

## Documents

| | |
|---|---|
| [docs/PLAN.md](docs/PLAN.md) | implementation plan, success criteria, sessions, risks |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | architectural decisions (D1–D11), package map, extension points |
| [docs/PLAN_FORMAT.md](docs/PLAN_FORMAT.md) | the text floor-plan format |
| [docs/TESTING.md](docs/TESTING.md) | test catalogue, analytic reference checks, benchmark protocol and results, tuning log |

## Layout

```
src/main/java/ips/
  core/      math, RNG (xoshiro256**), statistics, atmosphere, digests
  building/  floor plans, walls, APs, connectors, ray caster, plan I/O, the three buildings
  trace/     sensor trace + file format: the only thing passed from simulator to engine
  sim/       nav grid, route planner, walker, magnetic field, hidden radio world, sensor simulator
  engine/    attitude filter, step detector, floor-change detector, radio map, particle filter
  eval/      walk runner, metrics, benchmark, reports, analytic model checks
  viz/       HTML exporter (template: src/main/resources/viewer.html)
  cli/       command-line runner
src/test/java/ips/   73 tests + a minimal test runner
data/buildings/      exported .plan files
out/                 benchmark reports/CSVs and sample HTML views from the documented runs
```

The engine package must not import the simulator or read the simulator-only steel data.
`EngineIsolationTest` enforces this.

## Out of scope (for later)

Route guidance and the return route. The architecture leaves room for them (see
ARCHITECTURE.md §4).
