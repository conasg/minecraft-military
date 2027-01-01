# Vehicles

What every vehicle has to do, and how we mean to get there. Land vehicles come
first; sea and air should be able to reuse the same parts.

## Requirements

Agreed with the project owner.

- **Running gear:** any number of wheels (cars 4, APCs often 8) or tracks. Nothing may assume four wheels.
- **Suspension:** every wheel has its own, adjustable per vehicle.
- **Performance:** torque, speed and similar are set per vehicle.
- **Destruction:** a destroyed vehicle burns, blackens and cannot be used. The wreck stays in the world as one
  model per vehicle, not many parts. Aircraft can lose wings.
- **Disabled:** a damaged vehicle can smoke and stop working without being destroyed. It sits there, exposed,
  until someone slowly repairs it with a tool.
- **Windows** break, for example from an FPV drone or, later, gunfire.
- **Interior:** the game is mainly played in first person, so the driver sees a steering wheel or similar
  controls. There are several seats, and occupants can switch to a free one from inside.
- **View out:** may be limited to protect the crew. A tank may show the outside only through cameras.
- **Moving parts:** for example a turret aimed by another player, or an MLRS launcher raised by buttons on the
  outside. Firing pushes on the vehicle and its suspension.
- **Spawning:** vehicles are never carried in an inventory. A spawn controller builds them in a zone the player
  has marked out, on land or water, if there is room.
- **No locks:** anyone who can reach a vehicle can drive it, so capturing one is a matter of getting in.
- **Health:** an overall health number, with effects that worsen as it falls, as well as damage to single parts.
- **Collisions:** a fence breaks. A person is knocked aside and hurt. A tree stops anything but a tank. Vehicles
  push each other according to weight (built: each player's game moves its own vehicle and gives way by its own
  share), and any damage from that is generous to the driver. Drones hit, push against and land on vehicles.
- **Size:** full-sized, bulky military vehicles, not the small ones usual in Minecraft.
- **Fuel:** limited, refuelled from outside, and it makes a hit worse.
- **Ammunition:** carried in the vehicle and loaded from outside. It can explode when the vehicle burns.
- **Getting out:** always possible, including upside down, burning or against a wall.
- **Rolling over:** possible, with a way for players to right the vehicle.
- **Towing:** a disabled vehicle can be recovered by another.
- **Protection:** armour differs by side, and a closed vehicle shields its crew from blast, gas and radiation.
- **Ground:** mud, snow and sand grip differently; each vehicle has a depth of water it can cross.
- **Detection:** engine and exhaust show on thermal, and radar can see a vehicle.
- **Sound:** engine, tracks and gunfire, muffled for those inside.
- **Comfort:** a setting that reduces how far the view tilts and shakes with the vehicle.
- **Saving:** a parked, disabled or wrecked vehicle survives a restart. Wrecks are mined for iron, so they do
  not pile up for ever.

## Fuel

Built, in Modern Engineering. It counts whole litres; there is no liquid block. The numbers are in `Diesel` (`:core`), and
`DieselTest` checks that refining never makes power from nothing.

- One fuel, diesel, for every vehicle and generator, made two ways: from coal, or from crops (biodiesel).
- A Fuel Refinery does both: one coal makes 2 L, four crops make 1 L. It needs power, so the coal generator stays as
  the first source of power, and a diesel generator four times as strong joins it.
- Jerrycans carry 20 L by hand, or in a chest in the back. Hoppers put empty ones into a refinery and take full ones on to a
  generator. Tanks, a pump and pipes can follow.
- The truck holds 80 L: about 11 minutes flat out, or 14 km. New ones from the bay have a quarter of a tank. Hold a
  jerrycan and click to pour, sneak to draw fuel out. With one in hand you never climb in.
- A holed tank empties in under a minute, and the engine runs until it does. The fuller the tank, the faster a fire
  spreads and the bigger the explosion; jerrycans in the back add to it.
- `vehiclesNeedFuel` in `config/modern_warfare.json` turns all this off.

## Paint (built)

- Every vehicle leaves the bay in its factory finish: plain green for the army's, grey for planes, drab for helicopters. A
  Vehicle Paint Kit changes that to woodland, desert or arctic, or back. One kit paints one vehicle of any size.
- Hold it and right-click a parked vehicle. Planes and the Combat Drone keep a pale belly, helicopters are painted all over.
- A vehicle carries the emblem and flag of the team that built or last painted it (`Marking`). In camouflage they are in its
  dull colours. Players who play alone have none.
- Emblems: LARS on both sides of the launcher; HIMARS on both doors, though real ones have none; Leopard and howitzer on both sides of the turret, Gepard on its gun housings;
  Chinook on both sides near the front and of the tail; Apache halfway down the tail; A400M on both sides at the rear; Gripen and
  the two surveillance drones on top of the wings. Small flags on the fins of Gripen, Apache and A400M.
- None on the truck, Bradley, boat and attack drones, as in real life.
- The paint is saved with the vehicle and also shows from far away. Wrecks are black whatever they wore.

## Built so far

The utility truck: four sprung wheels, driving over natural terrain, two seats in the cab and four on benches in the
bed, an interior with a working steering wheel, an engine that changes gear, fences and low branches giving way,
people knocked aside, and turning it back over with a click. Built by a Vehicle Bay Controller, or placed by command. Vehicles bump into each other. Not
yet: towing.

It is modelled on the cargo Humvee. The bed has four places, and each takes a person or a
box: chest, barrel, copper chest, shulker box, lead chest or waste barrel. Click the bed with a box to load it, click
a box to open it, sneak and click with an empty hand to lift it off. Only shulker boxes come off full. Boxes and
contents are lost if the truck is destroyed. Uranium in the back irradiates people nearby unless it is in lead.

Damage: health, plus an engine, fuel tank, four tyres and five windows that break by themselves. Arrows break glass
and tyres but not steel; bullets, when they come, use the same rules. Blasts, crashes, long falls and fire hurt
everything. As health falls: a little white smoke (75%), a lot of white smoke (50%), black smoke and a dead engine
(30%), fire (12%, or 25% with a broken tank), then the explosion and the wreck. A blow that ought to destroy it leaves
it burning instead, unless it is overwhelming, so there are about 20 seconds to get out or put it out with water.

A held wrench mends the part you look at, then the worst one, then the bodywork. A wreck cannot be mended: hold a
pickaxe to it and it comes apart into iron and a little steel. An iron pickaxe takes about 17 seconds.

Checked with two real games on one server, each player driving in turn: the passenger and a bystander both see
smooth movement, including over a connection with an uneven delay of 40 to 110 ms. Someone standing in the bed is
left behind when the truck pulls away; only seats carry people. That check was made before damage was added.

## Design direction

Built and working in the prototype, apart from reuse, which is proposed.

- **A vehicle is data:** a definition lists its hull, running gear, seats, parts, performance and recipe. Code
  that asks "is this a tank?" is a mistake.
- **Physics is in `:core`:** a rigid body on independent suspension points. A wheel is one point; a track is a row
  of them steered by driving each side at its own speed. Recoil and blast are pushes at a point on the body.
- **Hit shapes are ours:** Minecraft gives an entity one upright box that does not turn. Use it only to find
  nearby vehicles, then test against the vehicle's own turned boxes, one or more per part.
- **Two kinds of damage:** every hit lowers the overall health, and also hurts the part it struck: engine, fuel,
  each wheel, each window, each weapon. Health sets the state below; parts decide what still works.
- **States:** working, damaged (smoking), disabled, wreck. Only a wreck is final.
- **Driving must feel immediate:** the driver's own game runs the physics and the server checks it, as Minecraft
  does with boats. With no driver, the server runs the same code.
- **Reuse:** vehicle cameras use the camera feed system, night sights are `VisionProfile`s, and blasts come from
  Overpressure.

## Controls outside the vehicle

Weapons that should not be fired from the cab are worked from a tablet paired with the vehicle, so that clicking the
vehicle still means getting in.

A wrench in hand already means "work on it" and never "get in".

## Main risks

- **One-block steps:** Minecraft's ground is all sharp ledges. Suspension has to smooth them without the vehicle
  floating or shaking. A large wheel and a long wheelbase help, but a full block is still taller than half a
  real APC's wheel. The prototype exists to answer this first.
- **Lag:** several players in one moving vehicle must each see it, and each other, move smoothly.
- **Interiors:** seats, view and body have to turn with the vehicle, with and without shaders.

## Building vehicles
The Vehicle Bay Controller is a desk. With no zone yet, its screen offers only MARK ZONE: the player clicks two corners
of the ground up to 48 blocks away, and the vehicle will face the way they are looking. The zone may be 40 blocks long
and must be within 40 of the desk. After that the zone's settings are behind the cog, with a plan drawn the way round
the player sees it; never ask players to work in compass directions.

The main screen lists vehicles under a tab for each `Blueprint.Kind`. Boats need a zone on water, everything else one on
land; those that do not suit the zone are greyed but can still be looked at. Materials go in when work starts and come
back if it is cancelled or the desk is broken. A truck takes 60 seconds and 80 E/t (only where the config requires
power) and costs far more than its wreck returns. Work pauses when something is in the way or power runs out.

## Order of work

1. Prototype (built): a plain four-wheeled vehicle, placed by command. Suspension, driving over terrain, two
   seats, switching seats, and a simple interior.
2. Damage (built): hit shapes, breaking windows, smoke, disabling, repair, fire and the wreck.
3. The spawn controller (built): see "Building vehicles".
4. The real vehicles below, one at a time (the LARS-2, HIMARS, Bradley, Leopard 2, Panzerhaubitze 2000, Apache, Chinook, A400M, Gripen and Gepard are built). Each brings the new parts it needs, rather than testing them on a plain one.

## Vehicles wanted

From the project owner. All need working controls, a first-person interior, a realistic crew and ammunition that is
loaded from outside. The order is proposed: each one reuses what the last one added.

| Vehicle | Crew | What it adds |
| :--- | :--- | :--- |
| LARS-2 rocket launcher | 3 | Six wheels, a powered launcher, one visible rocket per tube, aiming by tablet |
| HIMARS | 3 | A pod of guided rockets, explosive or tungsten, or one big missile; swapping whole pods |
| Bradley IFV | 3, and troops | Tracks, a turret with a stabilised autocannon, bullets that break glass, anti-tank missiles, armour |
| Leopard 2 | 4 | A tank gun and its shells, a loader, heavy armour, knocking down trees |
| Panzerhaubitze 2000 | 5 | Artillery shells, using the launcher's aiming computer |
| Flakpanzer Gepard | 3 | A pair of anti-aircraft guns, and a radar that rides on a turret |
| RIB, any type | 1, and passengers | Water |
| AH-64 Apache | 2 | Helicopter flight, a gun that follows the gunner's head, rockets and missiles |
| CH-47F Chinook | 25 | Two rotors, a cabin to walk about in while it flies, guns at the doors |
| Airbus A400M | 26 | Four propellers, a hold for vehicles, a ramp to jump from |
| JAS 39 Gripen | 1 | Jet flight, gravity bombs, HARM, and cruise and anti-air missiles launched from the air |

Next: finish the TB2 (what is left is at the end of its section), then the infantry weapons (`INFANTRY.md`). More vehicles, and what tanks should crash through, are on the list in `ROADMAP.md`.

## LARS-2 (built)

What the real one is. Sources disagree in places, and none found gives the order the tubes fire in.

- MAN 6x6 truck: 8.3 m long, 2.5 m wide, 3 m high, about 17.5 t, 80 to 90 km/h, crew of commander, driver and gunner.
- 36 tubes of 110 mm in two packs of 18, on a powered turntable over the rear axles. The gunner's station is between
  the packs. Elevation 0 to 50 or 55 degrees. Two jacks go down at the back before firing.
- All 36 rockets go in 18 seconds, to between 6.5 and 14 km. Reloading is by hand and takes 15 to 20 minutes.
- One radar truck, FERA, serves four launchers. It tracks rockets in flight and works out corrections.

How ours works.

- **Rockets:** the existing artillery rocket, loaded by hand at the back or front, one tube at a time (hold the button).
  A full tube shows its rocket, and each leaves from its own tube, one every half second, swapping between the packs so
  that the load stays balanced. Sneak with an empty hand to take one out.
- **Tablet:** sitting in the truck, or clicking it with the tablet, pairs them. The FIRE page works from 128 blocks. Click
  the map or a marker and it gives range, flight time and spread, warns of hills, and turns the launcher.
- **Three kinds of rocket:** explosive, incendiary and with mines, each with a nose of its own colour. Any tube takes any of them, and only the
  chosen kind fires. Change over with `R` or the ROUND switch in the gunner's seat, or with the button on the FIRE page; the launcher
  then goes to the new aim by itself. On the panel the tubes with the chosen kind are green, the others amber.
- **Incendiary and mines** open above the target (26 and 30 blocks up). On the flat path of the explosive ones they would never get high
  enough, so they leave steeply and their motors burn only as long as they need. All 36 drop 180 mines or some 1,800 burning pieces over the same
  patch the explosive ones spread over: about 24 blocks to each side at 450 blocks, and more from further away. What they do is in `INFANTRY.md`.
- **Gunner's seat:** movement keys turn and raise the launcher, jump fires. The panel says how far is left to go,
  and its buttons aim, stow, work the jacks and fire.
- **Jacks:** G, from any seat. It fires only with them down, and drives only with them up.
- **Correction, like FERA:** the last 36 hits stay on the map. Fire one, move the target, then fire the rest.
- **Safety:** it never fires through its own cab. The flames burn anyone within 7 blocks behind.
- **Spread:** 6 blocks plus 4% of the range. Range is about 265 to 2,350 blocks.
- **Hits:** the launcher can break by itself. Rockets still aboard blow up with the truck.
- Not yet: the roof machine gun, and other kinds of rocket such as mines and smoke.

## HIMARS (built)

What the real one is. No source found gives the size of its crane or how steeply it can point.

- M142, on an FMTV 6x6 truck: about 7 m long, 2.4 m wide, 3.2 m high, 16.25 t, 85 to 94 km/h. Driver, gunner and
  chief sit side by side in an armoured cab. It needs no jacks.
- One pod: six 227 mm guided rockets (GMLRS, 90 kg warhead, 70 km), or one ATACMS missile (610 mm, 214 kg warhead).
- Six rockets take 30 to 60 seconds. It swaps pods with its own crane in a few minutes.

How ours works.

- **Pods:** items, put down on the ground as a full-sized pod. Sneak and click with an empty hand to pick one up, or hit
  it. A part-used pod remembers what is left, and an empty one is refilled at a crafting table. A pod hurt badly
  enough goes up, with whatever is in it.
- **Crane:** G from any seat, or the button on the tablet's FIRE page. It fetches a full pod lying within about 5 blocks
  of the launcher, beside or behind the truck. If there is a pod aboard, that is put down first. With none to
  fetch, it only puts down. Pressed again, it stops. The truck cannot drive meanwhile. A lift takes about 25 seconds.
- **Gunner's seat:** the middle one. Movement keys turn and raise the launcher, and the screen shows its state.
- **Aiming:** pick a target on the tablet's FIRE page and press TURN TO TARGET, or fire from the gunner's seat: the first
  press turns the launcher, the next fires. It will not fire without a target, off aim, or on the move.
- **Rockets:** they always leave at a steep angle and burn for as long as the distance needs, then steer with small fins
  all the way down, so a launcher a few degrees off still hits. Spread is 2 to 3 blocks. A new target needs no
  correction shots.
- **The test for a hit** is `HimarsTest` for every range, and `vehicle_hits_what_it_aims_at` in the game.
- **Tungsten airburst:** a pod with grey bands. Its rockets burst 9 blocks above the target and throw out thousands of tungsten balls, as
  the real M30A1 does. They dig no crater and leave walls standing.
  - **People:** whoever is struck goes down, whatever they wear. How many balls come their way depends on the distance and on how much of them
    shows, and the rest is luck. Under the burst hardly anybody gets away, at 35 blocks about half, at 55 one in ten, beyond 64 nobody is struck.
  - **Cover:** walls, earth and armoured vehicles stop them. Glass and leaves do not. Lying down helps further out.
  - **The blast** is a danger of its own, but only close by.
  - **Vehicles:** a truck near it burns, and a Bradley is knocked out. A tank only lets them in through the roof, close under the burst: it loses
    its sights and some health, and its crew may be struck. Real ones would hardly get through a tank at all.
- Not yet: cluster bomblets for the missile.

## What every vehicle has

- **Seats:** you sit where you look when you right click, or in the nearest free seat.
- **Windows:** B opens or shuts the window beside your own seat. A lowered window cannot be broken.
- **Shelter:** arrows and claws reach the people inside only through a broken or lowered window, or an open ramp. A
  truck's cab halves a blast; a shut Bradley keeps out nearly all of it. The Bradley's small windows are armoured glass, which can be shot out.
- **Head lamps:** H, from the driver's seat. Blocks cast shadows in the light; creatures and vehicles do not yet.
- **Smoke grenades** (if it has tubes): N, by any of the crew, fires all that are loaded. Load them by hand from outside.
  A vehicle from the Vehicle Bay comes without any.

### Keys and getting out

- Each seat has its own keys, in five groups in the game's Controls menu, and all of them can be changed. While somebody sits
  there the game's own keys on the same buttons do nothing: E slides the helicopter and does not open the inventory.
- The few keys that are of use at the moment come up at the bottom left, at most three: throttle, then "look up", then
  wheels up, and so on. A line turns green when its key is pressed, leaves by itself after twelve seconds, and never comes
  back once the key has been used three times or the line ignored six. Nothing is said while a missile is coming.
- K lists every key of the seat. `/vehicle_hints off` silences the short hints, `reset` starts them again.
- F gets out, only where the vehicle stands on the ground or in water. Sneaking never does. The Gripen's pilot can eject.
- In creative mode hitting a vehicle removes it only when nobody is aboard, and not in the second after somebody got out.

### Map in the cockpit

- It shows 80 blocks to each side, turns so that the vehicle always points up, and has an N on the edge where north is. The
  minimap turns too, with whichever way the vehicle points or, on foot, the player looks. The tablet's CFG page can set it
  back to north up. The big map always has north up.

### With other players

Tried on a real server with two games and 90 ms of delay between them. Other people's vehicles stay about a tick behind
the newest report and are drawn evenly, however unevenly the reports come in. Whoever drops out of the game aboard a
vehicle gets their seat back when they return, or a parachute if it is gone and they are in the air. The same goes for
leaving a single-player world in flight. Nobody sees the name tags of their own crew, which hung before the instruments.
A vehicle is only drawn as far away as the server's view distance reaches; sights and radar know of it further off.

### Parachute

- Has a slot of its own above those for tablet and radio, so it goes over any armour. Using it from the hand puts it on.
  Everybody sees the pack, which hides a radio. Made of wool, string, leather and an iron ingot. Space opens it while falling. It sinks 3.4 blocks a
  second, goes where the movement keys say at up to 4.5, and lasts 40 jumps. Wool mends it.

### Lights of an airfield

- H switches on an aircraft's landing light, which reaches 125 blocks, and its small lamps: red on the left, green on the
  right, white behind, and flashing ones. The plane's landing light only shines with its wheels down.
- The Runway Light is a block. Right-click changes its colour, a redstone signal puts it out, wheels roll over it, and its
  glow can be seen from 400 blocks away.

## Bradley (built)

What the real one is. Sources disagree about its weight, fuel and how many soldiers it carries.

- M2A2: 6.5 m long, 3.2 m wide, 3.0 m high, 25 to 33 t, about 64 km/h, 600 hp diesel V8. Six road wheels a side.
- The driver sits at the front left with the engine to their right. Gunner and commander share a turret set right of
  the middle. Six or seven soldiers sit in the back and leave by a ramp that has a small door in it.

Four stages, each playable:

1. **Tracks and hull (built).** It steers by driving one track faster than the other, turns where it stands, crosses a trench
   two blocks wide and hardly notices soft ground. Every link is drawn and follows the road wheels. A track can be
   broken; then that side only drags, and it goes round in circles until someone mends it. Three crew and six soldiers. The
   ramp opens and shuts with a right click from outside or G from any seat, and shuts itself when it drives off. You can
   walk up it into the back (crouching, as the roof is low), are carried along while it drives, and sit in whichever seat
   you click. Every seat has a window with its own armoured shutter. Eight smoke grenades make one wall of smoke in front.
2. **Turret and autocannon (built).** Right click in the gunner's seat puts an eye to the sight. The mouse aims, the left
   button fires, the wheel zooms (2, 4 and 12 times), C is thermal and R changes shells. The gun stays on its line while
   the vehicle moves, and allows for range and fall by itself; leading a moving target is up to the gunner. Marks round
   the cross show where the gun really points. It holds 75 armour-piercing and 225 explosive shells, in boxes of 25,
   loaded by clicking it or from any seat. A new one from the Vehicle Bay comes empty. The machine gun beside
   the cannon fires with the jump key, 750 a minute from a belt of 800 (boxes of 200). It kills in about three hits and
   goes through a car door, but does nothing to armour. Z goes from the wheel straight to the gunner's seat and back.
   The commander opens the same sight with a right click. While the gunner is at the gun the commander watches what the
   gunner looks at, with a zoom and thermal view of their own. Holding the fire button for half a second takes the gun, and
   leaving the sight gives it back at once. The gunner cannot take it. With no gunner at the sight it is the commander's
   straight away. After the gun changes hands, a trigger that was already down must be let go before it fires.
3. **Armour by side (built).** Steel has a thickness on each side: 60 mm in front, 30 at the sides, 25 behind and 15 on top.
   A shell must get through it, and one that comes in at a slant has more to cross, so turning the nose about 20 degrees
   aside helps and turning it further shows the thin side. The turret's armour turns with the gun. About 46 armour-piercing
   shells in the front wreck a Bradley, against 16 in the side. One that gets through also hurts whoever is behind it.
   Every small window is armoured glass that breaks after five bullets; shots then come in until its shutter is closed. A
   wrench mends it.
   What is made to stop tanks (tank shells, TOW, Hellfire, the anti-tank launcher) knocks a Bradley or a howitzer out with the
   first hit that gets in: engine and turret are dead and it burns, with 15 to 20 seconds to get out.
4. **TOW missiles (built).** R goes on from the shells to the missiles, and the launcher swings out from the turret in two
   seconds. Each click fires one. It flies to wherever the cross is, so the gunner keeps the cross on the target until it
   strikes. Up to 110 blocks a second, 400 blocks of wire. The vehicle must stand still: if it rolls away, the gunner
   leaves the sight or the sight swings far off, the wire is cut and the missile falls. The launcher folds by itself afterwards.
   Under 20 blocks it does not go off. One hit wrecks a truck, and leaves a Bradley burning with a few seconds to get out.
   The jet goes on through about three blocks of stone. Two missiles are loaded one at a time, from outside or from the seats in the back,
   with the launcher folded. The blast out of the back burns whoever stands there.
   Armoured vehicles have no defence against one yet except smoke, which hides them from the gunner.

## Leopard 2 (built)

What the real one is, from its makers and the Canadian and Danish armies' pages about the 2A4.

- 7.7 m long, 9.7 m with the gun forward, 3.7 m wide and 55 t. A 1,500 hp V12 diesel, seven road wheels a side, 1,200 l of fuel.
- A crew of four: the driver at the front right, the gunner and commander on the right of the turret, the loader on the left.
- A 120 mm gun with 42 rounds: 15 in the back of the turret and 27 beside the driver. Not confirmed: how far the gun tips
  up and down (we use -9 to 20 degrees) and how long loading takes.

How ours works:

- **The gun.** HEAT explodes and is for buildings, trucks and people. SABOT is a steel dart that goes through walls and
  armour and does not explode. Each round is loaded one at a time, and R changes the kind, which means loading again.
  The whole tank rocks back when it fires, and the blast at the muzzle hurts whoever stands there.
- **The loader.** With anybody in the turret a round takes 8.5 seconds. A player in the loader's seat who holds the attack button
  does it in 4. The round is seen going from its rack into the breech. Z goes from the wheel to the gunner's, loader's
  and commander's seats and back, so that one person can do it all.
- **Armour.** 600 mm in front, 80 at the sides, 45 behind and 40 on top. Its own rounds hardly hurt it from the front, and up to
  three from the side or behind finish it. Each that gets in breaks something that matters: a track, the engine, the turret
  or the fuel tank. An autocannon has to get behind it.
- **Trees.** A tree falls the way the tank is going, and its logs lie where it lands. It hurts anybody under it. Leaves
  that grew there are what make it a tree. Anything else built of logs is a wall, see below.
- **Walls.** Whatever fells trees also goes through buildings. Wood, glass, bars, doors, furniture and lamps hardly slow it
  (block tag `tank_crushes`). Cobblestone, sandstone, terracotta, mud bricks, furnaces and every thin wall block take most of
  its speed and need a run-up of 3.5 blocks a second (`tank_smashes`); two blocks thick, they stop it. Stone, bricks, stone
  bricks, concrete and metal blocks always do. Full blocks and stairs low enough to climb are a step or a bridge, and bear
  it. What it breaks is rubble, but containers spill what is in them.
- Rounds left inside go off when it is wrecked. Sixteen smoke grenades. It has the Bradley's engine sound.
- Not done: digging in, a machine gun on the roof, and deep water.

## Panzerhaubitze 2000 (built)

What the real one is, from its makers (KNDS) and the Bundeswehr's page, with gaps filled from other public pages.

- About 11.7 m long with the gun forward, 3.6 m wide, 3.1 m high and 56 t. A 1,000 hp diesel at the front, the driver
  at the front right, seven road wheels a side.
- A crew of five: commander, gunner, two loaders and the driver. Three can work it.
- A 155 mm gun 52 times as long as it is wide, which tips from -2.5 to 65 degrees. 60 shells sit in an automatic store in
  the hull, and the charges behind them are loaded by hand. Three rounds take about 10 seconds. It can fire several
  shells on different arcs that land together.
- Not confirmed: how many can land together (we allow five), the hull's length alone, and the details of its rear door
  and muzzle brake.

How ours works:

- **Far targets.** The tablet's FIRE page aims it as it does the rocket launchers, from 150 blocks to about 2,600. It picks
  the lowest of four arcs that clears the hills, so it can shoot over them. No jacks, but it must stand still.
- **Together.** "LAND AT ONCE" throws the first shell high and each one after it lower and quicker. How many fit depends on
  the range and on how fast the crew loads, and the button says how many. "NON-STOP" fires until told to stop.
- **Near targets.** At the sight it fires straight, like a tank, and stops whatever the tablet had told it.
- **Loading.** Somebody has to be in the turret. A shell takes 6 seconds, and 3 with both loaders holding the attack button.
- **Armour** is thin (35 mm in front): it stops bullets and splinters, not shells. It should stay behind a hill.
- It has no machine gun. It carries eight smoke grenades and has the Bradley's engine sound.
- Ranges, loading times and how much a shell destroys are the game's numbers, not the real ones.
- **Shells.** It has room for 48 explosive shells, 12 incendiary ones and 12 with mines (see `INFANTRY.md`). Change over with the ROUND switch on the gunner's
  panel, the button on the tablet's FIRE page, or `R` at the sight.
- Not done: guided shells, and filling the store through the rear door.

## Flakpanzer Gepard (built)

What the real one is:

- The hull of a Leopard 1: 47.5 t, 830 hp, 65 km/h, 7.68 m long with the guns forward, 3.27 m wide, 3.29 m high with the
  radar folded and 4.03 m with it up. Crew of driver, gunner and commander.
- Two 35 mm Oerlikon KDA guns outside the turret, 1,100 rounds a minute together, with 640 anti-aircraft and 40
  armour-piercing rounds. They go from 10 degrees down to 85 up.
- A search radar on an arm at the back sees 15 km. A tracking radar sits in front, and a computer lays the guns.

What ours does:

- **Guns:** 1,200 rounds a minute, as each game tick fires one. The two take turns, and their shells cross at the distance
  of the target. HE bursts on what it hits; AP goes through light armour, never through the front of a tank.
- **Radar:** `G` or a switch in the turret raises it, which takes 2 seconds. It sees 500 blocks all round, tells the crew of
  an aircraft that it does, and others hear it. It runs with nobody at the wheel, as long as there is fuel and the turret
  works. Everybody sees the arm go up and the antenna turn.
- **Friend or foe:** a friend is a blue ring marked FRIEND, anything else a box, on the radar screen and in the sight. A friend is an
  aircraft with a teammate aboard who has a radio or transponder switched on, or one of the team's own drones and missiles that
  answer. Everything else is unknown, also a teammate without a radio. A friend gets no aiming ring, and the sight says
  HOLD FIRE while the guns point at one or where it is about to be. They still fire if the trigger is pulled.
- **Aiming is by hand.** The sight puts a box round everything the radar sees, and a ring ahead of the one nearest to the cross.
  With the cross on the ring the shells meet it. The real one's computer does this by itself; here it is the gunner's
  job, so that flying well against it is worth something. Without the radar there is no ring.
- **Alone:** `Z` goes from the wheel to the guns, then to the commander's seat with the radar screen, and back.
- **Armour** is thin. Any anti-tank weapon stops it.
- The tracking radar is only for show: it does not turn by itself.

## Working interiors

- Every panel shows what the vehicle is really doing. The driver has a speedometer, revs, fuel and engine dials, warning
  lamps and a screen with the gear and where the gun points. The gunner sees the turret, the shells and the range. The
  commander has a map of the land within 80 blocks, the vehicle's condition and how many crew are aboard. The loader
  sees which round is wanted and how far it has got.
- Look at a switch and press the use button to work it. The keys still do the same. Headlamps, shutters and smoke are on
  the panels; the gunner and commander can also change the kind of shell and turn the gun to the front, but only while
  nobody is at the sight.
- The pedals, gear lever, gunner's hand grips and breech lever move with what they belong to. The handwheel, fuses,
  radios and other fittings are only for show.
- If the turret is broken, the gunner's and commander's screens go dead.
- The crew look out through narrow periscopes, each at the height of the eyes behind it, not through windows. They are a
  little larger than real ones so that it can be driven. They show only from inside; outside there are just the
  periscopes' heads on the roof. The commander's must stay above the turret's roof, or they look in under it.
- The layout of the panels is our own. Public pages (Army Recognition, Tank Encyclopedia, Army Technology, inetres,
  Wikipedia) only confirmed where the crew sit, the sights, the breech between them and the ammunition behind a door.
- The utility truck has the gauges that the Humvee's operator's manual (TM 9-2320-280-10) lists: speed, fuel, oil
  pressure, engine temperature and volts, and no rev counter. The manual gives no positions, so where they sit is ours.
  The lamps are for the headlamps, parking brake, low fuel, engine and flat tyres. A crank on each door winds its window,
  the horn is in the steering wheel, and the parking brake goes on when nobody drives. The passenger has a map screen.
  The radio, the second gear lever and the heater are only for show.
- The HIMARS's driver has the gauges that the operator's manual of the lorry under it (TM 9-2320-365-10) lists: speed, fuel,
  oil pressure, water temperature, volts and brake air, and no rev counter. The real one chooses gears with push buttons,
  so ours has a small display of the gear above some; they are only for show. A flat tyre lets the air out.
- The gunner's screen shows the launcher from above and from the side, with a thin line where it has to go, what is left
  in the pod, how far off the target is and what is wrong. Four buttons turn it to the target, lower it for the road,
  work the crane and fire one rocket. They do what the keys and the tablet do, so the target is still picked on the
  tablet. The chief has the map, with the launcher's condition, rockets and target beside it. No source shows how the
  real launcher's panel is laid out, so all of that is ours.
- The LARS-2's driver has speed, revs, fuel, temperature, oil and brake air, a gear lever and a clutch pedal. No source found
  lists the real gauges, so these are what any lorry with a gear lever and air brakes needs. The commander has the map.
  The gunner's panel stands on the turntable and turns with them. It is the HIMARS's, with all 36 tubes on the screen and
  a button for the jacks in place of the crane's. The two grips, the radio and the clutch are only for show.
- The Bradley's driver has speed, revs, fuel, oil, temperature and volts, and switches for the lamps, shutters, ramp and
  smoke. Gunner and commander sit on either side of the breech, each with a panel and hand grips. The gunner's screen also
  says what the missile launcher is doing. The soldiers share a map on the wall behind the turret. Each has a switch for
  their own shutter, and there is one for the ramp on both sides of the door. All of the crew and soldiers now look out
  through narrow periscopes at eye level. Folded, the missile launcher covers the gunner's left one. The layout is ours;
  the radios, fuses, eyepieces and handwheel are only for show.
- The Panzerhaubitze's driver has the Leopard's place. The gunner's screen shows the gun from above and from the side, with
  a thin line where it has to go, how far off the target is, the shells left and what keeps it from firing. One button
  turns the gun to the target picked on the tablet, one fires a single shell and one turns the gun back to the front.
  The commander has the map, and each loader a panel that says what to load and how far it has got. Shells come up on
  a tray beside the breech, and the charges stand in racks across the back. When the gun points high, its breech sinks
  into a dark opening in the floor. The layout is ours; the lift and the racks do not move or empty.
- Left for later: cabin lights, a cabin that shakes, sparks and flickering when hit, and live camera pictures.

## AH-64 Apache (built)

- Public figures (the US Army, Aerospaceweb, GlobalSecurity, Army Recognition): two seats one behind the other, a hull
  of about 15 m, four blades 14.63 m across, 293 km/h at most, a climb of about 13 m/s, about 7.3 t. Ours has the size
  and weight, but tops out at 45 blocks/s (162 km/h), so that land and other players' games keep up.
- W and S fly ahead and back, A and D turn, Q and E slide sideways, Space climbs and Left Shift sinks. With
  no key pressed it comes to a stop and keeps its height, as a real one can hold itself in a hover.
- There is no way out in the air: no ejection seats, so the crew land it or go down with it.
- The rotor needs 8 s to start. It lifts along its own axis, so to go anywhere the machine leans that way.
- The blades cut leaves. Anything harder breaks them, and they kill whoever walks into them. The bay asks for a zone the
  blades fit in.
- Damaged engines lift less. Below about half power it cannot hover and sinks slowly, but keeps its height while it
  flies on, as moving air helps a rotor.
- Without engines it glides down at 6.6 blocks/s, the falling air turning the rotor. Jump close to the ground spends the
  rotor's speed on a soft landing; too early and there is nothing left.
- Without its tail rotor it spins against the main one. Without the main rotor it falls.
- Destroyed in the air it does not blow up there. It falls burning, at the speed it had, and explodes and starts fires
  where it lands. A hard crash, or any crash while it burns, does the same.
- Radar sees it once it is more than 4 blocks up, under AIRCRAFT. A missile bursts beside it and its pieces strike what they
  happen to strike. Of ten hovering ones hit by one real missile each, seven lost the tail rotor and one lost both
  engines. After 13 s, six were still in the air, one was down in one piece and three were burning wrecks.
- The crew have a horizon, speed and height on one screen and the map on the other. The same numbers float in front of the
  eye, as the real crew's helmets show them. What the real screens look like is not public in detail, so ours are our own.

### Its weapons

The owner asked that one person must be able to fly and fight, for the sake of the game. Real crews can do that too: the
gun follows whichever helmet has it, and either seat can fire anything.

- **Alone**, the pilot has the gun, the rockets and the missiles, all from the pilot's seat. **With a gunner**, the gunner has
  the gun and missiles and the pilot the rockets and missiles, each with their own aim, both at once. When the gunner's
  seat empties the pilot has the gun back by itself.
- Aiming is looking. Left click fires, R changes weapon, N throws out decoys. Right click looks through the camera in the
  nose, which zooms (wheel) and has a thermal picture (C). Flying goes on as before.
- **Gun:** 30 mm, 300 rounds, ten a second, 86 degrees to either side and 60 down. Bursts like the Bradley's shells.
- **Rockets:** 38 of 70 mm in two pods. They go where the nose points, so holding the button brings the nose round to where
  the pilot looks, then fires. From a hover that takes up to 3 seconds. The pods tip 20 degrees up and down.
- **Missiles:** 8 Hellfires. Keep a target in view for 0.8 s and it is locked: vehicles, drones, monsters and players who are
  not in the same team, or else the spot looked at. After that it needs no help. It climbs and comes down from above.
- **Decoys:** 8. One press throws four flares with foil in under a second, left and right in turn. One Chaff Module fills four.
  They fool anti-air rockets and other helicopters' Hellfires. Thrown one to one and a half seconds before the rocket
  arrives they work about four times in five or better. In a hover there is more time; at speed, decoys thrown early are
  left behind. A rocket fooled at the last moment bursts too far off to hurt, and a fooled Hellfire swerves past and breaks up.
- **Warnings:** "RADAR SEES YOU" with one chirp, "LOCKED ON TO YOU" while somebody aims a missile, then "MISSILE IN 4" with
  beeps that hurry, and "DECOYS NOW" at the right moment. An arrow points to each: up is where the player looks, down is
  behind them. Both seats get them. Radars on the crew's own side do not count. Guns, lasers and wire-guided missiles
  give no warning.
- Loaded from outside or from the seats, but only on the ground. One from the bay comes empty.
- In third person the view is over the top of the machine, so that the crosshair is clear of it.
- Sounds are borrowed for now: the Bradley's cannon a little lower, and the TOW's launch, higher for rockets.
- Not yet: other kinds of rocket.

## CH-47F Chinook (built)
It carries troops and stores. Britain and Germany fly it. No national markings.
- **Two rotors** that turn against each other, so there is no tail rotor to lose. Losing either one is fatal.
- **Seats:** pilot (right), co-pilot, three gunners and twenty soldiers along the walls. A chest can be tied down in place of each soldier.
- **One long room:** the ramp leads to the cabin and the cabin to the cockpit, high enough to stand in. `F` gets you up from any seat, always inside, also on the ground. In and out goes by the ramp.
  A right click on the hull from outside opens it.
  Look at any free seat and right-click to sit down. The ramp also opens in the air, so people can jump out with parachutes.
- **On your feet in the air:** your view tilts with the floor and sways a little, so it never leaves the cabin. *Distortion Effects* in the game's accessibility settings turns the swaying down.
  Steady flight only makes you lean. Hard braking sends you sliding until a wall stops you, and a floor that drops away leaves you floating for a moment. It does not hurt.
  Nobody goes through a wall, whatever happens. Off the open ramp you can fall, and then you keep the helicopter's speed. Everybody sees you where you really stand inside.
- **Two pilots:** both front seats have controls. Whoever sits there alone flies. With two, the one who flies keeps the controls until
  the other presses `C` to take them, or is left alone up front. The A400M does the same.
- **It holds its hover** while a player is aboard and nobody is at the controls. The display says HOLDING HOVER. So one person can fly there, go to a gun and go back. The Apache does the same.
  With nobody aboard the engines stop and it sinks.
- **Three machine guns** (the 7.62 mm one the armoured vehicles have): left window, right door, and over the ramp, which must be open. Whoever sits behind one fires it, and all three can fire at once.
  They share 1800 rounds. Right click leans in for a closer look. `Z` goes from the controls to the guns in turn and back.
- **Decoys:** 12, thrown by the pilots or a gunner.
- **It needs a build zone of 31 by 19 blocks**, as the blades reach far out at both ends. The largest zone is 40 by 40.

## Airbus A400M (built)

The big transport of the European air forces. The outside is about 80% of the real size (36 long, 34 across), so that it
fits the world. The hold inside is 3.6 wide and 3.3 high, for vehicles at their full size.

- **Flying it:** as the Gripen: it flies where the pilot looks. It is heavy and slow to turn, but takes off and lands in
  well under 100 blocks. There is no afterburner. `G` works the wheels, `B` the ramp. It holds its height on two engines and
  sinks on one. A vehicle in the hold makes it slower to speed up.
- **Autopilot:** when the pilot gets up in the air it keeps its heading and height, as long as somebody is aboard, also in
  a vehicle in the hold. So one player alone can fly there, walk to the back and jump. Once empty, it goes down.
- **Getting in and out:** by the ramp, or by the crew door on either side up front: a right click on it takes you through, while
  the plane is parked. The largest load leaves the space behind those doors free, so there is always a way out. `F` gets you up from any seat, always inside.
  There are 24 seats along the walls of the hold.
- **Cockpit:** six steps lead up to it from the front of the hold, through an open doorway. Right-click a front seat to sit down.
- **Nobody has an ejection seat.** People jump from the ramp and open a parachute.
- **Vehicles:** the truck, LARS-2, HIMARS and Bradley fit. The tanks, the howitzer and the Gepard are too heavy (32 t at
  most) or too wide. Two shorter ones go in one behind the other.
  - The ramp guides whoever drives up: it brings the vehicle into line and slows it down inside.
  - A vehicle that has stopped in the hold is tied down with straps. The seats beside it fold up.
  - To drive off, land, open the ramp and step on the pedal. In the air it stays tied down.
  - Its guns and jacks do not work in there. People can sit in it, get out beside it and walk past, where there is room.
  - The ramp does not close on a vehicle.
  - If the plane crashes, what is in it is lost too.
- **It needs a build zone of about 36 by 38 blocks.**
- **Left to do:** two real players over a slow connection; dropping a vehicle by parachute.

## JAS 39C Gripen (built)

- Public figures (Saab, Aerospaceweb): one seat, 14.1 m long, 8.4 m across, 6.8 t empty, a short take-off, wheels stressed
  for landing on roads. Ours has the size, weighs 8.5 t and tops out at 78 blocks/s (280 km/h), so that land can keep up.
- **It flies where the pilot looks.** The plane banks, pulls and levels out by itself. W and S are the throttle, which stays
  where it is left: full thrust at 80 %, a short stop, then the afterburner. S past zero opens the airbrakes. A and D
  roll it by hand, or steer the nose wheel. G works the wheels. Holding Left Alt looks around without steering.
- **Take-off:** hold W, and at about 85 km/h look up a little. About 60 blocks from standing still with the afterburner.
- **Landing:** throttle back, wheels down below 160 km/h, look at the start of the runway, level out just above it. S and
  jump brake; the front wings tip over to help. S at a standstill rolls it slowly backwards.
- Below 20 blocks/s the wings no longer carry it: the nose drops until it is faster. The harder it turns the faster it
  must be, and turning costs speed. At cruising speed it pulls about 3.6 G and turns a right angle in two seconds.
- Without its engine it glides. With one wing gone it rolls and falls. Belly landings are possible, if gentle.
- **Left Shift and X together eject the pilot**, at any height and also on the way down after being shot down. The seat costs
  two hearts but never the last of them, throws them some 16 blocks up, and drops away as the parachute opens. The plane
  flies on, noses over by itself and burns where it lands.
- With the tablet, the inventory or any other screen open it holds its course, and levels out if it was sinking.
- Water is as hard as ground to something fast. Ditching slowly only gets it wet.
- The display shows the horizon, where the plane really goes (the ring) and where its nose points, and warns TOO SLOW, PULL UP
  and WHEELS ARE UP.
- **Land:** new land is made equally fast on all sides of a player, which left a pilot in unexplored country 4 to 6 chunks ahead at
  full speed. The server now makes a lane in front of the plane first, and in the same flight there were always 10.
- The jet is heard late, from where it was, higher as it comes and lower as it goes: the whine in front, the roar behind.
- Mist trails from the wing tips when it pulls hard, and hot air shimmers behind the nozzle.
- What the real screens look like is not public in detail, so ours are our own.
- **Weapons.** One pilot has them all: R changes, left click fires, right click looks through the camera under the nose while
  the plane flies on the way it was going, N throws decoys. They only work in the air, and are loaded on the ground by
  clicking the plane with them.
  - *Air-to-air, 4.* The anti-air batteries' own rocket (same item), but already high and fast. It locks onto the flying thing
    nearest to where the pilot looks: planes, helicopters, drones, missiles and monsters, never the pilot's own team. The
    sight flies the shot beforehand and says OUT OF REACH if a target that does not turn would get away. A hard turn at the
    right moment still saves it about half the time from near, more often from far.
  - *HARM, 2.* Flies to a radar on the ground that the plane hears, up to 700 blocks away. Switched off in time, the radar is
    missed by 7 blocks.
  - *Cruise missiles, 2.* The launcher's own item, with whatever the Assembly Bench put in it. It goes to the target on the
    tablet's FIRE page, in any direction, or else to the place the pilot looks at. 90 to 4000 blocks.
    DRAW ROUTE on that page sends it round air defences, as on a Strike Monitor. A place marked by looking is flown to directly.
  - *Bombs, 4.* A new item that takes the warheads of a cruise missile at the Assembly Bench. The mark on the display shows
    where one would land. Below about one second of falling it is a dud, so that it cannot take the plane with it.
  - *Gun, 120 rounds.* A fixed 27 mm under the left of the belly, 20 shots a second, so six seconds in all. Its shells keep the
    plane's speed. A cross shows where they go. For something that flies, a ring shows how far ahead of it to aim: with the
    pilot's eye on the ring the nose follows, and the gun trims the last 3 degrees. Good to about 300 blocks.
- Its radar is off until the pilot switches it on (B, or the switch on the dashboard). It sees what flies up to 600 blocks away
  within 60 degrees of the nose, and not through hills. The right-hand screen becomes its scope.
- A radar that is on is heard: twice as far as it sees by whoever it shines on, and 0.6 times as far by anybody else. The
  plane always listens. One bearing gives only a direction; flying on until it has turned by 7 degrees gives the place, which is
  kept for 15 minutes for things on the ground. Hearing works through land that is not loaded, so a base can be found with
  nobody at home. The marks are on the display, the scope and the tablet's maps.
- Air defence radars listen too, also while they are silent (EMCON), as long as they have power. The monitor draws a line
  toward each radar it hears, or marks the place if two radars that stand well apart both hear it. Nothing fires at a bearing.
- **What the crew hear.** No public description of the real Gripen's sounds was found, so the tones follow what is told of the
  F-16's by people who simulate it. The voice is a set of clips made for this project. It says one word at a time, the most urgent first:
  - *Pull up*: about to hit the ground. It cuts off any other word, silences every tone and repeats until it is over.
  - *Terrain*: a hill rises ahead, up to 6.5 seconds away. It becomes *Pull up* 2.2 seconds before.
  - *Missile* when one is fired at it, *Counter* when it is time for decoys. After a throw *Counter* waits 2.5 seconds.
  - *Engine fire*, *Engine out* (of the Apache's two, one is enough), *Warning* (a wing or rotor gone, or hardly anything left).
  - *Altitude*: low and still sinking.
  - *Chaff, flare* for each throw, then *Low* with two or fewer left, or *Out*.
  - *Lock* (its own missile has its target), *Caution* (damage, a leak, forgotten wheels), *Bingo* (fuel below 15 %).
- The Apache leaves out *Terrain*, as it flies between hills all day, and *Chaff*. A landing at normal speed is never *Pull up*.
- There is one kind of decoy in the game and it works against every missile, so the plane says both words.
- Tones of the Gripen: a chirp twice for a new radar, high for one in the air and low for one on the ground; a fast buzz while
  somebody aims a missile; two seconds of beeps when one is fired, then lower beeps that hurry as it nears; slow low beeps
  shortly before a stall; one soft note for something new on its own radar. The air-to-air missile growls when it catches
  something and rings clearly once locked. The Apache keeps its own tones, with the slow beeps for a rotor losing speed.
- The crew of an aircraft are warned of another plane's radar that sees them just as of one on the ground.
- A plane shot down or crashed with everything aboard explodes hard: all of it goes up.
- Borrowed for now: the TOW's launch and the shells' whistle.

## RIB (built)

What the real ones are: a hard V-shaped bottom between two tubes full of air, 6 to 9 m long, a console to stand or sit at,
seats that people ride astride, and one or two outboard motors. With 30 to 45 knots they are the fast boats of navies,
coastguards and lifeboat crews. Ours is no particular make.

- 6.5 blocks long and eight seats in four rows of two. The helm is on the left in front, the navigator beside it with the
  chart screen. Z goes from the helm to the navigator, then to the rows behind.
- **On the water.** It floats because each piece of its bottom is pushed up by how deep it lies, so load, waves and a holed
  tube tip it by themselves. Opening the throttle lifts the bow, and at about 8 blocks/s it climbs onto the water and skims.
  Top speed is 20 blocks/s (72 km/h), after some 9 seconds. It leans into a turn and slides outwards a little. It has no
  brakes: it runs on for a while, and S goes astern.
- **Waves.** The game's water is flat, but the boat is not: it rides small waves, higher at sea than inland and higher still
  in rain and thunder. With nobody at the helm they stop, so that it can come to rest.
- **Ashore.** It slides up a beach and sticks when its screws are out of the water. Crouch and right-click with an empty
  hand to push it off. The motors do nothing on land.
- **Damage.** Shots let the air out of a tube, and it lists to that side but stays afloat. A lost motor halves the pull.
  A burning boat is not put out by the water around it. A wreck sinks.
- F gets out at any speed up to 8 blocks/s, over the side. Swimmers climb in with a right click.
- **Building.** At the Vehicle Bay, under the tab for boats, with a marked zone that has water in every block under the hull.
- W and S, A and D, H for the lights and navigation lights. The horn and the lights are also on the console.
- Foam is thrown up at the sides, more on the side it leans to, and in bursts when it slams into a wave. Behind it lies a
  wake of three stripes that falls apart after 7 seconds.
- Borrowed for now: the truck's horn, and the game's splash when it slams.
- Not done: a machine gun on the bow, and lifting it out of the water onto a trailer.

## Recon Drone (built)

A tail-sitter with a fan in a ring, modelled on a real type but without any maker's name. It takes off and lands standing
on its tail, and lies on its wings in between. Nobody sits in it: it flies itself, and somebody can take over.

- **Landing Pad:** where it stands, in the open. Two by two blocks from one item, and the drone stands in the middle. Laid
  in a hole two by two and one deep it is level with the ground; anywhere else it is a thin plate on top. The pad fills its tank from a store of 60 l (pour diesel in with a
  jerrycan), and a drone standing on it belongs to it. It always comes back there; without a pad it lands where it started.
- **By hand:** it is too big to carry and there is no opening roof. Click it to take hold of it, walk, and click again to
  let go. That way it goes into any hangar with a door four blocks high. Near a pad it rolls into place by itself.
- **Recon Drone Monitor:** a wall screen like the others, up to 6 by 4 blocks. Cable it to one or more pads. Everybody in
  the room sees on the wall what the drone's camera sees, with its readings and a small map, or the route map while
  somebody works on it. Right click to work at it. The map takes clicks, or a line drawn by hand, and shows the smooth
  line the drone will really fly, the way there and home included, with length, time and fuel. Green is fine, amber eats
  the reserve (12 %), red is too far and will not take off; SHORTEN TO FIT trims it.
- **Routes:** PATH along the points, ROUND for laps, SEARCH for lanes until everything inside has been seen, WATCH to
  circle a spot with the camera on it. HIGH is 90 blocks above the land, LOW 45: it sees less but is harder for
  radar. TOP is 200, for watching strikes from out of their reach; it comes down in circles over its pad.
  The route can be changed in the air.
- **Range:** about 15 km on 12 l, at 22 blocks/s. It turns for home by itself while the fuel still lasts.
- **What it finds:** the land goes onto the team's map. Radars, launchers, air defence, jammers, vehicles and people in the
  open are marked as possible contacts, only within 15 blocks of the truth. Whoever looks at the map says CONFIRM HOSTILE or
  deletes the mark. What can drive away fades after three minutes.
- **Camera:** click or drag to aim, and it stays on that spot; the wheel zooms, T is thermal. MARK puts what is in the
  middle on the map exactly, good enough to fire at.
- **Flying it:** A and D turn, W and S climb and sink, Space hovers. It keeps clear of hills and cannot stall. Let go, and
  it circles for 20 seconds and then goes on with its route.
- **Landing:** it comes down in circles until it flies level some 50 blocks up, then stops above its pad, never lower than
  16 blocks, and comes straight down. If it is ever low and not over its pad, it goes up first.
- **Radio:** 1200 blocks in the open. Field Relays carry it further, a satellite dish anywhere. Out of touch or jammed it
  flies on and keeps what it finds until it is heard again. Shot down, that is lost.
- **Limits:** at most four in the air, as each loads the land below it. They fly only while the server runs; after a
  restart they go on where they were.

## Combat Drone (TB2, built, not finished)

A drone with long wings and a propeller at its back, called Combat Drone in the game. Nobody sits in it.

- **Runway:** it takes off and lands on wheels. There is no pad. It is built at the Vehicle Bay and refuelled with a
  jerrycan (60 l).
- **Combat Drone Monitor:** a wall screen like the others. Right-click a parked drone within radio reach to link it to the
  team. The screen shows the map, the view from the nose or the camera's picture.
- **Flying it:** A and D turn, W and S climb and descend, Space switches between cruising and landing speed, and on the
  ground between take-off and brakes. The controls keep it level and out of a stall.
- **Crew:** one player can do everything. A second one can work the camera and bombs meanwhile.
- **Bombs:** four small guided ones under the wings.
- **With nobody at the controls** it circles. When the fuel runs low it goes back to where it took off and circles there.
  It never lands or drops anything by itself.
- **Left to do:**
  - The land on the screen's map was blank in the film. It may only have been unexplored.
  - The screen's newest labels and a landing by hand have not been looked at in the game.
