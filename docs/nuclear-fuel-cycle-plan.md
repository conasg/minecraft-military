# Modern Warfare — Nuclear Fuel Cycle & Enrichment Facility Plan

> Persistent design spec for returning after Overpressure integration (M5).

## 1. Endgame Philosophy
- A nuclear weapon is a true **endgame strategic weapon** that requires rare prospecting, secret industrial infrastructure, heavy time/power investment, and operational security (an unshielded facility or wooden storage chest leaks trace radiation that enemy recon can sniff out with Overpressure's handheld Geiger Counter).
- All blast/crater/EMP/plume/radiation simulation is delegated to **Overpressure** via its public APIs (`OverpressureEngine`, `OverpressureRadiation`, `OverpressureEvents`, `OverpressureQueries`).

---

## 2. Uranium Ore Worldgen (Modded-Terrain Compatible)
**Goal:** Predictable real-world geological clues without ever spawning `0` veins or `1,000,000` veins under terrain-overhaul mods (Terralith, Tectonic, Regions Unexplored, Biomes O' Plenty, etc.).

### Spawn Rules
- **Terrain-Mod Compatibility Strategy:**
  - Never depend solely on a single vanilla-only block or hardcoded vanilla biome IDs that modded terrain might replace.
  - **Primary host targets (datapack block tag `#ordnance:uranium_ore_replaceables`):**
    - `minecraft:granite` (preferred primary host)
    - Fallback / deep basement: `#minecraft:deepslate_ore_replaceables` + `minecraft:tuff` around the stone/deepslate transition seam (`Y = -24` to `Y = +16`), ensuring even worlds with modded geology always generate a reliable baseline!
  - **Biome weighting (using Fabric/Forge biome tags + vanilla fallbacks, NOT fragile exact IDs only):**
    - **Baseline Overworld (`#c:is_overworld` / Overworld):** Sparse, small veins (3–5 blocks, ~1–2 placement attempts/chunk, biased toward granite pockets & `Y = -24..+24`).
    - **Strategic Hotspots (~3× richer, 4–7 blocks, up to `Y = +52`):**
      - Badlands / Mesa biomes (`#minecraft:is_badlands`, `#c:is_badlands`, `#c:is_desert` roll-front sandstone/terracotta deposits).
      - Granite/alpine mountain biomes (`#minecraft:is_mountain`, `#c:is_mountain`, Stony Peaks, Jagged Peaks, Windswept Hills).
- **Drop & Fortune Behavior:**
  - **Immune to Fortune** (always drops `1` Uranium Ore / Raw Uranium block, like Ancient Debris) so Fortune III never breaks the fuel-cycle math.
- **Radiation Signature:**
  - Registered via `OverpressureRadiation.registerInherentBlock(URANIUM_ORE, 35.0f)` (`35 µSv/h` — completely harmless, well below the `500 µSv/h` damage threshold, yet cleanly detectable on Overpressure's handheld Geiger Counter through up to **4 blocks of solid rock**!).

---

## 3. Industrial Enrichment Chain & Tunable Ratios
All recipes and machine timings should be **reloadable / config-tunable** so we can easily double ore requirements if Uranium feels too easy to gather in playtesting.

### Pipeline (Default Baseline — ~64 Uranium Ore per Fissile Core)
1. **Uranium Ore** (`35 µSv/h` block/item)
   - *Mined with Iron/Diamond+ pickaxe (no Fortune bonus).*
2. **Crusher** → **Crushed Uranium Ore** (`1 Ore → 2 Crushed Ore`, `~60 µSv/h` item)
3. **Mixer** (+ Water) → **Yellowcake Powder** (`2 Crushed Ore → 1 Yellowcake Powder`, `~140 µSv/h` item)
4. **Smelter / Furnace** (+ Empty Steel/Pressurized Canister) → **Uranium Gas Canister (UF₆)** (`1 Yellowcake → 1 UF₆ Canister`, `~320 µSv/h` item)
5. **Gas Centrifuge** *(Expensive endgame machine + painful runtime!)*
   - **Crafting cost:** Deliberately expensive (high-grade steel/alloys, precision rotors/motors, electronic control circuits, heavy energy input) so building a large cascade of centrifuges is itself a major base-building investment.
   - **Processing speed:** **Painfully slow — target ~30 minutes per full enrichment cycle** (e.g. `4 UF₆ Canisters` → `1 Enriched Uranium Dust` + `3 Depleted Uranium Dust`, or tuned per-canister at ~7.5 min each so a single centrifuge takes **~30 minutes per Enriched Dust**, encouraging players to build multi-centrifuge cascades in secret bunkers!).
   - **Active radiation signature:** While running, a Gas Centrifuge emits moderate radiation (`~450–900 µSv/h` inherent/active) — manageable with CBRN gear, and detectable by enemy scouts if the facility isn't walled in behind solid blocks!
   - **Byproduct — Depleted Uranium Dust:** Useful secondary reward for **Depleted Uranium AP autocannon/tank penetrators** and/or **radiation shielding plates** (for crafting Lead/DU-lined storage!).
6. **Smelter** → **Enriched Uranium Ingot** (`4 Enriched Dust → 1 Enriched Uranium Ingot`, **`~2,400 µSv/h` — DANGEROUS in inventory & unshielded wooden chests!** Requires CBRN suit / Iodine / `#overpressure:radiation_shielded_containers`).
7. **Fissile Core** (`4 Enriched Uranium Ingots` + Iron Warhead Shell → `1 Fissile Core`, **`~4,500 µSv/h` unshielded** or attenuated once sealed in the final Warhead assembly).
8. **Nuclear Warhead** → Loaded onto a missile (standard / airburst / EMP / salted / neutron variants calling `OverpressureEngine.detonate(...)` with `BlastProfile.TACTICAL_NUCLEAR`).

### Baseline Calibration Summary (Tunable)
- `1 Fissile Core` = `4 Enriched Ingots` = `16 Enriched Dust` = `64 UF₆ Canisters` = **`64 Uranium Ore`** (~12–16 veins) + **`48 Depleted Uranium Dust`**.
- **Single Centrifuge Time:** ~30 minutes per Enriched Dust (so 1 centrifuge = ~8 hours for a core; an expensive 8-centrifuge secret cascade = ~1 hour of continuous power + defense!). *(Exact tick duration tunable in config.)*
- *Note from playtest planning:* If Uranium turns out too easy to gather, double the requirement to `128 Uranium Ore` per Fissile Core.

---

## 4. Countermeasures & Storage (Modern Warfare Side)
- **Lead-Lined Chest & Nuclear Waste Barrel:** Added to Overpressure's `#overpressure:radiation_shielded_containers` block tag → blocks 100% of interior radiation from Enriched Uranium, Fissile Cores, and Overpressure's `Contaminated Rubble`.
- **Military Camo CBRN Armor Set:** Added to Overpressure's `#overpressure:radiation_protective` item tag → provides the same 21%/piece (84% full suit) radiation & gas protection as Overpressure's basic yellow hazmat set, styled in military camo.
