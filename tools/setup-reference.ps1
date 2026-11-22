# Rebuilds the local, git-ignored reference\ folder:
#   reference\delverengine        - open-source Delver Engine (GitHub, newer than the shipped game)
#   reference\base-game           - assets extracted from the installed delver.jar (data, textures, levels...)
#   reference\delver-decompiled   - the installed game's own classes, decompiled (exact v1.08 API)
# Steps whose output already exists are skipped; pass -Force to redo them.
param(
    [string]$GameDir = "C:\Program Files (x86)\Steam\steamapps\common\Delver",
    [string]$ReferenceDir = (Join-Path $PSScriptRoot '..\reference'),
    [string]$ToolsDir = $PSScriptRoot,
    [string]$VineflowerVersion = '1.12.0',
    [switch]$Force
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem

$gameJar = Join-Path $GameDir 'delver.jar'
if (-not (Test-Path $gameJar)) { throw "delver.jar not found in $GameDir" }
New-Item -ItemType Directory -Force $ReferenceDir | Out-Null
$ReferenceDir = (Resolve-Path $ReferenceDir).Path

function Test-Done($path) { (Test-Path $path) -and -not $Force }

# 1. Open-source engine
$engine = Join-Path $ReferenceDir 'delverengine'
if (Test-Done $engine) { "skip: $engine exists" } else {
    if (Test-Path $engine) { Remove-Item -Recurse -Force $engine }
    git clone --depth 1 https://github.com/Interrupt/delverengine.git $engine
    if ($LASTEXITCODE -ne 0) { throw "git clone failed" }
}

# 2. Base-game assets (everything in delver.jar that is not compiled code)
$assets = Join-Path $ReferenceDir 'base-game'
if (Test-Done $assets) { "skip: $assets exists" } else {
    if (Test-Path $assets) { Remove-Item -Recurse -Force $assets }
    $codeRoots = 'com', 'org', 'net', 'javazoom', 'META-INF'
    $zip = [IO.Compression.ZipFile]::OpenRead($gameJar)
    try {
        $count = 0
        foreach ($e in $zip.Entries) {
            if (-not $e.Name -or $e.FullName -like '*.class') { continue }
            if ($codeRoots -contains ($e.FullName -split '/')[0]) { continue }
            $dest = Join-Path $assets $e.FullName
            New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
            [IO.Compression.ZipFileExtensions]::ExtractToFile($e, $dest, $true)
            $count++
        }
    } finally { $zip.Dispose() }
    "extracted $count asset files to $assets"
}

# 3. Decompiled game classes (com.interrupt.* only), using Vineflower from Maven Central
$decompiled = Join-Path $ReferenceDir 'delver-decompiled'
if (Test-Done $decompiled) { "skip: $decompiled exists" } else {
    $vfDir = Join-Path $ToolsDir 'vineflower'
    $vfJar = Join-Path $vfDir "vineflower-$VineflowerVersion.jar"
    if (-not (Test-Path $vfJar)) {
        New-Item -ItemType Directory -Force $vfDir | Out-Null
        $url = "https://repo1.maven.org/maven2/org/vineflower/vineflower/$VineflowerVersion/vineflower-$VineflowerVersion.jar"
        Invoke-WebRequest -UseBasicParsing $url -OutFile $vfJar
        $expected = (Invoke-WebRequest -UseBasicParsing "$url.sha1").Content
        if ($expected -is [byte[]]) { $expected = [Text.Encoding]::ASCII.GetString($expected) }
        $actual = (Get-FileHash -Algorithm SHA1 $vfJar).Hash
        if ($actual -ne $expected.Trim()) { Remove-Item $vfJar; throw "Vineflower SHA-1 mismatch" }
    }

    $filtered = Join-Path ([IO.Path]::GetTempPath()) "delver-interrupt-$PID.jar"
    $src = [IO.Compression.ZipFile]::OpenRead($gameJar)
    $dst = [IO.Compression.ZipFile]::Open($filtered, 'Create')
    try {
        foreach ($e in $src.Entries) {
            if ($e.FullName -notlike 'com/interrupt/*' -or -not $e.Name) { continue }
            $in = $e.Open(); $out = $dst.CreateEntry($e.FullName).Open()
            try { $in.CopyTo($out) } finally { $out.Close(); $in.Close() }
        }
    } finally { $dst.Dispose(); $src.Dispose() }

    if (Test-Path $decompiled) { Remove-Item -Recurse -Force $decompiled }
    New-Item -ItemType Directory -Force $decompiled | Out-Null
    & java -jar $vfJar --log-level=error "-e=$gameJar" $filtered $decompiled
    $code = $LASTEXITCODE
    Remove-Item $filtered
    if ($code -ne 0) { throw "Vineflower failed with exit code $code" }
    "decompiled $(@(Get-ChildItem $decompiled -Recurse -Filter *.java).Count) source files to $decompiled"
}
