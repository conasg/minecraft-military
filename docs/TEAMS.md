# Teams

What was agreed, and what is done. Teams are made and run on the tablet's TEAM page, or with `/mw team`.

## Ranks (done)
| Rank | NATO code | Symbol |
| :--- | :--- | :--- |
| Private | OR-1 | One chevron |
| Sergeant | OR-5 | Three chevrons |
| Lieutenant | OF-1 | One bar |
| Captain | OF-2 | Two bars |
| General | OF-9 | One star |

- NATO only has common codes for ranks. Every country has its own symbols, so these are our own and belong to none.
- A symbol sits on an upright rectangle, as it is worn on the chest.
- Every team has exactly one General, who commands it. Whoever creates a team is its General, and whoever joins is a Private.
- Only the General changes ranks, the team's name, callsign and colour, and the settings.
- Officers (Lieutenant and up) can invite players and remove those below them.
- Making somebody else the General hands the team over, and the old one becomes a Captain.
- When the General leaves, whoever has the highest rank takes over, and among equals whoever has been in the team longest.

## Friendly fire and name tags (done)
- Friendly fire is the General's choice. Off, it stops direct shots and blows between teammates, also at a vehicle with only teammates aboard. An empty one can always be shot up.
- Being run over by a teammate counts as a blow. What comes out behind a launcher counts as an explosion.
- Turrets go by the friend-or-foe transponder and not by this setting.
- **Explosions always hurt everybody.** Otherwise a team could call in a strike on its own position and walk away from it. That goes for rockets and shells that explode, too.
- Nobody ever sees the name tag of an enemy.
- Minecraft's locator bar only points at teammates.
- Name tags of teammates are the General's choice, and show the rank symbol.

## Flag and emblem (done; the emblem so far only on the tablet)
- Each team has a flag (96×64) and an emblem (64×64, may be see-through). The General picks them on the tablet. Until then a team has a plain one in its own colour.
- **Presets:** invented designs, in colours the team picks. Never the flag or air force symbol of a real country. Eight of each are there; the user will come up with more.
- **Own pictures:** drop one onto the tablet. The player's game cuts and shrinks it and sends only the pixels, never the file.
- **Their own picture:** a PNG, JPG or BMP file, dropped onto the game or chosen in the file window of their computer (`PictureChooser`).
- **The server decides:** it can switch off players' own pictures (`playersOwnPictures` in `config/modern_warfare.json`), and offer pictures of its own to every team, such as real flags on a roleplay server: PNG, JPG or BMP files in `config/modern_warfare/flags` and `emblems`. `/modern_warfare reload` reads both again. Its operators can take the flag and emblem away from a team with `/modern_warfare flag remove <team>`, and pictures its players sent are then banned for good.
- Whatever shows a flag or emblem remembers the team, not the picture, so a new design appears everywhere.

## Flags and banner (done)
- A small flag 1 block high on a pole of 3, a large one 2 blocks high on a pole of 8, and a banner of our own with the size and shape of Minecraft's, standing or on a wall. Minecraft's own banners cannot show such pictures.
- On the banner the flag is turned a quarter, as one hung up by its side. It is longer than a flag, so the designs are painted on to that length, and a picture goes on at both ends.
- All cloth is as thick as that of Minecraft's banner. It waves gently in fair weather, more in rain, and wildly in a thunderstorm.
- Under a roof the cloth hangs down.
- Somebody without a team raises a plain flag. Once they have a team, a click on it makes it the team's.
- Each shows the flag of the team that placed it, and changes when the General changes the flag.
- All flags of an area blow the same way.
- Claiming land is only symbolic. Anybody can break a flag and put up their own.

## Later: emblems on aircraft
- Jets and other aircraft carry the team's emblem, at a place chosen for each one.

## Uniforms
- Combat Helmet, with or without night vision, Body Armour, Combat Trousers and Combat Boots, in a modern European style. The body armour comes with the shirt and its sleeves, which the player sees on their own arms too.
- Woodland, desert and arctic. Each piece keeps its own pattern, and new ones are woodland. A **Camouflage Kit** changes everything of a uniform that is being worn, with one use.
- The rank is on an upright rectangle on the chest, the flag on both shoulders, and the team's colour is tape round the upper arms and the helmet. All change with the team at once. Somebody who plays alone wears none of them.
- An equipped radio is on the back of the left shoulder, with its button on the strap in front.
- Other trousers and boots, such as diamond ones, protect as ever but are covered by the uniform while the body armour is on. Without the body armour they show.
- Night vision needs the helmet that has it. The left hand goes up and pulls the goggles down, and the picture changes when they reach the eyes. It pushes them up again the same way.

## Vehicle Paint
- Four Vehicle Paint Kits, apart from those for uniforms: woodland, desert, arctic and factory finish. One kit paints one parked vehicle of any size.
- Factory finish is one plain coat: green for army vehicles, grey for planes, drab for helicopters. Every new vehicle has it.
- Aircraft may be painted too. Planes keep a pale belly, helicopters are painted all over.
- The team's emblem and flag are drawn on afterwards, in places to be chosen for each vehicle.

## CBRN Suit (built)
- The combat suit: helmet with hood and respirator, smock under body armour with rubber gloves, trousers and overboots. Slim and lined with charcoal. The bulky yellow one of Overpressure is the civilian kind and stays as it is.
- It protects from blows like the ordinary uniform and takes the same camouflage kits, patches and tape. The rubber stays black. There is no version with night vision, as the goggles would not fit over the mask.
- The mask alone stops tear gas. Toxic gas needs the full suit, which also keeps off 84% of radiation, 21% for each piece.
- Its wearer sees the edge of the mask and hears their own breath, quicker after a run. Nobody else hears it.
