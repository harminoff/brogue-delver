# Vendored: Brogue CE with Project Broom's bridge

This folder is the source of `brogue-bridge.dll`, the Brogue CE game that the Brogue host runs.
`tools/build-brogue-host.ps1` builds the DLL from this folder, so the DLL in a package always
matches the source shipped beside it (the AGPL's "Corresponding Source").

| | |
|---|---|
| Game | Brogue CE 1.15.1 (`src/brogue/Rogue.h`), normal variant; dungeon version CE 1.11 |
| Brogue CE upstream | https://github.com/tmewett/BrogueCE (see `UPSTREAM.md`) |
| Bridge | Project Broom's bridge, API v24 (`src/brogue/BrogueBridge.h`) |
| Taken from | https://github.com/harminoff/ProjectBroom, folder `src/brogue-mapgen` |
| Base commit | `fb484b7600f2c84764d060c157f4eb23f4b6cba3`, plus that checkout's uncommitted changes as of 2026-11-22 (15 changed files and the new persistence, item-command and recording files) |
| Licence | GNU AGPL v3 or later, `LICENSE.txt` |

What was copied: every tracked and new file under `src/brogue-mapgen`, except `bin/` (build
outputs and Brogue's tile art, which the bridge doesn't use) and a run-history text file.

## Local changes (Brogue Delver)

- `brogue_bridge_copy_light` (`src/brogue/BrogueBridge.h`, `BrogueBridge.c`, exported in
  `tools/brogue-bridge.def`): copies Brogue's per-cell light, as the display multipliers its
  own renderer applies, so the Delver level is lit by Brogue's light map. It reads only;
  Brogue's game state and random numbers are untouched.
- `BROGUE_EVENT_BOLT` and `BROGUE_EVENT_FLAG_SEEN` (`src/brogue/BrogueBridge.h`, which documents
  the event's fields): one event per bolt, so the host can draw bolts in flight.
  - `zap()` in `src/brogue/Items.c` calls three new hooks (`BrogueBridgeInternal.h`, in
    `BrogueBridge.c`), each line marked `// Brogue Delver`: one opens the event as the bolt is
    fired, one notes each bounce, and one closes it with the last cell reached.
  - An unidentified bolt is recorded as Brogue draws it: grey, named "bolt", no flags.
  - The hooks only record; Brogue's game state and random numbers are untouched. The same
    walks gave the same state fingerprints before and after.
- `brogue_bridge_sidebar` (`src/brogue/BrogueBridge.h`, `BrogueBridge.c`, exported in
  `tools/brogue-bridge.def`): the rows Brogue's sidebar shows for the player or a creature the
  player can see, following `printMonsterInfo` in `IO.c` (name, health, nutrition, status bars
  with time left, strength and armour, gold, stealth range, a monster's state). It reads only and
  uses no random numbers; where Brogue would make up hallucinated names and states, it leaves
  them out.

To update it, copy the same way from a newer Project Broom checkout, rebuild, re-run the host's
tests, and update the table above.

## Building

`tools/build-brogue-host.ps1` copies this folder to `build/brogue-bridge/` (make builds in place)
and runs, with MSYS2's MinGW-w64 toolchain on the path:

```
make SYSTEM=WINDOWS GRAPHICS=NO RELEASE=YES BRIDGE=YES bin/brogue-bridge.dll
```

That is Project Broom's own `scripts/build-bridge.ps1` command. It needs MSYS2 with `make` and
`mingw-w64-x86_64-gcc` (default location `C:\msys64`).
