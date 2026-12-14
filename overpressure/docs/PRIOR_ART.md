# Prior-Art Review — Overpressure

**Status:** Research pass complete (2026-12-07). Grounded in real source code cloned into `reference/` (gitignored).

**Licensing Discipline:** Overpressure is licensed **MIT**. Because HBM NTM is **GPLv3** and Alex's Caves / Iris are **LGPL**, **zero code or assets** are copied from those repositories. All algorithms and rendering techniques adopted below are clean-room reimplementations based on textbook physics (Hopkinson–Cranz, Kingery–Bulmash, Bowen P-I, toroidal vortex convection) and public Minecraft / Iris APIs.

---

## 1. Source Catalogue

| Source | MC / Loader | License | Key Files Inspected | Verdict |
|---|---|---|---|---|
| **HBM's Nuclear Tech Mod** (`HbmMods/Hbm-s-Nuclear-Tech-GIT`) | 1.7.10 / Forge | **GPLv3** (clean-room study only) | `ExplosionNukeRayParallelized.java`, `SubChunkSnapshot.java`, `EntityNukeTorex.java`, `RenderTorex.java`, `EntityMist.java` | **Very High (architecture & fluid math).** Best-in-class multithreaded chunk-snapshot DDA raytracer and iconic toroidal-convection mushroom cloud. |
| **Alex's Caves** (`AlexModGuy/AlexsCaves`) | 1.20.1 / Forge | **LGPL** (clean-room study only) | `MushroomCloudParticle.java`, `MushroomCloudModel.java`, `NuclearExplosionSound.java`, `ClientEvents.java` | **Medium (UX & cautionary lessons).** Great audio layering (boom + ringing + rumble + muting); cautionary example of why static box-models and global sky/fog overrides clash with shaders. |
| **Create Big Cannons** (`Cannoneers-of-Create/CreateBigCannons`) | 1.20–1.21 / Multi | **MIT** (code), CC-BY-NC-SA (assets) | `CustomExplosion.java`, `ShellExplosionCloudParticle.java`, `ShrapnelCloudParticle.java` | **Medium.** Clean separation of `blockRadius` vs `entityRadius` and custom damage calculators; vanilla-extended `Explosion` still hits vanilla's 1,352-ray ceiling at large radii. |
| **Iris Shaders** (`IrisShaders/Iris`) | **26.x / RenderPearl + Vulkan/GL** | **LGPL** (public API integration) | `IrisPipelines.java`, `IrisApi.java`, `IrisProgram.java` | **Critical.** Verified Iris's exact 26.3 `RenderPipeline` → `ShaderKey` dispatch table and `IrisApi.assignPipeline(...)` public API! |

---

## 2. Key Technical Findings

### F1 — Multithreaded SubChunk Snapshotting & Bitset Carving (HBM)
* **Evidence:** `reference/hbm-ntm/.../ExplosionNukeRayParallelized.java:160-256, 418-502` and `SubChunkSnapshot.java:44-102`.
* **What works brilliantly:**
  * **Reactive + proactive subchunk snapshotting:** Rather than freezing the server to copy 500 subchunks at detonation, the main server thread captures lightweight `16×16×16` paletted snapshots within a strict `timeBudgetMs` per tick. Worker threads trace Amanatides–Woo 3D DDA rays asynchronously; if a ray enters an unsnapshotted subchunk, it parks itself in a `waitingRoom` queue and pushes that subchunk onto the `highPriorityReactiveQueue`.
  * **Per-chunk bitset destruction map:** Marking destroyed blocks in a `ConcurrentBitSet` uses 512 bytes per `16×16×16` section — allowing million-block nuclear craters with negligible RAM overhead.
  * **Distance-ordered budgeted mutation:** Applying destruction inside a `System.nanoTime() < deadline` loop keeps server TPS steady even during 500t-scale detonations.
* **What Overpressure improves:**
  * HBM calls `notifyBlocksOfNeighborChange` and per-block lighting updates on *every* destroyed block (`ExplosionNukeRayParallelized.java:230-234`). On MC 26.3, bulk section writes + batched chunk/light refresh are an order of magnitude faster.
  * HBM launches a fixed $O(S^2)$ ray count from the origin, wasting rays into bedrock or mountains. Overpressure will use **hierarchical subdividing Fibonacci rays** that only split live rays crossing distance shells.
  * HBM has no overpressure diffraction solver. Overpressure reuses the exact same `SubChunkSnapshot` cache to run a **coarse 3D wavefront BFS** for corner-wrapping overpressure, bunker shielding, fragile-block shattering, and heavy-than-air toxic gas.

### F2 — Toroidal Vortex Convection Mushroom Clouds (HBM Torex)
* **Evidence:** `reference/hbm-ntm/.../EntityNukeTorex.java:77-166, 284-550` and `RenderTorex.java:67-178`.
* **Why it looks alive without heavy shaders:**
  * Instead of a stiff static model (cf. Alex's Caves' `MushroomCloudModel.java`, which looks blocky when scaled up), a mushroom cloud is simulated in a **2D radial-vertical `(r, y)` slice** and revolved around the vertical axis by each cloudlet's azimuth angle.
  * Four distinct layers create immediate visual realism:
    1. **Stem + Toroidal Cap:** Cloudlets spawn near ground level, accelerate upward through a central suction draft, and curl smoothly around a rising, widening vortex torus ring.
    2. **Base Surge / Shock Ring:** Ground-hugging dust cloudlets racing outward along terrain height.
    3. **Secondary Skirt Ring:** Mid-stem shear collar.
    4. **Condensation Collars (Wilson Rings):** Crisp white translucent rings forming momentarily around the stem and cap.
  * **Dynamic core-to-ash coloring:** Each cloudlet's color is computed from its distance to the cooling incandescent core (`heat / dist`), smoothly shifting from blinding white-yellow → molten orange → soot-grey as the cloud rises and cools, with an additive flash flare at the core.
* **What Overpressure improves:**
  * Zero server-side entity required! One compact `BlastDetonatePayload` packet drives a purely client-side deterministic simulation visible out to 1,000+ blocks.
  * Continuous yield scaling: small blasts (1–30 kg) naturally produce tight dust/fireball plumes with no artificial mushroom cap, while high-energy blasts (150 kg → 500t) transition seamlessly into full toroidal mushroom clouds with condensation collars.
  * Terrain-sampled dust tinting (sand, dirt, stone, snow) + soft procedural puff textures + MC 26.3 OIT / Iris shader lighting.

### F3 — Audio Layering, Deafening & Retinal Flash (Alex's Caves)
* **Evidence:** `reference/alexs-caves/.../MushroomCloudParticle.java:58-98`, `NuclearExplosionSound.java:15-45`, `ClientEvents.java:978-1010`.
* **What to adopt (design pattern):**
  * **Layered sound timeline:** Distinct transient impact crack/boom + looping low-frequency rumble + ear-ringing tinnitus track, combined with smoothly ramped muting/attenuation of non-blast world audio (`masterVolumeModifier` ramping in sharply and decaying slowly).
* **What to avoid:**
  * Alex's Caves triggers flash/ringing/muting unconditionally from particle spawn regardless of distance, LOS, or cover, and overrides global biome sky/fog colors — which breaks shaderpacks.
  * Overpressure computes exact **speed-of-sound arrival delay** ($t = d / c$), **LOS-weighted retinal flash**, and **Bowen P-I overpressure exposure** so distance, walls, and bunkers authentically govern concussion, deafness, blur, and ringing.

### F4 — Iris 26.3 RenderPipeline Architecture (Iris Shaders)
* **Evidence:** `reference/iris/common/src/main/java/net/irisshaders/iris/pipeline/IrisPipelines.java:33-161, 268-285, 345-355` and `reference/iris/common/src/api/java/net/irisshaders/iris/api/v0/IrisApi.java:46-143` + `IrisProgram.java:3-25`.
* **Verified facts for Minecraft 26.3 / RenderPearl:**
  * Iris intercepts `com.mojang.renderpearl.api.pipeline.RenderPipeline` instances via a lookup map (`coreShaderMap`) to bind the active shaderpack's gbuffer program.
  * Standard pipelines are mapped out of the box:
    * `RenderPipelines.TRANSLUCENT_PARTICLE` → `ShaderKey.PARTICLES_TRANS` (receives shaderpack sun/moon lighting, shadows, fog)
    * `RenderPipelines.ENTITY_TRANSLUCENT` → `ShaderKey.ENTITIES_TRANSLUCENT` (lit translucent geometry + water reflections)
    * `RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE` → `ShaderKey.ENTITIES_EYES_TRANS` (fullbright emissive — **automatically drives shaderpack HDR bloom!**)
    * `RenderPipelines.LIGHTNING` / `DRAGON_RAYS` → `ShaderKey.LIGHTNING` (additive luminous effects)
    * `RenderPipelines.SUNRISE_SUNSET` / `SKY` → `ShaderKey.SKY_BASIC_COLOR` / `SKY_BASIC`
  * **Custom pipelines work with Iris too!** `IrisApi.getInstance().assignPipeline(customPipeline, IrisProgram.XXX)` (API v0.3+) lets us register custom Overpressure `RenderPipeline`s (e.g., additive no-depth-write sky glow dome, soft cloudlet billboards) via a soft optional Iris bridge (`FabricLoader.isModLoaded("iris")`) with **zero hard dependency on Iris**.
  * **Screen-space post-effects** (retinal flash, shockwave refraction ring, concussion blur) run via a RenderPearl fullscreen pass at the tail of `GameRenderer.renderLevel` — operating on the finished color buffer *after* Iris's `final.fsh`, so they compose cleanly with every shaderpack.

### F5 — Separating Block vs. Entity Blast Radii (Create Big Cannons)
* **Evidence:** `reference/create-big-cannons/.../CustomExplosion.java:36-107`.
* Validates decoupling terrain destruction radius from entity lethality/injury radius, and confirms that extending vanilla `Explosion` is a dead end for large yields — Overpressure owns its simulation outright and emits clean cancellable events for mod interoperability.
