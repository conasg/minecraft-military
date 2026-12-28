# Modern Warfare — Command, EW & Point-Defence Roadmap

Design & status tracker for command-center, electronic warfare, point-defence, and live-optics systems on Minecraft 26.3 / Fabric.

## 1. Command-Post Monitor Separation (Implemented)
Dedicated wall-mounted, auto-merging (`1×1` up to `6×4`) console blocks that only merge with tiles of the same type so separate stations can sit flush side-by-side:
- **Air Defence Monitor (`modern_warfare:panel`)** — Radar picture, EMCON, target categories, SAM/ABM readiness, IFF, EM Jamming, and Laser/CIWS Point-Defence controls.
- **Strike Control Monitor (`modern_warfare:strike_monitor`)** — Offensive missile & OWA launcher targeting, firing solutions, ripple launch, and Salvo Board. Receives target handoffs relayed over the network from Air Defence & UAV monitors.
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
- **Gepard:** mobile air defence on tracks. Two guns and its own radars.
- **Black Hawk:** a helicopter that carries troops. It can reuse the Apache's flight, and the seats and walking about from the Bradley.
- **C-130:** drive a Humvee up the ramp and tie it down inside. Players can walk about in the back, also while it flies. The experiment below comes first.
- **Experiment, people and vehicles inside something that flies:** a plain box in the air that moves, turns, climbs and banks.
  - Nobody may slip through its walls or floor, and everybody must stay on the floor while they walk about.
  - Test it with two players and a slow connection. Each must see the other in the right place.
  - Then a vehicle on its floor, first tied down, then driven on and off.
  - Start from what the Bradley does: `RampSpec.walk` and `VehicleEntity.carryInside` already take somebody on foot along with its floor. Look at how the mods Create Aeronautics and Sable do it.

## 9. TODO: White Phosphorus
Not in the mod yet. Napalm is the nearest thing.
- Burning pieces fly out in arcs, trailing thick white smoke. At night they light up the land.
- It sets fire to what it touches, and keeps doing so for a while: something put out catches fire again until the pieces have burnt away.
- To settle: which weapons carry it (warheads, howitzer and mortar shells, grenades).

## 10. TODO: Infantry Weapons
| Group | Weapons | What there is to build on |
| :--- | :--- | :--- |
| Grenades | Smoke, frag, incendiary, flashbang, tear gas | The smoke grenade exists, but only vehicles fire it. Tear gas exists as a cloud (`/blast tear_gas`) |
| Mines and charges | Anti-tank mine, anti-personnel mine, Claymore, C4 | Explosions and damage to tracks |
| Guns | Rifle, light machine gun, marksman rifle | Bullets from the vehicles' machine guns (`Shells`) |
| Rockets and missiles | AT4, Javelin, Stinger | The TOW and Hellfire, the anti-air rocket, decoys and warnings |
| Other | Directed drone jammer, 81 mm mortar | The EM jammer, and the howitzer's flight and aiming |

**Mines**
- Using something on a mine buries it a little at a time, until only a small part sticks out. Proposed: a shovel, so that no new tool is needed.

**Once grenades, the AT4 and mines exist**
- Artillery shells that scatter mines over an area.
- The bomber drone can drop every kind of grenade, an AT4 warhead and both mines that lie on the ground.

## 11. TODO: Obstacles
- **Barbed wire:** a spool that is laid over an area. It slows people as much as a cobweb and hurts them. It bursts the tyres of vehicles that drive over it. Tanks get through.
- **Tank traps:** no tank gets over one.
- **What a tank crashes through:** fences, wood, glass, iron bars and cobblestone walls. Cobblestone walls slow it down a lot. Today every vehicle breaks the same few things (the tag `vehicle_breaks`: wooden fences, gates and plants).
