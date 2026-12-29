# AGENTS.md — Minecraft Military Ecosystem

Working guide for agents and developers on this repository.

## Stack & Project Layout
- **Minecraft:** `26.3` · **Fabric Loader:** `0.20.1` · **Fabric API:** `0.166.2+26.3` · **Java:** `25`
- **3D Modeling:** Blender `5.2.1 LTS`
- **Multi-project Gradle workspace (`settings.gradle.kts`):**
  - `:acoustics` (`:core` + `:fabric`) — standalone opt-in long-range (`1,000–3,500+` blocks) speed-of-sound propagation, OpenAL Soft EFX atmospheric absorption, directional terrain slap-back reflections, retarded-time moving-source tracking, and SPR-aware coexistence (`acoustics.jar`).
  - `:overpressure` (`:core` + `:fabric`) — standalone blast, shockwave, volumetric plume, kinetic impact, tree damage/felling, EMP, radiation, and decaying fallout engine (Iris-shader compatible; `overpressure.jar`).
  - `:modern-engineering` (`:core` + `:fabric`) — power/data cables, concealed wiring tool, generators/battery banks, industrial machines (Crusher, Mixer, Induction Smelter, Fuel Refinery, Gas Centrifuge), Lead/Uranium ores, wireless links & SATCOM dish, PIN-locked blast doors, reinforced concrete, lighting, monitors, and structural blocks (e.g. Blender OBJ `steel_truss`; `modern_engineering.jar`).
  - `:modern-warfare` (`:core` + `:fabric`) — guided cruise missiles (Storm Shadow/SCALP-EG), OWA attack drones (Shahed-136), ballistic/MIRV/MaRV missiles, FPV drones, radars, SAM/ABM/CIWS/laser air defence, EW jammers, security cameras + CCTV monitors, solar-powered radio field cameras, Tactical EUD Tablet, Teams, multi-channel VHF Radio + Field Relays (optional Simple Voice Chat), Assembly Bench, Camo CBRN gear, and modular warheads (`modern_warfare.jar`).

## Cardinal Architecture Rule
All hard simulation logic (guidance, physics, blast scaling, ribbon geometry, sensing, interception, acoustic propagation, energy/cable graphs) lives in each module's pure-Java **`:core`** project with **zero `net.minecraft.*` imports**, unit-tested via JUnit 5 without launching the game. The `:fabric` modules are thin Minecraft integration layers.

## Common Commands
- **All core unit tests:**
  ```bash
  ./gradlew :acoustics:core:test :overpressure:core:test :modern-engineering:core:test :modern-warfare:core:test --offline
  ```
- **Full build + in-engine Fabric GameTests for all 4 mods:**
  ```bash
  ./gradlew :acoustics:fabric:build :overpressure:fabric:build :modern-engineering:fabric:build :modern-warfare:fabric:build --offline
  ```
- **Launch dev clients:**
  ```bash
  ./gradlew :modern-warfare:fabric:runClient --offline
  ./gradlew :acoustics:fabric:runClient --offline
  ```
- **In-game commands (`modern_warfare`, `overpressure` & `acoustics`):**
  - `/modern_warfare inspect <owa|cruise|ballistic|sam|abm|artillery> [pitch]` — spawn stationary airframe in front of you (`F3+B` for hitbox).
  - `/modern_warfare fire [cruise|owa] [<from>] <target> [inert|marker|he|cluster|napalm|thermobaric|bunker_buster|nuke|nuke_airburst] [chaff]` — point-to-point test sortie (omitted warhead defaults to `inert`, which still detonates the airframe's fuel load).
  - `/modern_warfare fire [ballistic|mirv] [<from>] <target> [warhead] [marv]` (or `mirv ... <warhead> <count> [marv]`) — test ballistic, MIRV, or evasive MaRV reentry trajectories (including pure-kinetic `inert` slam).
  - `/modern_warfare vehicle <utility_truck|lars|himars|bradley|leopard|pzh|gepard|apache|gripen|rib|vbat|tb2>` — park a vehicle in front of you (hit it in creative mode to remove it).
  - `/modern_warfare radar` / `/modern_warfare reload` — inspect active radar tracks or reload `config/modern_warfare.json`.
  - `/modern_engineering reload` — reload `config/modern_engineering.json`.
  - `/mw team <info|list|create|invite|accept|decline|leave|kick|promote|demote>` — player-accessible team management (also available in the EUD Tablet's **TEAM** tab).
  - `/r <message>` — transmit digital SMS over your equipped Tactical Radio's active channel.
  - `/blast <preset|custom|info|kit|smoke|gas|tear_gas|radiation|reload> ...` — Overpressure blast presets, non-explosive plumes, CBRN test kit, radiation debug/inspection tools, and `config/overpressure.json` reload.
  - `/acoustics emit <pos> [energyMJ]` / `/acoustics reload` — emit an energetic acoustic impulse at any coordinates (including `1,000+` blocks away in unloaded chunks) with zero chunk loading, or reload `config/acoustics.json`.
  - `/acoustics debug [on|off|rays|clear]` — toggle the live acoustics telemetry HUD (in-flight wavefront ETAs, arrived direct/slap-back voices, EFX LP cutoffs, reflector count, SPR coexistence status) and optional 3D terrain reflector & echo bounce rays.
- **Default Keybinds (`modern_warfare`):**
  - `Tab` — Tactical Workspace (EUD Tablet / VHF Radio; requires equipped item in dedicated Tablet / Comms inventory slot)
  - `V` — Radio Push-To-Talk (when Tactical Radio is equipped in Comms slot)
  - In a vehicle, `VehicleKeys` gives each seat its own set of keys, and the game's own keys on the same buttons do nothing meanwhile. All can be changed under Options > Controls. `K` shows the whole list. `/vehicle_hints on|off|reset` is for the short hints that come up by themselves.
  - Any vehicle: `F` get out (only where it stands still on the ground), `Z` change seat (from the wheel to the gunner's seat first, `VehicleSpec.seatAfter`), `H` lights (driver), `B` your own window, `G` jacks, crane or ramp, `N` smoke grenades. Sneaking does not get anybody out.
  - Driving: `W` `A` `S` `D`, `Space` handbrake.
  - Turret: `R` change shells or missiles, `C` thermal view, left click fires, `Space` the machine gun beside it, `G` the Gepard's radar. Right click opens and closes the sight, the wheel zooms. In a loader's seat, holding left click loads faster. The commander has the same sight and holds left click to take the gun. In a rocket launcher's gunner's seat `W` `A` `S` `D` aim and `Space` fires.
  - Helicopter: `W` `S` ahead and back, `A` `D` turn, `Q` `E` slide, `Space` climbs, `Left Shift` sinks. There is no way out in the air.
  - Plane: it flies where you look. `W` `S` throttle (all the way back is the airbrakes), `A` `D` roll or steer on the ground, `Space` wheel brakes, `G` the wheels, `B` the radar, hold `Left Alt` to look around without steering. `Left Shift` + `X` ejects.
  - An aircraft's weapons, from either seat: look to aim, left click fires, `R` changes weapon, right click opens the camera in the nose (wheel zooms, `C` thermal), `N` throws out decoys.
  - Falling with a parachute on: `Space` opens it, then `W` `A` `S` `D` steer.
  - With a gun in hand: right click aims, left click fires, `R` reloads, `B` changes between single shots and automatic, `U` looks the gun over. The wheel zooms a scope, or sets the distance on a launcher.
  - `X` / `C` / `R` — FPV Drone: Leave / Toggle Belly Camera / Land, then motors off or on. Left click fires a strike drone's charge or drops a bomber's payload.

## Dev Client Test Mods & Shaders (Gitignored)
Client-only mods live in `modern-warfare/fabric/run/mods/` and shaderpacks in `modern-warfare/fabric/run/shaderpacks/` (both are gitignored via `run/`).
Headless GameTests (`:modern-warfare:fabric:runGameTest`) run in an isolated `modern-warfare/fabric/build/run/gameTest` directory (`clearRunDirectory = true`), so client-only mods in `run/mods/` never interfere with CI/GameTests.

Keep these installed in `modern-warfare/fabric/run/` when visually or acoustically testing in-client:

| Mod / Pack | Exact Fabric `26.3` File | Install Path | Purpose | Source |
| :--- | :--- | :--- | :--- | :--- |
| **Sound Physics Remastered** | `sound-physics-remastered-fabric-1.5.5+26.3.jar` | `modern-warfare/fabric/run/mods/` | Raytraced reverb, canyon/building echoes, wall/hill low-pass occlusion, and realistic inverse-distance attenuation (pairs with Acoustics & Overpressure) | [Modrinth](https://modrinth.com/mod/sound-physics-remastered) |
| **Sodium** | `sodium-fabric-0.9.3+mc26.3.jar` | `modern-warfare/fabric/run/mods/` | Required renderer dependency for Iris `1.12.3+26.3` (must match `0.9.3` for Iris `1.12.3`) | [Modrinth](https://modrinth.com/mod/sodium) |
| **Iris Shaders** | `iris-fabric-1.12.3+26.3.jar` | `modern-warfare/fabric/run/mods/` | Shader pipeline for verifying emissive light color/bloom, water reflections, and Overpressure's Iris-native fireball/mushroom-cloud passes | [Modrinth](https://modrinth.com/mod/iris) |
| **Complementary Reimagined** | `ComplementaryReimagined_r5.10.1.zip` | `modern-warfare/fabric/run/shaderpacks/` | Reference shaderpack for verifying dynamic lighting, emissive color, HDR bloom, and volumetric explosions/mushroom clouds (enable under Video Settings -> Shader Packs) | [Modrinth](https://modrinth.com/shader/complementary-reimagined) |

## Blender Model Pipeline Conventions
- **Style:** Midpoint between realistic silhouette and Minecraft — faceted low-poly flat-shaded geometry, crisp `128×128` nearest-neighbor pixel-art textures, ~80% real-world scale with an easy `RENDER_SCALE` / `SCALE` knob.
- **Materials & Normals:** Always set `mat.use_backface_culling = True` in Blender scripts, NEVER run `bmesh.ops.recalc_face_normals` on disconnected quads, author `sRGB` `Image.pixels` directly in sRGB `[0..1]`, and run an automated OBJ face-winding audit after export.
- **Shared toolkit:** New models build on `modern-warfare/blender/mesh_kit.py` (outward-wound shapes, texture painting, OBJ export, previews). `build_rockets.py`, `build_turrets.py` and `build_siren.py` show the pattern; add `-- preview` to also render them.
- **Turrets:** A turret is three meshes (`_base`, `_mount`, `_head`) drawn by `TurretMeshes`. The head tilts about the block entity's aim point (`APERTURE_OFFSET`, `MUZZLE_OFFSET`), so keep `PIVOT` in the script equal to it.
- **OBJ entity models:** Every face is sent to the graphics card anew each frame, so `ObjEntityMesh.render` leaves out faces that look away, lie behind the camera or are smaller than a dot on the screen. `submit` does that for things in the world, with the camera at the pose's origin. In a menu `GuiEntityRendererMixin` makes it draw every face; look at the Vehicle Bay's preview after changing it. Faces are sorted by size. Detail inside a cab is cheap from afar and costs most from its seats. To see what a model costs, time all vehicles in a row at 1920x1080 against the version before, with and without shaders, one game at a time, vsync off.
- **OBJ block models:** Put the mesh beside a model JSON of the same name in `models/block/`. `ObjModelLoadingPlugin.register(modId)` swaps it in.
- **Scripts & Source Control:** Procedural scripts live under `<module>/blender/build_*.py` and are the source of truth; exported `.obj` and `.png` assets go straight into `src/main/resources/assets/<modid>/`. Generated `.blend`, `.blend1`, and preview renders are gitignored (Blender binaries embed local filesystem paths).

## Acoustic Design Notes
- Vanilla Minecraft has no speed-of-sound delay and uses linear OpenAL rolloff (`1 - dist / (16 * volume)`).
- `:acoustics` provides opt-in long-range speed-of-sound propagation, OpenAL Soft EFX atmospheric absorption, directional terrain slap-back echoes, and SPR coexistence without loading chunks.
- Overpressure (`BlastPhysics.shockwaveRadiusBlocks` / `shockwaveArrivalTicks`) and Modern Warfare (`BlastEffects.impactSound`) share one exact analytic shockwave front (`343 blocks/s` far-field, supersonic near the fireball).
- All explosion sounds play at their **true world origin (`spec.origin()`)** on `SoundSource.BLOCKS` (except high-altitude EMP on `WEATHER`) so Sound Physics Remastered computes accurate occlusion and reflections from the real crater/detonation site.

## Explosion Damage
- A blast breaks blocks three ways: the crater (`BlastProfile` coupling), fragile blocks met by the shock wave, and `StructuralCollapse` (`:core`), which brings down walls and roofs. Each `VoxelMaterial` has a `collapseKPa`; `BlockMaterialMapper` says which blocks get which material.
- What has no solid shape (ladders, rails, heads, cameras, open doors) is a `FIXTURE` or the like, never air, or no explosion could remove it. Block tags `metal_lattice` (bars) and `thin_metal` (wire) are for what a blast goes through. Tell earth by `isSoil`: the game's own tag `dirt` leaves out grass.
- TNT blocks that a blast reaches go off (`BlastTerrainMutator.cookOff`) if the game rule allows it.
- `natural` materials (stone, soil) only collapse where they are thin with air on both sides, so hills stay and caves keep their roofs. Built stone uses `MASONRY`.
- Large craters in soil must not mean open bunkers: `CraterRaytracer` makes blocks of `BUNKER_RESISTANCE` and up cost more for warheads that dig well.
- `StructuralCollapseTest` holds the balance on a village house: a cruise missile levels it, and TNT opens a hole.

## Explosion Smoke
- Clouds must stop at solid things only. `LevelRendererMixin` keeps the depth from before glass, water, particles and puffs are drawn (`BlastPostEffect.keepSolidDepth`; camera feeds do the same in `drawScene`). Use `distanceAt` for clouds and `DepthSampler` for everything else.
- A cloud's shadow is worked out from how much smoke the sunlight crosses, with the same `cloudDensity` that draws the cloud. If a cloud thins or fades in a new way, tell `analyticPlumeGroundShadow`.
- Glow, ripple and other effects around a blast must fade out, never stop at a test such as `t > 1.0`: players fly through that spot and see a line across the screen. A ripple only shows against a pattern, so test it in front of stripes.
- `blast.fsh` is compiled three times by `BlastPostEffect`: the clouds go into a small picture (`SMOKE_PASS`, and `HEAT` for thermal), then the full-size pass lays it over the scene. Anything that marches through a volume belongs in the small one.
- Its cost is steps times pixels. Skipping texture reads inside a step gains almost nothing, because pixels are worked on in groups. After changing a cloud, time it at 1920x1080 against the version before, with one game running and vsync off.

## Night Vision & Thermal Devices
- A device is a `VisionProfile` (`:modern-warfare:core`): one `Sensor` (intensifier, fused, fused + outline, white-hot, black-hot) viewed on one `Display` (eyepiece, screen, analogue radio link). Any pairing works.
- To add a device (scope, camera), register a `ClientVision.Source` in `ModernWarfareClient` that returns its profile while the player looks through it, or null. The first registered source that answers wins. The helmet goggles (`EnvgState.vision`) and FPV drone (`FpvController.vision`) are the examples.
- `ThermalPostEffect`, the lightmap boost, and the shaders read only the active profile. Keep checks for particular devices out of them.

## Drone Pilots
- While flying, a player carries the `piloting` attachment set by `FpvSessions`. Everyone nearby sees them in goggles with a controller (`FpvPilotLayer`), and `LevelExtractorMixin` lets the pilot see their own body from the drone.

## Drone Flight Rules
- `ImpactFuze` and `LandingAssist` (`:core`) decide when a strike drone explodes and when it is landing. The charge is safe within 10 blocks of its pilot; beyond that any hard hit, touching someone, or the trigger sets it off. Straight-down descents are slowed near the ground; any forward or sideways stick turns that off.
- A drone nobody controls (pilot left, signal lost or jammed) lands itself and switches off: `loseLink`. Only `cutPower` (dead battery, EMP, shot down, kill switch) makes it fall.
- `HullContact` keeps drones out of vehicles: it asks `HullShape.sweep` (`:core`) about the whole path of a tick, so a fast drone cannot pass through. A drone can land and ride on a vehicle.
- `DroneCombatController.collide` handles two drones meeting: both feel the hit, so both charges go off. A drone also takes damage from explosions (`BlastReceiver`), and a loaded one goes off with it.
- `isResting` means on something solid and nearly still. `onGround` alone is false for a drone hovering at ground level.
- Sound stays with the player's body while flying (`PilotEars`). Sound code should take the listener from `getSoundManager().getListenerTransform()`, not the camera.

## Launches & Interception
- Tube weapons launch cold: a gas charge throws them up, they slow, then the motor lights (`ColdEject`, `BallisticConfig.coastTime`). `isMotorBurning()` tells the client when. Anything that aims an interceptor must use `ColdLaunch.solve`, which allows for that delay; plain `InterceptSolver` aims too late.
- Batteries never plan to meet a threat closer than `minimumRange()` (60 blocks AA, 90 ABM); that is the job of the CIWS and laser. `InterceptorFuze` keeps the warhead safe near the tube and self-destructs a rocket whose target is gone.
- The anti-air rocket (`InterceptorProfiles.ANTI_AIR`) burns for 3.5 s, then coasts, slows and loses turning power. `EvasionTest` holds the balance: flying straight is fatal, a hard turn at the right moment often works, and distance favours the pilot. Change its numbers only with that test in view.
- Chaff protects anything near the cloud: a missile calls `ChaffDecoyManager.deployBurst`, an aircraft `throwFlare` for each cloud of its `DecoySalvo`.
- `WeaponPriority` (`:core`) decides whether a battery leaves a threat to the guns and lasers (`GunCover`, `SamTargeting`). Drones and creatures go to them if they will come into reach; big threats get a missile. The operator changes it with WPN CHOICE on the monitor, or picks a site by hand. Tell a new small threat apart in `GunCover.isSmall`.
- Tests about who fires at what need a batch (`test_environment`) of their own, or they see each other's targets. Never use `silenceForeignRadars` in a shared batch.
- A block that launches upwards extends `LaunchTubeBlock`; its block entity is a `LaunchTube` and must ask `TubeDoors` before every launch, and again each tick while the answer is WAIT. `LaunchGate` (`:core`) holds the timing. `TubeDoors` opens any trapdoor or `SiloHatchBlock` up to 48 blocks above; blocks slid by pistons are the player's job, driven by a comparator beside the tube.
- `LauncherBlockEntity.fireAt` returns null while the doors open. Pass a callback to hear when the missile leaves.
- Every cold launch rises straight until `clearOfTube()` (4 blocks above the tube, or above the top of its shaft). `Flight.attitude()` is where the nose points; near the tube that is not the direction of flight, so effects should use `CruiseMissileEntity.nose()`. `LaunchAttitude` (`:core`) keeps the swing smooth.
- The cruise missile's wings and tail are separate meshes that open with `unfolded()`. Their hinge is `WING_HINGE` in `build_cruise_missile.py` and `HINGE_*` in `CruiseMissileRenderer`; keep them equal.
- Attack drones launch from a Drone Launch Rail (`DroneRailBlock`), not a tube. `RailLaunch` (`:core`) is the engine run-up and the booster's straight push; `GentleTurn` then eases the drone onto its course. `OwaDroneModel` draws it both on the rail and in flight, and `DroneRailBlockEntity.mount()` is where it sits, so keep `FOOT` in `build_drone_rail.py` in step with it.
- The heightmap only counts blocks in the `blocks_motion_no_leaves` tag. Add every new solid block to it, or missiles and rain pass through; `EcosystemInvariantsTest` checks.
- `LevelTerrainSampler` sees through open trapdoors, which the heightmap calls solid. A cruise missile or interceptor climbs straight up until it is out of its shaft (`FlightController.shaftTop`, `SiloLaunchTest`).
- Tube models, the round that shows in each bore, their block states and the hatch all come from `blender/build_launch_tubes.py`.
- `FlightRoute` (`:core`) takes a cruise missile or attack drone round by the corners drawn on a Strike Monitor or, for a plane, on the tablet's FIRE page (`StrikeRouteDraft` is the drawing for both, on a `Chart`). It only tells the guidance where to head; the map draws the same `SmoothLine`. Rockets and ballistic missiles ignore it. `FlightRouteTest` flies whole routes. Its corners and how far along it is are saved with the flight.
- The Strike Monitor draws a ring of `FlakAim.REACH` round every hostile mark of the category SAM. A Recon Drone marks a vehicle with a radar on its turret as `MOBILE_AIR_DEFENCE`.
- The siren's sound is a client loop (`SirenSound`) made by `blender/build_siren_sound.py`; it follows the block's `LIT` state.
- GameTest arenas are smaller than that range, so call `setInterceptorTerrainForTesting`, which also removes the minimum. Use `spawnHoverTarget` when counting rockets: a fast missile that close can be missed, and the replacement shot is correct.
- `SmokePuffs` draws all launch, trail and wreckage smoke. It dims itself under a shader pack, where bright smoke would glow, and draws dark puffs on an ordinary layer there, because a glow cannot darken.

## Hand Grenades
- `docs/INFANTRY.md` says what each grenade does. `core/grenade` holds the rules: `GrenadeKind` the fuses, `Throw` how they fly and bounce, `Dazzle` what a flashbang does. `mc/grenade` has the item, the entity and `GrenadeEffects`. `SmokeGrenadeEntity` is still what a vehicle's tubes fire.
- A frag grenade's splinters are Overpressure's `BlastProfile.HAND_GRENADE`; `HandGrenadeTest` holds how far they kill.
- Only the two nearest clouds can be drawn, so small canisters go through `OverpressureEngine.releaseOrJoin`, which feeds a cloud of the same kind close by.
- `FlashbangStun` keeps creatures still through `isImmobile`. `Hearing` dulls every sound but its own ringing. Ordinary explosions never do that, on purpose.
- Models, icons and sounds come from `blender/build_grenades.py`.

## Guns People Carry
- `core/gun` holds the rules: `GunKind` a gun's numbers, `Trigger` and `RateLimit` how often it fires, `Recoil` how it throws the eye, `ReloadStep` what is heard of a reload. A gun whose shots do not come on whole ticks `soundsAsOne()`: `MachineGunSound` plays its burst as a loop, as single sounds would limp. `GunTest` holds the balance.
- The player's own game pulls the trigger (`GunHands`) and shows the shot at once; `GunHandling` on the server checks it, counts the rounds and sends the bullet off with `Shells.fireByHand`. A bullet starts at the eye, while its flash and streak start at the barrel.
- Aiming is using the item, so doors and chests come first. `GunView` draws the gun and both hands in first person; its sight numbers (`Hold`) and the hinges in `GunMeshes` must match `build_rifle.py` and `build_machine_gun.py`. The hands' picture is not where the camera is, so meshes there go through `ObjEntityMesh.submitWhole`.
- `GunRest` finds out whether a gun lies on a block, for both sides of the game. `Support` (`:core`) says how much of the kick and the straying that leaves.
- `GunMotion` (`:core`) holds, for each gun, the movements of a reload, of drawing and of looking a gun over, as `Track`s of a few poses. Hand and gun must be in place when `ReloadStep` is heard; `GunMotionTest` checks. `GunSway` is what steps and landings do to it.
- `GunScope` is the view through a scope. Its marks come from `GunKind.holdOver`, so they stay true if a round changes; `GunTest` checks. `Breath` (`:core`) is how it wanders. It turns the player's own eye, like recoil, so the bullet goes where the cross is. `LevelExtractorMixin` keeps far creatures drawn while anything zooms.
- `GunStance` poses somebody with a gun as others see them. Fire and aim raise the gun, and the front arm is worked out from where the gun points, so never set its angles by hand. The attachment `gun_reload` tells other games of a reload.
- The sounds of the guns, and of the machine gun beside a vehicle's cannon, are cut by `build_gun_sounds.py` from recordings in `blender/samples/guns`, which are CC0 (see `SOURCE.md` there). The mod they come from, Just Enough Guns, is GPL: take only ideas from its code, models and animations, never the files or their numbers. Write down the source and licence of any recording you add.
- Other people's guns and those on the ground are drawn by the item model type `modern_warfare:gun` (`GunMeshes`). The picture in the inventory is drawn from the model by `picture` in `build_rifle.py`.
- A new gun needs a `GunKind`, a `GunMotion`, a `Hold` in `GunView`, a `ShellKind` that `isHandheld()` if its round is new, its rounds in `GunItem.ammunition`, and its model, magazine and texture named after its id.

- The Anti-Tank Launcher is a gun too: a `GunKind` that `isThrownAway()`. Its rocket is a `ShellKind` that `blasts()` and is `armed()` only after some way. `BackBlast` (`:core`) says what comes out behind and `BlastRoom` finds what is there, for both sides of the game. Its `_magazine` mesh is the covers over the ends of a loaded tube. Build the next shoulder weapons on this.
- The Javelin is a `GunKind` that `locksOn()`. Its sight is the gun and stays; its tube is both the `_magazine` mesh and the item `javelin_tube`. `GunCamera` is the view through it. The server decides everything: `GunSeeker` keeps each player's `SeekerLock` (`:core`) and tells their game how it stands, and the player's game only asks to fire. What `B` chooses is kept in `GUN_AUTOMATIC`; read it with a default of true, as `isAutomatic` is always false here. `JavelinTest` holds the balance. `SightMarks` draws the marks round a target, for this and for aircraft.
- A launcher's tube comes over the shoulder, never from below, where it would pass through the launcher or the right arm. `GunMotion.carried` says where a magazine or tube is on its way, for `GunView` and for `GunTubeLayer`, which shows it to others; `GunMotionTest` checks the path. The sight of a launcher must be far enough from its tube, or the tube is cut open right before the eye.
- `build_gun_sounds.py` writes every gun sound anew, and the files differ slightly each time. Commit only those you meant to change.
- A mock player in a GameTest cannot be hurt until `player.connection.handleAcceptPlayerLoad` is called.

## Drone Jammer
- `core/jammer` holds the rules: `JammerBeam` how strongly it is felt where, `LinkStrain` how a link gives way and recovers. `JammerTest` holds the balance. `mc/jammer/DroneJamming` finds out who is in whose beam. Whatever has a radio link asks its `interference`; add new kinds of drone to `hasLink`, `resistance` and `giveWay`.
- To its owner's hands it is a `GunKind` that `jams()`: its `round()` is null, its magazine is a battery and `GUN_ROUNDS` the charge, on loose batteries too. The attachment `jammer_on` tells other games that it is on, for `JammerSound`, `JammerLampLayer` and `GunStance`.
- It finds nothing and locks on to nothing. It only disturbs what it is pointed at.

## Mortar
- `core/mortar` holds the rules: `MortarArc` how a round flies for each distance on the sight, `MortarLay` the two wheels and how the first rounds shake them, `Landing` what the spotter calls, `Spotter` who can see it. `MortarTest` holds the balance. `mc/mortar` has the entity and `Spotters`, `client/mortar` the sight and what it shows.
- It is an entity, not a vehicle, and has no `FireControl`. The tablet's page goes to `MortarEntity.answer`, which only picks a target. Nothing on it may turn by itself.
- Its round is a `BallisticMissileEntity` with no motor, like the howitzer's shell; both are `isClientShell()`. `RocketTracks` tells the mortar where it came down.
- The server runs the wheels and decides who is at the sight. The player's game sends its keys (`MortarPayloads.Crank`) and draws the view from the eyepiece.
- Sizes in `build_mortar.py` must match `MortarArc` and `MortarRenderer`.

## Mines & Charges
- `core/charge` holds the rules: `ChargeKind` their sizes (must match `build_charges.py`), `Tread` which wheel or track rolls over a mine, `Burial` how deep it sits, `BallFan` whom a Claymore hits. All of them are one `ChargeEntity` (`mc/charge`), and `ChargeEffects` is what they do.
- What they do to a vehicle is `VehicleDamage.mine` and `breach`. As with a missile's jet, the blast then adds nothing on armour. `ChargeTest` holds the balance.
- The explosion is Overpressure's `BlastProfile.BARE_CHARGE`, which has no splinters.
- C4 on a vehicle remembers its place in the vehicle's space (`VehicleEntity.touch`) and follows it.

## Obstacles
- `core/obstacle` holds the numbers: `BarbedWire` which tyre bursts and how much it slows, `TankTrap` how big a trap is. `mc/obstacle` has the blocks, `VehicleEntity.wire` what a vehicle does to wire. Models and icons come from `blender/build_obstacles.py`.
- A trap is a whole block wide and 4 high to anything that drives (`VehicleGround`, block tag `vehicle_stops`), because a hull only feels blocks at points up to 0.8 apart and creeps up over an edge just above its nose. `ObstacleTest` drives every land vehicle at a row of them.
- `Ramming` (`mc/vehicle`) is what a heavy vehicle breaks through, and `Barrier` (`:core`) what that costs it. The driver's game passes through a block before the server hears of it, so each side remembers: which blocks it is through, and how fast it came. Block tags `tank_crushes` and `tank_smashes` decide; sort new blocks into them. Test changes from the driver's seat, not only in GameTests.

## Vehicles
- Read `docs/VEHICLES.md` before any vehicle work: it holds the agreed requirements, the design and the order of work. Update it when something is decided.
- A vehicle is a `VehicleSpec` in `Vehicles` (`:core`). Vehicle space is +Z forward, +X left, origin on the ground. Its numbers must match the model script (`build_utility_truck.py`).
- `VehicleBody` (`:core`) is all the physics. Wheels rise in a smooth S before a ledge (`WheelSupport`); `restWheels` then draws them hanging down to the real ground, so the body seems to ride on its springs. To shove a vehicle call `VehicleEntity.push`, never `setDeltaMovement`.
- The driver's own game runs the physics and reports to the server (`VehiclePayloads.Drive`). With nobody driving, the server runs it and lets the vehicle sleep once still. The game's own movement packets are ignored, and `getControllingPassenger` stays null on purpose: otherwise the game sends its own and rejects climbing.
- `Glide` (`:core`) smooths the reports of a vehicle somebody else drives. A game that starts seeing a vehicle is told its whole movement at once (`startSeenByPlayer`), as whoever sits down in it goes on from there. `SeatKeeper` gives players their seat back after they drop out of the game.
- Vehicles push each other in `VehicleBody.tick(…, others)`. Each game moves only its own vehicle and works out its own half of the crash, so both halves must agree: `VehicleNeighbours` passes on the other's speed from a tick ago, and `Encounters` (`:core`) remembers a shove until news of it arrives. Test changes with the delayed cases in `VehicleBodyTest`.
- The entity's box is only the upright box around the turned hull. Use `HullShape` to ask whether something really touches it.
- `VehicleDamage` (`:core`) holds every damage rule; a vehicle's `PartSpec` boxes must match its model. In `VehicleEntity`, change damage only through `hurt(...)`, which also plays sounds, tells players and makes the wreck. `crash` finds impacts by comparing speed a tick apart, so anything that moves a vehicle by itself must set `joltPause`.
- Overpressure reaches vehicles through `BlastReceiver` (`mc/api`). Implement it on any other entity that is not alive but should feel explosions.
- `VehicleCargo` holds the boxes on a vehicle; `CargoSpec` (`:core`) says where they go and which seat each one takes. The block tag `vehicle_cargo` decides what can be loaded. Entities that carry radioactive things implement Overpressure's `RadiationSource`.
- The truck's paint is four flat views projected onto the model (`views` in `build_utility_truck.py`). Panels made with `Hide` get it; other parts use ordinary texture regions.
- What a vehicle costs to build is a `Blueprint` (`:core`); add one there and it appears at the Vehicle Bay Controller. `BuildZone` and `BuildJob` (`:core`) hold the rules, `VehicleBayBlockEntity` checks the world. `VehicleMeshes` loads a vehicle's meshes by its id and draws it whole or half built.
- Fuel is whole litres of diesel, not a Minecraft fluid. `Diesel` (`modern-engineering:core`) holds the amounts, `JerrycanItem` moves them, and `FuelTank` (`modern-warfare:core`) is a vehicle's tank. Ask `VehicleEntity.isRunning()` whether an engine is on, not `damage().power()`, which ignores an empty tank.
- Both generators share `GeneratorBlock` and `GeneratorBlockEntity`; a new one only says what it burns. Models and the jerrycan icon come from `modern-engineering/blender/build_diesel.py`.
- The big dashboard dials have moving needles (`VehicleMeshes.submitDials`), whose centres must match the dials painted by `build_utility_truck.py`.
- A rocket launcher on a vehicle is a `LauncherSpec` (`:core`), whose numbers must match `build_lars.py`. `RocketLauncher` holds its motors, jacks, tubes and firing order; `FireMission` works out the aim and each rocket's scatter; `VehicleLauncher` joins them to the world. The tablet's FIRE page (`TabletFireApp`) only asks and shows: `FirePayloads.answer` does the work on the server. `RocketTracks` tells the crew where rockets land.
- A launcher with a `CraneSpec` (`:core`) takes whole pods instead of single rockets. `PodKind` is what a pod holds, `PodCrane` moves the beams and hook, `VehicleLauncher.workCrane` finds pods and free ground, and `RocketPodEntity` is a pod on the ground, always along a block axis. The numbers must match `build_himars.py`. Their rockets steer (`BallisticConfig.steering`, `BallisticMissile.steer`): `solveBurn` picks how long the motor burns, so the launcher always points at the same steep angle. Any look-ahead that steps through a flight must go back to where the path crosses the ground, or it guesses blocks too far.
- A tracked vehicle has a `TrackSpec` (`:core`), and its `WheelSpec`s are the road wheels, left and right in turn. `VehicleBody.swing` turns it, and `TrackPath` works out where every link lies; `loop` in `build_bradley.py` is a copy of that for previews and the wreck. The numbers must match the script. `RampSpec` is a door that folds down; seats whose exit is behind its hinge use it.
- In a closed vehicle the crew look out through holes in the lining. The armour outside is only drawn from its outer side, so anything with a back, such as a box, must be kept clear of those views.
- A new vehicle needs its `VehicleSpec`, an entity type of the same id, its engine loops (`ModernWarfareSounds.ENGINES`), a renderer, a `Blueprint`, and its dashboard in `VehicleMeshes.Controls`. `vehicle_kit.py` holds what the vehicle model scripts share. A tracked vehicle's end wheels are `<id>_roller_front` and `<id>_roller_rear`, whichever of them drives.
- An engine's sound is an `EngineVoice` (`:core`) and six loops named `<recordings>_engine_…` (vehicles with the same engine share them): three speeds, each on and off the pedal. `EngineRunner` (`:core`) works the gears. The user tunes engines by ear in `modern-warfare/blender/engine_tuner.html` (open it in a browser). Put the copied settings in `blender/engines/<recordings>.json`, run `build_truck_sounds.py`, and copy the driving ones into the `EngineVoice`; a test compares them. The page and the script hold the same recipe and must give the same wave, so change both together.
- The recipe follows measurements of a real diesel V8: low notes repeat every turn of the engine, notes above 2.5 kHz never do, and nothing up there is a separate tap. Bursts of hiss at each bang sound like a raspberry. The recording is for non-commercial use, so never add any of it to the project.
- To run only some GameTests while working: `JAVA_TOOL_OPTIONS="-Dfabric-api.gametest.filter=modern_warfare:vehicle_*"`.
- `Fittings` (`:core`) holds a vehicle's lamps, windows and smoke tubes. `SeatPicker` decides which seat somebody is looking at. `VehicleEntity.work` does what the keys ask, on the server.
- A shutter's mesh is `<vehicle>_shutter_<window id>`. Ordinary windows are glass that winds down.
- A turret is a `TurretSpec` (`:core`), whose numbers must match `build_bradley.py`. `Turret` turns it toward a direction in the world, not on the vehicle; that is what steadies the gun. `VehicleTurret` shares that direction and every game turns its own copy, so never send only the angles. Anything that belongs to a seat must go through `VehicleEntity.atSeat`, as some seats turn.
- `ShellKind` and `Wall` (`:core`) say what shells do to vehicles, people and blocks; `TurretTest` holds the balance. `Shells` moves every shell and is where a new gun fires from (`Shells.fire`). `ShellEffects` draws and sounds them, each sound as late as the distance makes it. Any direct hit from a shell kills. Their sounds come from `build_cannon_sounds.py`, which builds each shot from the pressure of a real one.
- `ShellKind.BULLET` is the machine gun beside the cannon (`TurretSpec.port`), with its own belt and trigger (`Cannon.tickBeside`). It fires faster than the game can start sounds evenly, so `MachineGunSound` plays one loop for each burst and an echo after it.
- A turret's missile launcher is a `TowSpec` (`:core`), whose numbers must match `tow_box` in `build_bradley.py`. `TowLauncher` swings it and says why it will not fire; `TowFlight` steers a missile toward the line of sight and knows nothing of targets. `TowMissileEntity` asks `VehicleTurret.line()` where the gunner looks each tick; null cuts the wire. `TowTest` holds how well it follows. When it strikes, `Shells.jet` does the piercing and Overpressure the blast. On armour the jet has just been through, the blast adds no damage, so that the crew can get out.
- The Gepard's `TurretSpec` has two guns (`apart`) and a `SearchRadar` (`:core`), whose numbers must match `build_gepard.py`. `FlakAim` is the lead and how the pair is turned inwards, `RadarMast` the arm going up and the antenna turning. The guns are laid by hand on purpose: the radar only marks and leads. `GepardTest` holds the balance. `FlakAim.endangers` is the warning about friends in the way; who is one is decided by `Iff`, as for every air defence, and shown by shape as well as colour. The radar is an `AirSensors`, as in a plane; get it from `VehicleEntity.sensors()`.
- A gun that is loaded by hand has a `LoaderSpec` (`:core`): `Cannon.loaded()` runs from 0 to 1, `VehicleTurret.work` says how fast, and `TurretGunMeshes` draws the round on its way. `TurretSpec.choices()` is what R goes through, so never list the kinds of shell anywhere else. New `ShellKind`s go at the end: saves and packets use their order.
- `ShellKind.blasts()` marks a round whose jet goes on while a real explosion happens outside (`Shells.explode`, `OverpressureBridge.detonateShaped`). `recoil()` pushes the whole vehicle.
- `FireControl.packedAim` is what a gunner's panel shows of it. `FireControl` is shooting at places on the map, for the tablet and the gunner's key: `VehicleLauncher` for rockets, `VehicleHowitzer` for a gun whose `TurretSpec` has an `ArtillerySpec` (`:core`). Get it from `VehicleEntity.fireControl()`. The howitzer steers the turret only while nobody is at the sight.
- A lobbed shell is a `BallisticMissileEntity` with no motor. `ShellArc` (`:core`) works out its speed, `GunMission` which way the gun points, `Together` when each of several must leave to land at once. A shot shakes the vehicle for a second (`VehicleHowitzer.settled`), so never read that movement as driving.
- The Recon Drone (`Vehicles.VBAT`) stands on its tail, so +Y is its nose and it has no seats. `FanSpec` and `Fan` (`:core`) fly it: hanging on its fan it leans to move, fast enough it lies on its wings. Sent back the way it came it must turn on the level (`Fan.beside`), never over the top.
- `core/survey` is what flies it: a `Route` is what somebody drew, `RoutePlan` the line it will really fly with its fuel (the map shows exactly that), `SurveyPilot` decides what to do each tick. It flies the same whether anybody is watching or not. `SurveyPilotTest` flies whole missions. It may only start to land flying level (`comeHome`): stopping out of a dive on its fan takes it 60 blocks to the side and into the ground.
- A Landing Pad is four `LandingPadBlock`s; `LandingPadBlockEntity.master()` is the one that knows anything, and `LandingPadBlock.middle` where the drone stands.
- `mc/survey/SurveyDrone` is its radio, camera and memory, `TerminalSessions` who works at which Recon Drone Monitor, `SurveyFlights` which drones are in the air (at most four, as each loads land) and fetches them back after the world was closed. A monitor (`DroneTerminalBlock`, id `drone_terminal`) finds its drones through the Landing Pads cabled to it. It is a wall screen like the others: `DroneWallPicture` draws what the room sees, the camera's picture when a drone is up and nobody has the map open.
- What it finds is a `Sighting` (`:core`): only roughly where, the same rough place every time, and never on top of a mark that somebody changed or deleted (`SightingLog`). Only an operator's MARK is exact. `SurveyEyes` says what it can make out: nothing under a roof, nothing near its own pad, nothing of its own team.
- The Combat Drone (`Vehicles.TB2`) is a plane (`WingSpec`, not `isJet()`) without seats. `StrikePilot` (`core/strike`) flies it between somebody at a screen and `Wing`; `StrikePilotTest` flies whole missions. `mc/strike` holds the drone, its monitor and who works it. It shares `DroneRadio` and `DroneCamera` (`mc/survey`) with the Recon Drone. Its shape comes from `build_tb2.py`, its sound from `build_propeller_sounds.py`.
- No national markings on any vehicle.
- A helicopter has a `RotorSpec` (`:core`) and `Rotor` flies it: it works out the lean and lift for the speed, climb and turn asked for. `VehicleBody.turnRotor` must run every tick in every game, also where the body is only watched. `RotorTest` holds how it flies, glides without engines, limps on weak ones and spins without its tail rotor.
- An aircraft destroyed in the air is `falling`: a wreck that keeps its speed and its crew until it lands, and only then goes through `ruin` and `ImpactEffects.burnCrashSite`. A missile hurts it through `VehicleEntity.pepper`, guns and lasers through `strafe` and `burn`. `isWorthShootingDown` is what every air defence asks.
- In GameTests a mock player as pilot leaves the server flying it, hands off. Guns left standing by finished tests shoot at them, and leftover shells and decoys reach the next test, so call `clearTheAir` first. Keep helicopters above the arena: its walls are closer than the blades are long. Load one with `Rotor` 1 to start in the air.
- Every key used in a seat is a binding in `VehicleKeys`: add it there, to `of(...)` and `SEATS`, and give it a name and a `.short` one in the lang file. Never read `options.keyUp` and the like in a vehicle: `KeyMappingMixin` keeps them quiet. Only left and right click stay the game's own.
- `SeatTip` (`:core`) says which few keys are of use at a given moment, most pressing first, and `Coach` which of them a player still needs to hear: never more than three, and none again after three uses. `SeatHints` tells them how things stand and keeps what was learnt in `config/modern_warfare_hints.properties`. Explain a new key with a `SeatTip`, never with text in the middle of the screen; that is for warnings.
- While any screen is open, a plane holds its course (`PilotLook.isAutopilot`).
- `VehicleEntity.mayLeave` says who may climb out, `letOut` does it and `eject` fires the seat, also from a wreck in the air. A plane without its pilot noses over by itself (`unmanned`), keeps its land loaded and always goes up when it lands. In creative mode a blow removes a vehicle only when nobody is aboard.
- `Parachutes` holds who sits on an ejection seat or hangs under a canopy, for the item and the seat alike. `Canopy` (`:core`) is how one sinks and steers; the player's own game moves them (`ParachuteRider`). `ParachuteRenderer` draws canopies and seats, `ParachuteLayer` the pack and the pose. Models come from `build_parachute.py`.
- An aircraft's small lamps are `Beacon`s in its `Fittings`. `AirfieldLights` draws their glow and that of the Runway Light block (`build_runway_light.py`), which stays visible from far away. Its landing beam reaches farther than head lamps and is aimed a little down (`Headlights.LANDING`, `Way`).
- Window glass is drawn after everything else (`BEHIND_GLASS_FIRST`), because the game picks the order of see-through things by chance and glass hides what comes later.
- `RotorMeshes` draws the blades and their blur (`rotor_disc`, shared), `FlightHud` the numbers before the eye, `RotorSound` three loops from `build_rotor_sounds.py`. The disc of blur has to stay faint, as the crew look through it.
- A boat has a `BoatSpec` (`:core`) and `Boat` floats and drives it: cells along the bottom push it up by how deep they are, and with speed its keel lifts it until it skims. `Ground.surface()` is the `Water` it lies on; `VehicleGround` adds `Waves` only while somebody drives, or an empty boat would never sleep. `BoatTest` holds how it floats, skims, leans, lists with a holed tube and sinks.
- `BoatEffects` draws the wake and spray, `BoatSound` plays the water (`build_boat_sounds.py`), and `BoatMeshes.keepDry` keeps the game's flat water out of the hull. The numbers of the hull and motors must match `build_rib.py`.
- The game draws water after see-through things. Whatever lies on or before water must either be solid pixels, like the foam, or leave no depth, like the windows (`ModernWarfareRenderTypes.glass`). Otherwise there is a hole in the water.
- A plane has a `WingSpec` (`:core`) and `Wing` flies it: it turns the path toward `DriverInput.aim`, within what the wings can carry at that speed. `WingTest` holds how it takes off, turns, stalls, lands and flies with a wing gone. `VehicleSpec.flies()` is true for planes and helicopters alike; ask that, not for a rotor.
- `VehicleState.throttle` is a plane's throttle lever: 0.8 (`WingSpec.DRY`) is full thrust, above it burns the afterburner, -1 is airbrakes. `rotorSpeed` is its engine.
- `PlaneMeshes` draws what moves on a plane; its hinges must match `build_gripen.py`. `aircraft_kit.py` holds the shapes both aircraft scripts use. `PilotLook` is where the pilot looks and wants to go, `PlaneHud` what they read, `JetEffects` flame, shimmer and wing-tip mist, `JetSound` five loops from `build_jet_sounds.py`, each heard from where the plane was when that sound left it.
- `FlightChunkTickets.prepareLane` has the land ahead of a fast plane made first. `VehicleGround` looks as far ahead as the vehicle gets in a tick, or fast ones would end up inside walls.
- In client tests set the view distance before the world opens. Changing it later with Sodium installed can crash the Mac's graphics driver.
- An aircraft's weapons are an `ArmsSpec` (`:core`), whose numbers must match `build_apache.py` or `build_gripen.py`; the gun and the pods are optional. `VehicleArms` gives each seat its own aim and weapon; `ArmsSpec.choices` says who has what, and somebody alone must always be able to fire everything from the pilot's seat. `AirArms` counts what is left, `GunMount` turns the gun, `NoseAim` brings the nose round for rockets.
- `AirSight` is what the player does with them, `ArmsHud` what they read. It sends the direction from the camera in the nose to whatever is in the middle of the screen, so aiming works from the seat, the camera and third person alike. It shares its keys and magnification with `GunnerSight`.
- `HunterFlight` (`:core`) steers a Hellfire, `HunterMissileEntity` finds out what it meets. `MissileWarhead` is what it and the TOW do when they strike, `Sightline` the range finder of every sight. `ArmsTest` holds how well they hit.
- Whatever goes after an aircraft must call `VehicleEntity.warn` every tick for as long as it does; `ThreatWatch` tells the crew and finds the radars, `Threat` (`:core`) works out the time left and `ThreatHud` shows and sounds it (`build_warning_sounds.py`).
- `DecoyCloud` and `DecoySalvo` (`:core`) are the decoys of aircraft and missiles alike. `DecoyTest` holds how well they work and when, so change their numbers only with that in view. A handful of throws in the game says little: count many. A fooled Hellfire passes to one side (`HunterFlight.swerve`), as it cannot turn back in time, and is a dud from then on.
- A plane's weapons are kinds of `ShellKind` too: `SEEKER` and `CRUISE` are the batteries' and launchers' own `CruiseMissileEntity` started in flight (`LaunchScenario.airToAir`, `dropped`), `BOMB` a `GravityBombEntity` that flies `BombFall` (`:core`), `HARM` a `HunterMissileEntity` that listens to a radar. `AirLaunchTest` holds how well they do. `BOMB` has no speed, so skip `isDropped()` kinds when going through them all.
- An aircraft's warnings are `Alarms` (`:core`): the order of its `Sound`s is how urgent they are, `PULL_UP` silences all others, and `Alarms.PLANE` and `HELICOPTER` say who has which. `GroundAhead` (`:core`) tells a hill from a landing. `PilotAlarms` tells them how things stand and plays them. Each word is a clip in `blender/voices/` named after its `Sound`; run `build_warning_sounds.py` after changing one, and keep `Sound.ticks` longer than the clip. Never use the voices of macOS: their licence forbids sharing them.
- A plane's gun is `ShellKind.FIGHTER_GUN` with an `ArmsSpec.Gun` that `isFixed()`. `GunLead` (`:core`) works out how far ahead to aim, for the gun and for the ring on the display alike. `MachineGunSound` plays it as one loop.
- Every radar that is on is an `Emitters.Emitter`; anything that listens calls `Emitters.heardFrom`. `Emission` (`:core`) says how far one is heard, `RadarEars` crosses bearings, and `RadarMemory` knows radars whose land is not loaded. `AirSensors` is a plane's radar (`NoseRadar`, `:core`) and listener, `HeardBlip` what a monitor hears. Use `KnownLandSight` for long lines of sight on the server: `LevelLineOfSight` would load the land in between.
- `BombFall.landing` and `AirShot.reaches` tell the pilot beforehand what would happen, in the same steps as the real thing. What hangs where is `Vehicles.gripenStores`, which must match `PYLONS` and the racks in `build_gripen.py`.
- `Stores` says which item goes on as which kind. Bombs and cruise missiles keep their `MunitionConfig` one by one in `VehicleArms`; change their number only through its `hang` and `setRounds`. `VehicleStrike` is the `FireControl` that sends cruise missiles from the tablet.
- A plane flies where its pilot looks, so anything that turns their eyes to something else must call `PilotLook.keep` first.
- `Sightline` stops at land that is not loaded, so nobody can mark a target further off than their view distance. The tablet can.
- A vehicle of 40 t or more fells trees (`VehicleSpec.fellsTrees`). `Trees` tells a tree by leaves that grew there, `VehicleGround` lets the vehicle through on both sides, and `FallingTreeEntity` is the tree on its way down, timed by `TreeFall` (`:core`). Never ask which vehicle it is; ask what its spec says.
- The hull's deck and the turret's roof need holes above the places where people sit (`Hide.lid`), or the crew look down on the outside paint. To find gaps, shut every window, put a bright floor under the vehicle and look round from each seat.
- `GunnerSight.pull` notes every click of the fire button, as a quick one can be over before the tick looks at the button.
- `Armour` (`:core`) holds the thickness of steel on each side, and `VehicleDamage.shell` works out what gets through it. Turret parts, windows and armour turn with the turret: give `VehicleDamage` its angle (`setTurretTurn`) and go through `VehicleSpec.unswung`. A closed shutter protects its glass. The small windows seen from outside are `blocks()` in `build_bradley.py`; the armour hides the real holes.
- A `ShellKind` that `stopsTanks()` knocks out light armour with the first hit that gets in, and breaks a vital part of a tank (`Armour.isTank`) with each. `TankTest` holds this. Think of it before giving a new weapon that much piercing.
- `SightControl` (`:core`) decides whether the gunner or the commander has the gun; the server runs it and shares the answer and where that person looks (`VehicleTurret.packed`), which is what the other one sees. A turret nobody commands has `TurretSpec.commander` -1.
- `GunnerSight` is the eye at a turret's sight, `SightHud` what they read. While it is on, the player's own angles are directions in the world and do not turn with the vehicle.
- `Shelter` (`:core`) says what gets to the people inside: shots and blows only through a broken or lowered window or the open ramp, and blasts by how much is open (`Fittings.muffled` when all is shut). Armoured glass counts as wall until it breaks, and again once its shutter is closed. The game itself would hit riders straight through the hull; `LivingEntityMixin` asks `VehicleEntity.reaching` first.
- `RampSpec.walk` is the floor for somebody walking about in the back, and `VehicleEntity.carryInside` takes them along. `PlayerMixin` makes them crouch under the low roof, and `ServerGamePacketListenerMixin` stops the server throwing them out for flying.
- The panels inside a vehicle are laid out in `modern-warfare/core/src/main/resources/cockpits/<vehicle>.txt`: screens, dials, lamps, switches and levers. The game reads it through `Cockpit` (`:core`) and `blender/cockpit_kit.py` paints and models from the same file, so after changing it run the vehicle's model script. `CockpitTest` checks that everything fits and that each switch can be reached from its seat. Every vehicle with seats has one, and a new one needs it too. What is inside a vehicle with a ramp shows from outside only while that is down (`CockpitMeshes.isClosed`).
- `Instruments` (`:core`) says what dials and lamps read, `CockpitMeshes` draws them and `PanelCanvas` draws whatever shines. `CockpitHands` finds the switch somebody looks at and sends it as a `VehiclePayloads.Control`, as the keys do; a new job for a switch goes in `PanelSpec.Job`, there and in `VehicleEntity.work`.
- The map in a cockpit keeps the vehicle's nose up and marks north with an N. `MapView` (`:core`) turns and cuts it to the screen, `GroundPicture` holds the land in squares that lie still in the world.
- The minimap turns with the player (`TacticalUiConfig.minimapTurns`). `MapTurn` (`:core`) is the turn of any map drawn by `TacticalMapRenderer`; go through `ViewParams` for every place on one.
- `<vehicle>_inside` and `<vehicle>_turret_inside` are drawn only from nearby, with their own finer texture (a vehicle has the second only if something turns: `VehicleSpec.swivel` is the turret's ring, or the turntable of a launcher that carries its gunner). `chair` in `cockpit_kit.py` is a seat for any lorry. The wreck keeps the older, simple inside.
- Under a glass canopy the hull needs a plain shell of its own (`tub` in `build_gripen.py`), closed up to the windscreen: the lining is not drawn from afar, and any gap in it shows the ground. Look down into it from every side.
- The game has no `textures/misc/white.png`. For plain coloured shapes use `PanelCanvas.SHINING`.
- `Headlights` lays the light over the finished picture, for the player's view and for camera feeds. It follows every beam through the blocks each tick, so its cost does not depend on the shader pack. It asks `BlastPostEffect` for the solid depth, or the light would land on the windscreen.
- All smoke grenades fired together make one cloud (`SmokeGrenadeEntity.Volley`, `PlumeSpec.mouths`), because only two clouds can be drawn at once.
- `FlightChunkTickets` keeps asking for land for a missile that has reached the edge of what is loaded. Without that it stops in mid-air for good.
- Block tags `vehicle_breaks`, `vehicle_flattens` and `vehicle_soft_ground` decide what a vehicle drives through and slips on.

## Camera Feeds
- `CameraRegistry` remembers every placed camera, so a `CctvMonitorBlockEntity` can list and aim them without loading their land. The screen decides which cells are live (camera exists, has power, reachable by cable or radio link) and calls `FeedSessions.watch` for players who can see it. A feed lapses a few seconds after the last call.
- Mouse buttons are numbered from 1 in this Minecraft version. Compare with `InputConstants.MOUSE_BUTTON_LEFT`, never `0`, and use it in client tests too, or the test will agree with the bug.
- `CameraDrive` (`:core`) is the pan, tilt and zoom motors; `CameraControl` decides who may use them (one player per camera, through a screen that shows it, freed after two quiet seconds). Turning a camera must not raise `CameraRegistry.revision()`: that makes every screen trace its cables again.
- A camera takes the same thermal module as a drone (`MOD_THERMAL_OPTICS`) and is switched per camera, so every viewer sees the same picture. Each feed has its own `ThermalView` (exposure, scratch pictures, hot blocks); `ThermalView.PLAYER` is the player's own eyes. Code in the thermal pass that is about the player's hands or body belongs behind `view.ownEyes`.
- A Field Camera (`FieldCameraBlockEntity`) has its own battery, an optional solar panel (Modern Engineering's item) and a radio. A screen hears its team's field cameras through any short or long antenna wired to it, helped along by Field Relays. Whoever last opened the screen sets its team. Hills do not block radio; distance, roof or rock overhead, and jammers do.
- `RadioRegistry` remembers relays and wired antennas so links work with their land unloaded. `FieldPower` (`:core`) works out a battery nobody has loaded. Use `CommsWorldRegistry.teamRelays` for relays: it covers both loaded and unloaded ones.
- `FeedPayloads.Status.signal` is -1 for a cabled camera. Anything else sends the picture through `RadioLinkEffect`.
- A new wall screen extends `WallScreenBlockEntity`, which holds its size, power, pulses and who can see it; only the master tile works.
- What a screen shows (cells, groups, lost cameras) is `ScreenPlan` in `:core`. A destroyed camera keeps its cell and shows NO SIGNAL.
- `FeedSessions` makes the server treat the land in a watched camera's view as if the viewer stood there, so blocks, creatures, particles and explosions arrive through the game's normal packets. `RemoteViews` (Overpressure) does the same for blast packets sent by distance.
- `CameraFeedRenderer` draws our own land meshes, then hands the game's and every mod's renderers a stand-in camera. A new world effect shows up on feeds by itself if it draws in `LevelRenderEvents.COLLECT_SUBMITS` and takes its viewpoint from `gameRenderer.mainCamera()`.
- A drone's camera is a feed whose position is `SurveyPayloads.cameraOf(entity)`, below any real camera. `CameraFeed.flies()` then draws it larger and more often, glides between ticks and builds the land in the picture first. Its status must be sent every tick (`TerminalSessions`).
- Anything new that is sent to players by distance needs the same treatment as `PlayerListMixin` or `RemoteViews`.

## Text for Players
- Say the state or the next step, as an instrument or a game message would: "Drone ready", "Stopped pushing", "No signal". Name the thing. Never narrate ("You let go of it", "It stands on its pad"), and never give a machine feelings or senses ("It cannot hear you", "Waiting for you").
- The comments in this code are written as little stories. That tone belongs in comments only, so do not copy a comment's words into a message.

## Repository Hygiene
- Commit author identity is `Conasg <hello@conasg.com>` with SSH signing enabled.
- Never commit local absolute paths, personal machine info, `.blend` binaries, or `run/` directories.
