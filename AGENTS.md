# Brogue Delver: notes for whoever works on it

Brogue CE 1.15.1 as the authority on every rule, inside the installed **Delver 1.08** (Java 8, Steam app 249630), which only draws. Read
`README.md`, then `brogue-host/README.md` (what each class does, the test modes) and `docs/brogue-ce-integration.md` (why it is made so).

## The parts

| | |
|---|---|
| `brogue-host/src/` | Java: starts Brogue, then Delver, and turns keys into Brogue's actions and Brogue's state into a Delver level. |
| `brogue-host/native/brogue_jni.c` | The JNI layer between that and the bridge. |
| `third_party/brogue-bridge/` | Brogue CE with Project Broom's C bridge, vendored. `VENDORED.md` lists every local change. |
| `mod/BrogueDelver/` | Data that names the host's classes. **Never put it in a normal Delver's `mods` folder**: Delver then crashes. |
| `reference/`, `build/` | Git-ignored: the decompiled game to read (`tools/setup-reference.ps1`), and all build output, with the run folder and its saves. |

## Build and test

```powershell
.\tools\build-brogue-host.ps1                                 # needs a JDK of 9 or later, MinGW-w64 gcc and MSYS2 make
.\tools\run-brogue-host.ps1 --probe                           # self-test of the host
.\tools\run-brogue-host.ps1 --seed 1 --walk "N,N,W,wait"      # plays actions, each checked against Brogue
.\tools\run-brogue-host.ps1 --seed 1 --screenshot shot.png    # builds a level and takes a picture
```

The test modes use the run folder's third save slot, and empty it first.

## Rules

- Brogue decides, Delver shows. No rule of play goes in the Java side.
- A change to the vendored source is marked `// Brogue Delver` and listed in `VENDORED.md`. What only reads must leave Brogue's state and
  random numbers untouched: the same walk gives the same fingerprints before and after.
- Everything here is AGPL v3 or later, and a download must carry its complete source (`tools/package-brogue-delver.ps1` sees to it).
- Commit nothing from `reference/`: Delver's assets and decompiled code are Priority Interrupt's.
- Compile for Java 8 (`--release 8`). A mod's folder name must not contain `java`.
- Never touch the installed game, its mods or its saves.
