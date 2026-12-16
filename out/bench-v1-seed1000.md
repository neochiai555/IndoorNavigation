# Benchmark report

- walks: 510 (seeds 1000..1169 per building), particles: 1000, threads: 16, wall time: 38.4 s
- simulated: 50.97 h of walking, 197.1 km
- criteria: median <= 3.0 m, p90 <= 6.0 m, floor accuracy >= 95.0%, transition recall >= 90.0%, walks >= 500, replay identical

| building | walks | median | p75 | p90 | p95 | worst walk median | floor acc. | transitions (recall / precision) | latency | step count err | first fix | mag trusted | impasses |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| mall | 170 | 1.04 m | 1.62 m | 2.41 m | 3.16 m | 2.01 m | 100.0% | 385/385 (100.0% / 96.3%) | 3.2 s | 0.3% | 2.0 s | 92.0% | 2 |
| carpark | 170 | 0.96 m | 2.02 m | 6.04 m | 11.46 m | 11.86 m | 100.0% | 383/383 (100.0% / 94.3%) | 3.2 s | 0.3% | 2.0 s | 83.7% | 1 |
| hospital | 170 | 0.76 m | 1.19 m | 1.79 m | 2.29 m | 1.30 m | 100.0% | 388/388 (100.0% / 95.1%) | 3.2 s | 0.2% | 2.0 s | 93.3% | 4 |
| ALL | 510 | 0.91 m | 1.52 m | 2.63 m | 4.97 m | 11.86 m | 100.0% | 1156/1156 (100.0% / 95.2%) | 3.2 s | 0.2% | 2.0 s | 89.7% | 7 |

Replay: 9 walks re-run, 0 mismatches.

**RESULT: FAIL**
- carpark: p90 6.04 m > 6.0
