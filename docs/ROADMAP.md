# Modern Warfare — Command, EW & Point-Defence Roadmap

Design & status tracker for command-center, electronic warfare, point-defence, and live-optics systems on Minecraft 26.3 / Fabric.

## 1. Command-Post Monitor Separation (Implemented)
Dedicated wall-mounted, auto-merging (`1×1` up to `6×4`) console blocks that only merge with tiles of the same type so separate stations can sit flush side-by-side:
- **Air Defence Monitor (`modern_warfare:panel`)** — Radar picture, EMCON, target categories, SAM/ABM readiness, IFF, EM Jamming, and Laser/CIWS Point-Defence controls.
- **Strike Control Monitor (`modern_warfare:strike_monitor`)** — Offensive missile & OWA launcher targeting, firing solutions, ripple launch, and Salvo Board. Receives target handoffs relayed over the network from Air Defence & UAV monitors. DRAW ROUTE sends cruise missiles and attack drones round marked air defences.
- **Recon Drone Monitor (`modern_warfare:drone_terminal`)** — Plans routes for recon drones, shows their live camera on the wall, and lets somebody fly them.
- **UAV Operations Monitor (`modern_warfare:uav_monitor`)** — Fleet telemetry, sector map, FPV launch, and upcoming live optical downlinks.

## 2. Electronic Warfare: EM Jamming & Hardening (Implemented)
- **EM Jammer Block (Point-Defence EW):**
  - Wired into the air-defence network and controlled directly from the **Air Defence Monitor** (enable/disable toggle, power draw).
  - Targets **cruise missiles** and **all UAV types** (FPV surveillance, bomber, strike, OWA). Does **not** affect ballistic missiles.
  - Deliberately **less reliable / probabilistic** than kinetic interceptors: degrades guidance accuracy, causes cruise missiles to drift/veer off-course or crash early, and degrades/severs UAV radio links (heavy datamosh/static leading to loss of link).
- **Counter-EW / Jamming Tolerance Upgrades:**
  - Upgrade path for cruise missiles and UAVs (e.g., hardened/INS/ECCM guidance module applied at crafting or via upgrade item) that substantially increases resistance or immunity to EM jamming.

## 3. Directed-Energy Point Defence: High-Energy Laser (HEL) (Implemented)
- **Physical Turret Model:** Realistic military optical-turret silhouette — armored cylindrical housing with a rounded dome top and a recessed black optical aperture face on the front where the beam emits, tracking smoothly in azimuth and elevation onto the locked target.
- **Engagement Rules:**
  - **Short-to-medium range** (inner point-defence layer, complementing SAMs).
  - **Strict clear line-of-sight (LOS):** Continuously raycasts from aperture to target; only fires while unobstructed.
  - **Continuous damage over time:** Rapidly drains target health while locked — especially effective against slower targets like **UAVs** (and inner-ring cruise missiles if they remain in LOS long enough).
- **Visual Effects:**
  - Transparent, glowing **red tracking beam** locked cleanly from the black aperture onto the incoming target.
  - Visible **ablation / thermal damage effect** on the target being hit (glowing sparks, smoke/flame particles, crisp sizzle/hum audio) so defenders and attackers immediately see the laser burning through the airframe.

## 4. Close-In Weapon System: CIWS Gatling Turret (Phalanx / C-RAM) (Implemented)
- **Physical Turret & Audio/Visuals:** Rotating radar-guided multi-barrel rotary cannon turret with the unmistakable **BRRRRRRT** firing sound and luminous **tracer streaks arcing across the sky** (especially dramatic at night!) with lead prediction against incoming drones and cruise missiles.
- **Role:** Short-to-medium range inner point-defence layer; high rate of fire, uses ammunition, excels against UAVs and subsonic cruise missiles.

## 5. Realistic Shootdown Physics ("Wounded / Tumbling Airframes") (Implemented)
- Not every interception — especially from **CIWS gunfire** and **Laser burn-through** — should cleanly vaporize the target in mid-air.
- Instead, defeated missiles and UAVs roll between:
  - **Mid-air cook-off / airburst**, OR
  - **Guidance / propulsion kill ("tumble & crash"):** engine cuts out or control surfaces fail, trailing smoke/sparks as the crippled airframe arcs ballistically down and crashes into whatever lies ahead of it.

## 6. Live Camera Feeds & Security Cameras — In Progress
- **Done:** live feeds anywhere in the world, wired security cameras named on placement, CCTV monitors with 1–9 pictures or a whole group, static and NO SIGNAL when a camera is destroyed, unpowered, hit by EMP or cut off, and cameras that shake when a blast reaches them.
- **Next:** pan, tilt and zoom from the monitor, and a thermal module.
- **Then:** field cameras with their own battery and radio, linked through relays that need no loaded land, and UAV downlinks on **UAV Operations Monitors**.

## 7. TODO: Desks & Compact Control Rooms
Wall screens stay exactly as they are. This adds a second way to use them, for small control rooms that look the part.
- **Furniture in Modern Engineering:** a desk and a chair. Desks beside each other join up; players can sit on the chair.
- **A screen placed on a desk becomes a desktop monitor:** place any monitor block on a desk and the desk gets a modern widescreen (16:9) monitor on a stand, instead of a wall panel.
- **It shows the real thing:** the same live content as the wall panel, and right-clicking it opens the same controls.
- **What stands in front of it:** a keyboard and a mouse for every monitor, and a joystick as well where something is flown (Recon Drone Monitor, UAV Operations Monitor).
- **To settle first:** how many monitors fit on one desk, how cables reach it, and how the content is laid out for 16:9.

## 8. TODO: More Vehicles
- **Gepard:** built. See `VEHICLES.md`.
- **CH-47F Chinook:** built, in place of the Black Hawk, as Britain and Germany fly it. See `VEHICLES.md`. Still open: carrying a vehicle or a crate on the hooks under its belly.
- **Airbus A400M:** built, in place of the C-130. See `VEHICLES.md`. Still open: dropping vehicles by parachute from its ramp.
- **Experiment, people and vehicles inside something that flies:** a plain box in the air that moves, turns, climbs and banks.
  - Done for people, in the Chinook: nobody slips through its walls or floor, and each player sees the others in the right place. Still to try with two real players and a slow connection.
  - Done for vehicles, in the A400M: they drive on and off while it stands, and are tied down while it moves. Driving about in there in the air is left out.
  - The Chinook is a first step: people walk about in it while it flies. Start from what it and the Bradley do: `RampSpec.walk` and `VehicleEntity.carryInside` already take somebody on foot along with its floor. Look at how the mods Create Aeronautics and Sable do it.

## 9. Incendiary Shells
Done for the howitzer and the mortar (see `INFANTRY.md`).
- Shells burst high above the target. Bright pieces of burning magnesium and thermite rain down slowly, trailing white smoke, and light up the land at night.
- They set fire to where they land. What is put out catches fire again until the pieces have burnt away.
- This is the glittering "rain" known from films of incendiary rockets, not white phosphorus.
- Not done: rockets and bombs that carry it, and real white phosphorus, which is mostly a thick white smoke screen.

## Who Carries What (agreed)
Each weapon only takes what real ones of its kind have carried. Nuclear warheads go on ballistic missiles, cruise missiles and gravity bombs
only. We add no Russian equipment, but an effect known from there can go on a NATO launcher.

| Weapon | Has now | Still to come |
| :--- | :--- | :--- |
| Cruise missile | Explosive, shrapnel airburst, cluster, both bunker busters, nuclear | |
| Ballistic missile | Explosive, cluster, both bunker busters, thermobaric, gas, nuclear, dummy | |
| MIRV | Nuclear, dummy | |
| Gravity bomb | Explosive, shrapnel airburst, cluster, both bunker busters, napalm, thermobaric, gas, nuclear | Incendiary |
| Kamikaze drone | Explosive, shrapnel airburst, cluster, light thermobaric | |
| LARS-2 | Explosive | Incendiary (first), smoke, anti-tank mines, cluster |
| HIMARS | Explosive | Rockets: a tungsten airburst, far more brutal than ordinary shrapnel. ATACMS: cluster |
| Howitzer | Explosive, incendiary | White phosphorus smoke, illumination, mines |
| Mortar | Explosive, incendiary | Smoke, illumination |
| Apache's rockets | Explosive | Smoke, illumination |

- The kamikaze drone has two booms and a propeller at its back. It has to stay slow and cheap.

## 10. TODO: Infantry Weapons
| Group | Weapons | What there is to build on |
| :--- | :--- | :--- |
| Grenades (done, see `INFANTRY.md`) | Smoke, frag, incendiary, flashbang, tear gas | |
| Mines and charges (done, see `INFANTRY.md`) | Anti-tank mine, anti-personnel mine, Claymore, C4 | Explosions and damage to tracks |
| Guns (done, see `INFANTRY.md`; a thermal scope is still to come) | Rifle (HK416), light machine gun (FN Minimi), marksman rifle (HK417) | Bullets from the vehicles' machine guns (`Shells`) |
| Rockets and missiles (done, see `INFANTRY.md`) | AT4, Javelin, Stinger | The TOW and Hellfire, the anti-air rocket, decoys and warnings |
| Mortar (done, see `INFANTRY.md`) | 81 mm mortar | The howitzer's flight and the tablet's FIRE page |
| Drone jammer (done, see `INFANTRY.md`) | Handheld, directed | The EM jammer |

**Mines**
- Using something on a mine buries it a little at a time, until only a small part sticks out (done, with a shovel).

**Once grenades, the AT4 and mines exist**
- Artillery shells that scatter mines over an area.
- The bomber drone can drop every kind of grenade, an AT4 warhead and both mines that lie on the ground.

## 11. TODO: Obstacles
- **Done:** barbed wire and tank traps, see [INFANTRY.md](INFANTRY.md).
- **Done:** what a tank crashes through, see "Walls" in [VEHICLES.md](VEHICLES.md).

## 12. TODO: Seeing Battles from Far Away
- Jets, missiles and mushroom clouds over far land drawn by Voxy or Distant Horizons. See [DISTANT_VIEW.md](DISTANT_VIEW.md).

## 13. TODO: Base Station for Tablets
- Tablets of a team share their map, marks and positions only while they have a link. Near a base that comes from an Air Defence Monitor or a radar, 180 blocks around it, which nobody would guess.
- **Instead:** a base station block that does this job, with an antenna wired to it. The antenna decides how far it reaches, as it does for field cameras.
- Field Relays and Modern Engineering's better antennas already carry the link today, so much of this exists. See `evaluatePlayerCommsLink` in `ReconServerManager` and `CommsWorldRegistry.evaluateToMesh`.
- The monitor and radar then no longer give a link. The tablet should say what is missing when there is none.
- **To settle first:** whether a Field Relay alone stays enough, how the base station is powered, and what happens to bases built before.
