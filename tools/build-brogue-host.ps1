# Builds the Brogue host into build\brogue-host\:
#   brogue-bridge.dll - Brogue CE with Project Broom's bridge, built from third_party\brogue-bridge
#                       (MSYS2 make + MinGW-w64 gcc, Project Broom's own build command)
#   brogue-jni.dll    - JNI shim over the bridge (MinGW-w64 gcc)
#   brogue-host.jar   - Java 8 classes compiled against delver.jar (launcher + JNI binding)
param(
    [string]$GameDir = "C:\Program Files (x86)\Steam\steamapps\common\Delver",
    [string]$Msys2Root = $(if ($env:MSYS2_ROOT) { $env:MSYS2_ROOT } else { "C:\msys64" }),
    [string]$JdkHome = $env:JAVA_HOME,
    [string]$Gcc = "gcc"
)
$ErrorActionPreference = 'Stop'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$src = Join-Path $root 'brogue-host\src'
$native = Join-Path $root 'brogue-host\native'
$out = Join-Path $root 'build\brogue-host'
$classes = Join-Path $out 'classes'
$delverJar = Join-Path $GameDir 'delver.jar'
$bridgeSrc = Join-Path $root 'third_party\brogue-bridge'
$bridgeBuild = Join-Path $root 'build\brogue-bridge'
$bridgeHeaderDir = Join-Path $bridgeBuild 'src\brogue'
$make = Join-Path $Msys2Root 'usr\bin\make.exe'
$sh = Join-Path $Msys2Root 'usr\bin\sh.exe'
$mingwBin = Join-Path $Msys2Root 'mingw64\bin'

if (-not $JdkHome) {
    $JdkHome = Get-ChildItem 'C:\Program Files\Java' -Directory -Filter 'jdk*' -ErrorAction SilentlyContinue |
        Where-Object { Test-Path (Join-Path $_.FullName 'include\jni.h') } |
        Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
}
foreach ($required in @($delverJar, (Join-Path $bridgeSrc 'Makefile'), $make, $sh,
        (Join-Path $mingwBin 'x86_64-w64-mingw32-gcc.exe'), (Join-Path "$JdkHome" 'include\jni.h'))) {
    if (-not (Test-Path $required)) { throw "Missing $required" }
}

# Bridge: make builds objects beside the sources, so build a copy under build\. Robocopy keeps
# file times (make rebuilds only what changed) and leaves the copy's objects and outputs alone.
& robocopy $bridgeSrc $bridgeBuild /MIR /XD bin vars /XF *.o *.d /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw "robocopy failed with exit code $LASTEXITCODE" }
New-Item -ItemType Directory -Force (Join-Path $bridgeBuild 'bin') | Out-Null
$originalPath = $env:Path
$env:Path = "$mingwBin;$(Join-Path $Msys2Root 'usr\bin');$originalPath"
Push-Location $bridgeBuild
try {
    # Compiler warnings go to stderr; Windows PowerShell would turn them into errors.
    $ErrorActionPreference = 'Continue'
    & $make "SHELL=$($sh.Replace('\', '/'))" "-j$env:NUMBER_OF_PROCESSORS" SYSTEM=WINDOWS GRAPHICS=NO RELEASE=YES BRIDGE=YES bin/brogue-bridge.dll
    if ($LASTEXITCODE -ne 0) { throw "Brogue bridge build failed with exit code $LASTEXITCODE" }
} finally {
    $ErrorActionPreference = 'Stop'
    Pop-Location
    $env:Path = $originalPath
}
$bridgeDll = Join-Path $bridgeBuild 'bin\brogue-bridge.dll'

if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force $classes | Out-Null

# Native: the JNI shim links straight against the bridge DLL. Static runtime keeps it to one dependency.
Copy-Item $bridgeDll $out
& $Gcc -shared -O2 -Wall -static -static-libgcc `
    -I (Join-Path $JdkHome 'include') -I (Join-Path $JdkHome 'include\win32') -I $bridgeHeaderDir `
    -o (Join-Path $out 'brogue-jni.dll') (Join-Path $native 'brogue_jni.c') (Join-Path $out 'brogue-bridge.dll')
if ($LASTEXITCODE -ne 0) { throw "gcc failed with exit code $LASTEXITCODE" }

# Java: Delver runs its own Java 8 JRE.
$files = @(Get-ChildItem $src -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& javac -Xlint:-options --release 8 -encoding UTF-8 -cp $delverJar -d $classes @files
if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }
& (Join-Path $JdkHome 'bin\jar.exe') cf (Join-Path $out 'brogue-host.jar') -C $classes .
if ($LASTEXITCODE -ne 0) { throw "jar failed with exit code $LASTEXITCODE" }
Remove-Item -Recurse -Force $classes

"Built Brogue host in $out"
