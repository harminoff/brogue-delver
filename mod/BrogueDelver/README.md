## Brogue Delver data

Data the Brogue host loads. It names host classes such as `doomdelver.brogue.BrogueLevel`, so it only works when Delver is started through the host: `tools/run-brogue-host.ps1` while developing, or `BrogueDelver.cmd` in the player download (`tools/package-brogue-delver.ps1`).

Both give Delver its own working folder with its own `mods/` and `save/`: `build/brogue-run/` for the run script, the unpacked download folder for players. Your normal Delver install, its mods and its save slots are never touched.

- **`data/dungeons.dat`**: a single `BrogueLevel`, built live from Brogue's current depth.
- **`data/player.dat`**: the player is a `BroguePlayer`, whose keys become Brogue actions.
- **`data/game.dat`**: leaves out `tutorialLevel`. `GameData.merge` copies that field from every mod, so a new game starts in Brogue instead of the tutorial.

Licence: GNU AGPL v3 or later, like the rest of the Brogue host (`brogue-host/LICENSE.txt`).
