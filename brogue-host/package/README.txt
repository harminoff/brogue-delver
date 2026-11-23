BROGUE DELVER  (version @VERSION@)
=============

Brogue: Community Edition, played in first person in Delver.

Brogue CE runs the game: the dungeon, monsters, items and every rule. Delver draws it and
takes your keys. It is Brogue's game, turn by turn, with Delver's look.


WHAT YOU NEED
-------------
- Delver v1.08 for Windows, installed (from Steam or elsewhere). Brogue Delver uses your copy;
  it contains none of Delver's game or art.
- Windows, 64-bit.


PLAYING
-------
1. Unpack this folder somewhere you can write to, for example Documents\BrogueDelver.
   Not Program Files: your saves are kept in this folder.
2. Double-click BrogueDelver.cmd.

It finds Delver in your Steam libraries. If it can't, write the path of your Delver folder
(the one with delver.jar in it) on the first line of a new file named delver-path.txt next to
BrogueDelver.cmd.

From Steam, either:
- Add a Non-Steam Game > browse to BrogueDelver.cmd. Your normal Delver stays as it is.
- Or set Delver's launch options (Delver > Properties > General) to
      "C:\path\to\BrogueDelver\BrogueDelver.cmd" %command%
  Then the Play button starts Brogue Delver instead of Delver, until you clear the option.
Either way, Delver's achievements are not awarded and Delver Workshop mods are not loaded.


KEYS
----
  W A S D        move one cell, relative to where you look; two keys at once move diagonally
  mouse          look around
  Z              rest one turn          X   search
  I              Brogue's inventory: press a letter to select an item, then
                   e equip, r remove, a use (eat/drink/read), t throw, z zap, d drop
  E / Q          when aiming a throw or zap: fire / cancel
  Y / N          answer Brogue's questions ("Dive into the depths?")
  walk into stairs to take them
  Esc            Delver's pause menu

One press is one turn; holding a key repeats after a moment.


SAVES
-----
Each of Delver's three save slots holds one Brogue game.
- Quitting to the menu, or closing the window, saves it.
- Continue picks it up where you left off. As in Brogue CE, a save is used up when you continue
  it, and saved again when you leave.
- When you die, Delver shows how Brogue says you died, and your score. The next run in that
  slot is a new Brogue game.

Saves are in the save folder here (save\0, save\1, save\2), in Brogue CE's own format
(brogue.broguesave).


IF SOMETHING GOES WRONG
-----------------------
brogue-delver.log in this folder has everything Brogue Delver and Delver printed during the
last session. errorlog.txt has Delver's crash reports.


LICENCE
-------
Brogue Delver is free software under the GNU Affero General Public License, version 3 or
later (LICENSE.txt). Its complete source code, including the Brogue CE source it is built
from, is in source\BrogueDelver-source-@VERSION@.zip. Credits are in CREDITS.txt.

Delver is not part of this download and is not covered by this licence.
