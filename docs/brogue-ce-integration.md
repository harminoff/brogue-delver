# Bringing Brogue CE into Delver: feasibility review

Status: 2026-11-22. We chose **faithful Brogue rules**. Milestones 0–6 are done:
- Brogue runs inside Delver.
- Delver builds Brogue's current depth live.
- Brogue decides every player move.
- Brogue's monsters and floor items are drawn with Delver stand-in sprites.
- Stairs and falls take you between depths.
- Brogue's inventory and item commands work, including throwing and zapping with aim.
- Thrown items and bolts fly along Brogue's paths, and their hits show when they arrive.
- Brogue's sidebar (you and the creatures in view) is in the HUD, and Brogue describes whatever you look at.
- Terrain changes, fire and gas are shown.

See [Chosen route](#chosen-route-a-brogue-host-inside-the-shipped-delver).

## Verdict

**Yes for Brogue's dungeons. Only partly for Brogue's game.**

- **Maps come over exactly.** Brogue's real generator can export every depth of a seed offline, and each Brogue cell becomes one Delver tile.
- **Items and monsters come over only as approximations.** A Delver Workshop mod is data only: the shipped game never loads mod Java code, so Brogue's rules cannot run inside it. Some examples:
  - Delver has 7 fixed potion types; Brogue has 16.
  - Delver has 1 ring slot, no hunger, no staff recharging, and no allies.
  - Delver has no spreading gas, and fire does not spread over terrain.
  - Delver is real-time; Brogue has a turn clock.
- **Getting Brogue's actual rules needs code.** That means either a launcher that turns on Delver's dormant mod-class loader, or a Project Broom-style build where Brogue CE stays authoritative and the open-source Delver engine only presents it.

## Sources reviewed

| Source | Location | Notes |
|---|---|---|
| Brogue CE 1.15.1 | `C:\Programming\Repos\Brogue3d\reference\BrogueCE` | Commit `7f52dd9`; its dungeon generation version is "CE 1.11". |
| Project Broom (Brogue in UZDoom) | `C:\Temp\BrogueDoom2` | Pins the same Brogue commit, with a bridge and an exporter added. |
| Delver v1.08 | `reference/` in the main checkout | Decompiled classes, base data, and the open-source engine. |
| `wad2delver` | `tools/wad2delver` in the main checkout | Doom WAD → Delver level converter. **It is uncommitted and not on this branch.** |

## Brogue CE: how the map works

- **Grid:** 79×29 cells per level (`DCOLS` × `DROWS`).
  - The Amulet is on depth 26 and the dungeon goes down to depth 40; depths 27–40 hold lumenstones.
  - Levels persist when you go back up. Brogue also catches up the environment for up to 100 turns.
- **Cells have 4 layers:** dungeon, liquid, gas and surface. There are 215 tile types: walls, doors, secret doors, portcullises, levers, statues, water, mud, lava, brimstone, chasms, bridges, altars, cages, pressure plates, 8 trap kinds (each with a hidden variant), gases and fire.
- **`digDungeon()` pipeline** (`Architect.c`):
  1. Fill the level with granite.
  2. Place a first room. Depth 1 always uses the entrance room; deeper levels can start with a whole-level cavern.
  3. Attach up to 35 rooms, each designed off-map and slid until one of its doors meets a wall. Room types are cross, small cross, small, circular, chunky and cave.
     - The chance of adding a corridor falls from 90% at depth 1 to 10% at depth 26.
     - Caves grow more common with depth.
  4. Add loops: punch a doorway wherever the walk between the two sides is longer than 20 steps.
  5. Turn 60% of door sites into doors.
  6. Add lakes: cellular-automaton blobs, kept only if the level stays connected.
     - What fills them depends on depth: water or chasm at first, lava from depth 4, brimstone from depth 17.
     - Each lake gets a "wreath" around it, such as shallow water around deep water.
  7. Run the autogenerators (49 of them): grass, fungus, rubble, bones, statues, torches, swamps, steam vents, and visible or hidden traps.
  8. Build machines from 71 blueprints:

     | Kind | Count |
     |---|---:|
     | Reward rooms (libraries, vaults, captive allies, kennels…) | 14 |
     | Vestibules that guard a door (locked door, lever and portcullis, barricade, guardian…) | 10 |
     | Key-holder puzzles (altar, flood room, collapsing floor, moats, gas rooms, crypt, gauntlet, boss…) | 32 |
     | Amulet room | 1 |
     | Flavor machines | 14 |

     A locked vault "outsources" its key to a second machine elsewhere on the level.
  9. Build bridges, but only over chasms.
  10. Turn some doors into secret doors. The chance is about 3% × (depth − 1), up to 67% (deeper levels hide more).
  11. Place the stairs. Each level's up-stairs sits where the previous level's down-stairs was, so the stairs line up between depths.
- **Items and monsters** are placed after the dungeon is dug, and the level is then simulated for 50 turns before you arrive.
  - Monsters come as hordes (175 horde definitions with depth ranges). Some hordes spawn in particular terrain, such as eels in deep water or turrets in walls.
  - Wandering hordes keep arriving over time.

## Brogue CE: items

| Category | Kinds | Examples and mechanics |
|---|---:|---|
| Food | 2 | Ration and mango. There is a hunger clock. |
| Weapon | 15 | Dagger, sword, broadsword, whip, rapier, flail, mace, war hammer, spear, war pike, axe, war axe, dart, incendiary dart, javelin. Each has a strength requirement and a special trait (reach, lunge, sweep, penetrate, stagger, sneak-attack multiplier), plus 10 runics such as slaying, quietus and paralysis. |
| Armor | 6 | Leather through plate, with strength requirements and 11 runics such as reflection, absorption and reprisal. |
| Potion | 16 | **Good:** life, strength, telepathy, levitation, detect magic, speed, fire immunity, invisibility. **Bad:** caustic gas, paralysis, hallucination, confusion, incineration, darkness, descent, creeping death. |
| Scroll | 14 | Enchanting, identify, teleportation, remove curse, recharging, protect armor, protect weapon, sanctuary, magic mapping, negation, shattering, discord, aggravate monsters, summon monsters. |
| Staff | 12 | Lightning, firebolt, poison, tunneling, blinking, entrancement, obstruction, discord, conjuration, healing, haste other, protection. Staffs recharge over time. |
| Wand | 9 | Teleport other, slowness, polymorph, negation, domination, beckoning, plenty, invisibility, empowerment. Wands have fixed charges. |
| Ring | 8 | Clairvoyance, stealth, regeneration, transference, light, awareness, wisdom, reaping. You can wear 2 rings. |
| Charm | 12 | Reusable effects that recharge (health, protection, haste, teleportation…). |
| Gold, amulet, lumenstone | 1 each | |
| Key | 3 | Door key, cage key, crystal orb. |

**Identification.** Potion colors, scroll titles, staff woods, wand metals and ring gems are shuffled every game.

**Metered items.** Scrolls of enchanting and potions of strength and life are metered across depths so every run gets about the same number.

## Brogue CE: monsters

There are 67 monster kinds, from rats, kobolds and jackals up to horrors, golems, dragons and liches.

- **Stats:** HP, defense, accuracy, a damage range, and movement and attack speed in ticks.
- **Abilities:** 29 bolt types (fire, lightning, slow, haste, healing, blink, web, arrows…), summoning, stealing, splitting, grabbing, submerging, life drain, corroding your armor or weapon, explosions on death, and 8 random mutations at depth.
- **Allies:** captives can be freed to fight for you, and there are legendary allies.

## What a Delver v1.08 mod can and can't do

Checked against the decompiled v1.08 classes.

- **No code mods in the game.**
  - `ModManager` only loads mod classes after something calls `setScriptingApi`, and nothing in `delver.jar` does.
  - The shipped DelvEdit turns it on with `enable-mod-classes=true`. That is the editor only.
- **What data can do:**
  - Create any existing engine class from JSON (`"class"`) and set its fields.
  - Wire up 25 trigger classes: warps, inventory checks, traps, counters, persistent flags, messages, shops, and Ink dialogue.
  - Use hook fields on entities, such as on-death and on-pickup triggers.
- **Levels:**
  - Static levels can be any size; 79×29 is fine.
  - Each tile has floor and ceiling heights, corner slopes and textures.
  - Water, lava and pits are properties of the floor texture (`tiles.dat`). Note that the base pit texture deals 1000 damage.
  - Levels persist when you go back up.
- **Dungeon order:**
  - If any mod ships `data/dungeons.dat`, it **replaces** the whole dungeon list, and the last mod to ship one wins. Our mod currently ships one (the Revolver test map).
  - Without that file, `generator/<Section>/section.dat` files with several `levelTemplates` (`generated: false`) let Delver **pick one static level at random per floor**.
- **Delver's own generator** only builds square grids of square chunks, so it cannot produce Brogue's layouts. Brogue maps must be generated offline.
- **Fixed rule sets:**
  - 7 potion types: health, magic shield, max health, poison, regeneration, iron skin, paralyze.
  - 11 spell classes: magic missile, spread missile, beam, splash explosion, teleport, heal, apply status effect, enchant weapon, enchant armor, identify, fill map.
  - 11 status effects, including burning, levitate, invisibility, slow, speed, paralyze, poison and drunk.
  - Equipment slots: hat, armor, pants, offhand, 1 ring, 1 amulet.
  - Enchantments are stat modifiers. There are no curses that stick and no strength requirements.
  - There is no hunger.
- **Monsters:**
  - Monsters are picked uniformly from the list for the level's theme, and their stats scale with depth.
  - The AI can do melee, ranged attacks and spells, flying, fleeing, keeping distance, ambushes, and spawning things on death.
  - The AI cannot steal, summon (except by spawning on death or through triggers), have allies, regenerate or submerge.
- **Loot** is weighted by the player's stats and uses the character's level, not the dungeon depth. Exact placement still works with `ItemSpawner` and `MonsterSpawner`.

## How Brogue maps onto Delver (data-only)

### Terrain

| Brogue | Delver |
|---|---|
| Granite or wall | Solid (null) tile |
| Floor, corridor, rubble, bones | Open tile with a floor texture, plus decorations |
| Door | `Door` entity on an open tile, facing set from the neighboring cells |
| Secret door | Hidden-door prefab (`Doors/Hidden_1`) or a secret area |
| Locked vault door and its key | `Door.isLocked` with a key, or `TriggeredInventoryCheck` wired to the vault |
| Deep and shallow water | Water floor texture, recessed a little. Brogue's deep water also makes you drop items; that is lost. |
| Lava and brimstone | Lava floor texture (hurts, fire damage) |
| Chasm | A `TriggeredWarp` on touch to the next depth. Brogue's fall becomes a descent. Don't use the 1000-damage pit texture. |
| Bridge | Floor tiles across the chasm |
| Torches, glowing fungus, lava | Static `Light` entities |
| Grass, foliage, statues, columns, altars, cages | Decorations and props |
| Traps | Delver traps (`TriggeredTrap` explosion, teleport or poison; spikes). Gas does not spread. |
| Stairs (alcoves in the wall) | `stairUp` and `stairDown` markers in the alcove cells |

### Items

| Brogue | How well it fits | How |
|---|---|---|
| Weapons | Good | `Weapon` and `Sword` entries using `reach` (whip, spear, pike) and `speed` (dagger, rapier). Sweep and pass attacks are lost, and so are strength requirements. |
| Armor | Good | ARMOR slot. Runics become `ItemModification` resistances where possible. |
| Potions | Poor | Only 4 of 16 have a matching Delver type: life → max health, caustic → poison, paralysis → paralyze, and confusion is roughly drunk. Levitation, speed and invisibility exist as status effects, but a potion cannot apply them. Delver's shuffled potion colors do resemble Brogue's identification. |
| Scrolls | Partial | Teleportation, magic mapping, identify, and enchanting (as separate weapon and armor scrolls). The other 10 have no equivalent. |
| Staffs | Partial | Become wands: firebolt and lightning become missiles or beams; poison and slow become a status effect. Recharging is lost. |
| Wands | Poor | Slowness, and maybe teleport other (unverified). The rest need allies, polymorph or negation. |
| Rings | Poor | 1 slot with stat modifiers only. |
| Charms, food | No | No recharge mechanic and no hunger. Food can only heal. |
| Gold, keys, amulet | Good or partial | Gold and keys map directly. The amulet can be a quest item at depth 26. |

### Monsters

- **Map well:** the melee and ranged monsters, such as rats, kobolds, jackals, goblins, ogres, zombies, trolls (without regeneration), centaurs (arrows), dar battlemages (fire), turrets and bats.
- **Partly:** jellies can split on death but not when hit.
- **Not at all:** stealing (monkey, imp), summoning, allies and captives, submerging (eel, kraken), grabbing, and totem buffs.
- **Spawning by depth:** use one monster theme per depth band, and give each band Brogue's horde roster for those depths.
- **Art is the long pole.** Delver monsters are sprite sheets. Brogue has only 2D glyph tiles, and Project Broom's skeletal models don't fit Delver.

## Three routes

| | 1. Brogue dungeons, Delver rules | 2. Delver plus a launcher that enables code mods | 3. Brogue authoritative, Delver engine presents it |
|---|---|---|---|
| How | Offline export → convert to static `.bin` levels, plus data-only items and monsters | Our own launcher jar calls `ModManager.setScriptingApi(new ScriptLoader())`, then the game's normal entry point, on the bundled JRE. Java mod classes then add Brogue rules. | Fork the zlib-licensed Delver engine and drive it from Project Broom's Brogue bridge DLL (ABI v24), the way UZDoom was |
| Fidelity | Exact maps; loose items and monsters; real-time Delver combat | Maps exact; rules reimplemented in Java on top of Delver (hunger, more potions, staff recharge, gas, allies…) | Exact: every Brogue rule, turn and item |
| Distribution | Steam Workshop | Players start our launcher instead of Steam's Play button. Workshop-only players get broken classes. | A standalone game. The engine repo has **no Delver art**, so it needs its own art or loads assets from the player's Delver install. |
| Effort | Smallest | Medium–large | Largest: a new frontend plus turn-step input on a real-time engine |
| Unverified | Whether loot and monster markers work in static levels | Whether the launcher works at all. Also, mod classes run sandboxed, so they cannot load native code. | Delver engine's suitability as a turn-based presenter |

**All three routes start with the same piece:** a Brogue-cell → Delver-tile converter.

## Chosen route: a Brogue host inside the shipped Delver

This is a cheaper version of route 3. Brogue CE stays the authority, as in Project Broom. But instead of forking the engine, our own jar sits next to the real, installed Delver.

**How it works**
- The launcher (`tools/run-brogue-host.ps1`) starts Delver's bundled Java 8 with `delver.jar` and `brogue-host.jar` on one classpath.
- `doomdelver.brogue.Launcher` loads Project Broom's `brogue-bridge.dll` (API v24) through a JNI shim (`brogue-host/native/brogue_jni.c`), then calls Delver's own `DesktopStarter.main`.
- Delver creates both the player and every level from data:
  - `player.dat` and each `dungeons.dat` entry give a Java `"class"`.
  - So a `BroguePlayer` and a `BrogueLevel` of ours can take over input and the map without patching Delver.
- Delver runs from its own working folder, `build/brogue-run/`:
  - Delver reads `mods/` and writes `save/` relative to its working folder, and its base assets come from `delver.jar`.
  - So a Brogue run sees only `mod/BrogueDelver` (junctioned into `build/brogue-run/mods/`) and keeps its own saves.
  - The normal install, its mods (including DoomDelver's test `dungeons.dat`) and its save slots are never touched.
- What we get from this:
  - No Delver code is redistributed or modified.
  - Delver's own art, renderer and UI are used.
  - Our code has no sandbox: it is on the normal classpath, not loaded as a mod class.

**Milestone 0 is done.** `tools/build-brogue-host.ps1` then `tools/run-brogue-host.ps1 --probe` (run on 2026-11-22) showed:
1. Brogue starts seed 1 inside Delver's JVM: depth 1, 79×29, 8 creatures, 18 items. One wait advances it to turn 1.
2. The real Delver boots to its main menu.
3. On Delver's render thread, `JsonUtil.fromJson` creates our `ProbeItem` from a `"class"` name, and the same thread reads Brogue's state.
4. Delver then exits cleanly. Its process exit code is −1 even on a normal quit.

**Milestone 1 is done.** `tools/run-brogue-host.ps1 --seed 1 --screenshot <png>` (run on 2026-11-22):
1. Starts a new Delver game in the run folder's save slot 0.
2. `BrogueLevel` (named in `mod/BrogueDelver/data/dungeons.dat`) builds Brogue's current depth from the live bridge. Seed 1, depth 1 gave:

   | Built | Count |
   |---|---:|
   | Open tiles | 1,153 |
   | Wall cells | 1,138 |
   | Doors | 8 |
   | Liquid tiles | 573 |
   | Hole/chasm tiles | 16 |
   | Lights | 89 |

3. The Delver player starts on Brogue's player cell (38,26).
4. Delver renders the result: stone walls, grass, water, the hole, and the stairs alcoves.

**How the map was checked.** `BrogueLevel` writes `build/brogue-run/brogue-seed<N>-depth<D>.txt`, a top-down view read back from the built Delver tiles. Compared cell by cell against depth 1 of Project Broom's independent exporter JSON for seed 1, **all 2,291 cells match**.
- The comparison found one thing worth knowing: Brogue's `TRAP_DOOR` tile is a visible hole ("you plunge through a hole in the ground!"). It is drawn as a chasm, and Project Broom's exporter doesn't flag it as one.
- The host treats any visible `T_AUTO_DESCENT` cell as a hole. Hidden trap doors are not chasms to the bridge, so they stay hidden.

**What the map builder does** (`BrogueMapBuilder`):
- One Brogue cell becomes one Delver tile at the same x/y. Walls and undiscovered secret doors are solid.
- Doors become open tiles with a Delver door marker.
- Liquids and holes are recessed floors: water −0.78/−0.56, lava −0.62, mud −0.56, holes −2.0.
- The ceiling is uniform (0.8).
- Floor textures come from Brogue's surface and dungeon layers: grass, fungus, debris, carpet, marble, wood bridges.
- Static lights go at torch walls, lava, luminescent fungus and stairs, plus dim fill lights.
- No tile carries Delver gameplay. Lava uses texture 25, not the damaging 24, and holes don't use the 1000-damage pit texture.

**Milestone 2 is done: Brogue owns player movement.** `BroguePlayer` is named in `mod/BrogueDelver/data/player.dat`.
- **Controls.**
  - W/S/A/D (Delver's bindings) send one Brogue move in the direction you face. Two keys give a diagonal.
  - With one key held, you only step diagonally when facing within ±15° of a diagonal; otherwise the move snaps to the nearest cardinal.
  - Z rests a turn and X searches. Mouse look stays Delver's.
- **Turn flow.** Brogue resolves the turn: walls, doors, attacks and monsters. Then:
  - The camera glides 0.14 s to Brogue's new cell.
  - Brogue's messages and prompts show on Delver's HUD, and HP comes from Brogue.
  - Delver's own walking is off (`getWalkSpeed()` returns 0).
- **Key repeat.** A press is one action. Holding repeats after 0.3 s, at most once per step. A press made mid-glide is buffered, not lost.
  - Without this, a held key at a wall, or a held Z, sent an action every frame. In testing that gave an unseen kobold enough turns to kill the character, and Brogue reported the death correctly.
- **Doors.** Doors are `BrogueDoor`s. They open and close only when Brogue's cell says `OPEN_DOOR`, including when monsters walk through them. Delver's use, lock, stuck and break behaviour is off.

**How milestone 2 was checked** (2026-11-22, seed 1):
- `BrogueDirections` passes 15 offline facing/key cases: cardinals, back, strafe, two-key diagonals, near-diagonal snapping, and wrapped angles.
- `--walk` sends 31 actions through `BroguePlayer`: 3 north, 20 west, through the door at (18,24), 4 west where the last one is blocked by a wall, then rest and search.
  - After each one: player tile = Brogue cell, all 8 doors = Brogue's state, HP = Brogue's.
  - **31/31 in sync.** The wall bump costs no turn and shows Brogue's "The rough stone wall is firm and unyielding."
- `--keys "W*3,A,face:W,W,W,S,D,Z,X,face:E" --expect 36,22` presses real keys through Delver's `GameInput`.
  - Every press sent exactly the expected number of actions (holding W repeated exactly 3).
  - Every direction was right, every step was in sync, and the run ended on (36,22).

**Milestone 3 is done: monsters and floor items are drawn.**
- **Creatures.**
  - Every creature Brogue shows you directly is drawn as a `BrogueCreature`: a Delver monster with Delver's AI, damage, loot and XP switched off.
  - It appears where Brogue first shows it, glides as Brogue moves it, and goes when Brogue stops showing it.
  - The look follows Brogue's *presented* kind, so hallucination and polymorph change it.
- **Stand-in sprites.**
  - `BrogueStandIns` picks a Delver sprite for each of Brogue's 67 kinds: goblins for kobolds and goblins, slimes for jellies, the floating eye for bloats, ghosts for wraiths and phantoms, the lich for the lich, and so on, with size multipliers.
  - These are placeholders until Brogue-specific art exists.
  - Delver has no rat; rats use the worm.
- **Turn events.**
  - Brogue's damage events play Delver's hit effects on the creature, or the hit flash and camera shake on the player.
  - Combat deaths play Delver's death visuals (particles, blood pool, corpse) without Delver's loot or XP.
- **Floor items.**
  - Items appear once you have seen them, as `BrogueFloorItem`s using a matching Delver sprite. Potions use Delver's seven potion colours, mapped from Brogue's 21.
  - They're pictures only: E shows Brogue's name for the item, and walking onto the cell lets Brogue pick it up.

**How milestone 3 was checked** (2026-11-22, seed 1). Each step now also checks:
- every creature Brogue shows directly has exactly one proxy on its cell, and no extra proxies;
- every seen floor item has a proxy on its cell.

The runs:
- **Ambush run (48 actions, `hunt` tokens chase the nearest creature):** 0 out of sync.
  - The rat and kobold appear as Brogue sights them.
  - The rat's proxy leaves and comes back as it flees in and out of view.
  - The kobold dies to a sneak attack ("You dispatched the kobold in its sleep.").
- **Fight run (31 actions):** 0 out of sync.
  - The kobold wakes and attacks ("The kobold clubs you.", HP 29/30), is hit ("You hit the kobold"), and dies ("You defeated the kobold.").
- **Earlier tests:** the 31-action walk and the real-key test still pass.
- **A test fix:** the player now only counts as idle once creature glides have finished too. Otherwise a check could catch a creature mid-glide on turns when the player didn't move.

**Milestone 4 is done: stairs and falls change depth.**
- **One level object, rebuilt in place.**
  - When Brogue's depth changes after a turn, `BrogueLevel.rebuild` disposes the old depth's entities and builds the new depth into the same Delver level.
  - The camera starts on Brogue's arrival cell and fades in from black.
  - Delver's own level-change and Kryo save path isn't used at all. Brogue already keeps every visited depth, so going back up rebuilds from Brogue's remembered state.
  - Seen floor items are remembered per depth.
- **Stairs.**
  - Brogue's stair alcoves show Delver's look: a floor hatch going down (texture 9), a ceiling hatch going up (texture 8), and the theme's ladder sprite as a `BrogueStairs`.
  - Its Delver "use the stairs" level change is off; you walk into the alcove and Brogue takes you.
  - `BrogueLevel` also clears Delver's `up`/`down` stairs references. Otherwise Delver turns the player to face out of the "up" stairs at level start, which the real-key test caught.
- **Questions.**
  - Brogue asks before dangerous moves ("Dive into the depths?"). In bridge API v24 that pauses the command (`INTERACTION_REQUIRED`).
  - The HUD shows the question with "(Y: yes, N: no)". Y answers yes through `brogue_bridge_respond`; N or any other key answers no.
  - Item, text and target questions belong to milestone 5. For now they're cancelled at once, so Brogue never stays paused. While paused, Brogue rejects every other action, so leaving a question unanswered would freeze the game.
  - The older "retry with `confirmed`" path is kept for prompts the bridge answers no to without pausing.

**How milestone 4 was checked** (2026-11-22, seed 1). One run of `--walk "down,shot,up,goto:35;5,W,yes,shot"`:
1. `down`: a BFS route of 49 steps to depth 1's down stairs at (66,2), into depth 2.
2. `up`: back to depth 1 by depth 2's up stairs, arriving at (66,3).
3. `goto:35;5`: across depth 1 to the edge of the hole. A rat followed and fought along the way.
4. `W`: Brogue asks "Dive into the depths?"
5. `yes`: the player falls to depth 2, landing on (32,5) with fall damage (HP 30→20).

Results:
- Every one of the 175 moves stayed in sync: player cell, depth, doors, HP, creatures and items.
- The rebuilt maps were compared against Project Broom's export:
  - **Depth 1, rebuilt on the return trip:** 0 differing cells.
  - **Depth 2, rebuilt on the fall:** 1 differing cell, a bloodwort pod (`BLOODFLOWER_POD`, solid at generation) that was open by then. Brogue grows and bursts these pods over time, and catches a revisited level up by up to 100 turns. I didn't inspect the live cell, but the builder only opens cells Brogue reports as non-solid.
- The fight walk and the real-key test still pass.

**Milestone 5 is done: Brogue's inventory and item commands.**
- **The inventory window** (`BrogueInventoryOverlay`, a Delver `WindowOverlay`).
  - I opens it. `BroguePlayer` takes the I key event out of the queue before Delver's own (empty) inventory sees it.
  - It lists Brogue's inventory by Brogue's letters.
  - A letter (or a click) selects an item and shows Brogue's full description. Then only the actions Brogue allows for that item are offered (the bridge's per-item flags): e equip, r remove, a eat/drink/read/use, t throw, z zap, d drop.
  - I or Esc closes it. Esc comes for free: Delver pops the top overlay instead of opening its pause menu.
- **Commands.** Every action is a bridge item command (`equip`, `unequip`, `drop`, `apply`, `throw`, `use_staff`, `use_wand`) through the same turn path as moves. That means the same sync, messages, depth-change rebuild, and teleport/blink snapping (moves of more than one cell snap instead of gliding).
- **Questions inside item commands.**
  - Yes/no questions ("Not hungry… Eat it anyway?") use Y/N.
  - Item-choice questions ("Enchant what?", "Identify what?", ring replacement) reopen the window in choose mode, listing only the items Brogue offers. Esc cancels only if Brogue allows it. If the window is closed while Brogue still waits on a choice that can't be cancelled, it opens again, so Brogue never stays paused.
- **Aiming throws and zaps.**
  - Choosing throw or zap closes the window and aims along your view. The HUD shows "Throw 14 darts at the kobold, E: throw, Q: cancel"; E fires and Q cancels.
  - Aim assist works like Brogue's auto-target: the shown creature nearest the view direction, within 12° and with no wall in between, up to 16 cells. Otherwise it's the first creature or the last open cell along the view.
- **Names.** The bridge names items without Brogue's details ("darts"), so the host adds the count ("15 darts"). Brogue's `<12>` strength marker shows as "(str 12)", because Delver's font draws `<` and `>` as HUD icons. A refused command shows "You can't do that."

**How milestone 5 was checked** (2026-11-22). Every step was also checked for sync.

- **Seed 1 item run** (25 actions, 0 out of sync):
  - Took the leather armor off and on ("You are no longer wearing…", "Now wearing…").
  - Ate when not hungry: Brogue asked "Eat it anyway?", yes gave "That food tasted delicious!"
  - Threw a dart at the sleeping kobold ("The dart hit the kobold."). Then aimed and fired with the real E key ("The dart hit the kobold. (x2)").
  - Walked onto floor items, so Brogue picked up gold and a sword. Dropped the darts ("You dropped 13 +0 darts").
  - Thrown darts that hit don't reappear on the floor. That is Brogue's rule: `throwItem` deletes a thrown weapon that hits (`Items.c:5984`); only misses land.
- **Seed 1 choice run:**
  - Picked up two scrolls and read one. Brogue asked "Enchant what?", and the choose window listed only the enchantable items.
  - Choosing the sword gave "Your sword gleams briefly in the darkness. This is a scroll of enchanting." The scroll then shows as identified.
- **Seed 14 zap run:**
  - Seed 1's only wand is in a sealed vault (no path in), so seed 14 was used: its hickory staff lies loose on depth 1.
  - Picked it up and aimed with the kobold slightly off-centre; aim assist took it.
  - E zapped it: "(Your hickory staff must be a staff of firebolt.) The flame kills the kobold."
  - An accidental test sent a zap with a potion's letter. The bridge refused it (`INVALID_ACTION`), no turn passed, and everything stayed in sync.
- **Earlier tests:** the stairs-and-fall walk, the fight walk and the real-key test still pass.

**Milestone 6 is done: terrain changes, fire, gas and props.**
- **Changed cells are rebuilt each turn.**
  - The builder gives every cell a key: wall, or open with its floor texture, height, ceiling texture, door and prop.
  - After each turn `BrogueLevel.updateTerrain` recomputes the keys from Brogue and rebuilds only the cells that changed: tile, door, prop. Then `GlRenderer.refreshChunksNear` rebuilds the meshes around them and the minimap redraws.
  - When a wall opens or closes (a secret door found, tunnelling), static lighting is redone.
  - This covers found secret doors, burned grass, floods, collapsing bridges, revealed trap doors, trampled foliage and opened cages.
- **Fire.** `BrogueFire` is Delver's animated flame, light, sparks and crackle on each visible burning cell (48 at most). Delver's own spreading, burning and burning-out are off; Brogue says where fire is.
- **Gas.** Each visible gas cell gets a Delver puff-smoke emitter (140 at most).
  - It's tinted with Brogue's gas colour, see-through (alpha blend, 40% fading to 0), and puffs faster at higher concentration.
- **Props instead of wall blocks.** A solid cell whose dungeon layer isn't a wall type is now an open tile with a Delver prefab:
  - statues → `Obelisk`; cages and portcullises → `Bars`; altars → `Altar`; pedestals → `Small Column`;
  - coffins → `Headstone`; bloodwort, crystals and dewars → `Crystal`; barricades → `Wood Beam`.
  - Foliage gets `Grass` tufts, which go when trampled.
- **Traps.** Revealed traps, pressure plates and vents use a plate floor texture (atlas tile 22).

**Bug fixed (present since milestone 1).** Brogue's "secret" flag also marks hidden floor traps, and the builder drew every secret cell as wall.
- That was wrong geometry and hinted where traps were. It showed up as constant "walls changed" while walking.
- Now only `SECRET_DOOR` is a wall, and hidden traps look like floor.
- A related leak is also fixed. When a trap door is revealed, Brogue rings it with chasm edge, sometimes onto a neighbouring trap door that is still hidden. Such a cell no longer becomes a visible pit; a pit needs no hidden layer.
- My Broom comparison script had the same secret rule. With both fixed, seed 1 still matches: depth 1 has 0 differing cells, and depth 2 has only the bloodwort pod cell.

**How milestone 6 was checked** (2026-11-22). Every step now also checks that all 2,291 built cells match the keys Brogue's current state gives (0 mismatches in all runs). Seeds with the right items were found by a headless scan of seeds 1–80.
- **Fire (seed 16):** threw an incineration potion.
  - "(It must have been a potion of incineration.) The flask shatters and its contents burst violently into flame!"
  - The fire grew from 12 to 25 cells over 15 turns, and 23 cells of grass burned.
  - It reached the player ("You catch fire.", HP 30→19). 19/19 steps in sync.
- **Gas (seed 6):** threw a caustic potion ("…a deadly purple cloud…").
  - The cloud grew from 13 to 42 cells and hurt as Brogue says ("You can feel the purple gas eating at your flesh").
  - All steps in sync.
- **Secret door (seed 6):** searched five times beside the secret door at (12,24).
  - "You finish your detailed search of the area." The door appeared and the door count went 11→12.
  - Walking through it led into a hidden treasure room with 5 items. 12/12 in sync.
  - With the fix, walls change exactly once in that run, at the door.
- **Props:** bloodwort pods on seed 1 depth 2 show as glowing crystals, and foliage as grass tufts.
- **Earlier tests:** stairs-and-fall and real keys still pass.

**Found while testing: death and restart.** In the first gas run, the player walked on at 4 HP onto a hidden trap door, fell, and died. Delver's game over flow then started a new Delver game on top of Brogue's finished game. Milestone 7 fixes this (below).

**Milestone 7 is done: save, continue, death and new game.** Each Delver save slot holds its own Brogue game, saved in Brogue's own format.
- **Files.** In `save\<slot>\`, Brogue keeps two files:
  - `brogue-working.broguerec`, its recording of the running game;
  - `brogue.broguesave`, the suspended game.
  - Delver's `player.dat` sits beside them. Delver no longer writes a level file: `BrogueLevel` turns off Delver's level saving, so Continue always rebuilds the level from Brogue.
- **Save.** Leaving the game saves it through the bridge's persistence calls (`SAVE` ends the run, as Brogue's save does). That covers quitting to the menu and closing the window.
  - `BrogueGameApplication` replaces Delver's application class. It saves Brogue just before Delver's own save, and also on window close, which plain Delver doesn't save on.
  - If Brogue is waiting on a yes/no question, the save answers no first.
- **Continue.** The slot's Delver game loads, then `BrogueLevel.load` loads the Brogue save.
  - The bridge replays the save (32 events per step) up to the saved turn.
  - Delver builds the level from that state.
  - Only then does Brogue resume recording and delete the save it loaded, as Brogue CE does. A save that can't be read is kept, renamed `.unreadable-<time>`, and a new game starts.
- **Player object.** Delver writes `player.dat` without the class name, so a continued game reads back a plain `Player`. `BrogueLevel` replaces it with a fresh `BroguePlayer` from the mod's `player.dat`, keeping only the view direction. Brogue holds everything else.
- **Death.** When the bridge reports the game over:
  - the player shows Brogue's cause and sets HP to 0, so Delver's own death plays: the fall, then the game over screen;
  - the game over screen (`BrogueGameOverScreen`) adds Brogue's cause and score under Delver's text;
  - Delver deletes the slot, and its "next run" starts a new Brogue game with a random seed.
  - A Brogue win goes straight to Delver's win screen. Delver's own win would warp to its ending level.
- **Remembered floor items.** After a continue, Brogue's item ids are new. When a depth is first built in a Delver game, floor items on cells the player has discovered count as seen, as Brogue's map remembers them. Without this, a continue forgot items out of view.
- **Seeds.** `--seed` now sets only the first new game. Without it, play uses random seeds; the test modes use 1.
- **Test slot.** The test modes play in save slot 3 (`--slot 2`); slots 1 and 2 are left for play. `--autostart` clears that slot first, and `--continue` keeps it.

**How milestone 7 was checked** (2026-11-22). The bridge's state hash includes its entity ids, which are renumbered on load, so the launcher logs a fingerprint without ids or cosmetic colours (`BrogueSnapshot.fingerprint`). Every walk below had 0 steps out of sync.

| Run | What it did | Result |
|---|---|---|
| A | Seed 1: 9 moves, `quit`, `continue`, then 6 moves, 2 wall bumps and 12 hunting steps (a fight) | Fingerprint before quit = after continue (`5ae0bf31…`). The 83-byte save replayed 9 turns in 16 ms. End `1a7c1713…`. |
| B | The same actions with no quit | End `1a7c1713…`, the same as A, including the fight's HP loss (30→29) |
| C | Two processes: 9 moves then close the window; then `--continue` and the rest | Window close saved the game. End `1a7c1713…` again. |
| E | Seed 1: walk to the chasm edge, Brogue asks "Dive into the depths?", `quit`, `continue`, ask again, `yes` | The save answered no first. End `20d14ad1…`, the same as answering no in game. |
| F | Seed 1: `down`, `quit`, `continue` on depth 2, then `up` | Depth 2 continued with the same fingerprint, and depth 1 was rebuilt from Brogue's memory. End `3502a860…`, the same as without the quit. Depth 1 still matches Broom's reference map with 0 differing cells. |
| D | Seed 6: drink the caustic potion and wait in the cloud | "Killed by a cloud of caustic gas", turn 46. Delver's game over screen showed the cause and score, and the slot was deleted. The next run was a new Brogue game (seed 1160420896), and the walk carried on there in sync. |

Also re-run: `--probe`, and the real-key test (`--keys … --expect "36,22"`).

The `NullPointerException` from the first gas run is Delver's own. The game over backdrop level has an ambient sound entity with an empty sound file. Delver catches the error and turns that entity off.

**Milestone 8 is done: a player download.** `tools/package-brogue-delver.ps1 -Version X` builds `build/package/BrogueDelver/` and `BrogueDelver-X.zip`.
- **Contents:** players unpack one folder:
  - `BrogueDelver.cmd`;
  - `bin\` (`brogue-host.jar`, `brogue-jni.dll`, `brogue-bridge.dll`);
  - `mods\BrogueDelver\`;
  - `README.txt`, `CREDITS.txt`, `LICENSE.txt` (AGPL v3);
  - `source\BrogueDelver-source-X.zip`.
  - Delver is not in it; players use their own copy.
- **The bridge is vendored.** `third_party/brogue-bridge/` holds the Brogue CE 1.15.1 + bridge source from Project Broom (provenance in its `VENDORED.md`). Project Broom's base commit is `fb484b7`, but the bridge we use includes that checkout's uncommitted changes, so a submodule pin wasn't possible.
  - `build-brogue-host.ps1` now builds `brogue-bridge.dll` from it with Project Broom's own make command (MSYS2), instead of copying a DLL from `C:\Temp`.
- **Launcher** (`brogue-host/package/BrogueDelver.cmd`). It finds the Delver folder from, in order:
  1. Steam's `%command%` (the launch option passes Delver's exe path);
  2. `delver-path.txt` next to it;
  3. Steam's default folder and every library in `libraryfolders.vdf`.
- It then runs Delver's own `javaw` with the folder itself as Delver's working folder: saves, settings and `brogue-delver.log` (new `--log` option) stay there. It refuses to run from a folder it can't write to.
  - Double-clicked, it starts the game and closes.
  - From Steam, it waits for the game, so Steam counts the session.
- **Steam layer.** `BrogueSteamApi` keeps Delver's Steam API with no Workshop mods (a subscribed Delver mod could replace `dungeons.dat` or `player.dat`) and no Delver achievements (a Brogue death isn't a Delver death).
- **Map dumps.** The `brogue-seed…-depth….txt` maps are now written only in the test modes, not into players' folders.

**How milestone 8 was checked** (2026-11-22):
- **Bridge from vendored source:** the built DLL equals Project Broom's DLL except 10 bytes, the PE timestamps and checksum.
- **Unpacked package** (to a fresh folder whose path has spaces and parentheses), started through `BrogueDelver.cmd`:
  - Delver was found through Steam's registry entry;
  - the quit/continue walk ended on the same fingerprint as before (`1a7c1713…`);
  - all output went to `brogue-delver.log`, including Delver's own log lines.
- **Steam-style start** (`BrogueDelver.cmd "<Delver>\delver.exe"`): it found Delver from that path, the script waited while the game ran and ended with it, and the Steam API reported "not started by Steam".
- **`delver-path.txt`:** a wrong path gave the "Could not find Delver" message, so the file comes first. The right path, with a trailing backslash, played a walk.
- **Rebuild from the source zip alone** (unpacked, no git) produced the whole package again. Its bridge DLL differs from ours only in 6 timestamp bytes.

**Set pieces (Brogue's machines).** Brogue CE has 71 machine blueprints:
- item vaults and libraries;
- captive allies and legendary allies;
- key puzzles (collapsing floors, floods, lever bridges, lava moats, burning grass, rat traps, worm tunnels, haunted rooms, zombie crypts, guardian gauntlets, sacrifice altars);
- ambushes and turret gauntlets;
- shrines, camps and idylls.

Brogue generates them and runs their rules, so they were already in every level. A headless scan of 800 seeds with Project Broom's exporter found the shallowest example of each terrain type, and looks were added for the machine tiles that had none:

| Brogue tile | Look in Delver |
|---|---|
| Levers (`WALL_LEVER`, `TURRET_LEVER`, `WALL_LEVER_PULLED`) | Delver's own floor lever just in front of the wall face, 1.5× size, with its handle up, or down once pulled. The handle is a `ButtonModel` subclass that Delver's use key doesn't move; Brogue pulls a lever when you walk into it. A hidden lever stays plain wall until found. |
| Turrets in walls | The creature stand-in stands on the wall face toward the open side instead of inside the wall |
| `CRYSTAL_WALL` (scroll of shattering) | Large crystal meshes on open tiles, so you can see through them as in Brogue |
| `ELECTRIC_CRYSTAL_OFF` / `_ON` | Crystal mesh; full-bright once lightning lights it |
| `MACHINE_GLYPH`, `_INACTIVE`, `SACRED_GLYPH` | Carved-stone floor texture (atlas tile 17): "engraved into the floor" |
| `SPIDERWEB`, `NETTING` | Delver's web sprite (cave sprite 17); nets tinted brown |
| `BRAZIER` | Delver's temple brazier mesh; Brogue's fire on it is drawn like any fire |
| `PORTAL`, `DUNGEON_PORTAL` | Delver's magic fire effect |
| `MANACLE_T/B/L/R` | Delver's hanging chains around a captive |
| `STONE_BRIDGE` | Stone floor instead of wood |

Three bugs turned up and were fixed:
- **Props added or removed after a level was built.** Delver draws static meshes only in each chunk's merged mesh, built from the level's static entities. Props spawned into the normal entity list after the build were invisible, so a cage closing in play or a lever being found showed nothing. Static-mesh props now go into the static list, and the chunk is rebuilt. This was present since milestone 6.
- **Group prefabs.** A prefab group (glowing crystal, brazier fire) hands its parts to the level and switches itself off. Removing the prop now removes every part, and redoes the lighting when a part was a light.
- **"No tile" meant "wall" only after a rebuild.** Delver's level setup gives every wall cell a solid tile. Wall tests now look at `renderSolid`; this affected fire and gas placement too. A wall that stays a wall (a lever found) keeps its decorated tile.

**How the set pieces were checked** (2026-11-22). All walks below had 0 steps out of sync.
- **Lever bridge (seed 149, depth 1, "levitation challenge").**
  - Five searches beside (19,8) revealed the hidden lever: "You finish your detailed search of the area." The lever appeared.
  - Walking into it pulled it: "A stone bridge extends from the floor with a grinding sound. The lever moves."
  - The lever switched to pulled, and the bridge grew cell by cell over the chasm, each cell rebuilt as stone floor, while jackals attacked.
- **Captive (seed 2, depth 1):** chains hang either side of the shackled captive.
- **Net trap (seed 1, depth 2):** Brogue asked "Step onto the pressure plate?" and Y said yes. "A net falls from the ceiling!": 13 cells of brown netting, and three moves spent struggling in it.
- **Looks for deeper tiles:** a test-only walk token, `lookbook`, sets every built look out in front of the player for one screenshot. It shows crystal wall, crystal, lit crystal, brazier, portal, web, net, chain, both lever poses, a turret in a wall and a glyph floor. Seed 1 is used because glyphs, turrets, webs and braziers first appear around depths 5–8. The deep walk tried (seed 3 to its depth-5 shrine) failed in the test router: no route on depth 3.
- **Regressions:** the seed 6 secret door, the save/continue walk (same fingerprint `1a7c1713…`), and seed 1's map against Broom's (0 differing cells).
- **Router fix:** the router now steps around known traps and pressure plates unless one is the destination; before, it looped on Brogue's question.

**Not yet:**
- Lighting is Delver's: Brogue's darkness (dark floors, darkness patches, the haunted house darkening), glyph glow and crystal-wall light aren't shown, and a newly appeared bridge over a dark chasm stays dark.
- Cosmetic tiles still drawn as plain floor or wall: coffins (headstones), bedrolls, blood, vomit, ectoplasm, embers, ice, the amulet altar, mud walls (stone texture).
- Glyph states (dim, glowing) look the same.
- Not seen in play yet: turrets emerging in a gauntlet, guardians and glyphs, crystal walls from shattering, braziers, portals, flood rooms and collapsing floors. Their rules are Brogue's, and their terrain changes go through the same per-turn rebuild the lever bridge used. (The rat trap has since been seen; see below.)

**Delver-style height (`BrogueRelief`).** Brogue's levels are flat grids: one floor height, one ceiling. The host now gives them Delver's shape. It is purely visual: Brogue's map and rules don't change, and fingerprints are unchanged.
- **Floor levels** (made bolder after the first play test still looked flat).
  - Areas of the map sit higher or lower, up to ±0.4, in swells about 7 cells across, with rolls of ±0.08 on top.
  - Walls don't hold the floor down, so corridors and room edges climb and dip too.
  - The floor eases back to its base height over about 2.5 vertices toward doors, stairs, liquid, holes, bridges and daises, so those keep Brogue's look and the water's banks slope down to it.
  - It's all ramps: every tile shares its corners with its neighbours, so there are no steps to catch on.
- **Ceilings.**
  - The ceiling follows the floor, so a raised area keeps its headroom.
  - Headroom varies by area (+0.3 / −0.15).
  - Over open space the ceiling vaults: it rises with distance from the nearest wall or door, climbing quickly off the wall and levelling off about 5 cells in, up to about 1.6 extra (±40% by area).
  - Away from the walls it is a little rough (±0.08).
  - One-cell corridors keep low ceilings; big rooms and caverns get high vaults.
- **Altars and pedestals you step onto** are a raised dais (+0.12) with a carved stone top (atlas tile 18). Delver's altar mesh is no longer drawn there: it filled the view while you stood on the altar to take a key. Caged and blocking altars keep their meshes.
- **How it's built.**
  - Heights are offsets on the grid's vertices, which Delver's tiles take as corner slopes. Neighbouring tiles share corners and join without seams; a dais is a tile-level step.
  - Delver's corner names are odd: NE is a tile's (0,0) corner, NW (1,0), SE (0,1), SW (1,1).
  - The heights are worked out once per depth build, from the walls and doors then and the game seed and depth. A later change (a secret door found, walls bursting) rebuilds its cells to the same heights instead of moving the ceiling.
  - Creatures, floor items, props, fire and gas stand at the sloped floor height of their cell's middle.
- **How it was checked** (2026-11-22). Screenshots on seeds 1 and 4 show:
  - vaults over the seed 1 start room and its caverns, with the one-cell corridor staying low;
  - the seed 4 key on its dais.

  With the heights in, these were re-run, each with 0 steps out of sync:
  - the save/continue walk (same fingerprint `1a7c1713…`);
  - the seed 6 secret door;
  - the seed 149 lever bridge (same fingerprint `e1521cca…`);
  - the seed 1 map against Broom's, depth 1: 0 differing cells; depth 2: only the known bloodwort cell. The text map now marks stone bridges as bridges too.
- **Bolder version checked** on seed 442702241, the first play-test seed. Its start room, east side, west side and north room show rising and falling floors under taller vaults.

  These were re-run with the same fingerprints and 0 steps out of sync:
  - save/continue (`1a7c1713…`);
  - the seed 149 lever bridge (`e1521cca…`);
  - seed 1 stairs down and up (`3502a860…`);
  - seed 1's map against Broom's (0 differing cells).
- **Terraces and ledges.**
  - Plain floor more than 2 cells from doors, stairs, liquid, holes, bridges and daises can sit one step (0.22) up or down, picked by broad smooth noise. Neighbours never differ by more than one step, and lone cells are flattened back.
  - Between terraces there is a real stone ledge, a tile-level step with the slopes continuing on top. The smooth swells were toned down to ±0.3 to suit.
  - Ceilings rise with a raised terrace, so the headroom holds.
  - Delver lifts the view up a step by itself (its step height is 0.35).
- **Following the floor down.** Delver's gravity can't keep up with a 0.14 s glide down a ramp or off a ledge, so the view hung up to 0.45 above the floor and then dropped, like small hops.
  - The view now follows the floor down at 0.1 per frame. Brogue's player never jumps or falls by Delver's rules; a fall into a hole is Brogue's depth change.
  - Creatures take the sloped floor height right under them as they glide, so they walk ramps and step onto ledges.
- **The sync check now reports the view's height** above the floor it stands on, by Delver's own rule (the highest floor under its footprint). A view more than 0.3 off is flagged as stuck.
  - Your seed walked to its down stairs (51 cells across terraces); seed 1 went down and up; seed 4 went to the altar; seed 149 did the lever bridge.
  - All were in sync with unchanged fingerprints, and the view was within 0.12 of the floor at every check (0 on most).
- **Lighting from Brogue's light map.**
  - Brogue works out light for every cell each turn: the player's miner's light (dimmer and smaller deeper down), torches, luminescent fungus, lava, fire, glowing creatures, darkness patches, sunlight and glyphs.
  - A new export in the vendored bridge, `brogue_bridge_copy_light`, copies that light as the multipliers Brogue's own renderer applies. It is recorded in `third_party/brogue-bridge/VENDORED.md` and reads only.
  - `BrogueLevel` overrides Delver's `getLightColorAt`, which lights the level geometry as it's built and also creatures, items and doors. Brogue's light map replaces Delver's light entities (they stay as a fallback).
  - **Cells in view** show Brogue's light; about 230 shows as full brightness. Brogue's values ran about 120–310 around the player on depths 1–4, and 100 would have washed everything out.
  - **Seen before:** the light from when last seen, at 42% and cooled toward blue-grey, as Brogue draws remembered areas.
  - **Never seen:** near-black; magic-mapped cells are faint purple.
  - Light is blended between the centres of open cells only, so it doesn't bleed through walls.
  - The map is swapped whole each turn, because Delver may read it while building chunks. Only chunks whose light changed are rebuilt: 1–4 of the level's 10 per move, holding 107–121 fps.
  - **Checked:**
    - seed 1, depths 1–4;
    - your seed's start room;
    - beside seed 1's down stairs and wall torch;
    - the save/continue walk, with the same fingerprint (`1a7c1713…`) on the rebuilt bridge.
  - A test walk token, `lightinfo`, logs Brogue's light around the player.
  - **Not yet:** Delver's light entities (the earlier vault lighting) are now only a fallback. Remembered light resets when a depth is rebuilt (after a continue or a revisit), so remembered cells then show a plain dim grey.
- **Rat trap (seed 4, depth 1).** Taking the key from the altar burst 36 wall cells into rubble and released ten rats. A hidden vent paralysed the player, who died in the new open area. The walk went on through the game over screen into a new run, in sync throughout.
- **Lighting the vaults.** Delver's normal light fades with full 3D distance, as (1 − distance/range)², so a fill light at hand height barely reached a high vault. Now:
  - Each fill-light spot takes the highest point of the vault nearby.
  - Where the ceiling rises at least 0.45 there, it is Delver's full-height kind (`lightFullHeight`). That kind all but ignores height when fading, at about half the strength, so it is 1.6× brighter, set at mid-height, with range 5 + 1.5 × rise.
  - A vault gets one even where a wall torch already reaches, at normal strength there.
  - Lower ceilings keep the old fill light.
  - Seed 1's start room, east side, far room and lake-side room now show their vaults lit top to bottom (91 lights on depth 1, was 89). The walks stayed in sync; light changes nothing Brogue sees.

**Bolts and thrown items in flight** (`BrogueShots`, `BrogueShot`; 2026-11-23). Brogue resolves a throw or a zap at once. The host now shows it flying along Brogue's own path, in the order Brogue resolved it. It is only a picture: fingerprints are unchanged.
- **Thrown items.** The bridge already reported each cell a thrown item passes, where it hit, and where Brogue put it down.
  - The flying copy has the item's own picture and tumbles in an arc; darts and javelins fly straight, drawn as Delver draws its arrows.
  - It stops at a wall's face and hops back to where Brogue drops it; its floor picture appears when it lands.
  - A potion that breaks scatters glass in its colour, with Delver's breaking-pottery sound.
- **Bolts.** Brogue's `zap()` reported nothing, so the vendored bridge has a new event, `BROGUE_EVENT_BOLT` (recorded in `third_party/brogue-bridge/VENDORED.md`; it reads only).
  - `zap()` opens it when the bolt is fired, so it comes before the hits it causes. It notes each bounce, and fills in the last cell reached when the bolt stops.
  - The event carries the caster, up to 4 bounce corners, Brogue's colours, flags, effect and name, and whether the player could see any of the path. Bolts the player couldn't see aren't shown.
  - An unidentified staff's or wand's bolt is plain grey with no name or flags, as Brogue draws it, so the look gives nothing away.
- **Looks**, from Delver's own particles, sprites and sounds:
  - a spell is a glowing head in Brogue's colour, with a trail of motes and a moving light, ending in a burst and a ring of light;
  - fire has flames and wisps of smoke; lightning and sparks crackle and fly twice as fast;
  - arrows and darts are Delver's arrow; webs, blinks (and a whip's lash) and creeping vines have their own;
  - a bolt that ends in a wall bursts on the wall's face; a turret's bolt starts on its wall's face.
- **Timing.**
  - Brogue's hits and deaths, creature moves Brogue made after a shot, and what the shot did to the dungeon (fire, gas, dug walls, light) all show when the shot arrives. A woken jackal stays where the dart hit it until the dart gets there.
  - A turn's shots are sped up to fit in 1.2 s. The next action waits for them, as Brogue pauses for its bolt animations; a key pressed meanwhile is kept.
  - No motes are drawn within 0.9 of the player's eye, so your own bolts don't fill the view.
- **How it was checked.** All walks had 0 steps out of sync. Test-only walk tokens: `flightpic` (the next shot takes a screenshot halfway) and `shotbook` (every look fanned out in front of the player). A test-only `--find-items FIRST-LAST[:kind]` lists items on depth 1 by seed, to pick seeds.
  - Seed 1: darts thrown over open floor, and into a wall, with the hop to where Brogue dropped the dart.
  - Seed 32: staffs of firebolt and lightning, unidentified (grey) and identified (fire); darts and a firebolt at a sleeping jackal, which woke, moved in after the dart arrived, and died when the bolt did.
  - Seed 11: a thrown potion of caustic gas; the cloud appears when it shatters.
  - The same walks on the build from before this change gave the same fingerprints: seed 1 down and up (`b1058acb…`), the seed 32 jackal (`febae51d…`). 121 fps with shots flying.
- **Not seen in play yet:** monster bolts (spark turrets, goblin conjurers, centaurs' arrows, spiders' webs). They first appear deeper down; they take the same path through the code as the player's bolts. Brogue's messages still show when the turn arrives, before the shot lands.

**Brogue's sidebar and look** (`BrogueSidebar`, `BrogueLookOverlay`; 2026-11-23). It all reads Brogue; fingerprints are unchanged.
- **The sidebar** sits top left in Delver's HUD, sized in Delver's own UI units:
  - "Depth N", then your entry: your name with "(lit)", "(dark)" or "(invisible)"; health (with Brogue's "+N%" or "−N%" change); nutrition (Hungry, Weak, Faint, STARVING); a bar for each status effect with its time left (burning, poisoned or fatal poison, levitating, hasted, weakened, and so on); strength and armour ("?" while the armour is unidentified); gold; stealth range.
  - Then the creatures in view, nearest first (up to 4): name in Brogue's colour, mutation, health, status bars, "Negated", and what it is doing (sleeping, hunting, wandering, fleeing, ally, captive, guarding, off balance…).
  - A new read-only call in the vendored bridge, `brogue_bridge_sidebar`, writes these rows following Brogue's own `printMonsterInfo` (`VENDORED.md`). It uses no random numbers: while you hallucinate, other creatures are "Something" and their state is left out, where Brogue would make them up.
  - It refreshes once a turn's shots have landed, so it doesn't run ahead of what you see.
- **The look line**, above the bottom of the screen, is Brogue's one-line description of the cell under the crosshair ("The jackal is sleeping in grass-like fungus."), from the bridge's existing `brogue_bridge_inspect_cell`. The crosshair's line stops at the first wall, closed door, creature, floor or ceiling it meets.
- **L** opens Brogue's full description of that cell: for a monster, its flavour text, its chance to hit you and hits to kill you, yours against it, and its abilities; for an item, Brogue's item text.
- **How it was checked.** Walk tokens `status` (logs the sidebar and look line) and `lookshot` (presses L and takes a screenshot).
  - Seed 32: the sleeping jackal shows "(Sleeping)", then after a dart "Health 5/8, (Hunting)"; its look text and full description came out as Brogue's. Catching fire showed "You (lit)", "Burning 7/7" and stealth range 14.
  - Seed 11: caustic gas showed "Health (−6%)". In this Brogue, caustic gas damages directly rather than poisoning, so no Poisoned bar, as in Brogue's own sidebar.
  - Seed 1: one panel after quitting and continuing, and Depth 2 after the stairs.
  - The same walk on the build from before gave the same fingerprint (`38cafa5d…`), with the sidebar and look refreshing throughout.
- **Not yet:** Brogue's sidebar also lists items in view; this one doesn't. Telepathically sensed creatures aren't listed (only those shown directly, as the stand-ins are).

**Still open:**
- Delver's hand shows no weapon, and Delver's hotbar stays empty.
- The window's mouse clicks call the same code as the letter keys, but no test clicked them.
- Gamepad input is untested.
- Fire and gas are only drawn where the player can see them now; Brogue's remembered (out-of-sight) fire and gas aren't kept.
- Brogue's fall message ("You plunge downward…") didn't reach the HUD in testing; only "Depth 2" did. Unexplained so far. Brogue's depth changes; the HUD says so.
- Delver's attack button still swings an empty hand, and gamepad sticks don't move you.
- If Delver crashes after a continue, the run is lost. The save was used up on loading (Brogue CE's rule), and the working recording isn't recovered.
- Saving while Brogue waits for you to pick an item, with no cancel allowed (after reading some scrolls), answers "cancel" anyway. If the bridge refuses, that Brogue game isn't saved, and Continue starts a new one. Untested.
- A Brogue win (escaping with the Amulet) is untested.

**Known limits so far**
- Players need the download; a Workshop subscription alone can't work, because Delver never loads mod code.
- Windows only: the launcher is a batch file, and the DLLs are 64-bit Windows.
- Launched from Steam, a console window stays open while playing (Steam starts the batch file).
- The download is named "Brogue Delver" as a working name; see Licensing → Name.

**Milestones**

| # | Goal | Main risk |
|---|---|---|
| 0 ✅ | The host boots Delver with Brogue in-process, and data can name host classes | — |
| 1 ✅ | `BrogueLevel` builds the current depth from live bridge cells (walls, floors, doors, liquids, chasms, bridges, stairs) and puts the player on Brogue's player cell. Port Project Broom's cell rules. | Building a `Level` at runtime instead of loading a `.bin` |
| 2 ✅ | `BroguePlayer` sends grid moves, wait and search to Brogue instead of moving freely. The camera glides from cell to cell, and directions follow the way you face. | How much of `Player.tick` can be overridden cleanly |
| 3 ✅ | Creatures and floor items appear as proxy entities with stable bridge IDs. Delver's AI is off and Delver sprites stand in. Bump attacks, damage, deaths and messages show up. | Sprite stand-ins for 67 kinds |
| 4 ✅ | Stairs and falls go through Brogue's level-change events and rebuild `BrogueLevel` for the new depth | Delver's own level-change and save flow |
| 5 ✅ | Inventory and item commands: equip, drop, throw, staff and wand targeting, potions, scrolls, and Brogue's prompts (bridge command and interaction ABI) | Delver's inventory UI is built around Delver items; probably needs our own overlay |
| 6 ✅ | Dynamic terrain: per-turn cell changes (doors, secrets, fire, gas, floods, collapsing bridges) and lights | Rebuild cost per turn |
| 7 ✅ | Saving through Brogue's own save and recording format; bypass Delver's Kryo level saves. Death and new game. | Delver's autosave on level change |
| 8 ✅ | Packaging: launcher, Steam launch option, AGPL source release, credits | — |

## Earlier plan for the data-only route (not chosen)

1. **Bring `wad2delver` onto a branch.**
   - It and the current mod content are uncommitted in the main checkout.
   - The Brogue converter reuses its setup: `Offline`, `KryoSerializer.saveLevel`, the read-back validation and `DungeonList`.
2. **Export Brogue levels.**
   - Command: `C:\Temp\BrogueDoom2\src\brogue-mapgen\bin\brogue.exe --export-dungeon-json <out.json> --seed <N> --depths 40`.
   - It needs no UZDoom. One seed is about 75 MB of JSON, so reduce it with a small script first.
   - Generate depths in order; never generate one depth alone.
3. **Write `brogue2delver`.**
   - Map one cell to one tile on an 81×31 level (the 79×29 map plus a border), with no Y flip.
   - Port Project Broom's cell rules (`tools/mapcompiler/compile.py`: solid, chasm and bridge tests, floor heights ÷ 64).
   - Use one uniform ceiling of about 1–1.5 tiles.
   - Use the terrain table above, and **fail on unknown terrain** rather than falling back to floor.
   - Place doors, lights, stairs and chasm warps.
4. **Pick floors at random.**
   - Replace `data/dungeons.dat` with `generator/Brogue/section.dat` sections.
   - Each depth gets several seeds as `levelTemplates`, so Delver picks a random Brogue level per floor.
5. **Add content.**
   - Extend `DungeonExport.c` to write Brogue's generated floor items and monsters. It currently writes empty lists.
   - Then place mapped equivalents with `ItemSpawner` and `MonsterSpawner`, or start with Delver loot and monster markers at Brogue's positions.
6. **Decide on rules.** After playing a few converted floors, decide whether route 2 or 3 is worth it.

**Lessons from Project Broom that carry over:**
- Keep the output deterministic; the same input must give byte-identical files.
- Keep cosmetic randomness in its own hash stream.
- Use a uniform ceiling and shallow chasm recesses.
- Don't paint door textures on side walls.
- Avoid per-cell light and tint changes, which show the grid as bands.

## Licensing

These are notes, not legal advice.

- **Code:** Brogue CE and Project Broom's code are AGPL-3.0-or-later.
  - A converter that ports Broom's Python or Brogue's C is a derivative work. If we distribute it, distribute the source under the AGPL.
  - The Delver engine is zlib, which is compatible with the AGPL.
- **Text:** Brogue's item and monster names, descriptions and tables live in the AGPL source.
  - Either license the mod's `.dat` files under the AGPL, or write our own descriptions.
  - Credit Brogue CE: the download's `CREDITS.txt` (`brogue-host/package/CREDITS.txt`) does.
- **Assets:**
  - Project Broom's original assets are CC BY-SA 4.0, which requires attribution and share-alike.
  - Brogue's `tiles.png` is CC BY-SA 4.0.
  - Delver's own assets remain Delver's; a mod may use them, but the converter must not redistribute them.
- **Name:** the Brogue repository has no trademark notice. Until checked, don't use "Brogue" as the mod's branding; saying the mod is "based on Brogue CE" in the credits is fine. The download currently uses the working name "Brogue Delver" (`BrogueDelver.cmd`, the zip and README); renaming means changing the templates in `brogue-host/package/` and the names in `tools/package-brogue-delver.ps1`.
- **What the download contains (milestone 8):**
  - The host, the bridge and the data folder, under the AGPL.
  - The complete source beside them, as the AGPL's Corresponding Source. Its bridge builds to the shipped DLL, apart from timestamps.
  - It contains no Delver code or assets. The host runs against the player's own `delver.jar`, whose engine code Priority Interrupt has released under zlib (`reference/delverengine/LICENSE.txt`); Delver's game content stays theirs.

## Still unverified

For the chosen route:
- Gamepad movement (milestone 2 reads keyboard bindings only).
- The pause menu's own quit button and the main menu's Continue button, clicked by hand. The tests go through the same calls (`ShowMainMenuScreen`, and a `LoadingScreen` for the slot), but no test clicked them.
- A Brogue win, and a crash after a continue (see milestone 7).
- Starting from the real Steam client, as Delver's launch option or as a non-Steam game: whether Steam runs the batch file as expected, and whether the Steam API starts. The batch file's handling of Steam's `%command%` was tested by passing Delver's exe path by hand.
- The launcher's messages when Steam isn't installed, or Delver isn't found at all (only the wrong `delver-path.txt` case was run).

For the data-only route:
- Whether Delver processes loot and monster markers in a static (non-generated) `.bin`.
- Whether a chasm `TriggeredWarp` to the next depth keeps the level order and saves intact.
- Whether Project Broom's item `.obj` meshes render in Delver.
- Whether the route-2 launcher actually enables mod classes in the game.
- How the floor picker behaves in practice: `buildLevelLayout()` re-rolls every time it is called, so the loading screen may name a different template than the one that loads.
