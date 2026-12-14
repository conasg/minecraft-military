# Conasg Three-Mod Ecosystem — Master Architecture & Phased Roadmap

> Persistent cross-mod planning specification for **Overpressure**, **Modern Engineering (`flexcables`)**, and **Modern Warfare (`ordnance`)** on **Minecraft 26.3 / Fabric / Java 25**.

---

## 1. Three-Mod Architecture & Ownership Boundaries

| Mod | Repo | Mod ID | Responsibility |
|---|---|---|---|
| **Overpressure** | `../overpressure` | `overpressure` | Standalone physics engine: blasts, shockwaves, thermal flash, smoke/chemical plumes, EMP pulses, 3D raycast radiation field & decay, handheld 3D Geiger Counter, basic Hazmat & Iodine, snow-layer blast debris & radioactive fallout ash. |
| **Modern Engineering** | `../flexible-cables` | `flexcables` | All civilian & industrial engineering: physical catenary cables (`64 m`), short-range invisible indoor Wiring Tool (`~14–16 m`), Pole & Substation Transformers, Coal/Solar/Battery power, **Multiblock SMR Nuclear Reactor**, ores (`Lead`, `Uranium`), alloys (`Steel`, `Lead`, plates), **Crusher / Mixer / Induction Smelter / Gas Centrifuge (Pass 1 → LEU)**, **Reinforced Concrete**, **Lockable Blast Doors**, **Electric / Emergency / Flood Lighting & Switches**, **Short/Long/Satellite Antennas**, **PTZ Security & Outpost Cameras + Quad-Split Monitors**. |
| **Modern Warfare (Ordnance)** | `../minecraft-military` | `ordnance` | Purely military systems consuming `flexcables` + `overpressure`: Cruise / Ballistic / MIRV missiles, FPV & OWA Drones, Assembly Bench, **Gas Centrifuge Pass 2 (`LEU → HEU + DU`)**, **Fissile Core / 5 Nuclear Warheads**, **DU Bunker Busters**, Radars, SAM / ABM / CIWS / HEL Laser / EM Jammer, **Air-Defence Searchlight Turret**, Military Camo CBRN Suit, **Air Defence / Strike / UAV Monitors** with **Monochrome + Thermal (FLIR) UAV Downlinks** via Radio/SATCOM antennas. |

---

## 2. Locked Design Specifications

### A. Dual-Use Uranium Fuel Cycle (`UF₆ → LEU → HEU`)
One unified **Gas Centrifuge** block in `flexcables` (with reloadable/API recipe registration like `IndustrialRecipes`):
1. **Civilian Reactor Track (`flexcables`):**
   - `Uranium Ore` (`35 µSv/h`, Granite + deep seam, Badlands/Mountain hotspots, Fortune-immune)
   - → **Crusher** (`1 Ore → 2 Crushed Uranium`)
   - → **Mixer (+ Water)** (`2 Crushed → 1 Yellowcake Powder`)
   - → **Induction Smelter** (`1 Yellowcake → 1 UF₆ Canister`)
   - → **Gas Centrifuge — Pass 1** (`UF₆ → Low-Enriched Uranium (LEU)` + trace DU, ~2–3 min)
   - → **LEU Fuel Rods** powering the **Multiblock SMR Nuclear Reactor**.
2. **Weapons-Grade Proliferation Track (`ordnance` registers Pass 2 into `flexcables` Centrifuge):**
   - Feed **`4× LEU`** back into the **same Gas Centrifuge** for the **30-minute** weapons-grade cycle (`40 E/t`, emits `650 µSv/h` active radiation while spinning!)
   - → `1× Enriched Uranium (HEU) Dust` + `3× Depleted Uranium (DU) Dust`
   - → **Induction Smelter** → `HEU Ingot` → **`Fissile Core`** & **5 Nuclear Warheads**
   - → **`Depleted Uranium (DU)`** → **`DU Bunker Buster`** (punches through Reinforced Concrete!) + `Lead/DU Shielding Plates` + AP CIWS ammo.

### B. City Power Grid, Transformers & Concealed Indoor Wiring
- **Physical Catenary Cables (`flexcables:cable`, up to `64 m`):** Long runs, power-station-to-city transmission poles, exposed industrial ceilings, antenna masts, `ConduitGland` wall penetrations.
- **Aesthetic Grid Hubs (`flexcables`):**
  - **Pole-Mounted Distribution Transformer:** Cylindrical drum with top HV bushings; acts as a rugged multi-tap pole hub.
  - **Substation Transformer:** Bulky finned steel radiator transformer for city power stations & district substations; acts as a high-clearance hub.
- **Short-Range Invisible Wiring Tool (`~14–16 m` per hop, daisy-chainable):**
  - Writes directly into `flexcables`'s existing `CircuitGraph` / `PowerGridRouter` with a `CONCEALED` visual flag (zero split-brain with `BreakerPanel`s or physical cables!).
  - Hidden during normal play; holding the Wiring Tool or Cable Tester reveals crisp color-coded x-ray links (Power / Data / Lighting-Switch / Door-Control).
- **Power-Required Screen Blackout:** All monitors, consoles, and camera screens require steady FE; losing power blacks them out (`NO POWER` dark state, distinct from EMP static/glitch).

### C. Hardened Bunkers & Tamper-Proof Blast Doors (`flexcables`)
- **Reinforced Concrete:** Full shape set (full block, slab, stairs, wall) — **Obsidian mining hardness (`50.0f`)**, very high Overpressure blast resistance, and strong radiation attenuation.
- **Blast Doors (`1×2` Personnel + `3×3` Heavy Vault/Hangar):**
  - Built-in **Keypad on BOTH sides** (4–6 digit PIN; right-click to open/enter PIN).
  - **Works during power outages** (self-contained mechanical/internal backup — never soft-locks defenders during raids).
  - **Tamper-Proof Remote Switch Pairing:** While the door is **UNLOCKED (open)**, wiring any Wall Switch/control panel to it authorizes that switch. While **LOCKED (closed + PIN set)**, wiring attempts are rejected (`DOOR LOCKED — UNLOCK TO WIRE`) and raw vanilla Redstone is ignored. Breaking an authorized switch revokes its link.

### D. Electric Lighting, Emergency Red Lights, Switches & Searchlights
- **Indoor Lighting (`flexcables`):** Ceiling Panel Light, Industrial Bulb, **Room Light Switches** (daisy-chain to toggle whole rooms, `0 E/t` when off).
- **Emergency Red Lighting (`flexcables`):** Senses grid power — stays **OFF** while grid power is active; auto-ignites **dim red lighting** (light level ~6–7 + emissive red fixture) the instant grid power dies (outage, cut cable, or EMP!).
- **Manual Aimable Floodlight (`flexcables`):** Player-aimed pitch/yaw directional beam (long-range raycast invisible light blocks + soft volumetric cone).
- **Air-Defence Searchlight Turret (`ordnance`):** Heavy, slower-slewing radar-slaved skyward spotlight locking onto incoming night-time drones/missiles with an **Iris-safe multi-shell Fresnel volumetric beam** + target illumination.

### E. Antennas, Satellite Uplink (SATCOM) & Cameras
- **3 Antenna Tiers (`flexcables` `RadioPropagation`):**
  1. `SHORT` Antenna: **`150 m`** (`4 E/t`, direct terrain LOS).
  2. `LONG` Mast: **`850 m`** (`16 E/t`, elevated horizon LOS).
  3. **`SATELLITE` Uplink Dish (New):** **Unlimited range** (`48–64 E/t`, expensive), **strict 100% unobstructed sky clearance overhead**, and **~70% jam-resistant**.
- **UAV Comms Modules (`ordnance` Assembly Bench):** Choose **Radio Link** (cheap, bounded by Short/Long antenna range) OR **SATCOM Uplink Module** (expensive, unlimited range with ground Satellite Dish, harder to jam).
- **PTZ Security Cameras & Quad-Split Monitors (`flexcables`):** Rotating camera head + red LED; pan/tilt/zoom (`1×/2×/4×`); Iris-safe staggered offscreen renders (`10–15 FPS`) supporting single & `2×2` quad-split views.
- **Forward Outpost Cameras (`flexcables`):** Long-range EO/IR mast + Radio or Satellite dish + Solar/Battery. Physically **capturable/hijackable** by enemy patrols who find the pylon!
- **Live UAV Monochrome + Thermal (FLIR) Downlinks (`ordnance`):** Rendered onto UAV Operations Monitors & FPV view — cool dark terrain, white-hot entities, missiles, running generators/reactors/centrifuges, fire, and fresh craters.

### F. Bulky Multiblock Small Modular Reactor (SMR) & Snow-Layer Fallout
- **SMR (`flexcables`, `5×5×5` to `7×7×7` modular PWR):**
  - Containment Shell + Reinforced Viewing Glass (Cherenkov glow), interior Fuel Columns (`LEU Fuel Rods`) + Moderator/Coolant channels, top Control Rod Drives (`0–100%` + SCRAM), Coolant Loop, Power Tap (`400–1,600 E/t`), and Control Terminal LCD/GUI.
  - **Closed-Loop Coolant (Zero Babysitting):** Commission water coolant once to `100%` — circulates indefinitely with zero maintenance while intact; only spent fuel rods need swapping every few real-life hours (yielding Spent Fuel for Waste Barrels).
  - **Failure Physics (Overpressure):** Damage to cooling loop / containment while hot, or deliberate `> 85%` Overdrive without SCRAM → LOCA **Steam Pressure Blowout** (cracks roof, vents radioactive steam plume — realistic physics, no nuclear mushroom cloud!) or **Core Breach** (extreme local radiation + scattered radioactive fallout).
- **Snow-Layer Debris & Radioactive Fallout Ash (`overpressure`, Phase 5):**
  - `overpressure:blast_debris_layer` (1–8 layers grey rubble/ash around conventional HE/Bunker Buster craters).
  - `overpressure:fallout_ash_layer` (1–8 layers radioactive fallout around Nuclear Blasts & SMR Breaches). Even **1 thin downwind layer starts dangerous** (`~650–900 µSv/h`, scaling up to `3,500+ µSv/h` near ground zero).
  - **Decay Consistency Rule:** `fallout_ash_layer` has **no hardcoded static item-drop radiation** — its hazard comes strictly from Overpressure's live decaying `RadiationField`. Shoveling it while still hot (`>= 100 µSv/h`) drops **`overpressure:contaminated_rubble`** (for Nuclear Waste Barrels); shoveling it after it has naturally decayed (`< 100 µSv/h`) drops **inert non-radioactive ash/debris (`0 µSv/h`)**!

---

## 3. Multi-Session Phased Execution Plan

### Phase 1 — Foundation, Mod Consolidation & Power Discipline *(1 Session)*
- **Repo:** `flexcables` + `ordnance`
- Move shared ores (`Lead`, `Uranium`), alloys (`Steel`, `Lead`, plates), non-warfare industrial recipes, **Gas Centrifuge (Pass 1: `UF₆ → LEU`)**, **Lead-Lined Chest**, and **Nuclear Waste Barrel** into `flexcables`.
- Link `ordnance` against `flexcables` (retire duplicate Crusher / Mixer / Smelter / Coal Generator in `ordnance`, register **Centrifuge Pass 2: `LEU → HEU + DU`** from `ordnance`).
- Add **Short-Range Invisible Wiring Tool** (`~14–16 m` daisy-chainable, writing `CONCEALED` links into `flexcables`'s `CircuitGraph` / `PowerGridRouter`, with color-coded x-ray overlay).
- Add aesthetic **Pole Transformer** and **Substation Transformer** hubs in `flexcables`.
- Enforce **Power-Required Screen Blackout** on all monitors & consoles in both mods.
- Add **`DU Bunker Buster`** warhead in `ordnance` (using `Depleted Uranium` byproduct).

### Phase 2 — Bunkers, Lockable Blast Doors & Lighting Suite *(1 Session)*
- **Repo:** `flexcables` (+ Overpressure blast/rad shielding registration)
- **Reinforced Concrete** (block, slab, stairs, wall — Obsidian hardness, Overpressure blast + radiation shielding).
- **`1×2` & `3×3` Lockable Blast Doors** with dual-side built-in PIN Keypad, outage-proof operation, and unlocked-only remote Switch authorization.
- **Electric Panel Light**, **Industrial Bulb**, **Room Light Switches**, and **Auto-On Red Emergency Lights**.

### Phase 3 — Antenna Range Overhaul & Satellite Uplink (SATCOM) *(1 Session)*
- **Repo:** `flexcables` + `ordnance`
- Set defined ranges on `SHORT` (`150 m`) and `LONG` (`850 m`) antennas in `flexcables` `RadioPropagation`.
- Add **`SATELLITE` Uplink Dish** (`flexcables`: sky-clearance requirement, `48–64 E/t`, unlimited range, ~70% jam resistance).
- Add **Radio vs. SATCOM** UAV comms modules in `ordnance` Assembly Bench and enforce real antenna range, terrain LOS, and jamming on UAVs & Drone Controllers.

### Phase 4 — PTZ Cameras, Outpost Masts & Thermal FLIR Downlinks *(Dedicated Session)*
- **Repo:** `flexcables` + `ordnance`
- Iris-safe staggered offscreen camera rendering (`TextureTarget`, 10–15 FPS).
- **PTZ Security Cameras** + **Quad-Split Monitor Views** (`flexcables`).
- **Forward Outpost Cameras** (EO/IR mast + Radio/SATCOM + Solar/Battery, physically capturable/hijackable by enemies).
- **Live Monochrome + Thermal (FLIR) UAV Downlinks** on `ordnance` UAV Operations Monitors + FPV Thermal mode.

### Phase 5 — Multiblock Small Nuclear Reactor (SMR) & Snow-Layer Fallout *(Dedicated Session)*
- **Repo:** `flexcables` + `overpressure`
- Full `5×5×5`–`7×7×7` modular **SMR** with closed-loop coolant, `LEU Fuel Rods`, Control Rod Drives + SCRAM, Control Terminal LCD/GUI, and Overpressure LOCA steam blowout / containment breach physics.
- **`overpressure:blast_debris_layer`** & **`overpressure:fallout_ash_layer`** (1–8 snow-style layers, dangerous even at 1 thin hot layer, strictly decay-consistent when shoveled!).

### Phase 6 — Manual Floodlights & Air-Defence Searchlight Turret *(Dedicated Session)*
- **Repo:** `flexcables` + `ordnance`
- **Manual Aimable Floodlight** (`flexcables`) with long-range raycast illumination & volumetric beam cone.
- **Radar-Slaved Air-Defence Searchlight Turret** (`ordnance`) with slower heavy tracking and Iris-safe Fresnel volumetric skyward spotlight beam.
