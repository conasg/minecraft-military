# Modern Warfare (Ordnance) — Crafting, Materials & Tech-Tree Plan

> Persistent spec paired with `docs/nuclear-fuel-cycle-plan.md`. Covers base ores/alloys, shared Create-style sub-assemblies, standalone + Create-compatible machines, and complete Survival recipes for every Ordnance block, tool, and weapon.

---

## 1. Compatibility Principles
1. **Standalone First:** Ordnance ships its own **Crusher**, **Mixer**, and **Gas Centrifuge** blocks plus **Generator**, **Cables**, and **Wire Tool** — zero hard dependency on Create.
2. **Seamless Create Compatibility:**
   - **Energy:** All powered machines (`Crusher`, `Mixer`, `Gas Centrifuge`, `Radar`, `Generator`, etc.) use `teamreborn:energy` v5.0.0 — directly interoperable with *Create: Crafts & Additions* alternators/accumulators out of the box.
   - **Tag Unification:** All base resources use standard Fabric common tags (`#c:ingots/steel`, `#c:ingots/lead`, `#c:raw_materials/lead`, `#c:ores/lead`, `#c:ores/uranium`, `#c:dusts/...`) so modded alloys/ingots cross-craft seamlessly.
   - **Optional Create Datapack Recipes:** Shipped under `fabric:load_conditions` (`"condition": "fabric:all_mods_loaded", "values": ["create"]`) so Create's Crushing Wheels, Mechanical Mixer, and Mechanical Press can automate Steel, Solid Propellant, Lead Plates, Crushed Uranium, and Yellowcake whenever Create is installed.

---

## 2. New Ores & Worldgen (Terrain-Mod Safe)

### Lead Ore (`ordnance:lead_ore` + `ordnance:deepslate_lead_ore`)
- **Real-world geology:** Galena ($\text{PbS}$) forms primarily in shallow-to-mid-depth sedimentary basins (Mississippi Valley–Type deposits) and hydrothermal veins alongside iron/copper.
- **Worldgen:** Replaces `#minecraft:stone_ore_replaceables` and `#minecraft:deepslate_ore_replaceables` across `#c:is_overworld` (`Y = -32` to `Y = +56`, triangular peak around `Y = -8` to `+28`; ~7 attempts/chunk, vein size 5–8 — roughly between Iron and Gold in commonness). Slight extra boost in Dripstone Caves / Stony Shores.
- **Drop:** `ordnance:raw_lead` (**Fortune-compatible** like Iron/Copper/Gold) → smelts into `ordnance:lead_ingot`.

### Uranium Ore (`ordnance:uranium_ore` + `ordnance:deepslate_uranium_ore`)
- Full spec in `docs/nuclear-fuel-cycle-plan.md`: Granite + deep Stone/Deepslate seam baseline, 3× richer in Badlands & Alpine/Granite Peaks, **immune to Fortune**, registered at `35 µSv/h` in Overpressure for Geiger Counter prospecting.

---

## 3. Shared Component Pyramid (~15 Reusable Parts)

### Tier 1 — Base Materials & Alloys
| Item | ID | Standalone Acquisition | Create Shortcut (Optional) |
|---|---|---|---|
| **Steel Ingot** | `ordnance:steel_ingot` | Blast Furnace: `Iron Ingot` → `Steel Compound` (`Iron + 2 Coal`) → `Steel Ingot` | Mechanical Mixer (Heated): `Iron + Coal` |
| **Lead Ingot** | `ordnance:lead_ingot` | Smelt `Raw Lead` | Crushing Wheels → Wash/Smelt |
| **Solid Propellant** | `ordnance:solid_propellant` | Mixer (or crafting): `Gunpowder + Charcoal + Sugar/Blaze Powder` | Mechanical Mixer |
| **Steel Plate** | `ordnance:steel_plate` | Crafting (`2 Steel Ingots` + Hammer / `3 Steel` → `2 Plates`) or Crusher/Press | Mechanical Press (`1 Steel Ingot → 1 Plate`) |
| **Lead Shielding Plate** | `ordnance:lead_plate` | `2 Lead Ingots + 1 Steel Ingot` → `2 Lead Plates` | Mechanical Press + Mixing |

### Tier 2 — Shared Mechanical & Electronic Sub-Assemblies
| Component | ID | Recipe | Used In |
|---|---|---|---|
| **Airframe / Steel Casing** | `ordnance:steel_casing` | `4 Steel Plates` + `Iron` frame | Launchers, Missiles, Drones, Turrets, Crusher, Mixer, Gas Centrifuge |
| **Circuit Board (Avionics)** | `ordnance:circuit_board` | `Copper Ingots + Redstone + Quartz + Gold Nugget` | Radars, Consoles, Monitors, Jammers, Drones, Geiger Counter, Transponder, Optical Assembly |
| **Guidance Computer** | `ordnance:guidance_computer` | `2 Circuit Boards + Diamond + Redstone + Gold` | Cruise/Ballistic Missiles, SAMs, ABMs, ECCM/MaRV Modules, Radars |
| **Rocket Motor** | `ordnance:rocket_motor` | `Steel Plates + Solid Propellant + Copper Nozzle` | Cruise Missiles, Ballistic Boosters, MLRS Rockets, SAMs, ABMs |
| **Servo Actuator** | `ordnance:servo_actuator` | `Steel Ingot + Copper + Redstone + Iron` | Radars, CIWS, HEL Laser Turret, Drone Arms, Launchers |
| **Optical Assembly** | `ordnance:optical_assembly` | **`Circuit Board`** `+ Tinted Glass + Amethyst/Diamond + Gold` | HEL Laser Turret, Target Designator, Surveillance/FPV Drones |
| **High-Speed Rotor** | `ordnance:high_speed_rotor` | `Steel Ingots + Copper Coil + Servo Actuator` | **Gas Centrifuge**, CIWS Rotary Cannon, Drones, Crusher |
| **Pressurized Canister** | `ordnance:pressurized_canister` | `Steel Plates + Copper Valve` | **UF₆ Uranium Gas Canister**, Chemical Warheads, Napalm, Smoke |
| **Warhead Shell** | `ordnance:warhead_shell` | `Steel Plates + Iron Cone` | All Missile Warheads (HE, Airburst, Bunker Buster, Cluster, Chemical, Napalm, Nuclear) |
| **CBRN Treated Fabric** | `ordnance:cbrn_fabric` | `Leather/Wool + Charcoal + Lead Nugget/Plate` | Camo CBRN Suit, Basic Hazmat Suit |

---

## 4. Complete Device, Tool & Weapon Recipe Matrix

### A. Tools, Power & Networking (Nothing Left Uncraftable!)
- **Wiring Tool (`ordnance:wire`)**: `2 Copper Ingots + 1 Circuit Board + 1 Steel Ingot + Redstone`
- **Power/Data Cable (`ordnance:cable`, ×6)**: `Copper Ingots + Black Wool/Dried Kelp + Redstone`
- **Junction Hub (`ordnance:hub`)**: `Steel Casing + Circuit Board + 4 Cables`
- **Coal Generator (`ordnance:generator`)**: `Steel Casing + Furnace + Copper Coils + High-Speed Rotor + Redstone`
- **Target Designator (`ordnance:target_designator`)**: `Optical Assembly + Circuit Board + Steel Ingot + Battery/Redstone`
- **Drone Controller (`ordnance:drone_controller`)**: `2 Circuit Boards + Optical Assembly + Copper Antenna + Steel Ingots`
- **IFF Transponder (`ordnance:iff_transponder`)**: `Circuit Board + Gold + Redstone + Copper`
- **Assembly Bench (`ordnance:assembly_bench`)**: `Steel Casing + Crafting Table + Servo Actuator + Circuit Board`
- **Air-Raid Siren (`ordnance:siren`)**: `Steel Casing + High-Speed Rotor + Note Block + Redstone`

### B. Industrial Processing & Shielded Storage (New Blocks)
- **Crusher (`ordnance:crusher`)**: `Steel Casing + 2 High-Speed Rotors + Pistons/Iron Blocks + Circuit Board` *(uses FE)*
- **Industrial Mixer (`ordnance:mixer`)**: `Steel Casing + High-Speed Rotor + Cauldron/Bucket + Copper Pipes + Circuit Board` *(uses FE + Water)*
- **Gas Centrifuge (`ordnance:gas_centrifuge`)** *(deliberately expensive endgame machine!)*: `Steel Casing + 2 High-Speed Rotors + 2 Guidance Computers + 2 Lead Plates + Diamond/Netherite Bearings + Pressurized Canister` *(high FE draw, ~30 min enrichment cycle)*
- **Lead-Lined Chest (`ordnance:lead_chest`)**: `Chest surrounded by 8 Lead Shielding Plates` *(tagged `#overpressure:radiation_shielded_containers`)*
- **Nuclear Waste Barrel (`ordnance:waste_barrel`)**: `Barrel + 4 Lead Shielding Plates + 2 Steel Plates` *(tagged `#overpressure:radiation_shielded_containers`)*

### C. Sensors, Command & Air Defence
- **Air Defence Console (`ordnance:console`)**: `Steel Casing + 2 Circuit Boards + Glass Pane + Redstone`
- **Air Defence Monitor (`ordnance:panel`)**: `Steel Plates + Circuit Board + Tinted Glass + Glowstone/Redstone`
- **Strike Monitor (`ordnance:strike_monitor`)**: `Panel + Guidance Computer`
- **UAV Monitor (`ordnance:uav_monitor`)**: `Panel + Optical Assembly`
- **Short-Range Radar (`ordnance:radar`)**: `Steel Casing + Servo Actuator + Circuit Board + Copper Dish`
- **Medium-Range Radar (`ordnance:radar_medium`)**: `Short Radar + Guidance Computer + Servo Actuator + Copper Blocks`
- **Phased-Array Radar (`ordnance:radar_array`)**: `Medium Radar + 2 Guidance Computers + 4 Quartz Blocks + Steel Plates`
- **SAM Battery (`ordnance:battery`)**: `Steel Casing + 2 Servo Actuators + Guidance Computer + Steel Plates`
- **ABM Battery (`ordnance:abm_battery`)**: `SAM Battery + 2 Guidance Computers + Heavy Steel Casing`
- **CIWS Rotary Turret (`ordnance:ciws`)**: `Steel Casing + High-Speed Rotor + 2 Servo Actuators + Guidance Computer + Copper`
- **HEL Laser Turret (`ordnance:laser_turret`)**: `Steel Casing + 2 Optical Assemblies + Servo Actuator + Guidance Computer + Redstone Block`
- **EW Jammer (`ordnance:jammer`)**: `Steel Casing + 2 Guidance Computers + Copper Coils + Amethyst/Quartz`

### D. Launchers, Munitions, Drones & Warheads
- **Cruise Missile Launcher (`ordnance:launcher`)**: `Steel Casing + Servo Actuator + Circuit Board + Steel Plates`
- **Ballistic Missile Launcher (`ordnance:ballistic_launcher`)**: `2 Steel Casings + 2 Servo Actuators + Guidance Computer + Heavy Steel`
- *(MLRS & Artillery Rockets intentionally deferred to a later project phase.)*
- **FPV Drones (`surveillance` / `strike` / `bomber`)**: `Steel/Aluminum Frame + High-Speed Rotor + Circuit Board + Optical Assembly` (+ explosive/bomblet payload)
- **OWA Loitering Drone (`ordnance:owa_drone`)**: `Airframe + Rocket Motor + Guidance Computer + Optical Assembly`
- **Cruise Missile (`ordnance:cruise_missile`)**: `Airframe + Rocket Motor + Guidance Computer`
- **Ballistic Missile (`ordnance:ballistic_missile`)**: `Heavy Airframe + 2 Rocket Motors + Guidance Computer`
- **MIRV Bus (`ordnance:mirv_ballistic_missile`)**: `Ballistic Missile + 2 Guidance Computers + 3 Warhead Mounts`
- **Rockets & Ammo (`interceptor_rocket`, `abm_rocket`, `artillery_rocket`, `ciws_ammo`, `bomblet`)**: `Rocket Motor / Steel + Solid Propellant / Copper / Lead`
- **Warheads (`he`, `he_medium`, `he_heavy`, `airburst`, `bunker_buster`, `cluster`, `napalm`, `blister`, `nerve`, `nuclear_*`)**: `Warhead Shell` + payload (`Solid Propellant`, `Pressurized Canister`, `Steel Penetrator`, or `Fissile Core + Lead Shielding Plates`)
- **Upgrade Modules (`mod_chaff`, `mod_eccm`, `mod_marv`, `mod_stealth`)**: Built from `Circuit Board` / `Guidance Computer` / `Servo Actuator` / `Coal-Carbon` coatings.

### E. Overpressure Radiological Gear Recipes (Cross-Mod)
- **Geiger Counter (`overpressure:geiger_counter`)**: `Circuit Board + Copper Tube + Glass + Gold/Yellow Dye + Redstone`
- **Potassium Iodide Tablets (`overpressure:iodine_tablets`)**: `Dried Kelp + Sugar + Paper`
- **Camo CBRN Armor (`ordnance:cbrn_*`)** & **Basic Hazmat (`overpressure:cbrn_*`)**: `CBRN Treated Fabric` (+ Glass visor on helmet), tagged `#overpressure:radiation_protective`.

---

## 5. Suggested Implementation Phases
1. **Phase A — Materials, Ores & Shared Components:** Add `Lead Ore`, `Uranium Ore` (worldgen + `OverpressureRadiation` registration), `Steel`, `Lead`, `Solid Propellant`, and the ~10 shared sub-assembly items + custom 16×16 textures + tags.
2. **Phase B — Full Recipe Overhaul (+ Optional Create Recipes):** Update all existing Ordnance recipes, fill every missing device recipe (`radar`, `panel`, `launcher`, `battery`, `mlrs`, `artillery_rocket`, `wire`, etc.), and add optional Create datapack recipes.
3. **Phase C — Industrial Machines, Shielded Storage & Nuclear Fuel Cycle:** Add `Crusher`, `Mixer`, `Gas Centrifuge` (30-min enrichment cycle + FE power + active radiation), `Lead-Lined Chest`, `Nuclear Waste Barrel`, `Camo CBRN Suit`, `Fissile Core`, and `Nuclear Warheads` (standard / airburst / EMP / salted / neutron) wired into Ordnance's launchers & Assembly Bench!
