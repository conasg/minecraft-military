# Overpressure — Architecture & Physics Design Specification

**Target:** Minecraft 26.3 (Fabric, Java 25, RenderPearl), with a zero-dependency pure-Java `:core` module.
**License:** MIT.

---

## 1. Vision & Core Goals

Overpressure is a reusable, physically grounded explosion, shockwave, thermal, and chemical dispersion library covering **six orders of magnitude** — from a **0.5 kg mine / cluster bomblet (~2 MJ)** to a **500-ton tactical nuclear device (~2.1 TJ)** — driven by one coherent physical model:

- **Dynamic & unified:** Energy, burst geometry (surface / airburst / subsurface), and payload profile continuously drive crater size & depth, structural destruction, fragile-block shattering (glass, pottery, lanterns, ice, foliage), lethal & injury zones, fireball size, dust/mushroom cloud dynamics, sky illumination, and shockwave acoustics.
- **Multi-payload capable:** Directly powers HE, airburst, bunker-buster, thermobaric, **napalm** (simultaneous flash-fire splash), **white phosphorus** (slow burning smoke-trailing rain), **toxic gas clouds** (gravity-hugging, trench-filling plumes), and **tactical nuclear** detonations.
- **Multiplayer & server-safe:** Off-thread chunk-snapshot solving, budgeted multi-tick world mutation (2–4 ms/tick), O(1) chunk-section palette skipping, and **1 compact packet per detonation** (visible up to 1,000+ blocks).
- **Iris shader-first visuals:** Stylized modern Minecraft aesthetic (neither chunky vanilla cubes nor clashing photorealism) designed to **ride** Iris/RenderPearl pipelines so shaderpacks automatically add HDR bloom, directional sun/moon cloud shading, atmospheric fog, and water reflections.

---

## 2. Public API Surface

Downstream mods (such as **Ordnance**) interact with a single immutable specification and entry point:

```java
BlastSpec spec = BlastSpec.builder()
    .origin(x, y, z)
    .energyMJ(2_100.0)                      // 500 kg TNT eq. (or .tntEquivalentKg(500.0))
    .burstGeometry(BurstGeometry.SURFACE)   // SURFACE | AIRBURST(agl) | SUBSURFACE(depth)
    .profile(BlastProfile.HIGH_EXPLOSIVE)   // HE, FRAG, THERMOBARIC, NAPALM, WHITE_PHOSPHORUS,
                                            // TOXIC_GAS, BUNKER_BUSTER, TACTICAL_NUCLEAR
    .worldScale(0.6)                        // 1 block = 1 m scaled by worldScale (config default)
    .destroysTerrain(true)
    .build();

BlastHandle handle = OverpressureEngine.detonate(serverLevel, spec);
```

### `BlastProfile` Channel Weights
Every payload type is simply a preset (or custom combination) of five orthogonal physical channels:

| Profile | Crater Coupling | Overpressure Mult | Frag Density | Thermal / Incendiary | Lingering Field |
|---|---|---|---|---|---|
| `HIGH_EXPLOSIVE` | 1.0 | 1.0 | 1.0 (cased) | 0.25 (brief fireball) | None |
| `FRAG_BOMBLET` | 0.4 | 0.85 | 2.5 (high-velocity shrapnel) | 0.1 | None |
| `BUNKER_BUSTER` | 1.8 (tamped) | 0.65 (surface) / 2.0 (internal) | 0.4 | 0.2 | None |
| `THERMOBARIC` | 0.45 | 1.75 (long positive phase) | 0.1 | 1.4 (fuel-air flash) | Brief oxygen-burn haze |
| `NAPALM` | 0.08 | 0.25 | 0.0 | 2.8 (instant flash-splash fire) | Burning ground slick + oily black smoke |
| `WHITE_PHOSPHORUS` | 0.05 | 0.2 | 0.15 | 2.0 (slow falling burning rain) | Dense white concealing smoke + sticky burn |
| `TOXIC_GAS` | 0.02 | 0.15 (bursting charge) | 0.0 | 0.0 | Dense sinking chemical plume (chlorine / mustard / nerve) |
| `TACTICAL_NUCLEAR` | 1.2 (surface) / 0.1 (air) | 1.15 (long duration) | 0.0 | 3.5 (double-flash radiative pulse) | Fallout dust + radiation zone |

---

## 3. Physics Model (`:core` — Pure Java 25)

### 3.1 Hopkinson–Cranz & Kingery–Bulmash Scaling
Let $W$ be the TNT-equivalent mass in kg ($W = E_{\text{MJ}} / 4.184$), and $S$ be the effective `worldScale` (blocks per physical meter, configurable globally and per-spec; default `0.60` for balanced Minecraft base scale, with `1.0` for 1:1 realism).

For any real distance $R_{\text{real}} = d_{\text{blocks}} / S$, the **scaled distance** is:

$$Z = \frac{R_{\text{real}}}{W^{1/3}} \quad \left[\text{m}/\text{kg}^{1/3}\right]$$

We evaluate a fast smooth analytical fit to the **Kingery–Bulmash hemispherical surface-burst curves**:
- **Peak incident overpressure $P_s(Z)$ (kPa)** — accurate from $Z = 0.2$ (thousands of kPa) through $Z = 40$ (~1.5 kPa):
  - $Z \approx 1.0 \rightarrow \sim 1000\text{ kPa}$ (~145 psi, vaporization/pulverization)
  - $Z \approx 2.5 \rightarrow \sim 140\text{ kPa}$ (~20 psi, reinforced concrete / stone demolition)
  - $Z \approx 4.2 \rightarrow \sim 35\text{ kPa}$ (~5 psi, wood/brick structural failure)
  - $Z \approx 15.0 \rightarrow \sim 7\text{ kPa}$ (~1 psi, glass & pottery shattering)
- **Positive-phase duration $t_+(Z)$ (ms)** and **Specific impulse $I_s(Z)$ ($\text{kPa}\cdot\text{ms}$)** — both scale with $W^{1/3}$, meaning larger yields push *harder and longer* (driving knockback and Bowen lung injury!).
- **Shockwave arrival time $t_a(R)$** — supersonic close in, asymptotically approaching $c_0 = 343\text{ m/s}$ (~17.15 blocks/tick at `worldScale = 1.0`).
- **Burst height modifier:** Airbursts at optimal height ($H_{\text{opt}} \approx 1.0\text{–}1.8 \cdot W^{1/3}$) apply a **Mach-stem overpressure multiplier** (up to $1.45\times$) and shrink crater coupling toward $0$; subsurface/tamped bursts amplify crater coupling ($1.6\text{–}2.0\times$) while attenuating surface airblast.

### 3.2 Material-Aware Crater Radius & Depth
Each voxel material maps to a **blast resistance & coupling class**:
- **Soft / Loose** (dirt, grass, sand, gravel, snow, clay, leaves): $K_r \approx 0.75$, depth ratio $D/R \approx 0.45$
- **Medium / Masonry** (wood, planks, cobblestone, bricks, terracotta, sandstone): $K_r \approx 0.55$, depth ratio $D/R \approx 0.35$
- **Hard Rock** (stone, deepslate, basalt, concrete): $K_r \approx 0.40$, depth ratio $D/R \approx 0.28$
- **Fortified** (obsidian, reinforced deepslate, blast doors, heavy armor blocks): high ray absorption; **casts strong blast shadows** protecting rooms behind it.

Rather than stamping an artificial sphere, the **3D DDA raytracer** naturally carves wide deep craters in soil, shallow wide bowls in stone, and intact shadowed bunkers behind reinforced walls.

### 3.3 Fragile Block Breakage Tiers (Solving Unreliable Glass)
Every fragile block category has a physical overpressure breakage threshold (plus slight deterministic edge jitter):
- **~3–5 kPa (~0.5–0.7 psi):** Glass panes, thin ice, candles, torches, flower pots, decorated pots, tall grass, blossoms
- **~7–12 kPa (~1.0–1.7 psi):** Full glass blocks, stained glass, lanterns, sea lanterns, glowstone, amethyst clusters, pointed dripstone, crops
- **~20–35 kPa (~3–5 psi):** Leaves stripped off trees, wooden doors/trapdoors/fences/signs blown out, banners, paintings, item frames

### 3.4 Physiological & Sensory Exposure Model (Bowen P-I + Acoustic + Frag)
When the shockwave reaches a player or mob at tick $t_a$, the engine computes a **`BlastExposure`** from the local wavefront cell's `(P_eff, I_eff)` plus direct LOS shrapnel & thermal rays:

| Exposure Tier | Effective Overpressure (or Frag/Acoustic Trigger) | Health Damage | Knockback | Audio (Deafness & Ringing) | Visuals (RenderPearl Post-FX) |
|---|---|---|---|---|---|
| **0 — Distant** | $< 3\text{ kPa}$ | 0 | None | Delayed crack & rolling thunder | Sky flash + distant horizon rumble shake |
| **1 — Jolt** | $3\text{–}10\text{ kPa}$ (e.g. 1 kg bomblet at ~18–20 m, or big missile at edge) | 0–4 HP (+ frag damage if in open LOS!) | Mild flinch / stagger | Brief sharp ducking + 1.5–3 s mild tinnitus ring | Sharp camera punch, slight momentary vignette |
| **2 — Concussion** | $10\text{–}35\text{ kPa}$ (1.5–5 psi) | 4–12 HP (armor reduces frag, less so internal blast) | Strong directional throw + wall-slam check | 4–9 s heavy tinnitus + low-pass muffled game audio | Radial concussion blur, brief double-vision wobble, desaturation |
| **3 — Severe Trauma** | $35\text{–}100\text{ kPa}$ (5–15 psi) | 12–22 HP (often lethal without armor/cover) | Violent throw | 10–18 s eardrum-rupture deafness + high-pitched ring | Heavy blur, tunnel vision, slow recovery |
| **4 — Lethal Core** | $> 100\text{ kPa}$ or inside fireball / dense frag | Instant kill (unless bunker-shielded) | Extreme ragdoll launch | Full blast washout | Whiteout flash |

**Why cover genuinely works:**
- Standing in a **trench or behind a 1-block concrete wall** blocks **100% of direct shrapnel & thermal radiation** and attenuates overpressure by diffraction loss — dropping a lethal Zone 3/4 exposure down to a survivable Zone 1/2 concussion!
- Being inside a **sealed bunker** drops wavefront overpressure to near-zero (you feel deep structural rumble and hear the muffled boom, with zero damage).

### 3.5 Special Payload Physics
- **Napalm (Flash-Fire All At Once):** Launches a wide fast burst of downward-biased surface-coating rays + splash probes over the thermal radius (`~1.5–3×` HE fireball), instantly igniting surfaces, charring foliage, coating entities in burning napalm ticks, and spawning a roaring orange fireball + billowing black oily smoke column.
- **White Phosphorus (Slow Burning Rain):** Detonates at airburst altitude with a crisp white-blue flash and spawns $N$ (energy-scaled, e.g. 25–140) **burning WP streamer sub-projectiles** with high drag and gentle wind drift (`vy ≈ -2.5 to -4.5 blocks/s`). Each streamer leaves a dense, curving bright-white smoke ribbon in the sky, ignites blocks on touchdown, emits billowing concealing ground smoke, and applies sticky WP burn to nearby entities.
- **Toxic Gas Clouds (Gravity-Hugging Plumes):** Uses the **coarse 3D wavefront/advection grid** with negative buoyancy (`gravityBias`) + gentle wind vector. Dense gas pours over low walls, **sinks into craters, trenches, staircases, and open bunkers**, and decays smoothly over time. Exposes entities inside non-zero concentration cells to agent-specific effects (suffocation, blistering, blindness, poison — respect gas-mask/sealed-helmet tags!).

---

## 4. Server Simulation Engine (`:fabric` server)

### 4.1 SubChunk Snapshot Cache
- On detonation, allocate a `BlastJob` with a bounded `SubChunkSnapshotCache` (read-only 16×16×16 paletted resistance + porosity arrays).
- Main thread snapshots chunks inside a strict **2 ms/tick budget** (reactive queue for chunks requested by worker threads first, proactive outward rings second). Never forces chunk generation unless explicitly configured.

### 4.2 Dual Off-Thread Solvers
1. **Adaptive Subdividing 3D DDA Crater Solver:**
   - Generates initial Fibonacci-sphere rays (scaled to energy, e.g. 128 rays for a 1 kg bomblet, 2,048 base rays for a 500 kg missile, subdividing 1→4 at $r = 12, 28, 60\text{ m}$ for live rays that haven't hit bedrock/reinforced walls).
   - Accumulates damage into compact per-chunk bitsets (`512 B` per section) + scorch/ash rim bitsets.
2. **Coarse 3D Wavefront Overpressure Solver:**
   - Runs on a `2 m` (small/medium blasts) or `3–4 m` (huge/nuclear blasts) voxel cell grid derived from the same `SubChunkSnapshotCache`.
   - Solves a fast Dijkstra/BFS pressure propagation with geometric $1/r^2$ decay + **porosity attenuation** (open air = `1.0`, partial/fences/leaves = `0.85`, wood/thin walls = `0.35`, solid stone/concrete = `0.03`, sealed bunker = blocked) + **turn-angle diffraction penalty** (waves wrap naturally over crater rims and around buildings without straight-line ray failures!).
   - Feeds **three consumers** from one solve:
     1. **Fragile block sweep:** Iterates only `LevelChunkSection`s where `section.maybeHas(isFragile)` (O(1) skip for ~98% of sections!), reads cell pressure, schedules ring destruction at `delay = distance / shockwaveSpeed`.
     2. **Entity exposure:** Looks up cell `(P_eff, I_eff)` + runs 4–6 fast LOS rays for shrapnel/thermal; schedules delayed `BlastExposure` delivery at `delay = distance / shockwaveSpeed`.
     3. **Gas / fallout dispersion:** Seeds the persistent advection grid for toxic gas or nuclear dust.

### 4.3 Budgeted Bulk World Mutation
- Carves crater blocks outward in time-synced shells with a **3 ms/tick server budget**.
- For large craters (>200 blocks), writes directly to `LevelChunkSection` states with batched lighting/heightmap/chunk-packet resyncs and suppresses item-entity floods (dropping at most a configurable cap, e.g. 32 debris items, and placing scorched/charred blocks on the crater rim).

---

## 5. Client VFX, Shaders & Audio (`:fabric` client, MC 26.3)

### 5.1 Multiplayer Sync (1 Packet, 1,000+ Block Visibility)
Server broadcasts one lightweight `BlastDetonatePayload` to all players within visual range (`max(300, min(1400, 120 * W^(1/3)))` blocks):
- `blastId`, `origin (x, y, z)`, `energyMJ`, `worldScale`, `burstGeometry`, `profileId`, `dustColorRGB` (sampled from impact ground blocks), `seed`, `serverTick`.
- Client runs a deterministic local `ClientBlastInstance` — zero server entity ticks, zero particle packet spam.

### 5.2 Iris-Native Stylized World VFX
To look rich and cohesive in modern Minecraft **both vanilla and under Iris shaderpacks (Complementary, BSL, Photon, etc.)**:
1. **Toroidal Convection Plume & Mushroom Cloud:**
   - Purely client-side 2D-axisymmetric vortex convection simulation (clean-room fluid dynamics):
     - **Fireball Core:** Expanding multi-lobe incandescent sphere/dome transitioning from white-yellow plasma to billowing fiery orange (`RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE` → triggers real shaderpack HDR bloom & water reflections!).
     - **Stem & Rolling Toroidal Cap:** Soft stylized puff billboards with randomized rotation, normal-biased top/bottom shading, and blackbody-to-ash color cooling (`RenderPipelines.TRANSLUCENT_PARTICLE` → lit by shaderpack sun/moon/fog!).
     - **Ground Base Surge:** Terrain-tinted (`dustColorRGB`) rolling dust collar racing outward over surface height.
     - **Condensation Rings (Wilson Dome & Collars):** Expanding translucent white shell & stem collars for high-yield blasts.
   - **Soft Optional Iris Bridge:** If Iris is loaded (`FabricLoader.isModLoaded("iris")`), any custom Overpressure `RenderPipeline` registers via `IrisApi.getInstance().assignPipeline(pipeline, IrisProgram.XXX)` so every custom pass integrates seamlessly with Iris's gbuffer & shadow passes.
2. **Sky Illumination (Shader-Safe):**
   - Renders a large additive atmospheric glow dome centered over the blast (`RenderPipelines.LIGHTNING` / `SKY_BASIC`-assigned pipeline), turning night skies bright amber-white at detonation (with double-flash curve for tactical nuclear) without touching shaderpack skybox uniforms.
3. **White Phosphorus & Napalm Visuals:**
   - WP streamers render as bright emissive cores (blooming brilliantly under shaders!) trailing curved camera-aligned smoke ribbons.
   - Napalm renders a fast-expanding bright orange ground flash sheet + dense rising charcoal-black smoke plumes.

### 5.3 RenderPearl Fullscreen Post-Effects & Sound Muffling
Reusing the proven Minecraft 26.3 RenderPearl `CommandEncoder` / `RenderPass` post-process pattern (running at the tail of `GameRenderer.renderLevel`, **after** Iris finishes its final pass — zero shader conflicts, zero overhead when no blast is active):
- **Retinal Flash / Nuclear Double-Flash:** Screen-space warm-white overexposure scaled by distance, view angle, and raycasted LOS to detonation.
- **Shockwave Refraction Ring:** Brief radial distortion ripple sweeping across the screen when the shockwave hits the camera.
- **Concussion Blur & Desaturation:** Multi-tap radial blur + subtle double-vision offset + contrast wash decaying smoothly with concussion recovery.
- **Acoustic Engine:**
  - Client-side speed-of-sound delay ($t = d / c$) before triggering the sharp crack/boom + low-frequency rolling rumble + camera shake.
  - `SoundEngine` mixin smoothly ducks/muffles all non-blast world audio during deafness while playing a smoothly fading tinnitus ring.

---

## 6. Implementation Milestones

| Milestone | Scope | Verification |
|---|---|---|
| **M0 — Physics Core & Calibration** | `:core` `BlastSpec`, `BlastProfile`, Hopkinson–Cranz + Kingery–Bulmash curves, Bowen P-I trauma model, synthetic `VoxelWorldView`, adaptive 3D DDA crater solver, coarse 3D wavefront overpressure/gas solver. | JUnit 5 suite: prints & asserts full 0.5 kg → 500t radius tables, bunker shielding tests, corner-diffraction glass tests, soil vs. stone crater depth tests. |
| **M1 — Server Engine & `/blast` Command** | `:fabric` `SubChunkSnapshotCache`, off-thread executor, budgeted bulk section carving, O(1) `maybeHas()` glass/pottery shattering, entity `BlastExposure` delivery, `/blast <preset> [energy]` + test wand. | Live Fabric 26.3 test world + TPS profiling from bomblet up to 500t nuke. |
| **M2 — Iris-Native World VFX** | Single-packet multiplayer sync, toroidal convection plume/mushroom cloud, fireball core, sky illumination dome, Wilson shockwave shell, terrain-tinted dust surge, optional `IrisApi` pipeline bridge. | Visual verification in both Vanilla 26.3 and Iris + Complementary Reimagined. |
| **M3 — Sensory Trauma, Post-FX & Audio** | RenderPearl post-pass (flash, double-flash, shockwave distortion, concussion blur), speed-of-sound delayed boom/rumble, `SoundEngine` muffling & tinnitus ringing, camera shake. | Gameplay feel tuning: bomblet at 20 m vs. 500 kg missile behind concrete wall vs. open field. |
| **M4 — Special Payloads** | Napalm simultaneous flash-fire, White Phosphorus slow-falling smoke streamers, heavy-than-air sinking toxic gas clouds, tactical nuclear double-flash & fallout haze. | Live test scenarios for every payload family. |
| **M5 — Ordnance Integration** | Wire `minecraft-military` (`ImpactEffects` & warheads) to call `OverpressureEngine.detonate(...)`, replacing vanilla `level.explode()` and the legacy `BlastEffects.shatterWindows()`. | Full cruise missile, drone, MLRS, cluster, bunker-buster, napalm, chemical, and ballistic strike tests. |
