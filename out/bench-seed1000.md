# Benchmark report

- walks: 510 (seeds 1000..1169 per building), particles: 1000, threads: 16, wall time: 37.3 s
- simulated: 50.97 h of walking, 197.1 km
- criteria: median <= 3.0 m, p90 <= 6.0 m, floor accuracy >= 95.0%, transition recall >= 90.0%, walks >= 500, replay identical

| building | walks | median | p75 | p90 | p95 | worst walk median | floor acc. | transitions (recall / precision) | latency | step count err | first fix | mag trusted | impasses |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| mall | 170 | 1.03 m | 1.60 m | 2.38 m | 3.11 m | 2.05 m | 100.0% | 385/385 (100.0% / 100.0%) | 3.2 s | 0.3% | 2.0 s | 92.0% | 1 |
| carpark | 170 | 0.91 m | 1.86 m | 5.32 m | 9.85 m | 7.70 m | 100.0% | 383/383 (100.0% / 100.0%) | 3.2 s | 0.3% | 2.0 s | 83.7% | 5 |
| hospital | 170 | 0.76 m | 1.19 m | 1.80 m | 2.31 m | 2.08 m | 100.0% | 387/388 (99.7% / 100.0%) | 3.2 s | 0.2% | 2.0 s | 93.3% | 10 |
| ALL | 510 | 0.89 m | 1.49 m | 2.53 m | 4.55 m | 7.70 m | 100.0% | 1155/1156 (99.9% / 100.0%) | 3.2 s | 0.2% | 2.0 s | 89.7% | 16 |

Replay: 9 walks re-run, 0 mismatches.

**RESULT: PASS**
