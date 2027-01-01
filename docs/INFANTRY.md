# Infantry Weapons

What somebody on foot carries. The list of what is still to come is section 10 of `ROADMAP.md`.

## Hand grenades
Hold right click and let go to throw. The longer it is held, up to a second, the farther it goes: 3 blocks at least, about
26 at most. A mere tap does nothing. They bounce off walls, people and vehicles, roll a little and stop. The fuse starts when
it leaves the hand. They cannot be thrown from a vehicle's seat.

| Grenade | Goes off after | What it does |
| :--- | :--- | :--- |
| Frag | 4 s | Kills somebody without armour within about 4 blocks and wounds up to about 10. Walls stop the splinters and are left standing |
| Smoke | 1.5 s | A cloud for 35 s that hides whatever is behind it, also from lasers. The same item goes into a vehicle's smoke tubes |
| Incendiary | 2 s | Burns for 25 s, also under water. Sets fire to the ground around it and lights it again when it is put out. Burns into a vehicle it lies on |
| Flashbang | 1.5 s | Up to 5 s blind and 10 s of ringing ears. Turning away helps the eyes, not the ears. Creatures stand still for up to 7 s. No wounds |
| Tear gas | 1.5 s | A cloud for 28 s that blinds and slows, and makes creatures lose their target. A gas mask protects |

- A vehicle's crew feels a flashbang or an incendiary only through something that is open.
- Wardens, withers and ender dragons do not mind a flashbang (entity tag `flashbang_proof`).
- Smoke or gas thrown into a cloud of its kind makes that thicker and last longer.

A [bomber drone](#bomber-drone) can drop them too.

Left for later: dispensers, and a white phosphorus grenade.

## Mines and charges
Right click lays them. Three seconds later they are armed. Sneaking and using an empty hand takes one back.

| Item | What sets it off | What it does |
| :--- | :--- | :--- |
| Anti-tank mine | A wheel or track, never feet. Between the wheels a vehicle passes over it | Breaks the track or wheel. A tank keeps about 70% of its health, a truck is left burning |
| Anti-personnel mine | Whoever steps on it, creatures too, or a wheel | Kills somebody without armour. Bursts a tyre, does nothing to a track |
| Claymore | The detonator, or a tripwire made by using string on it | Kills up to 10 blocks in front of it, 30 degrees to each side, and wounds up to 22. Walls stop it |
| C4 | The detonator | Sticks to any side of a block and to vehicles. Two blow a doorway in stone bricks. Two nearly finish a tank, one sets a truck alight |

- A shovel buries a mine in four strokes, in anything a shovel digs. A small disc still shows. Sneaking digs it up again.
- The detonator sets off all C4 and Claymores of whoever holds it within 200 blocks. Using it on one links or unlinks that one,
  so a friend's can be taken over.
- Lumps of C4 within 3 blocks of each other make one bigger explosion.
- An explosion close by sets off all of them, and a shot all but C4.
- Mines close together set each other off one after another: anti-tank mines up to 2 blocks apart, anti-personnel mines on the
  next block. Laid 3 blocks apart, or 2 for the small ones, the rest of a minefield stays.

Both mines can also be dropped by a [bomber drone](#bomber-drone).

### Mine detector
Works while it is in the main hand. The disc hovers over the ground 1.5 blocks ahead, and looking left and right sweeps it.

- It beeps faster the closer the disc is to a mine, up to a steady tone right above it. Five lamps on the box show the same.
- It finds an anti-tank mine 1.5 blocks from its edge, scattered mines from 1.1, and anti-personnel mines and Claymores from 0.9. It does not find C4.
- It does not work while running, lying down, swimming or sitting in a vehicle. Sneaking or walking leaves time to stop, if the disc is swept
  over the whole width of the path.
- Everybody nearby hears it, enemies too.
- It marks nothing. A mine that was laid is dug out with a shovel while sneaking. Scattered ones have to be shot or blown up.

## Mine shells

For the Panzerhaubitze. Two are made from one anti-tank mine, steel, copper and propellant.

- **Over the target:** the shell opens 40 blocks up and drops nine small anti-tank mines, which cover about 10 blocks to every side. Three
  seconds after landing they are armed.
- **How well that works:** somebody who drives straight through without looking hits a mine about every second time with one shell, and nearly
  always with three. The mines lie on top of the ground and have a yellow band, so a careful driver gets round them.
- **What one does:** the same to a vehicle as an anti-tank mine laid by hand, with a smaller explosion. Feet never set it off.
- **Clearing them:** they cannot be buried or picked up. Shots and explosions set them off. After one day of the game (20 minutes) they are gone
  by themselves.
- Roofs and vehicles stop them on their way down. One that lies on a vehicle does nothing to it.
- **On the ground:** a shell that the howitzer fires straight drops its mines where it strikes.

The LARS-2 fires both kinds too, see `VEHICLES.md`.

## Smoke shells

For the Panzerhaubitze and the mortar.

- **From the howitzer:** the shell opens 26 blocks up and drops five canisters, which smoke on their way down. On the ground they pour out smoke
  for 35 seconds. It spreads into one cloud about 50 blocks wide and hangs there for about another half minute.
- **From the mortar:** the round leaves one canister where it lands.
- **A long screen:** put shells about 45 blocks apart and their clouds touch. Shells that land closer together feed the same cloud. Up to four
  clouds show at once.
- **Who it hides:** people and vehicles, from players, creatures and everything that has to see its target.
- It hurts nobody and breaks nothing.

## Illumination shells

For the Panzerhaubitze and the mortar. They light the land for everybody, on both sides.

| | Howitzer | Mortar |
| :--- | :--- | :--- |
| Opens above the target | 75 blocks | 50 blocks |
| Burns for | 45 seconds | 32 seconds |
| Lights the land as far as | 115 blocks | 80 blocks |

- The flare sinks on a small parachute, swings and goes out before it lands. Houses, trees and hills throw shadows that move with it, and light
  falls in under bridges and through windows. Camera screens show that too.
- It can be seen from far beyond the land it lights. Lighting it makes a pop that carries about 250 blocks, and up to about 110 blocks away you hear it
  burn.
- It is light for the eyes only: creatures still appear in the dark, and it does not show in a thermal view.

## Barbed wire and tank traps
| Block | On foot | Vehicles |
| :--- | :--- | :--- |
| Barbed wire | Slows people and creatures like a cobweb and cuts them as long as they move | Rolled flat by any of them. Bursts tyres, flat or not. Tracks do not mind it |
| Steel hedgehog | Too high to jump | Stops all of them, tanks too |
| Dragon's tooth | The same, in reinforced concrete | The same |

- One use of the wire lays up to 5 blocks ahead, up and down steps of one block. Sneaking lays one.
- Shears cut wire and give it back. Without them it takes longer and the wire is lost. People can walk over wire that is rolled flat.
- Traps on every second block let people through and stop any vehicle.
- C4 or a big shell beside them destroys traps, and clears wire some 2 blocks around. A hand grenade does nothing to a trap.
- All of them are lost when the ground under them goes.

## Guns

The models are ones that many European armies carry. In the game they have plain names.

| | Assault Rifle (HK416) | Light Machine Gun (FN Minimi) | Marksman Rifle (HK417) |
|---|---|---|---|
| Rounds | 30, 5.56 mm. Loose rounds go in by themselves with a reload | 200 of the same, in a belt | 20, 7.62 mm |
| Fires | Single shots or 10 a second (`B`) | 13 a second, never single shots | One shot for each pull, at most 5 a second |
| Hurts a creature | 7, or 14 in the head | The same | 12, or 24 in the head |
| Hurts a player without armour | 12 in the chest, 5 in an arm or a leg. One in the head kills | The same | One in the chest or the head kills. 8 in an arm or a leg |
| Goes through | One plank or one body. Not stone | The same | Two planks or two bodies. Not stone |
| Aimed and still | Hits a player at 100 blocks. Walking, jumping and firing from the hip spoil the aim, crouching helps | Standing, good for about 40 blocks. On a rest, for 200 | Standing, good for about 90 blocks. Crouched, for 200. On a rest, for as far as one can see |
| Recoil | Each shot lifts the eye. A little over half comes back by itself, the rest has to be pulled down | Hard to hold standing, less than half of that crouched, hardly any on a rest | A strong kick, hardly any on a rest |
| Reload | 2.2 s, or 2.9 s when empty. Putting the gun away stops it, and no rounds are lost | 6 s, or 7 s when empty | 2.5 s, or 3.2 s when empty |

Sights, muzzle, stock, grips and magazine can be changed at a [Weapon Bench](#weapon-bench).

A gun lies on a rest when its owner aims over a block, a wall, a fence or a windowsill right in front of them and stands still. The
line beside the hotbar then says STEADY. It helps the assault rifle too, but the other two need it.

Right click aims, left click fires, `R` reloads, `U` looks the gun over. Pulling the trigger of an empty gun starts a reload too. Night vision and thermal goggles work while aiming.

### Armour-piercing rounds

The marksman rifle takes a second kind of round with a hard core. `B` changes between the two: the magazine is swapped, which takes as
long as a reload, and the rounds that were in it go back into the inventory. An amber AP beside the number of rounds says which are in. When
the gun is empty and there are no more of one kind, a reload puts the other in.

| | 7.62 mm Rounds | 7.62 mm Armour-Piercing Rounds |
|---|---|---|
| Chest, no armour | One kills | 15 of 20 |
| Chest, Body Armour | 3 | 15: two kill |
| Head, helmet | 5 | One kills |
| Arm or leg | 8 | 6 |
| Creatures | 12 | 9 |
| Lorries | | More than twice as hard on the engine |
| Armoured vehicles | Nothing | Nothing. Breaks the glass of a window in half as many shots |
| Made from | 20 from two copper, an iron nugget and three gunpowder | 10 from two copper, a steel plate and three gunpowder |

They fly alike, so the marks of the scope are right for both.

### Where a shot strikes

Players have 20 health. What a shot does to one depends on the part it strikes, also while they crouch, lie down or fall:

- **Chest:** Body Armour stops most of a bullet, and some 2 or 3 health are lost to the blow. It breaks after about 8 hits from a rifle or 5 from a marksman. After that the chest is open.
- **Head:** a helmet does the same for 4 hits from a rifle or 3 from a marksman. Without one, any bullet kills.
- **Arms and legs:** nothing protects them. A hit costs a quarter to under half of all health and never kills somebody who is unhurt.
- A bullet through an arm goes on into the chest behind it.
- **Anything larger than a bullet**, such as a Bradley's armour-piercing round, ignores all armour and kills wherever it strikes.
- **Armour-piercing rounds** from the marksman rifle go through helmets, Body Armour and any other armour as if it were not there.
- Ordinary armour, such as diamond, stops at most 60 % of a bullet, and breaks the same way.

### Wounded, and the defibrillator

Whoever would die falls down wounded instead and has 30 seconds (`woundedSeconds` in the config, 0 turns this off). Meanwhile it
slowly goes black and quiet. They keep all they carry, cannot be hurt any more, and can use neither radio, tablet nor anything
else. Holding left click for a second gives up. Leaving the game counts as dying too.

- **Defibrillator:** look at the wounded player from up to 3 blocks away and hold right click for a second and a half. They come
  round with 8 of 20 health and get up by themselves. Anybody can revive anybody. A battery gives 10 shocks and is charged at a Battery Bank.
- Teammates see a red cross over their wounded up to 120 blocks away, with the time left. Whoever holds a defibrillator sees it over anybody within 40.
- **No revival** after a direct hit from a shell or missile, a blow of 80 or more, lava, the void, or in a vehicle that blew up or is flying.
- Whoever is shot in the seat of a vehicle that stands falls out beside it. In a moving one they die at once.

### Bodies

Whoever dies leaves their body behind, exactly where and how it came to lie, with everything they carried. Nothing scatters.

- Right click searches it, from up to 3 blocks away. Nothing on the screen says so: the tutorial will. The first row is what they wore and their radio, tablet and parachute; below
  that is their inventory as they had it. **Take all** takes what there is room for. On their own body players get everything back to its place.
- What somebody takes is gone from the body too: the helmet, the rifle in its hand, the radio on its back.
- Explosions throw bodies about, vehicles push them and shots move them. They fall if the ground under them goes.
- A body stays for good until somebody takes something from it. From the last thing taken it stays for 30 minutes more, then it goes with
  whatever is left (`bodyMinutes` in the config, 0 drops everything as the game does). A body with nothing on it from the start stays 30 minutes.
- Bodies are saved with the world.
- A thermal camera shows how long ago somebody died: a body loses most of its warmth in about 15 minutes. Drones show bodies on their
  camera, but never mark or count them.
- With `keepInventory` a body looks just the same, but cannot be searched. It stays for 30 minutes.

### The scope

Aiming a gun with a scope, the player looks through it. The mouse wheel sets the 4–10× Scope to 4, 6, 8 or 10 times. What it points at
wanders slowly with the breath, so shoot as it passes over the target, or rest the gun on something.

Bullets take time and fall on the way: at 300 blocks more than half a second, and a player's height below the line of the
barrel. The cross is right for 100 blocks. The marks below it, 2 to 6, are for 200 to 600: hold that mark on the target. The row of posts at the
lower left tells how far away somebody is: whoever is as tall as the post with a 3 stands 300 blocks away.

The game does not show most creatures farther than 128 blocks away, however far one zooms. Players can be seen to the edge of
the land that is shown.

### Weapon Bench

A table where guns get their attachments. It needs no power. Right-click it with a rifle or machine gun in the inventory: the gun is shown from
the side, with a field above or below it for each place that takes something. A click on a field lists what fits there. Pointing at a line shows it on the gun and what
it would change; a click fits it. What comes off goes back into the inventory, and the same attachment can go on another gun.

| Place | Attachment | Assault Rifle | Marksman Rifle | Light Machine Gun | What it does |
|---|---|---|---|---|---|
| Sight | Iron Sights | yes | yes | yes | Always on the gun, used when nothing else is. Quick, but hardly magnify |
| | Red Dot Sight | as made | yes | as made | As quick, and magnifies a little |
| | 4× Scope | yes | yes | yes | 0.1 s slower to aim |
| | 4–10× Scope | yes | as made | no | Zooms with the mouse wheel. 0.15 s slower to aim |
| Thermal | Thermal Optics Module | with a scope | with a scope | no | Thermal view. 0.05 s slower to aim |
| Side rail | Gun Torch | yes | yes | yes | Lights the dark. 0.015 s slower to aim |
| | Gun Laser | yes | yes | yes | Bullets stray 45% less from the hip while it is on. 0.025 s slower to aim |
| Muzzle | Suppressor | yes | yes | yes | Hides the flash. The shot is heard from 60 blocks away, not 400, and sculk does not notice it. 0.1 s slower to aim, and a longer gun |
| Stock | Light Stock | yes | yes | yes | 0.04 s faster to aim, 20% more kick |
| | Heavy Stock | yes | yes | yes | 18% less kick, 10% less sway, 0.05 s slower to aim |
| Rear grip | Rubber Grip | yes | yes | yes | 20% less sway, 0.02 s slower to aim |
| | Slim Grip | yes | yes | yes | 0.02 s faster to aim, 25% more sway |
| Magazine | Extended, Large Belt Box | 45 rounds | 30 | 300 | Reloads take 15% longer, 0.04 s slower to aim |
| | Short, Small Belt Box | 20 rounds | 10 | 100 | Reloads are 15% shorter, 0.025 s faster to aim |
| Lower rail | Foregrip | as made | yes | yes | 15% less kick, 0.025 s slower to aim than without |
| | Bipod | yes | as made | as made | Half the kick and sway while the gun lies on something. 0.06 s slower to aim than without |

Sway is how far an aimed gun wanders and its bullets stray. Every gun has a plain stock, rear grip and magazine of its own, which come back when something else
is taken off and need no item. Magazines and belt boxes fit one gun only. Rounds that a smaller one has no room for go back into the inventory.

Others see what is on a gun. The picture in the inventory only shows the sight and the suppressor.

### Torch and laser

`H` switches them on and off. They stay as they were when the gun is put away, but only shine while it is in the hands.

- **Torch:** a round white beam that reaches about 35 blocks. Walls stop it. By day, in the open, it is hardly noticed.
- **Laser:** a red dot where the gun points, up to 120 blocks away, and a thin beam that shows at night and hardly by day. It is no help down the sight.

Everybody sees them: the light, the beam, the dot, and a glare when looking into the torch. Night vision and ordinary cameras see them too, thermal
cameras do not. Both point where the gun does, so they swing away while somebody runs or reloads.

### Thermal optics

The Thermal Optics Module, the one that drones and cameras take, goes in front of a scope. It comes off with the scope.

`C` turns the thermal view on and off. What is warm is bright: people and animals stand out at night and through smoke, and a body stays bright until it
has cooled. In the daytime warm ground is nearly as bright as somebody standing on it. The marks are the same as in the scope, in orange. With the
camera off the scope is as usual.

## Bomber Drone

The FPV Drone (Bomber) carries one thing at a time. Right-click a parked one with it in hand to hang it there. Something else takes its place, and
what hung there comes back. Picking up the drone gives both back.

| Payload | What happens where it lands | Battery runs down |
|---|---|---|
| Bomblet | Bursts at once | 5% faster |
| Any hand grenade | Goes off at once, whatever its fuse is when thrown by hand | 5% faster |
| Anti-Tank Warhead | A jet straight down through the thin roof of a vehicle. One knocks out a Bradley | 30% faster |
| Anti-Tank Mine | Lies there, and is armed three seconds later | 80% faster |
| Anti-Personnel Mine | The same | 5% faster |

- Left click lets go. The belly camera (`C`) shows where it will land, the same for every payload, as they all fall alike.
- A mine that is dropped lies on top of the ground. Only a shovel buries it.
- Nothing is armed in the first fifth of a second. Let go lower than that, a grenade still goes off after its usual time, and a warhead just lies there to be picked up.
- If the drone is shot down or crashes hard enough to go off, so does what it carries.

## Anti-Tank Launcher (AT4)

A tube with one rocket in it. Hold right click to put it on the shoulder, then left click fires it. It does not fire from the hip. The empty
tube is dropped by itself; four iron nuggets can be got out of it.

- **Aim:** put the target on top of the post in the ring. The rocket falls on its way, so set the sight to the distance with the mouse
  wheel while aiming: 50, 100, 150 or 200 blocks.
- **Hits:** one rocket destroys a truck. One also knocks out an infantry fighting vehicle or a howitzer: engine and turret are dead and it
  burns, but the crew have 15 to 20 seconds to get out. Against a tank's side or rear each one breaks something that matters, such
  as a track or the engine, and the fourth destroys it. The front of a tank holds. It goes through walls too, and blows a small hole.
- **Too close:** within 8 blocks the rocket is not armed yet and only bounces off. The line beside the hotbar says TOO CLOSE.
- **Back blast:** a cone behind the tube, 10 blocks long. It kills close by, hurts farther off, and breaks windows. With a wall less than 3
  blocks behind, or in a closed room, it hurts whoever fires, never enough to kill somebody in good health. The display says WALL BEHIND
  or NO ROOM TO FIRE.

## Javelin

A missile that finds its own way, so whoever fires it can take cover at once. The sight and the tubes are separate items. The sight is kept,
and each tube holds one missile.

- **Sight:** hold right click to look through its thermal camera. The mouse wheel zooms: 4 or 8 times.
- **Lock:** with a tube on, keep the target near the cross for 2.2 s. The frame closes round it and the display says LOCKED. Without a lock it
  does not fire. It takes vehicles, drones, monsters and players of other teams, up to 400 blocks away, and vehicles come first.
- **What stops a lock:** smoke in between ends it at once (BLOCKED BY SMOKE). So does losing sight of the target for half a second. Nearer than
  20 blocks it does not lock (TOO CLOSE).
- **Warning:** the crew of a vehicle being locked on to hear a tone and read MISSILE LOCK, so they have about two seconds to throw smoke or
  drive behind something.
- **Fire:** left click. The empty tube is dropped.
- **`B`:** TOP comes down on the roof, where armour is thin: one is enough for any vehicle on the ground. DIRECT flies straight at the target,
  and the front of a tank holds against it.
- **Back blast:** less than the Anti-Tank Launcher's. It can be fired indoors, but a wall within a block behind hurts whoever fires (WALL BEHIND).
- **Reload:** `R` puts a new tube on, in 4.5 s. Putting the sight away stops it, and the tube is not lost.
- **Cost:** the sight takes thermal optics, an optical assembly and a guidance computer, and every tube another guidance computer.

## Stinger

The same idea against aircraft, drones and missiles. The gripstock is kept, and each tube holds one missile.

- **Sight:** an open ring, which is part of the tube. Without a tube there is none.
- **Reload:** `R`, in 4 s. As with the Javelin, the left hand takes the new tube off the back and brings it over the shoulder. The Javelin's is
  laid against its sight from the side, the Stinger's is lowered onto the gripstock. Everybody nearby sees it.
- **Cost:** less than the Javelin. The gripstock takes an IFF transponder, two circuit boards and a guidance computer, but no thermal optics. Every
  tube takes another guidance computer, and gunpowder instead of TNT.

## Drone Jammer

It looks like a rifle with a wide, flat aerial. It fires nothing: it drowns out the radio of a drone in front of it.

- **Use:** hold left click with the drone in the beam. The four corners on the screen show how wide that is, 12° to each side. Right click
  brings up the sight, which is not needed. A bar shows how far the drone's link is worn down.
- **Time:** about 3 s for an ordinary drone up to 100 blocks away, and longer beyond that. It ends at 250 blocks. Two jammers are faster than one.
- **What the pilot sees:** "JAMMED" and more and more static. Out of the beam the picture is clear again within 4 s.
- **What happens then:** a small drone lands itself. Recon and Combat Drones are steadier. They lose touch with their people and do what they
  always do then. An attack drone listens to satellites only, takes twice as long, and then wanders off and comes down.
- **Protection:** an ECCM drone holds out for 20 s. With a satellite link as well, one battery is not enough.
- **What stops it:** walls and hills, but not leaves, glass or smoke.
- **Friend or foe:** it makes no difference between them, but leaves alone whatever is outside the beam. Cruise missiles do not mind it.
- **Battery:** lasts for a minute. `R` puts in the fullest one carried and keeps the old one. Using the jammer or a battery on a Battery Bank
  charges it at once, for up to 2,400 E.
- Everybody nearby sees it raised with its lamps lit, and hears a quiet hum.

## Mortar (81 mm)

It folds up into one item. Put it on the ground and it faces the way you look. Sneak and use it with an empty hand to pick it up again. It
throws rounds in a high arc over 40 to 600 blocks, so it can hit what stands behind a wall or a hill.

- **Aim:** use it to look through its sight. `A` and `D` turn it, `W` and `S` set the distance, and the mouse wheel zooms. A tap moves it a
  little, and holding a key turns faster and faster. Right click or sneaking leaves the sight. Only one player can be at it.
- **Marks:** the small marks to each side are 10 blocks apart at the distance it is set to.
- **Fire:** use a round on it. It slides down and goes off by itself, and the next can go in after about one and a half seconds. A second player
  can load while the first one aims. It needs open sky above.
- **Turning:** 45 degrees to each side. For anything beyond that, pick it up and set it down again.
- **Correcting:** the sight says where the last round fell, but only if somebody of your team saw it: with their own eyes, from an FPV drone, or on
  a screen that shows a camera or a drone's picture. They have to look that way, from up to 400 blocks, with nothing in between.
- **Hills:** the distance is for level ground. A round for a hill falls short, and one for a valley goes too far.
- **Base plate:** the first three rounds shake it off its aim while the plate digs in, so aim again after each. On stone it never digs in, and every
  round shakes it a little.
- **Tablet:** pick a target on the FIRE page. The mortar has no motors, so nothing turns by itself: the sight and the page say how far to turn and what
  distance to set, hills included. The corrections then count from the target ("5 short, 2 left"). Without a target they say how far away
  the round fell and how far to the side.
- **Hits:** one round kills within about 4 blocks and hurts out to 10. It opens a roof, and several bring down a small house.
- **Incendiary rounds** burst 24 blocks up instead (see below).

## Incendiary shells

For the mortar and the Panzerhaubitze. They are filled with magnesium and thermite, made from raw iron, glowstone dust and blaze powder.

- **Over the target:** the shell bursts 42 blocks up (24 for the mortar). More than a hundred bright pieces, about sixty from the mortar, rain down over
  some 25 blocks to every side (15 for the mortar). That takes about ten seconds, enough to get under a roof. At night they light the land.
- **Fires:** each piece burns for 12 to 35 seconds where it lands, and a fire put out before then starts again. Not even
  water stops a piece from burning. Wood and leaves then burn by themselves.
- **People:** a piece sets fire to whoever it falls on or whoever walks over it. Roofs, walls and closed vehicles keep it out.
- **Vehicles:** pieces that lie against one slowly damage it.
- **On the ground:** a shell that hits something on its way, or one that the howitzer fires straight, throws its pieces out in arcs.
  Whoever is right beside it burns.
- It digs no crater and hardly has a blast.
