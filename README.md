# Minecraft Military Ecosystem

A four-mod **Minecraft 26.3 (Fabric / Java 25)** monorepo building physically grounded acoustics, blast physics, industrial infrastructure, and modern guided weapons + layered air defence.

Each module keeps all hard simulation logic in a pure-Java **`:core`** library with **zero `net.minecraft.*` imports** (unit-tested via JUnit 5 without launching the game) and compiles to its own standalone Fabric `.jar`.

> **Status: active development / early alpha.** Core simulation, gameplay systems, volumetric shader-compatible blasts, and in-engine Fabric GameTests are operational; 3D models, Survival progression, and audio continue to expand.

## Modules

| Module | Output JAR | Depends On | Summary |
| :--- | :--- | :--- | :--- |
| **`:acoustics`** | `acoustics-<ver>.jar` | Fabric API | Standalone opt-in long-range (`1,000–3,500+` blocks) speed-of-sound propagation, OpenAL Soft EFX atmospheric absorption, directional terrain slap-back echoes, retarded-time moving-source tracking, and Sound Physics Remastered coexistence. |
| **`:overpressure`** | `overpressure-<ver>.jar` | `acoustics` | Standalone blast, shockwave, volumetric fireball & mushroom cloud (Iris-shader compatible), kinetic cratering, tree defoliation/bark-stripping/felling, EMP, radiation, and decaying fallout engine. |
| **`:modern-engineering`** | `modern_engineering-<ver>.jar` | `overpressure` | Physical power & data cabling, generators, battery banks, wireless radio bridges, multi-block tactical monitors, industrial processing machines, blast doors, and structural blocks. |
| **`:modern-warfare`** | `modern_warfare-<ver>.jar` | `acoustics`, `overpressure`, `modern_engineering` | Guided cruise missiles (Storm Shadow/SCALP-EG) with terrain smoothing & chaff, one-way attack drones, ballistic/MIRV/MaRV missiles with hypersonic reentry plasma trails, FPV drones, radars, SAM/ABM/CIWS/laser air defence, EW jammers, Tactical EUD Tablet & Teams, multi-channel VHF Radio + Field Relays, Assembly Bench, Camo CBRN suit, and modular warheads. |

## Requirements

| Dependency | Version |
| :--- | :--- |
| Minecraft | `26.3` |
| Fabric Loader | `0.20.1+` |
| Fabric API | `0.166.2+26.3+` |
| Java | `25` |

### Optional Mods
The updater below installs these for you, and you can untick any of them. None is required.

| Mod | Version | What it adds |
| :--- | :--- | :--- |
| [Sound Physics Remastered](https://modrinth.com/mod/sound-physics-remastered) | `1.5.5` | Echoes, and sounds muffled by walls. Works alongside `:acoustics`. |
| [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) | `2.6.28` | Talking over the Tactical Radio (`V`). The server needs it too. |
| [Sodium](https://modrinth.com/mod/sodium) | `0.9.2` | Higher frame rate. Required by Iris and Voxy. |
| [Iris Shaders](https://modrinth.com/mod/iris) | `1.11.7` | Shader packs, such as [Complementary Reimagined](https://modrinth.com/shader/complementary-reimagined) `r5.10.1`. |
| [Voxy](https://modrinth.com/mod/voxy) | `0.2.20-beta` | Distant land, with our aircraft, explosions, smoke and craters far beyond the normal view distance. Windows and Linux only. |

**Keep Sodium, Iris and Voxy at exactly these versions.** Voxy refuses Iris `1.12` and newer, and this Voxy refuses Sodium `0.9.4` and newer.

**Talking over the radio:** Simple Voice Chat uses `V` for its own menu. Under **Options → Controls**, move that to another key, and set its Push To Talk to `V`. Holding `V` then talks on the radio, and to players nearby.

### Also Recommended
Install these yourself. These versions have been tried together with all the mods above, on Minecraft `26.3` and Fabric API `0.166.2+26.3`.

| Mod | Version | Where |
| :--- | :--- | :--- |
| [Lithium](https://modrinth.com/mod/lithium) | `0.26.6` | Client and server |
| [C2ME](https://modrinth.com/mod/c2me-fabric) | `0.4.2-alpha.0.134` | Client and server |
| [ScalableLux](https://modrinth.com/mod/scalablelux) | `0.3.0-alpha.0.7` | Client and server |
| [FerriteCore](https://modrinth.com/mod/ferrite-core) | `9.0.0` | Client and server |
| [ImmediatelyFast](https://modrinth.com/mod/immediatelyfast) | `1.17.2` | Client |
| [BadOptimizations](https://modrinth.com/mod/badoptimizations) | `3.0.3` | Client |
| [Entity Culling](https://modrinth.com/mod/entityculling) | `1.12.3` | Client |
| [Sodium Extra](https://modrinth.com/mod/sodium-extra) | `0.9.5` | Client. Newer versions do not accept Sodium `0.9.2`. |

There are also recipes for Create, should you use it. For Minecraft 26.3 on Fabric, only an unofficial port of it exists so far.

## Installing & Auto-Updating (Prism Launcher)

Pre-alpha builds are published on [GitHub Releases](https://github.com/conasg/minecraft-military/releases) and exposed as a Packwiz manifest on GitHub Pages so Prism Launcher instances automatically pull new builds on launch (without touching your other mods or shaders).

1. Create a **Minecraft 26.3 / Fabric 0.20.1+** instance in Prism Launcher (Java 25) and install **Fabric API**.
2. Place [`packwiz-installer-bootstrap.jar`](https://github.com/packwiz/packwiz-installer-bootstrap/releases/latest) in the instance's `.minecraft` folder.
3. Under **Edit Instance → Settings → Custom commands**, set **Pre-launch command** to:
   ```bash
   "$INST_JAVA" -jar packwiz-installer-bootstrap.jar https://conasg.github.io/minecraft-military/pack.toml
   ```

The updater also installs the [optional mods](#optional-mods) above, at versions that work together. Untick any you do not want in its window.

See [docs/RELEASING.md](docs/RELEASING.md) for full release workflow instructions, sharing a pre-configured Prism `.zip`, and dedicated server auto-updating.

## Building & Testing

Requires **JDK 25** (Gradle will auto-provision a toolchain if needed).

```bash
# Run all pure-Java core unit tests (fast, no Minecraft launch)
./gradlew :acoustics:core:test :overpressure:core:test :modern-engineering:core:test :modern-warfare:core:test

# Full build + headless Fabric GameTests for all 4 mods
./gradlew :acoustics:fabric:build :overpressure:fabric:build :modern-engineering:fabric:build :modern-warfare:fabric:build
```

Built mod JARs are written to `<module>/fabric/build/libs/`:
- `acoustics/fabric/build/libs/acoustics-*.jar`
- `overpressure/fabric/build/libs/overpressure-*.jar`
- `modern-engineering/fabric/build/libs/modern_engineering-*.jar`
- `modern-warfare/fabric/build/libs/modern_warfare-*.jar`

## Development

```bash
# Launch dev clients
./gradlew :modern-warfare:fabric:runClient
./gradlew :acoustics:fabric:runClient
```

See [AGENTS.md](AGENTS.md) for architecture rules, Blender procedural asset conventions, dev client test mods, and in-game debug commands.

## Architecture

Every mod is split into two Gradle subprojects:
- **`:<mod>:core`** — pure Java, **zero Minecraft imports**. Guidance, ballistics, MIRV dispersion, acoustic propagation, blast/crater/tree solvers, radar sensing, and cable/power graphs live here and are verified deterministically via JUnit 5.
- **`:<mod>:fabric`** — thin Minecraft `26.3` / Fabric integration layer (entities, blocks, items, networking, OpenGL/Iris rendering, and headless Fabric GameTests).

## License

[MIT](LICENSE) — Copyright (c) 2026 Conasg.

---

*Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.*
