# Benchmark report

- walks: 510 (seeds 2000..2169 per building), particles: 1000, threads: 16, wall time: 36.9 s
- simulated: 48.15 h of walking, 189.1 km
- criteria: median <= 3.0 m, p90 <= 6.0 m, floor accuracy >= 95.0%, transition recall >= 90.0%, walks >= 500, replay identical

| building | walks | median | p75 | p90 | p95 | worst walk median | floor acc. | transitions (recall / precision) | latency | step count err | first fix | mag trusted | impasses |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| mall | 170 | 1.05 m | 1.64 m | 2.46 m | 3.25 m | 2.14 m | 100.0% | 359/359 (100.0% / 100.0%) | 3.2 s | 0.2% | 2.0 s | 91.9% | 3 |
| carpark | 170 | 0.87 m | 1.68 m | 4.19 m | 8.63 m | 3.87 m | 100.0% | 352/352 (100.0% / 100.0%) | 3.2 s | 0.3% | 2.0 s | 84.2% | 1 |
| hospital | 170 | 0.77 m | 1.21 m | 1.83 m | 2.37 m | 1.35 m | 100.0% | 365/365 (100.0% / 100.0%) | 3.2 s | 0.2% | 2.0 s | 93.5% | 6 |
| ALL | 510 | 0.89 m | 1.48 m | 2.46 m | 3.99 m | 3.87 m | 100.0% | 1076/1076 (100.0% / 100.0%) | 3.2 s | 0.2% | 2.0 s | 89.9% | 10 |

Replay: 9 walks re-run, 0 mismatches.

**RESULT: PASS**
