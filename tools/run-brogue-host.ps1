# Starts the installed Delver through the Brogue host (build it first with build-brogue-host.ps1).
#
# Delver runs on its own bundled Java 8 with delver.jar and brogue-host.jar on one classpath, so
# data files can name host classes. Its working folder is build\brogue-run\, not the install:
# Delver reads mods\ and writes save\ and errorlog.txt relative to the working folder, and its
# base assets come from delver.jar. So Brogue runs see only mod\BrogueDelver (junctioned into
# build\brogue-run\mods\) and keep their own saves; the normal install is never touched.
#
# Extra arguments go to the launcher: --seed N, --autostart, --screenshot FILE, --probe.
[CmdletBinding(PositionalBinding = $false)]
param(
    [string]$GameDir = "C:\Program Files (x86)\Steam\steamapps\common\Delver",
    [string]$RunDir,
    [Parameter(ValueFromRemainingArguments = $true)][string[]]$LauncherArgs = @()
)
$ErrorActionPreference = 'Stop'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$hostDir = Join-Path $root 'build\brogue-host'
$hostJar = Join-Path $hostDir 'brogue-host.jar'
$java = Join-Path $GameDir 'jre-x64-windows\bin\java.exe'
$delverJar = Join-Path $GameDir 'delver.jar'
$modSrc = Join-Path $root 'mod\BrogueDelver'
if (-not $RunDir) { $RunDir = Join-Path $root 'build\brogue-run' }
if (-not (Test-Path $hostJar)) { throw "Missing $hostJar - run tools\build-brogue-host.ps1 first" }
if (-not (Test-Path $java)) { throw "Missing Delver's bundled Java at $java" }

$modsDir = Join-Path $RunDir 'mods'
New-Item -ItemType Directory -Force $modsDir | Out-Null
$link = Join-Path $modsDir 'BrogueDelver'
if (-not (Test-Path $link)) {
    New-Item -ItemType Junction -Path $link -Target $modSrc | Out-Null
}

# Delver prints harmless lines to stderr (e.g. "[SteamApi] Error starting Steam API" when started
# outside Steam); Windows PowerShell turns those into errors, so don't stop on them.
$ErrorActionPreference = 'Continue'
Push-Location $RunDir
try {
    & $java "-Djava.library.path=$hostDir" -cp "$delverJar;$hostJar" doomdelver.brogue.Launcher @LauncherArgs
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
