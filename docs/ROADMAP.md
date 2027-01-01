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
| Guns (done, see `INFANTRY.md`) | Rifle (HK416), light machine gun (FN Minimi), marksman rifle (HK417) | Bullets from the vehicles' machine guns (`Shells`) |
| Rockets and missiles (done, see `INFANTRY.md`) | AT4, Javelin, Stinger | The TOW and Hellfire, the anti-air rocket, decoys and warnings |
| Mortar (done, see `INFANTRY.md`) | 81 mm mortar | The howitzer's flight and the tablet's FIRE page |
| Drone jammer (done, see `INFANTRY.md`) | Handheld, directed | The EM jammer |

**Mines**
- Using something on a mine buries it a little at a time, until only a small part sticks out (done, with a shovel).

**Once grenades, the AT4 and mines exist**
- Artillery shells that scatter mines over an area.
- The bomber drone can drop every kind of grenade, an AT4 warhead and both mines that lie on the ground.

**Armour-piercing rounds for the marksman rifle:** done, see `INFANTRY.md`.

**Weapon customisation bench (to do):** a block where players fit attachments to their guns, done the way games like Call of Duty do it: the gun
is shown large, each place on it that takes an attachment is marked, and choosing one lists what fits there and shows it on the gun.
- The thermal optics of the marksman rifle are the first attachment. For now they are fitted in the inventory.
- Still to decide: which attachments there are and for which guns, what each changes, what they cost, whether the bench needs power, and
  whether fitting in the inventory stays.

## 11. TODO: Obstacles
- **Done:** barbed wire and tank traps, see [INFANTRY.md](INFANTRY.md).
- **Done:** what a tank crashes through, see "Walls" in [VEHICLES.md](VEHICLES.md).

## 12. TODO: Seeing Battles from Far Away
- Jets, missiles and mushroom clouds over far land drawn by Voxy or Distant Horizons. See [DISTANT_VIEW.md](DISTANT_VIEW.md).

## 13. Base Station for Tablets (built)
- A tablet reports where its owner is, and what land they have seen, only while it has a link to one of its team's Base Stations. What the team knows still reaches every tablet.
- The antenna wired to the station with a data cable decides how far it reaches: a short one 250 blocks, a long one 770, a satellite dish everywhere, and best through jamming. Within 32 blocks of the station the link also works under rock.
- Field Relays carry it further, but do not replace a station. Monitors and radars no longer give a link, so older bases need a station.
- It runs on a power cable where the server asks for power, and for five minutes on its battery.
- Without a link the tablet says what is missing.

## 14. TODO: Wounded, Ragdolls & Bodies
**Built:** falling and getting up. Strong blasts and vehicles throw people over. They tumble, lie dazed for a moment, roll onto their front, push themselves up and stand, in about 3 to 4 seconds, and can be hit meanwhile. The dead crumple where they stand, and whoever is in a vehicle that blows up dies and is thrown out. Creatures do not ragdoll.

**Built:** being wounded, the countdown and the defibrillator. `docs/INFANTRY.md` says how it plays.

**Built:** bodies that stay and can be searched, as described below.

**Asked for:**
- **Shot down:** whoever would die falls as a ragdoll where they stood. A countdown runs while everything slowly goes black. A teammate can revive them with a defibrillator, as in Battlefield. Until then they cannot use the radio, tablet or anything else, but can skip straight to death to respawn.
- **Explosions:** a deadly one throws the ragdoll away from it. A weaker shock wave may knock somebody over, who then gets up again.
- **Vehicles:** whoever is in a plane or vehicle that blows up dies and is thrown out as a ragdoll. Whoever is hit by one is knocked down and run over, and gets up again if still alive.
- **Bodies:** the body stays exactly where and how it came to lie, and holds everything its owner carried, for anybody to take. Gravestone and body mods show how that should work for the player.
- **Seen from a drone:** the bodies round a strike show on its camera, so that kills can be confirmed.

**Chosen without asking, and built like this:**
- The countdown takes 30 seconds. Skipping means holding a button for a second, as somebody who dies shooting would otherwise skip at once.
- No revival after a direct hit from a shell or missile, in a vehicle that blew up, in lava or in the void. Everything else can be revived.
- A body stays for good until somebody takes something from it, then for 30 minutes more. Servers can change that. `keepInventory` still counts: the body then looks the same, but cannot be searched, and stays 30 minutes. (Agreed.)
- What is taken from a body is gone from it: no helmet, no rifle.
- On a thermal camera a body cools down over some minutes. Drones do not mark or count bodies by themselves.

**How:**
- Our own small ragdoll in `:core`: points joined by rods, which meet blocks and vehicles. The server decides where and how a body ends up, so it lies the same for everybody. Uniforms are already one mesh for each limb.
- Getting up glides from however somebody lies into one of two movements, from the back or from the belly, so it need not be animated for every pose.
- To learn from, for techniques only: [Sable: Ragdolls](https://modrinth.com/mod/sable-ragdolls), [Ragdoll Reactions](https://modrinth.com/mod/ragdoll-reactions) and [Sable: Ragdoll Corpse](https://modrinth.com/mod/sable-ragdoll-corpse). They stand on the physics engine Sable, for NeoForge 1.21.1. The third is all rights reserved: go only by how it plays.
- **Order:** lying down (15) is built; so are ragdolls for vehicles and blasts, the countdown and the defibrillator; and bodies.

## 15. Lying Down (built)
- `Z` lies down and gets up again; jumping or sneaking gets up too. It takes about half a second, in which no gun can be used.
- Whoever lies there crawls at about 0.75 blocks a second and can aim, shoot and reload. Held still, the ground steadies a gun like any other rest; otherwise the elbows still help more than crouching does.
- Bullets meet the whole body from head to feet, and only the head counts as the head. Splinters from a burst on the ground mostly pass over, those from a burst overhead do not.
- Launchers need somebody upright, as the blast behind them would burn the legs.
- **Left open:** with a wall close behind, the feet go into it, as the game itself allows when crawling.
- Whoever walks or runs upright and presses `Z` dives instead: a low leap the way they were going, forward or to the side, and a short slide. From a run it
  takes them about 2½ blocks, from a walk about 2. They are as low as somebody lying there from the first moment, and no gun can be used until they lie still.
  Crouching, standing still, walking backwards or slowed down by aiming, they lie down as usual.
