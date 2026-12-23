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
  push each other according to weight, and any damage from that is generous to the driver.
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
- **Saving:** a parked, disabled or wrecked vehicle survives a restart. Wrecks can be salvaged, so they do not
  pile up for ever.

## Fuel

Agreed. Belongs in Modern Engineering, which has no liquids of its own yet: the Mixer only counts water.

- One fuel, diesel, for every vehicle and generator, made two ways: from coal, or from crops (biodiesel).
- A Fuel Refinery does both. It needs power, so the coal generator stays as the first source of power and a
  stronger diesel generator joins it.
- Jerrycans carry fuel by hand. Tanks, a pump and pipes can follow.

## Built so far

The utility truck: four sprung wheels, driving over natural terrain, two seats, an interior with a working steering
wheel, an engine that changes gear, fences and low branches giving way, people knocked aside, and turning it back
over with a click. Placed by command. Not yet: fuel, damage, vehicles bumping into each other, towing, working
dials.

Checked with two real games on one server, each player driving in turn: the passenger and a bystander both see
smooth movement, including over a connection with an uneven delay of 40 to 110 ms. Someone standing in the bed is
left behind when the truck pulls away; only seats carry people.

## Design direction

Built and working in the prototype, apart from damage, tracks and reuse, which are proposed.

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

## Main risks

- **One-block steps:** Minecraft's ground is all sharp ledges. Suspension has to smooth them without the vehicle
  floating or shaking. A large wheel and a long wheelbase help, but a full block is still taller than half a
  real APC's wheel. The prototype exists to answer this first.
- **Lag:** several players in one moving vehicle must each see it, and each other, move smoothly.
- **Interiors:** seats, view and body have to turn with the vehicle, with and without shaders.

## Order of work

1. Prototype (built): a plain four-wheeled vehicle, placed by command. Suspension, driving over terrain, two
   seats, switching seats, and a simple interior.
2. Damage: hit shapes, breaking windows, smoke, disabling, repair, fire and the wreck.
3. A turret worked by a second player, with recoil. Eight wheels and tracks, to prove nothing assumes four.
4. The spawn controller.
5. Real vehicles, including the long-range surveillance drone.
