# Seeing Battles from Far Away (plan, not built)

**Goal:** from a mountain top you see the enemy base miles away, a jet coming from beyond it, and the mushroom cloud over it, all at once and hidden correctly by the hills in between.

## Which mod draws the land
**Aim for Voxy, and keep our side free of either mod.** All we need from a land mod is how far away its land is at each spot of the picture. That goes behind one small interface of ours, with one piece for each mod. Without any such mod, everything works as it does now.

| | Voxy | Distant Horizons |
|---|---|---|
| Server | leaves making land alone; separate mods can send far land to players | server owners report lag from making and sending land, and so did our own server |
| Runs on a Mac | not by itself: needs OpenGL 4.6, a Mac has 4.1 | yes |
| Interface for other mods | none documented, so we would have to hook into it, and an update can break that | documented: depth texture, projection, line of sight |
| Licence | all rights reserved: never copy any of it | LGPL |
| Shader packs | **version 0.2.21 refuses to start with Iris 1.12 or newer**, and we use 1.12.3 | works with Iris 1.12 or newer |

Nobody seems to have published proper measurements of the two, so measure both ourselves before deciding for good.

Ways to run Voxy for testing, cheapest first:
1. A Linux machine in OrbStack (2.3.2, Ubuntu 26.04, Mesa 26.2): **tried, not good enough yet.** It only offers OpenGL 3.3. Told to claim 4.6 (`MESA_GL_VERSION_OVERRIDE`, `MESA_GLSL_VERSION_OVERRIDE`, `MESA_EXTENSION_OVERRIDE` with compute shaders and image load/store) the game runs and Voxy 0.2.21 starts, once it is given RocksDB's own library for ARM Linux and its corner shading is skipped, as shaders cannot write to images there. But no far land appears, without any error, at 12 to 14 fps.
2. The Mac itself with the mod GLA, which Voxy's page recommends for Macs. Not tried.
3. A PC with an RTX 3090, for final measurements only, as it costs money to run.

## What stops us today
- **Aircraft and missiles:** the server tells a player about them only within 512 blocks (the A400M 768), and never further than the server's view distance.
- **Explosions:** sent as far as 300 to 1,400 blocks, by size (`BlastPhysics.visualRange`).
- **Hiding:** clouds stop at the game's own land. A land mod keeps its depth separately, so a cloud would show through its mountains.
- **Missiles nobody is near** are not in the world at all (`QuietFlights`), so there is nothing to send.

## How it will work
1. **Far-off things have a list of their own.** The server keeps what is in the air and what is burning, and sends each player the ones too far away for the game: what it is, where, which way and how fast. A few times a second for aircraft, once for an explosion. Each game glides them between reports. This loads no land, as the server only needs positions, so quiet missiles can be on it too.
2. **Simple shapes.** The nearer ones are a plain version of the model, the far ones a dot of the right brightness. What one really notices comes first: contrails, flares, burning motors, lamps at night, the glint of a jet.
3. **One depth for everything.** Turn the depth of both lands into blocks from the eye and take the nearer. `BlastPostEffect.distanceAt` is the one place where clouds ask, so clouds come almost for free.
4. **Clouds far off are cheap already:** they cost steps times pixels, and are small on the screen. Flash, glow and cloud must fade into the haze as the land does.
5. **From model to real thing without a jump:** both are drawn at the same place while one fades into the other.
6. **Sound** needs nothing new: Acoustics already carries it late and dull over long distances.

## Fairness
A far jet is only sent to players who could see it. Otherwise a changed game would be a radar. The server checks distance and weather, and the lie of the land where it knows it.

## Order of work
1. **Try it:** Voxy, with Iris as soon as the two work together, a mushroom cloud 2,000 blocks off behind a mountain, depth of both lands joined. This decides whether the rest is worth doing. Both ways of drawing must work: with a shader pack and without.
2. **Explosions** to several thousand blocks.
3. **Aircraft and missiles:** the list, simple shapes, and the change to the real thing.
4. **Trails, lamps and fires** that show from afar.
5. **Measure** picture and server with a big battle in view.

## Still open
- Voxy keeps its depth in a texture of its own (`NormalRenderPipeline`, `DepthFramebuffer.getDepthTex`). Does it still hold the land when we draw, and in what form?
- When will Voxy work with Iris 1.12? Until then it is Voxy or shaders.
- What does a server do about land that a player has never been to? Craters also have to reach the distant land, or a destroyed base stands there as before.
