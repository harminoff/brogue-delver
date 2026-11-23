# Brogue host

Runs Brogue CE as the gameplay authority inside the installed Delver. Brogue decides what happens, and Delver draws it. The design and the milestones are in [docs/brogue-ce-integration.md](../docs/brogue-ce-integration.md).

| Path | What it is |
|---|---|
| `src/doomdelver/brogue/Launcher.java` | Entry point. It starts the Brogue game, then Delver, and has the test modes. |
| `src/doomdelver/brogue/BrogueNative.java`, `native/brogue_jni.c` | JNI binding to `brogue-bridge.dll` (Project Broom's bridge, API v24), built from `../third_party/brogue-bridge/` |
| `src/doomdelver/brogue/BrogueSession.java`, `BrogueSnapshot.java` | The Brogue game for the current save slot (new game, save, continue), and copies of its current depth |
| `src/doomdelver/brogue/BrogueLevel.java`, `BrogueMapBuilder.java` | The Delver level built from Brogue's current depth |
| `src/doomdelver/brogue/BrogueRelief.java` | Delver-style height for the flat Brogue grid: vaulted ceilings, uneven floors, altar daises (visual only) |
| `src/doomdelver/brogue/BroguePlayer.java`, `BrogueDirections.java`, `BrogueTurn.java` | Keys become Brogue moves; the camera glides to Brogue's result |
| `src/doomdelver/brogue/BrogueDoor.java` | Doors that only Brogue opens and closes |
| `src/doomdelver/brogue/BrogueCreature.java`, `BrogueFloorItem.java`, `BrogueStandIns.java` | Brogue's monsters and floor items, drawn with stand-in Delver sprites |
| `src/doomdelver/brogue/BrogueStairs.java` | Delver's stairs look on Brogue's stairs; only Brogue changes depth |
| `src/doomdelver/brogue/BrogueInventoryOverlay.java`, `BrogueText.java` | Brogue's inventory window: browse, item actions, and Brogue's "choose an item" questions |
| `src/doomdelver/brogue/BrogueFire.java` | Delver's fire look where Brogue says it's burning, with Delver's fire rules switched off |
| `src/doomdelver/brogue/BrogueSidebar.java`, `BrogueLookOverlay.java` | Brogue's sidebar in the HUD (you and the creatures in view), the look line under the crosshair, and Brogue's full description of what you look at (L) |
| `src/doomdelver/brogue/BrogueShots.java`, `BrogueShot.java` | Brogue's thrown items and bolts flying along Brogue's paths, with the hits, deaths, moves and dungeon changes they caused shown when they arrive |
| `src/doomdelver/brogue/BrogueLooks.java` | Looks for Brogue's set-piece tiles built from Delver's meshes and sprites: levers, crystal, braziers, portals, webs, nets, chains |
| `src/doomdelver/brogue/BrogueGameApplication.java`, `BrogueGameOverScreen.java` | Delver's application with Brogue's save hooked in, and its game over screen with Brogue's cause of death and score |
| `src/doomdelver/brogue/BrogueSteamApi.java` | Delver's Steam layer without Workshop mods or Delver achievements |
| `package/` | The player download's launcher (`BrogueDelver.cmd`), `README.txt` and `CREDITS.txt` |
| `../mod/BrogueDelver/` | Data the host loads (`dungeons.dat` names `BrogueLevel`) |
| `../third_party/brogue-bridge/` | Brogue CE 1.15.1 with Project Broom's bridge, vendored (`VENDORED.md`) |

```powershell
.\tools\build-brogue-host.ps1                                  # -> build\brogue-host\ (jar, brogue-jni.dll, brogue-bridge.dll)
.\tools\package-brogue-delver.ps1 -Version 0.1.0               # -> build\package\BrogueDelver\ and BrogueDelver-0.1.0.zip (builds first)
.\tools\run-brogue-host.ps1                                    # play: Delver starts at its main menu; a save slot enters Brogue
.\tools\run-brogue-host.ps1 --seed 1                           # play: the first new game uses Brogue seed 1
.\tools\run-brogue-host.ps1 --seed 1 --screenshot shot.png     # test: new game, build the level, save a PNG, exit
.\tools\run-brogue-host.ps1 --seed 1 --walk "N,N,W,wait"       # test: Brogue actions, each checked against Brogue
                                                               #   (also: wait*20 = twenty waits, hunt = step toward the nearest creature,
                                                               #    shot = screenshot facing it, down / up = walk to that depth's stairs and take them,
                                                               #    goto:x;y, yes, fetch, face:DIR, inv, invshot[:letter], equip:/remove:/apply:/drop:LETTER,
                                                               #    throw:/zap:LETTER@nearest|x;y, aimthrow:/aimzap:LETTER then fire, choose:LETTER,
                                                               #    pic = screenshot without turning, quit = back to the main menu (saves),
                                                               #    continue = start the slot again; a death goes through the game over screen
                                                               #    and the walk carries on in the next run; lookbook = set every set-piece look
                                                               #    out in front of the player, for a screenshot; lightinfo = log Brogue's light
                                                               #    around the player; flightpic = the next shot takes a screenshot halfway;
                                                               #    shotbook = every shot look flying slowly ahead, for a screenshot;
                                                               #    status = log the HUD's Brogue sidebar and look line; lookshot = press L,
                                                               #    screenshot Brogue's description, close it)
.\tools\run-brogue-host.ps1 --continue --walk "W,W"            # test: continue the test slot's saved game instead of starting a new one
.\tools\run-brogue-host.ps1 --seed 1 --keys "W*3,A,face:W,S" --expect "38,23"   # test: real key presses
.\tools\run-brogue-host.ps1 --probe                            # self-test of the host itself
.\tools\run-brogue-host.ps1 --find-items "1-400:potion"        # test: items lying on depth 1 by seed (default: staffs and wands), no Delver
```

The test modes play in Delver's third save slot (`--slot 2` by default) and clear it first, except with `--continue`. They exit by closing the window, which saves the game there.

**In game:**
- W/S/A/D move one Brogue cell in the direction you face, and two keys at once move diagonally.
- Z rests and X searches.
- I opens Brogue's inventory.
  - Press a letter to select an item, then e (equip), r (remove), a (eat/drink/read/use), t (throw), z (zap) or d (drop).
  - Throwing and zapping aim along your view, snapping to a nearby monster. E fires and Q cancels.
- Thrown items and bolts (yours and monsters') fly along Brogue's path. The next action waits until they arrive, usually a fraction of a second; a key pressed meanwhile is kept.
- Brogue's sidebar sits top left: you (health, nutrition, status effects with their time left, strength and armour, gold, stealth range), then the creatures in view, nearest first, with what each is doing.
- The line above the bottom of the screen is Brogue's description of what the crosshair is on. L opens Brogue's full description of it (for a monster: how often it hits, how many hits it takes either way); L or Esc closes it.
- When Brogue asks something ("Dive into the depths?"), Y answers yes and N, or any other key, answers no.
- When Brogue asks you to choose an item ("Enchant what?"), the inventory opens listing only the items it offers.
- Walk into stairs to take them.
- A press is one turn; holding repeats after 0.3 s.
- The mouse looks around as usual.

**Saving.** Each Delver save slot holds one Brogue game, in Brogue's own format.
- Quitting to the menu, or closing the window, saves it as `save\<slot>\brogue.broguesave`.
- The slot's Continue loads it. As in Brogue CE, loading uses the save up; the next quit writes a new one.
- When you die, Delver's game over screen shows Brogue's cause of death and score. The slot is cleared, and the next run is a new Brogue game.

Delver runs from `build\brogue-run\`, which has its own `mods\` and `save\`. Your normal Delver install, its mods and its save slots are never touched.

In the test modes, each built level also writes `build\brogue-run\brogue-seed<N>-depth<D>.txt`, a top-down text view of the Delver tiles, for comparing against Brogue's map.

**The player download** (`tools/package-brogue-delver.ps1`) is one folder to unpack. Its `BrogueDelver.cmd` is double-clicked, or used as Delver's Steam launch option (`"<folder>\BrogueDelver.cmd" %command%`).
- It finds Delver from Steam's command, a `delver-path.txt` beside it, or Steam's libraries.
- It runs Delver's own Java with that folder as Delver's working folder, so saves, settings and `brogue-delver.log` stay there.
- The folder also holds the complete source zip the AGPL requires. See `package/README.txt` for the player's view.

## Requirements

- Delver v1.08 installed. The scripts take `-GameDir`.
- JDK 9 or newer, for `javac --release 8` and `jni.h`.
- MinGW-w64 `gcc` (64-bit), for the JNI shim.
- MSYS2 with `make` and `mingw-w64-x86_64-gcc`, for the bridge (Project Broom's build). The build script takes `-Msys2Root` (default `C:\msys64`, or `MSYS2_ROOT`).

## Licensing

The bridge is Brogue CE code under AGPL-3.0-or-later. The host links to it, so the host is under the AGPL too (`LICENSE.txt`), and is distributed together with its source. The package script puts the complete source zip in every download.
