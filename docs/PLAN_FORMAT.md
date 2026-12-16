# Floor-plan format (`.plan`, version 1)

A line-oriented text format. One directive per line, tokens separated by whitespace, `#` starts a
comment. Units are metres, dB, dBm, microtesla and A·m². Coordinates are plan-view ENU: x = east,
y = north (= magnetic north of the site). The first non-comment line must be `ipsplan 1`.

| Directive | Fields | Meaning |
|---|---|---|
| `ipsplan` | `1` | magic + version |
| `building` | `name` | single-token name |
| `elevation` | `m` | ground elevation above sea level (barometer simulation) |
| `geomag` | `horizontalNorth_uT verticalDown_uT` | geomagnetic reference field |
| `pathloss` | `exponent` | log-distance path-loss exponent `n` |
| `material` | `name dB` | wall material and its Wi-Fi loss per crossing |
| `floor` | `index name elevation height slab_dB minX minY maxX maxY` | storey. Floors must be declared in order 0,1,2… Elevation = slab top above ground. The slab loss applies when a ray enters this storey from below. The bounds rectangle is the walkable area |
| `wall` | `floor x1 y1 x2 y2 material` | full-height wall segment. Doors are gaps between segments |
| `ap` | `id floor x y heightAboveFloor txPower_dBm@1m` | Wi-Fi access point (nominal published values) |
| `steel` | `floor x y heightAboveFloor mx my mz` | magnetic dipole (simulator only, the engine ignores it) |
| `stairs` | `id floorA xA yA floorB xB yB` | straight flight between consecutive floors. The plan-view segment A→B must cross no wall on the lower floor |
| `elevator` | `id x y floor floor [floor…]` | shaft at x/y serving the listed floors |

Example (`PlanIOTest.handWrittenPlanParses`):

```
ipsplan 1
building tiny
geomag 20 44
pathloss 2
material wall 5
floor 0 G 0 3 10 0 0 10 10
wall 0 5 0 5 10 wall
floor 1 L1 3 3 10 0 0 10 10
ap A 0 1 1 2.5 -40
stairs S 0 1 5 1 4 5
elevator E 8 8 0 1
```

Parse errors name the offending line (`plan line 5: 'wall' expects 6 values, got 5`).

`PlanIO.write` uses shortest round-trip number formatting, so `parse(write(b))` reproduces the
building exactly. `java -jar build/ips.jar export-plans` regenerates `data/buildings/*.plan` from
the built-in generators, and `PlanIOTest.shippedPlanFilesMatchTheLibrary` fails if they go stale.
Every command accepts `--plan FILE` instead of `--building NAME`.

**Modelling assumptions.** Walls are full height and vertical. The walkable area is the bounds
rectangle minus wall crossings (there is no polygon outline). The phone is held 1.2 m above the
floor.
