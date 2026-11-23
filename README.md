# Brogue Delver

Brogue Community Edition inside [Delver](https://store.steampowered.com/app/249630/Delver/) (Steam app 249630, installed game version v1.08). See [docs/brogue-ce-integration.md](docs/brogue-ce-integration.md) for the design and status, and [brogue-host/README.md](brogue-host/README.md) for building and running it.

## Layout

| Path | What it is |
|---|---|
| `mod/BrogueDelver/` | The mod itself. This folder is what the game loads and what gets uploaded to the Workshop. |
| `brogue-host/` | The host program that runs Brogue CE inside Delver. |
| `third_party/` | Brogue CE source, vendored with its licence. |
| `docs/` | Design notes. |
| `java-src/` | Source for code mods (optional). Compiled into `mod/BrogueDelver/java/` by `tools/build-java.ps1`. |
| `tools/` | Setup and build scripts. |
| `reference/` | Local reference material, git-ignored. Rebuild it with `tools/setup-reference.ps1`. |
| `reference/base-game/` | Every asset from the installed `delver.jar`: `data/*.dat`, textures, levels, audio, generator rooms. Copy from here to override. |
| `reference/delver-decompiled/` | The installed game's own classes, decompiled. This is the exact v1.08 API, so use it as the source of truth. |
| `reference/delverengine/` | The open-source engine from GitHub. It is newer than the shipped game (some packages have moved), but it has comments, JSON schemas (`jsonschema/`) and the example mods `mods/TechDelver` and `test_mods/scripting_test`. |

## First-time setup

```powershell
.\tools\setup-reference.ps1   # clone the engine, extract the base assets, decompile the game
.\tools\link-mod.ps1          # junction <Delver>\mods\BrogueDelver -> mod\BrogueDelver
```

Then start Delver. New mods are enabled by default. To turn them on or off, use **Manage Mods** on the main menu.

## How Delver loads mods

The game searches `.` (the base game), then each folder in `<Delver>\mods\`, then the Workshop items you subscribe to. If more than one mod has the same file, the last one wins.

- **Override by path:** put a file at the same relative path as in `reference/base-game/` (for example `textures/...`, `levels/...`, `audio/...`, `generator/...`, `splash/...`).
- **Merged data files:** these files in `data/` are merged with the base game rather than replacing it, so a mod only needs the entries it adds or changes: `entities.dat`, `items.dat`, `monsters.dat`, `spritesheets.dat`, `tiles.dat`, `shaders.dat`, `animations.dat`, `strings.dat`, `game.dat`, `hud.dat`.
- **Removing base files:** list paths in `data/excludes.dat` (a JSON array).
- **Levels and rooms:** edit them with `DelvEdit.exe` in the game folder.
- **Code: editor only.** Precompiled `.class` files under `<mod>/java/<package path>/` are loaded only by `DelvEdit.exe` started with `enable-mod-classes=true`. The game itself (`delver.exe`) never loads mod code, so Workshop mods work with data and assets alone.
- **Workshop metadata:** `modInfo.json` (`{workshopId, title, image}`) and `modPreview.png` sit at the mod root.

## Gotchas

- The game runs on its own bundled **Java 8** JRE, which has no compiler. Code mods must be compiled with `--release 8` against `delver.jar`, which `tools/build-java.ps1` does. Your system JDK 25 supports this.
- The mod folder name must **not** contain `java`. The game works out each class name from the first `java` in the file path.
- The game writes `errorlog.txt` and `save/` (including `save/modslist.dat`, the list of enabled mods) inside its install folder.
- Don't commit anything from `reference/`. Base assets and decompiled code belong to Delver's copyright holders. The engine source itself is zlib-licensed.

## Community

- Delver community Discord: https://discord.gg/gyhmH5f
