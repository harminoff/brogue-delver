@echo off
rem Brogue Delver: Brogue CE, played in your copy of Delver. See README.txt.
rem
rem   Double-click to play.
rem   Or as Delver's Steam launch option:   "<this folder>\BrogueDelver.cmd" %command%
rem
rem The Delver folder is found from Steam's command, then from delver-path.txt next to this file,
rem then in Steam's libraries. Saves, settings and brogue-delver.log stay in this folder; your
rem Delver install and its saves are never changed.
setlocal EnableExtensions EnableDelayedExpansion
set "HERE=%~dp0"
if "%HERE:~-1%"=="\" set "HERE=%HERE:~0,-1%"
set "GAME="
set "FROM_STEAM="

rem Steam's %command% starts with Delver's own exe: its folder is the game folder.
if not "%~1"=="" if exist "%~dp1delver.jar" (
    set "GAME=%~dp1"
    set "FROM_STEAM=1"
)
if not defined GAME if exist "%HERE%\delver-path.txt" (
    set /p GAME=<"%HERE%\delver-path.txt"
)
if not defined GAME call :find_in_steam
if not defined GAME goto :no_game
if "!GAME:~-1!"=="\" set "GAME=!GAME:~0,-1!"
if not exist "!GAME!\delver.jar" goto :no_game
set "JAVA=!GAME!\jre-x64-windows\bin\javaw.exe"
if not exist "!JAVA!" goto :no_java
if not exist "%HERE%\bin\brogue-host.jar" goto :broken

rem Delver keeps mods\, save\ and errorlog.txt in its working folder: this one.
cd /d "%HERE%"
if not exist "save" mkdir "save" 2>nul
copy /y nul "save\.write-test" >nul 2>&1 || goto :read_only
del "save\.write-test" >nul 2>&1

set "CP=!GAME!\delver.jar;%HERE%\bin\brogue-host.jar"
if defined FROM_STEAM (
    rem Steam counts the game as running until this script ends, so wait for it.
    "!JAVA!" -Djava.library.path="%HERE%\bin" -cp "!CP!" doomdelver.brogue.Launcher --log "%HERE%\brogue-delver.log"
) else (
    start "" "!JAVA!" -Djava.library.path="%HERE%\bin" -cp "!CP!" doomdelver.brogue.Launcher --log "%HERE%\brogue-delver.log" %*
)
exit /b 0

:find_in_steam
set "STEAM="
for /f "tokens=2,*" %%A in ('reg query "HKCU\Software\Valve\Steam" /v SteamPath 2^>nul ^| findstr /i "SteamPath"') do set "STEAM=%%B"
if not defined STEAM for /f "tokens=2,*" %%A in ('reg query "HKLM\SOFTWARE\WOW6432Node\Valve\Steam" /v InstallPath 2^>nul ^| findstr /i "InstallPath"') do set "STEAM=%%B"
if not defined STEAM exit /b 0
set "STEAM=!STEAM:/=\!"
if exist "!STEAM!\steamapps\common\Delver\delver.jar" (
    set "GAME=!STEAM!\steamapps\common\Delver"
    exit /b 0
)
set "VDF=!STEAM!\steamapps\libraryfolders.vdf"
if not exist "!VDF!" exit /b 0
rem Library lines look like:   "path"   "D:\\SteamLibrary"
for /f usebackq^ tokens^=4^ delims^=^" %%P in (`findstr /c:"\"path\"" "%VDF%"`) do (
    set "LIB=%%P"
    set "LIB=!LIB:\\=\!"
    if not defined GAME if exist "!LIB!\steamapps\common\Delver\delver.jar" set "GAME=!LIB!\steamapps\common\Delver"
)
exit /b 0

:no_game
echo Could not find Delver.
echo.
echo Brogue Delver needs Delver v1.08 installed. Put the path of your Delver folder (the one
echo with delver.jar in it) on the first line of a file named delver-path.txt next to
echo BrogueDelver.cmd, then start it again.
echo.
pause
exit /b 1

:no_java
echo Delver's own Java was not found at:
echo   !JAVA!
echo Brogue Delver runs on the Java that comes with Delver v1.08 for Windows.
echo.
pause
exit /b 1

:broken
echo bin\brogue-host.jar is missing. Unpack the whole Brogue Delver folder again.
echo.
pause
exit /b 1

:read_only
echo Brogue Delver can't write in this folder:
echo   %HERE%
echo It keeps its saves here. Move the folder somewhere you can write to (for example
echo your Documents), not Program Files.
echo.
pause
exit /b 1
