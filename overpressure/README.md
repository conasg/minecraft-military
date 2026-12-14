# Overpressure

A reusable, physically grounded, shader-compatible explosion, shockwave, thermal, and chemical plume library for Minecraft 26.3 (Fabric).

## Architecture

- **`:core`** — Pure Java 25 simulation & physics library (zero Minecraft imports, fast JUnit 5 tests):
  - Hopkinson–Cranz & Kingery–Bulmash blast scaling (0.2 kg mine/bomblet through 500t tactical nuclear)
  - Bowen Pressure–Impulse (P-I) & acoustic trauma model (knockback, concussion, deafness, blur, ear-ringing, shrapnel lethality)
  - Adaptive subdividing 3D DDA crater & structural raytracer
  - Coarse 3D wavefront solver for diffracting overpressure, safe hiding spots, fragile-block shattering, and heavy-than-air gas clouds
- **`:fabric`** — Minecraft 26.3 integration layer:
  - Off-thread chunk-section snapshot solver + budgeted multi-tick world mutation
  - Single-packet multiplayer visual sync (visible out to 1,000+ blocks)
  - Iris-shader-compatible procedural geometry for fireballs, mushroom clouds, dust plumes, shockwave domes, napalm flash-fire, and white phosphorus burning rain
  - Native 26.3 RenderPearl post-effects (retinal flash, shockwave distortion, concussion blur) + OpenAL sound muffling & tinnitus

## Docs

- [`docs/PRIOR_ART.md`](docs/PRIOR_ART.md) — Source-grounded study of existing Minecraft explosion & shader codebases.
- [`docs/DESIGN_SPEC.md`](docs/DESIGN_SPEC.md) — Mathematical models, calibration tables, API contract, and implementation milestones.
