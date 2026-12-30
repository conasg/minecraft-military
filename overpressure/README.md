# Overpressure

A reusable, physically grounded, shader-compatible explosion, shockwave, thermal, chemical plume, tree-burn, EMP, radiation, and decaying fallout engine for Minecraft 26.3 (Fabric). Depends on **`:acoustics`** for speed-of-sound blast propagation, atmospheric absorption, and terrain slap-back echoes.

## Architecture

- **`:core`** — Pure Java 25 simulation & physics library (zero Minecraft imports, fast JUnit 5 tests):
  - Hopkinson–Cranz & Kingery–Bulmash blast scaling (0.2 kg mine/bomblet through 500t tactical nuclear) + Friedlander negative-phase wind reversal
  - Bowen Pressure–Impulse (P-I) & kinetic/shrapnel trauma model (knockback, concussion blur, retinal flash, shockwave distortion, shrapnel lethality)
  - Adaptive subdividing 3D DDA crater, kinetic impact, & structural raytracer
  - Coarse 3D wavefront solver for diffracting overpressure, safe hiding spots, fragile-block shattering, and heavier-than-air gas clouds
  - Tree defoliation, bark-stripping, felling, and charring solver
- **`:fabric`** — Minecraft 26.3 integration layer:
  - Off-thread chunk-section snapshot solver + budgeted multi-tick world mutation
  - Single-packet multiplayer visual sync (visible out to 1,000+ blocks)
  - Iris-shader-compatible volumetric geometry for fireballs, curl-noise mushroom clouds, dust plumes, shockwave domes, napalm flash-fire, and magnesium thermite burning rain
  - Native 26.3 RenderPearl post-effects (retinal flash, shockwave distortion, concussion blur) + `:acoustics` speed-of-sound audio routing (tinnitus/deafness audio-chopping intentionally disabled so rolling terrain echoes play cleanly)
  - EMP pulse system, 3D decaying radiation & fallout fields (`fallout_ash`, `contaminated_rubble`), `charred_log` / `ash`, Geiger Counter, Potassium Iodide Tablets, CBRN Hazmat suit, and `/blast` command suite

## Docs

- [`docs/PRIOR_ART.md`](docs/PRIOR_ART.md) — Source-grounded study of existing Minecraft explosion & shader codebases.
- [`docs/DESIGN_SPEC.md`](docs/DESIGN_SPEC.md) — Mathematical models, calibration tables, and design background.
