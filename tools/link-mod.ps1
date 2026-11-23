# Links <Delver>\mods\BrogueDelver to this repo's mod\BrogueDelver folder (directory junction),
# so the game loads the mod straight from the repo. Safe to re-run.
param(
    [string]$GameDir = "C:\Program Files (x86)\Steam\steamapps\common\Delver",
    [string]$ModName = "BrogueDelver"
)
$ErrorActionPreference = 'Stop'

$modSrc = (Resolve-Path (Join-Path $PSScriptRoot "..\mod\$ModName")).Path
$modsDir = Join-Path $GameDir 'mods'
$link = Join-Path $modsDir $ModName

New-Item -ItemType Directory -Force $modsDir | Out-Null

if (Test-Path $link) {
    $item = Get-Item $link -Force
    if ($item.LinkType -eq 'Junction' -and @($item.Target) -contains $modSrc) {
        "Already linked: $link -> $modSrc"
        return
    }
    throw "$link already exists and is not a junction to $modSrc. Move it aside, then re-run."
}

New-Item -ItemType Junction -Path $link -Target $modSrc | Out-Null
"Linked: $link -> $modSrc"
