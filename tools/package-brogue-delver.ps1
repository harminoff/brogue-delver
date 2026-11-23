# Builds the player download in build\package\:
#   BrogueDelver\                     the folder players unpack
#     BrogueDelver.cmd                launcher: double-click, or Delver's Steam launch option
#     README.txt, CREDITS.txt, LICENSE.txt (GNU AGPL v3)
#     bin\                            brogue-host.jar, brogue-jni.dll, brogue-bridge.dll
#     mods\BrogueDelver\              the data Delver loads
#     source\BrogueDelver-source-<version>.zip   the complete source (the AGPL's Corresponding Source)
#   BrogueDelver-<version>.zip        that folder, zipped
#
# The binaries come from build-brogue-host.ps1 (run first unless -SkipBuild), which builds the
# bridge from third_party\brogue-bridge, so the DLL always matches the source in the zip.
# Delver itself is never packaged: players use their own copy.
param(
    [string]$Version = "0.1.0",
    [string]$GameDir = "C:\Program Files (x86)\Steam\steamapps\common\Delver",
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem

$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$hostDir = Join-Path $root 'build\brogue-host'
$templates = Join-Path $root 'brogue-host\package'
$out = Join-Path $root 'build\package'
$pkg = Join-Path $out 'BrogueDelver'
$sourceName = "BrogueDelver-source-$Version"
$zip = Join-Path $out "BrogueDelver-$Version.zip"

if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot 'build-brogue-host.ps1') -GameDir $GameDir
}
foreach ($f in @('brogue-host.jar', 'brogue-jni.dll', 'brogue-bridge.dll')) {
    if (-not (Test-Path (Join-Path $hostDir $f))) { throw "Missing $hostDir\$f - run tools\build-brogue-host.ps1" }
}

# Only this script's own outputs are replaced.
foreach ($old in @($pkg, (Join-Path $out 'source-stage'), $zip)) {
    if (Test-Path $old) { Remove-Item -Recurse -Force $old }
}
New-Item -ItemType Directory -Force (Join-Path $pkg 'bin'), (Join-Path $pkg 'source') | Out-Null

function New-Zip([string]$dir, [string]$zipPath) {
    # ZipFile.CreateFromDirectory on .NET Framework writes '\' in entry names, which the zip format
    # doesn't allow and some tools reject; name each entry with '/'. The folder itself is the top entry.
    $base = Split-Path -Parent $dir
    $archive = [IO.Compression.ZipFile]::Open($zipPath, [IO.Compression.ZipArchiveMode]::Create)
    try {
        foreach ($file in Get-ChildItem $dir -Recurse -File) {
            $name = $file.FullName.Substring($base.Length + 1).Replace('\', '/')
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $file.FullName, $name,
                [IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally {
        $archive.Dispose()
    }
}

function Write-WindowsText([string]$from, [string]$to) {
    # Batch files need CRLF line ends; Notepad users get them too.
    $text = [IO.File]::ReadAllText($from).Replace("`r`n", "`n").Replace("`n", "`r`n").Replace('@VERSION@', $Version)
    [IO.File]::WriteAllText($to, $text, (New-Object Text.UTF8Encoding $false))
}

Copy-Item (Join-Path $hostDir 'brogue-host.jar'), (Join-Path $hostDir 'brogue-jni.dll'), (Join-Path $hostDir 'brogue-bridge.dll') (Join-Path $pkg 'bin')
& robocopy (Join-Path $root 'mod\BrogueDelver') (Join-Path $pkg 'mods\BrogueDelver') /E /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw "robocopy failed with exit code $LASTEXITCODE" }
Write-WindowsText (Join-Path $templates 'BrogueDelver.cmd') (Join-Path $pkg 'BrogueDelver.cmd')
Write-WindowsText (Join-Path $templates 'README.txt') (Join-Path $pkg 'README.txt')
Write-WindowsText (Join-Path $templates 'CREDITS.txt') (Join-Path $pkg 'CREDITS.txt')
Write-WindowsText (Join-Path $root 'third_party\brogue-bridge\LICENSE.txt') (Join-Path $pkg 'LICENSE.txt')

# Source: everything the binaries are built from, as listed by git (tracked or not, minus ignored files).
$stage = Join-Path $out "source-stage\$sourceName"
$sourcePaths = @('brogue-host', 'mod/BrogueDelver', 'third_party/brogue-bridge', 'docs/brogue-ce-integration.md',
    'tools/build-brogue-host.ps1', 'tools/run-brogue-host.ps1', 'tools/package-brogue-delver.ps1', '.gitignore')
Push-Location $root
try {
    $files = @()
    if (Test-Path (Join-Path $root '.git')) {
        $files = @(& git ls-files --cached --others --exclude-standard -- @sourcePaths)
        if ($LASTEXITCODE -ne 0) { throw "git ls-files failed" }
    } else {
        # Built from an unpacked source zip (no git): take the same paths from disk.
        foreach ($p in $sourcePaths + @('SOURCE-README.txt')) {
            if (Test-Path $p -PathType Leaf) { $files += $p }
            elseif (Test-Path $p) {
                $files += @(Get-ChildItem $p -Recurse -File | ForEach-Object { $_.FullName.Substring($root.Length + 1).Replace('\', '/') })
            }
        }
    }
    if ($files.Count -eq 0) { throw "no source files found" }
} finally {
    Pop-Location
}
foreach ($f in $files) {
    $target = Join-Path $stage $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $root $f) $target
}
$sourceReadme = @"
Brogue Delver $Version - complete source

  brogue-host\                 the host: Java (src\), the JNI shim (native\), the package templates
  mod\BrogueDelver\            the data folder Delver loads
  third_party\brogue-bridge\   Brogue CE 1.15.1 with Project Broom's bridge (see VENDORED.md)
  tools\                       build-brogue-host.ps1, run-brogue-host.ps1, package-brogue-delver.ps1
  docs\                        design notes and test records

To build: Delver v1.08 installed, a JDK (9 or newer), MinGW-w64 gcc, and MSYS2 with make and
mingw-w64-x86_64-gcc. Then:  .\tools\package-brogue-delver.ps1 -Version $Version

Licence: GNU Affero General Public License v3 or later (third_party\brogue-bridge\LICENSE.txt).
"@
[IO.File]::WriteAllText((Join-Path $stage 'SOURCE-README.txt'), $sourceReadme.Replace("`r`n", "`n").Replace("`n", "`r`n"))
$sourceZip = Join-Path $pkg "source\$sourceName.zip"
New-Zip $stage $sourceZip
Remove-Item -Recurse -Force (Join-Path $out 'source-stage')

New-Zip $pkg $zip

$size = { param($p) '{0:N1} MB' -f ((Get-Item $p).Length / 1MB) }
"Packaged Brogue Delver $Version"
"  folder: $pkg"
"  zip:    $zip ($(& $size $zip))"
"  source: $($files.Count) files, $(& $size $sourceZip)"
exit 0 # robocopy's "files copied" code (1) would otherwise be the script's exit code
