# Brogue Delver

[Brogue Community Edition](https://github.com/tmewett/BrogueCE) played inside
[Delver](https://store.steampowered.com/app/249630/Delver/) 1.08: Brogue decides everything that happens, turn by turn, and Delver draws it
in first person.

It is a program of its own that starts your installed copy of Delver, not a Workshop mod. Your Delver install, its mods and its saves are
never touched. There is no download yet: build it, as below.

[AGENTS.md](AGENTS.md) is for whoever changes this code, person or AI agent. [brogue-host/README.md](brogue-host/README.md) has the
keys, the test modes and how the host is put together, and [docs/brogue-ce-integration.md](docs/brogue-ce-integration.md) the design and
how far it is.

## Layout

| Path | What it is |
|---|---|
| `mod/BrogueDelver/` | The mod's data. It names the host's classes, so Delver loads it only when started through the host, which links it into its own run folder. |
| `brogue-host/` | The host program that runs Brogue CE inside Delver. |
| `third_party/` | Brogue CE source, vendored with its licence. |
| `docs/` | Design notes. |
| `tools/` | Setup and build scripts. |
| `reference/` | Local reference material, git-ignored. Rebuild it with `tools/setup-reference.ps1`. |
| `reference/base-game/` | Every asset from the installed `delver.jar`: `data/*.dat`, textures, levels, audio, generator rooms. Copy from here to override. |
| `reference/delver-decompiled/` | The installed game's own classes, decompiled. This is the exact v1.08 API, so use it as the source of truth. |
| `reference/delverengine/` | The open-source engine from GitHub. It is newer than the shipped game (some packages have moved), but it has comments, JSON schemas (`jsonschema/`) and the example mods `mods/TechDelver` and `test_mods/scripting_test`. |

## First-time setup

Brogue Delver isn't a plain Delver mod. Its data (`player.dat`, `dungeons.dat`) names the host's Java classes, and Delver itself never loads code from mods. So it runs only through the host, which starts the installed Delver with those classes loaded.

Don't put `mod/BrogueDelver` in your Delver install's `mods\` folder: started normally, Delver then has no player and crashes.

```powershell
.\tools\build-brogue-host.ps1   # build the host and Brogue's bridge (needs a JDK, MinGW-w64 and MSYS2; see brogue-host/README.md)
.\tools\run-brogue-host.ps1     # play: Delver starts through the host
.\tools\setup-reference.ps1     # optional, for working on the code: clone the engine, extract the base assets, decompile the game
```

The host runs Delver from `build\brogue-run\`, which has its own `mods\` (linked to `mod\BrogueDelver`) and its own saves. Your Delver install, its mods and its save slots are never touched. For players, `.\tools\package-brogue-delver.ps1` makes a download with its own launcher (see [brogue-host/README.md](brogue-host/README.md)).

## How Delver loads mods

The game searches `.` (the base game), then each folder in `<Delver>\mods\`, then the Workshop items you subscribe to. If more than one mod has the same file, the last one wins.

- **Override by path:** put a file at the same relative path as in `reference/base-game/` (for example `textures/...`, `levels/...`, `audio/...`, `generator/...`, `splash/...`).
- **Merged data files:** these files in `data/` are merged with the base game rather than replacing it, so a mod only needs the entries it adds or changes: `entities.dat`, `items.dat`, `monsters.dat`, `spritesheets.dat`, `tiles.dat`, `shaders.dat`, `animations.dat`, `strings.dat`, `game.dat`, `hud.dat`.
- **Removing base files:** list paths in `data/excludes.dat` (a JSON array).
- **Levels and rooms:** edit them with `DelvEdit.exe` in the game folder.
- **Code: editor only.** Precompiled `.class` files under `<mod>/java/<package path>/` are loaded only by `DelvEdit.exe` started with `enable-mod-classes=true`. The game itself (`delver.exe`) never loads mod code, so Workshop mods work with data and assets alone.
- **Workshop metadata:** `modInfo.json` (`{workshopId, title, image}`) and `modPreview.png` sit at the mod root.

## Gotchas

- The game runs on its own bundled **Java 8** JRE, which has no compiler. Code mods must be compiled with `--release 8` against `delver.jar`, which `tools/build-brogue-host.ps1` does. Any JDK of 9 or later will do.
- The mod folder name must **not** contain `java`. The game works out each class name from the first `java` in the file path.
- The game writes `errorlog.txt` and `save/` (including `save/modslist.dat`, the list of enabled mods) inside its install folder.
- Don't commit anything from `reference/`. Base assets and decompiled code belong to Delver's copyright holders. The engine source itself is zlib-licensed.

## Licence

GNU AGPL v3 or later ([LICENSE.txt](LICENSE.txt)), as Brogue CE is. Credits are in
[brogue-host/package/CREDITS.txt](brogue-host/package/CREDITS.txt). Delver is by Priority Interrupt, and none of its code, art or sound is
in here: you need your own copy. This is not an official Brogue or Delver release.

## Community

- Delver community Discord: https://discord.gg/gyhmH5f
