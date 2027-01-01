# Seeing Battles from Far Away (plan, begun)

**Goal:** from a mountain top you see the enemy base miles away, a jet coming from beyond it, and the mushroom cloud over it, all at once and hidden correctly by the hills in between.

## Which mod draws the land
**Aim for Voxy, and keep our side free of either mod.** All we need from a land mod is how far away its land is at each spot of the picture. That goes behind one small interface of ours, with one piece for each mod. Without any such mod, everything works as it does now.

| | Voxy | Distant Horizons |
|---|---|---|
| Server | leaves making land alone; separate mods can send far land to players | server owners report lag from making and sending land, and so did our own server |
| Runs on a Mac | with the mod GLA, on Apple chips | yes |
| Interface for other mods | none documented, so we would have to hook into it, and an update can break that | documented: depth texture, projection, line of sight |
| Licence | all rights reserved: never copy any of it | LGPL |
| Shader packs | only with an older set: Voxy 0.2.20, Iris 1.11.7, Sodium 0.9.2. No version starts with Iris 1.12 or newer, and we use 1.12.3 | works with Iris 1.12 or newer |

Nobody seems to have published proper measurements of the two, so measure both ourselves before deciding for good.

**Test on the Mac with GLA.** This mod gives a Mac with an Apple chip OpenGL 4.6. With GLA 1.3.0, Sodium 0.9.4 and Voxy 0.2.21, and none of our mods or shaders, Voxy drew land 900 blocks off while the game itself only drew 80, at 270 to 300 fps in a 1280x720 window (M2 Pro).

**With shaders:** Voxy 0.2.20, Iris 1.11.7, Sodium 0.9.2, GLA and Complementary r5.10.1, which supports Voxy, work together: about 120 fps in the same scene. Voxy 0.2.20 comes without its libraries for the Mac (RocksDB, LMDB, zstd); the test game takes them from `java.library.path`. Without them it crashes at start on a Mac with GLA, and switches itself off without GLA, so the auto-updating pack offers Voxy for Windows and Linux only (`docs/RELEASING.md`).

**With our mods:** a nuke 600 blocks off shows above Voxy's land, at 60 to 90 fps with shaders. Tested with a wall in the distant land:
- Voxy's land hides the cloud. Without shaders Voxy writes its depth into the game's. Complementary asks it not to (`excludeLodsFromVanillaDepth`), so `DistantLand` reads Voxy's own depth texture and adds it to the solid depth. It finds that by reflection; Voxy 0.2.20 and 0.2.21 both have it in the same place.
- Far clouds fade into the haze by letting through what is behind them.
- A nuke 2,000 blocks off shows behind a mountain at 1,900, with shaders and without. The game's own depth is too coarse for that, so `DistantLand` also keeps the distance in blocks, in the color of the solid depth.

**If Voxy stays behind Iris 1.12:** a small add-on of our own beside the unchanged Voxy, never a changed copy of it, as its licence forbids passing that on. Of the 57 Iris classes that Voxy 0.2.21 uses, 5 are gone in Iris 1.12.3, and about 12 of 58 functions and fields. Nearly all of them have to do with how Iris hands a shader its values (`gl/uniform`, `CustomUniforms`). What kept its name may still behave differently.

**Voxy SeedGen 0.3.1 for 26.3** (January 2027, with Voxy 0.2.20): distant land came and went from frame to frame, in 10 of 40 pictures taken in a row, and without our mods too. Voxy alone over land the player had visited: none. Only tried on the Mac with GLA. Try it again when a new version is out.

Also tried: a Linux machine in OrbStack 2.3.2. It only offers OpenGL 3.3; told to claim 4.6, Voxy starts but shows no far land, even after two minutes with nothing else running, at 15 fps. Given up, as GLA works. A PC with an RTX 3090 is there for final measurements, but costs money to run.

## What stops us today
- **Aircraft and missiles:** done. The game itself knows them only within 512 blocks (the A400M 768), and never further than the server's view distance. `FarFlights` sends the rest: a Gripen as far as 5,000 blocks, an A400M 6,000, a missile with its motor burning 5,000 (`FarShape`).
- **Explosions:** done. They are sent and drawn as far as 300 to 6,000 blocks, by size (`BlastPhysics.sightRangeBlocks`): a cruise missile about 1,000, a nuke 6,000. What is felt and heard ends where it did (`visualRange`). Up to 128 clouds show at once: the four that look largest are drawn whole, the others are small pictures that are renewed in turn (`CloudPictures`). So a mushroom cloud far away is never pushed out by small hits nearby.
- **Hiding:** done for clouds, aircraft and missiles behind Voxy's land. Trails, lamps, gunfire and fires too.
- **Missiles nobody is near** are not in the world at all (`QuietFlights`). They are on the list of far flights all the same.
- **Haze:** done. A far cloud fades by letting through the land and sky behind it, but not a plane or trail behind it: those are drawn after a clean copy of the picture is kept (`CleanSampler`).
- **Thermal view and cameras:** done. Both show many clouds, a camera up to 32 at a time.
- **Lights on the ground:** done. Runway lights show from 6,000 blocks, the lamps of a base from 3,500, emergency lights from 1,500 (`GroundLight`). The server remembers them, so their land need not be loaded.
- **Craters in Voxy's land:** done. Voxy only knows land as the player's own game last had it loaded. About three seconds after an explosion the server sends the changed land to everybody with Voxy within 8,192 blocks who is too far away to have it loaded, and our mod hands it to Voxy. TNT and creepers count too. Who was away or offline is told when they come back; the last 4,096 changed chunks are kept.
- **Camera screens:** done. Aircraft, missiles, trails and lamps far away show on them, also in thermal. Before, a camera saw nothing in the air beyond its own range of 96 to 256 blocks.
- **Not yet:** land that players change by hand, such as a new base, only reaches Voxy when somebody goes there. The same way would work for it.

## How it will work
1. **Far-off things have a list of their own.** The server keeps what is in the air and what is burning, and sends each player the ones too far away for the game: what it is, where, which way and how fast. A few times a second for aircraft, once for an explosion. Each game glides them between reports. This loads no land, as the server only needs positions, so quiet missiles can be on it too.
2. **Simple shapes.** The nearer ones are a plain version of the model, the far ones a dot of the right brightness. What one really notices comes first: contrails, flares, burning motors, lamps at night, the glint of a jet.
3. **One depth for everything.** Turn the depth of both lands into blocks from the eye and take the nearer. `BlastPostEffect.distanceAt` is the one place where clouds ask, so clouds come almost for free.
4. **Clouds far off are cheap already:** they cost steps times pixels, and are small on the screen. Flash, glow and cloud must fade into the haze as the land does.
5. **From model to real thing without a jump:** both are drawn at the same place while one fades into the other.
6. **Sound** needs nothing new: Acoustics already carries it late and dull over long distances.

## Fairness
A far jet is only sent to players who could see it. Otherwise a changed game would be a radar. The server checks the distance, and the lie of the land where it is loaded. Rain and haze only hide them on the screen.

## Order of work
1. **Try it:** Voxy, with Iris as soon as the two work together, a mushroom cloud 2,000 blocks off behind a mountain, depth of both lands joined. This decides whether the rest is worth doing. Both ways of drawing must work: with a shader pack and without.
2. **Explosions** to several thousand blocks. Done.
3. **Aircraft and missiles:** the list, simple shapes, and the change to the real thing. Done.
4. **Trails, lamps and fires** that show from afar. Done, with gunfire, flares and hits in the air.
5. **Measure** picture and server with a big battle in view. Done, on the Mac (M2 Pro, 1280x720, Voxy, shaders):

| Moment | Before | After |
|---|---|---|
| 8 nukes on land still being made, worst frame | 8,221 ms | 69 to 87 ms (three runs) |
| 36 cruise missile hits at once, average frame in the first 2 seconds after | 127 ms | 32 ms |

The first was the server waiting for land (`LoadedLand`). The second was sounds being worked out between two frames; old and new were run one after the other, with other programs busy at the time. Such numbers differ a lot from run to run, so always compare that way.

## Still open
- Do our own effects look right with Iris 1.11.7 and Sodium 0.9.2? Voxy with shaders needs that older set until it works with Iris 1.12.
- What does a server do about land that a player has never been to?
