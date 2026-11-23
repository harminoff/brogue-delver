package doomdelver.brogue;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl.LwjglApplication;
import com.badlogic.gdx.backends.lwjgl.LwjglApplicationConfiguration;
import com.interrupt.api.steam.SteamApi;
import com.interrupt.dungeoneer.GameApplication;
import com.interrupt.dungeoneer.game.Options;

import com.interrupt.dungeoneer.screens.GameOverScreen;
import com.interrupt.dungeoneer.entities.Item;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.screens.GameScreen;
import com.interrupt.dungeoneer.screens.LoadingScreen;
import com.interrupt.dungeoneer.screens.MainMenuScreen;
import com.interrupt.dungeoneer.screens.SplashScreen;
import com.interrupt.dungeoneer.overlays.OverlayManager;
import com.interrupt.utils.JsonUtil;
import org.lwjgl.opengl.GL11;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Starts the installed Delver with this host on the classpath, so data files can name
 * host classes and Brogue CE runs in the same process.
 *
 * <p>Options (anything else is passed to Delver):
 * <ul>
 *   <li>{@code --seed N}: the seed of the first new Brogue game (default: random when playing,
 *       1 in the test modes). Later new games (after a death) get random seeds.</li>
 *   <li>{@code --probe}: self-test, then exit: a host class is created from JSON on Delver's
 *       render thread, which also starts and reads a Brogue game.</li>
 *   <li>{@code --autostart}: clear the test save slot ({@code --slot N}, default 2: Delver's
 *       third slot) and start a new game in it as soon as the main menu shows.</li>
 *   <li>{@code --continue}: like --autostart, but keep the slot, so its Brogue save continues.</li>
 *   <li>{@code --screenshot FILE}: autostart, wait for the Brogue level, save a PNG, then exit.</li>
 *   <li>{@code --walk N,N,W,wait,search,…}: autostart, take these Brogue actions through
 *       {@link BroguePlayer} one at a time, check after each that Delver's player and doors match
 *       Brogue, then (with --screenshot) save a PNG facing the last move and exit. {@code wait*20}
 *       repeats a token; {@code quit} goes back to the main menu (saving) and {@code continue}
 *       starts the slot again. If Brogue's game ends, the walk goes through Delver's game over
 *       screen into the next run and carries on there.</li>
 *   <li>{@code --keys W,W,A,face:W,S,Z,…}: autostart, press real keys through Delver's input
 *       (one Brogue action per press; {@code face:DIR} turns the view like the mouse), check sync
 *       after each; {@code --expect x,y} also requires the final Brogue cell.</li>
 *   <li>{@code --trace}: log every Brogue turn.</li>
 *   <li>{@code --log FILE}: write all output (the host's and Delver's) to FILE; the packaged
 *       launcher runs javaw, which has no console.</li>
 * </ul>
 */
public final class Launcher {
    private static final long STARTUP_TIMEOUT_MS = 90000L;
    private static volatile boolean tracing;
    private static volatile boolean testing;

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        boolean probe = false, autostart = false, continueSlot = false;
        Long seed = null;
        int slot = 2;
        String screenshot = null;
        String walk = null, keys = null, expect = null;
        List<String> delverArgs = new ArrayList<String>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--probe".equals(arg)) {
                probe = true;
            } else if ("--autostart".equals(arg)) {
                autostart = true;
            } else if ("--trace".equals(arg)) {
                tracing = true;
            } else if ("--walk".equals(arg) && i + 1 < args.length) {
                walk = args[++i];
                autostart = true;
                tracing = true;
            } else if ("--keys".equals(arg) && i + 1 < args.length) {
                keys = args[++i];
                autostart = true;
                tracing = true;
            } else if ("--expect".equals(arg) && i + 1 < args.length) {
                expect = args[++i];
            } else if ("--seed".equals(arg) && i + 1 < args.length) {
                seed = Long.valueOf(args[++i]);
            } else if ("--slot".equals(arg) && i + 1 < args.length) {
                slot = Integer.parseInt(args[++i]);
            } else if ("--log".equals(arg) && i + 1 < args.length) {
                // The packaged launcher runs javaw, which has no console: keep the output in a file.
                PrintStream file = new PrintStream(new FileOutputStream(args[++i], false), true, "UTF-8");
                System.setOut(file);
                System.setErr(file);
            } else if ("--continue".equals(arg)) {
                continueSlot = true;
                autostart = true;
            } else if ("--screenshot".equals(arg) && i + 1 < args.length) {
                screenshot = new File(args[++i]).getAbsolutePath();
                autostart = true;
            } else if ("--find-items".equals(arg) && i + 1 < args.length) {
                log("Brogue bridge API v" + loadAndCheckApi());
                findItems(args[++i]);
                return;
            } else {
                delverArgs.add(arg);
            }
        }

        log("Brogue bridge API v" + loadAndCheckApi());
        BrogueSession.init();
        if (seed != null) {
            BrogueSession.setNextSeed(seed.longValue());
        } else if (autostart) {
            BrogueSession.setNextSeed(1L); // tests are reproducible by default
        }
        testSlot = slot;
        testing = autostart || probe || tracing;
        if (autostart && !continueSlot) {
            clearSlot(slot);
        }

        startDelver(delverArgs.toArray(new String[0]));
        if (probe) {
            background("brogue-host-probe", new Callable<Void>() {
                @Override
                public Void call() throws Exception {
                    runProbe();
                    return null;
                }
            });
        }
        if (autostart) {
            final String shot = screenshot, steps = walk, presses = keys, end = expect;
            background("brogue-host-autostart", new Callable<Void>() {
                @Override
                public Void call() throws Exception {
                    runAutostart(shot, steps, presses, end);
                    return null;
                }
            });
        }
    }

    /**
     * Test only: {@code --find-items FIRST-LAST[:potion|scroll|weapon|staff|wand]} starts each
     * seed's game in Brogue (no Delver) and lists the items of that kind (default: staffs and
     * wands) lying on depth 1, with how far they are from the start, for picking test seeds.
     */
    private static void findItems(String spec) {
        String[] parts = spec.split(":");
        String[] ends = parts[0].split("-");
        long first = Long.parseLong(ends[0]), last = Long.parseLong(ends[ends.length - 1]);
        long wanted = BrogueNative.STAFF | BrogueNative.WAND;
        if (parts.length > 1) {
            String k = parts[1].toLowerCase();
            wanted = k.startsWith("potion") ? BrogueNative.POTION : k.startsWith("scroll") ? BrogueNative.SCROLL
                    : k.startsWith("weapon") ? BrogueNative.WEAPON : k.startsWith("staff") ? BrogueNative.STAFF
                    : k.startsWith("wand") ? BrogueNative.WAND : wanted;
        }
        BrogueSession.init();
        for (long seed = first; seed <= last; seed++) {
            BrogueSession.startUnsaved(seed);
            BrogueSnapshot s = BrogueSnapshot.capture();
            for (int i = 0; i < s.itemCount; i++) {
                long category = s.item(i, BrogueNative.IT_CATEGORY);
                if (s.item(i, BrogueNative.IT_CARRIED) != 0 || (category & wanted) == 0) {
                    continue;
                }
                int x = (int) s.item(i, BrogueNative.IT_X), y = (int) s.item(i, BrogueNative.IT_Y);
                int distance = Math.max(Math.abs(x - s.playerX()), Math.abs(y - s.playerY()));
                log("seed " + seed + ": " + s.itemName(i) + " (kind " + s.item(i, BrogueNative.IT_KIND) + ") at " + x + ";" + y
                        + ", " + distance + " from the start (" + s.playerX() + ";" + s.playerY() + ")");
            }
        }
        BrogueSession.end();
    }

    private static int loadAndCheckApi() {
        BrogueNative.load();
        return BrogueNative.apiVersion();
    }

    /** The save slot the test modes play in (--slot, default 2: Delver's third slot). */
    private static volatile int testSlot = 2;

    /** A new test game starts from an empty slot (only ever under the run folder's save\). */
    private static void clearSlot(int slot) {
        File dir = new File("save" + File.separator + slot);
        if (dir.isDirectory()) {
            deleteTree(dir);
            log("Cleared save slot " + slot + " (" + dir.getAbsolutePath() + ")");
        }
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteTree(child);
            }
        }
        if (!file.delete()) {
            log("Could not delete " + file.getPath());
        }
    }

    /**
     * Delver's DesktopStarter, with {@link BrogueGameApplication} in place of GameApplication so
     * Brogue's game is saved when the player leaves it.
     */
    private static void startDelver(String[] args) {
        for (String arg : args) {
            if (arg.toLowerCase().endsWith("debug=true")) {
                Game.isDebugMode = true;
            } else if (arg.toLowerCase().endsWith("debug-collision=true")) {
                Game.drawDebugBoxes = true;
            }
        }
        Options.loadOptions();
        Graphics.DisplayMode defaultMode = LwjglApplicationConfiguration.getDesktopDisplayMode();
        LwjglApplicationConfiguration config = new LwjglApplicationConfiguration();
        config.title = "Delver";
        config.fullscreen = Options.instance.fullScreen;
        config.width = defaultMode.width;
        config.height = defaultMode.height;
        config.vSyncEnabled = Options.instance.vsyncEnabled;
        config.samples = Options.instance.antiAliasingSamples;
        config.stencil = 8;
        config.foregroundFPS = Options.instance.fpsLimit;
        if (!config.fullscreen) {
            config.width = (int) (config.width * 0.8);
            config.height = (int) (config.height * 0.8);
        }
        config.audioDeviceBufferCount *= 2;
        config.audioDeviceSimultaneousSources *= 2;
        config.addIcon("icon-128.png", Files.FileType.Internal);
        config.addIcon("icon-32.png", Files.FileType.Internal);
        config.addIcon("icon-16.png", Files.FileType.Internal);
        // Set before the application starts, whose mod search asks it for Workshop folders; started
        // after, as Delver does (its failure path logs through Gdx.app).
        SteamApi.api = new BrogueSteamApi();
        new LwjglApplication(new BrogueGameApplication(), config);
        log("Steam API " + (SteamApi.api.init() ? "started" : "not available (not started by Steam)"));
    }

    private static void runProbe() throws Exception {
        waitForMainMenu();
        String outcome = onRenderThread(new Callable<String>() {
            @Override
            public String call() {
                BrogueSession.startUnsaved(1L);
                Item item = JsonUtil.fromJson(Item.class, "{\"class\":\"doomdelver.brogue.ProbeItem\"}");
                return "render thread '" + Thread.currentThread().getName() + "' created "
                        + item.getClass().getName() + " (\"" + item.name + "\") from JSON; "
                        + "Brogue from this thread: " + BrogueNative.describeState();
            }
        });
        log("Probe: " + outcome);
        log("PROBE PASSED");
        Gdx.app.exit();
    }

    private static void runAutostart(String screenshot, String walk, String keys, String expect) throws Exception {
        waitForMainMenu();
        Thread.sleep(1500L);
        enterSlot("Autostart");
        if (walk != null) {
            runWalk(walk, screenshot);
        }
        if (keys != null) {
            runKeys(keys, expect);
        }
        if (screenshot == null) {
            if (walk != null || keys != null) {
                Gdx.app.exit();
            }
            return;
        }
        Thread.sleep(2000L);
        final String file = screenshot;
        String report = onRenderThread(new Callable<String>() {
            @Override
            public String call() {
                saveFrontBuffer(file);
                Player p = Game.instance.player;
                return "saved " + file + "; Delver player at (" + p.x + ", " + p.y + ", " + p.z + ") rot "
                        + p.rot + ", tile (" + (int) p.x + "," + (int) p.y + ")";
            }
        });
        log("Screenshot: " + report);
        Gdx.app.exit();
    }

    /**
     * Starts the test slot from the main menu, as its slot button does: Delver continues the slot
     * if it has a save and starts a new game otherwise. Waits until the Brogue level is playing.
     */
    private static void enterSlot(final String why) throws Exception {
        final int slot = testSlot;
        onRenderThread(new Callable<Void>() {
            @Override
            public Void call() {
                boolean saved = new File("save" + File.separator + slot + File.separator + BrogueSession.SAVE_FILE).isFile();
                log(why + ": save slot " + slot + (saved ? " (has a Brogue save: continue)" : " (no Brogue save: new game)"));
                GameApplication.SetScreen(new LoadingScreen("Entering Brogue", slot));
                return null;
            }
        });
        waitUntil("the Brogue level to be playing", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                Game game = Game.instance;
                return game != null && game.level instanceof BrogueLevel && game.level.isLoaded
                        && game.player instanceof BroguePlayer && !game.gameOver
                        && GameApplication.instance.getScreen() instanceof GameScreen;
            }
        });
        Thread.sleep(3000L); // let the level fade in
        log(why + ": playing " + stateLine());
    }

    /** Brogue's game in one line, with its fingerprint (equal fingerprints: the same game state). */
    private static String stateLine() throws Exception {
        return onRenderThread(new Callable<String>() {
            @Override
            public String call() {
                BrogueSnapshot s = BrogueSnapshot.capture();
                return "seed " + BrogueSession.seed() + ", depth " + s.depth() + ", turn " + s.header(BrogueNative.H_TURN)
                        + ", player (" + s.playerX() + "," + s.playerY() + ") HP " + s.header(BrogueNative.H_HP) + "/"
                        + s.header(BrogueNative.H_MAX_HP) + ", " + s.carriedItems().length + " items carried, fingerprint "
                        + Long.toHexString(s.fingerprint()) + ", " + Gdx.graphics.getFramesPerSecond() + " fps";
            }
        });
    }

    /** The player Delver has now (a continue or a new run makes a new one). */
    private static BroguePlayer currentPlayer() throws Exception {
        return onRenderThread(new Callable<BroguePlayer>() {
            @Override
            public BroguePlayer call() {
                if (!(Game.instance.player instanceof BroguePlayer)) {
                    throw new IllegalStateException("player is " + Game.instance.player.getClass().getName()
                            + ", not BroguePlayer: is mod/BrogueDelver/data/player.dat loaded?");
                }
                return (BroguePlayer) Game.instance.player;
            }
        });
    }

    /** Leaves the game for the main menu, as the pause menu's quit does (Delver and Brogue save). */
    private static void quitToMenu() throws Exception {
        log("quit: " + stateLine());
        onRenderThread(new Callable<Void>() {
            @Override
            public Void call() {
                GameApplication.ShowMainMenuScreen();
                return null;
            }
        });
        waitUntil("the main menu", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                return GameApplication.instance.getScreen() instanceof MainMenuScreen;
            }
        });
        File save = new File("save" + File.separator + testSlot + File.separator + BrogueSession.SAVE_FILE);
        log("quit: back at the main menu; " + (save.isFile() ? save.getPath() + " is " + save.length() + " bytes"
                : "NO Brogue save in the slot") + "; Brogue running: " + BrogueSession.isRunning());
        Thread.sleep(1000L);
    }

    /**
     * Brogue's game ended during a walk: wait for Delver's game over screen, screenshot it, go on
     * from it as a key press would (Delver starts the next run in the same slot), and wait for the
     * new Brogue game.
     */
    private static void afterGameOver(String screenshotBase, int stepIndex) throws Exception {
        log("game over: Brogue says \"" + BrogueSession.lastCause() + "\", score " + BrogueSession.lastScore());
        waitUntil("Delver's game over screen", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                return GameApplication.instance.getScreen() instanceof GameOverScreen;
            }
        });
        File slotDir = new File("save" + File.separator + testSlot);
        log("game over: on the game over screen; Brogue running: " + BrogueSession.isRunning() + ", save slot "
                + (slotDir.exists() ? "still has " + java.util.Arrays.toString(slotDir.list()) : "deleted"));
        Thread.sleep(7000L); // Delver's death text, then Brogue's cause, fade in
        if (screenshotBase != null) {
            final String file = screenshotBase.replaceAll("(?i)\\.png$", "") + "-gameover" + stepIndex + ".png";
            onRenderThread(new Callable<Void>() {
                @Override
                public Void call() {
                    saveFrontBuffer(file);
                    return null;
                }
            });
            log("game over screen: " + file);
        }
        onRenderThread(new Callable<Void>() {
            @Override
            public Void call() {
                ((GameOverScreen) GameApplication.instance.getScreen()).startGameOver();
                return null;
            }
        });
        waitUntil("the next run's Brogue level", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                Game game = Game.instance;
                return game != null && !game.gameOver && game.level instanceof BrogueLevel && game.level.isLoaded
                        && game.player instanceof BroguePlayer && !((BroguePlayer) game.player).gameEnded()
                        && GameApplication.instance.getScreen() instanceof GameScreen;
            }
        });
        Thread.sleep(3000L);
        log("game over: next run playing " + stateLine());
    }

    /** "wait*20" is twenty waits; tokens are otherwise as written. */
    private static List<String> expandWalk(String walk) {
        List<String> steps = new ArrayList<String>();
        for (String raw : walk.split(",")) {
            String t = raw.trim();
            int star = t.lastIndexOf('*');
            if (star > 0 && t.substring(star + 1).matches("\\d+")) {
                int n = Integer.parseInt(t.substring(star + 1));
                for (int k = 0; k < n; k++) {
                    steps.add(t.substring(0, star));
                }
            } else if (!t.isEmpty()) {
                steps.add(t);
            }
        }
        return steps;
    }

    /** Walk tokens beyond Brogue actions. */
    private static final int HUNT = -2, SHOT = -3, YES = -4, ROUTE = -5, FACE = -6;

    /**
     * The first step of a shortest 8-way path to (tx, ty) over Brogue's cells, avoiding walls,
     * holes, lava and deep water (the target itself is allowed, e.g. a stairs alcove), with no
     * corner-cutting and no diagonal steps through doorways. −1 if there is no path.
     */
    private static int stepToward(BrogueSnapshot s, int tx, int ty) {
        int w = s.width, h = s.height, start = s.playerX() + s.playerY() * w, target = tx + ty * w;
        if (start == target || !s.inBounds(tx, ty)) {
            return -1;
        }
        int[] prev = new int[w * h];
        java.util.Arrays.fill(prev, -2);
        prev[start] = -1;
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<Integer>();
        queue.add(start);
        while (!queue.isEmpty() && prev[target] == -2) {
            int cur = queue.poll(), cx = cur % w, cy = cur / w;
            for (int[] d : BrogueNative.MOVE_STEP) {
                int nx = cx + d[0], ny = cy + d[1], next = nx + ny * w;
                if (!s.inBounds(nx, ny) || prev[next] != -2) {
                    continue;
                }
                boolean isTarget = next == target;
                // Test routes also step around hidden traps (the harness may peek; a player can't).
                if (!isTarget && (isWallCell(s, nx, ny) || s.has(nx, ny, BrogueNative.LAVA | BrogueNative.DEEP_WATER | BrogueNative.SECRET)
                        || (s.has(nx, ny, BrogueNative.CHASM) && (s.cell(nx, ny, BrogueNative.C_TERRAIN_FLAGS) & BrogueNative.T_AUTO_DESCENT) != 0)
                        || isKnownTrap(s.layerName(nx, ny, BrogueNative.C_DUNGEON)))) {
                    continue;
                }
                if (d[0] != 0 && d[1] != 0 && (isWallCell(s, cx + d[0], cy) || isWallCell(s, cx, cy + d[1])
                        || s.has(cx, cy, BrogueNative.DOOR) || s.has(nx, ny, BrogueNative.DOOR))) {
                    continue;
                }
                prev[next] = cur;
                queue.add(next);
            }
        }
        if (prev[target] == -2) {
            return -1;
        }
        int cell = target;
        while (prev[cell] != start) {
            cell = prev[cell];
        }
        int dx = cell % w - s.playerX(), dy = cell / w - s.playerY();
        for (int a = 0; a < BrogueNative.MOVE_STEP.length; a++) {
            if (BrogueNative.MOVE_STEP[a][0] == dx && BrogueNative.MOVE_STEP[a][1] == dy) {
                return a;
            }
        }
        return -1;
    }

    /**
     * For route tokens: the next action, or −1 when the route is done. {@code down}/{@code up}
     * walk into that depth's stairs (done once the depth changes); {@code goto:x;y} walks to a cell.
     */
    private static int routeStep(String token, BrogueSnapshot s, int startDepth) {
        if (s.depth() != startDepth) {
            return -1;
        }
        int tx, ty;
        if (token.equalsIgnoreCase("fetch")) {
            // The nearest floor item the player has seen; stepping onto it lets Brogue pick it up.
            int[] cell = ((BrogueLevel) Game.instance.level).nearestFloorItem(s.playerX(), s.playerY());
            if (cell == null) {
                return -1;
            }
            tx = cell[0];
            ty = cell[1];
        } else if (token.equalsIgnoreCase("down")) {
            tx = s.header(BrogueNative.H_DOWN_X);
            ty = s.header(BrogueNative.H_DOWN_Y);
        } else if (token.equalsIgnoreCase("up")) {
            tx = s.header(BrogueNative.H_UP_X);
            ty = s.header(BrogueNative.H_UP_Y);
        } else {
            String[] xy = token.substring(5).split(";");
            tx = Integer.parseInt(xy[0].trim());
            ty = Integer.parseInt(xy[1].trim());
        }
        if (s.playerX() == tx && s.playerY() == ty) {
            return -1;
        }
        int step = stepToward(s, tx, ty);
        if (step < 0) {
            throw new IllegalStateException("no path from (" + s.playerX() + "," + s.playerY() + ") to (" + tx + "," + ty
                    + ") on depth " + s.depth());
        }
        return step;
    }

    /** The step toward the nearest creature Brogue shows (diagonals allowed), or -1 if none. */
    private static int stepTowardNearest(BrogueSnapshot s) {
        int best = -1, bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < s.creatureCount; i++) {
            if (s.creature(i, BrogueNative.CR_ID) == BrogueNative.PLAYER_ENTITY_ID
                    || s.creature(i, BrogueNative.CR_ALIVE) == 0 || s.creature(i, BrogueNative.CR_ALLY) != 0
                    || s.creature(i, BrogueNative.CR_VISIBILITY) != BrogueNative.VISIBILITY_DIRECT) {
                continue;
            }
            int dx = (int) s.creature(i, BrogueNative.CR_X) - s.playerX();
            int dy = (int) s.creature(i, BrogueNative.CR_Y) - s.playerY();
            int dist = Math.max(Math.abs(dx), Math.abs(dy));
            if (dist > 0 && dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        if (best < 0) {
            return -1;
        }
        int px = s.playerX(), py = s.playerY();
        int sx = Integer.signum((int) s.creature(best, BrogueNative.CR_X) - px);
        int sy = Integer.signum((int) s.creature(best, BrogueNative.CR_Y) - py);
        // Straight at it if possible; otherwise the straight steps, skipping walls and corner-cutting diagonals.
        int[][] tries = {{sx, sy}, {sx, 0}, {0, sy}};
        for (int[] t : tries) {
            if (t[0] == 0 && t[1] == 0) {
                continue;
            }
            int nx = px + t[0], ny = py + t[1];
            boolean blocked = !s.inBounds(nx, ny) || isWallCell(s, nx, ny);
            if (t[0] != 0 && t[1] != 0) {
                blocked |= isWallCell(s, px + t[0], py) || isWallCell(s, px, py + t[1]);
            }
            if (!blocked) {
                for (int a = 0; a < BrogueNative.MOVE_STEP.length; a++) {
                    if (BrogueNative.MOVE_STEP[a][0] == t[0] && BrogueNative.MOVE_STEP[a][1] == t[1]) {
                        return a;
                    }
                }
            }
        }
        return -1;
    }

    /** A trap, pressure plate or vent the player knows about: Brogue asks before stepping on one. */
    private static boolean isKnownTrap(String dungeon) {
        return dungeon != null && !dungeon.endsWith("_HIDDEN")
                && (dungeon.contains("TRAP") || dungeon.contains("PRESSURE_PLATE") || dungeon.contains("VENT")
                || dungeon.startsWith("FLAMETHROWER"));
    }

    private static boolean isWallCell(BrogueSnapshot s, int x, int y) {
        return s.has(x, y, BrogueNative.SOLID) && !s.has(x, y, BrogueNative.DOOR);
    }

    private static void runWalk(String walk) throws Exception {
        runWalk(walk, null);
    }

    private static void runWalk(String walk, final String screenshotBase) throws Exception {
        String[] steps = expandWalk(walk).toArray(new String[0]);
        int failures = 0, moves = 0, gameOvers = 0;
        int lastMove = -1;
        for (int i = 0; i < steps.length; i++) {
            final BroguePlayer player = currentPlayer();
            if (player.gameEnded()) {
                afterGameOver(screenshotBase, i);
                gameOvers++;
                lastMove = -1;
                i--; // this token goes to the next run
                continue;
            }
            String raw = steps[i].trim();
            if (raw.equalsIgnoreCase("quit")) {
                quitToMenu();
                continue;
            }
            if (raw.equalsIgnoreCase("continue")) {
                enterSlot("continue");
                lastMove = -1;
                continue;
            }
            if (isItemToken(raw)) {
                failures += runItemToken(player, raw, screenshotBase, i);
                continue;
            }
            if (raw.equalsIgnoreCase("lightinfo")) { // test only: Brogue's light around the player
                String info = onRenderThread(new Callable<String>() {
                    @Override
                    public String call() {
                        BrogueSnapshot s = BrogueSnapshot.capture();
                        StringBuilder out = new StringBuilder("depth " + s.depth() + ":");
                        int px = s.playerX(), py = s.playerY();
                        for (int d = 0; d <= 12; d += 3) {
                            for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                                int x = px + dir[0] * d, y = py + dir[1] * d;
                                if (s.inBounds(x, y) && s.has(x, y, BrogueNative.VISIBLE) && !s.has(x, y, BrogueNative.SOLID)) {
                                    out.append(String.format(" d%d(%d,%d,%d)", d, s.light(x, y, 0), s.light(x, y, 1), s.light(x, y, 2)));
                                    break;
                                }
                            }
                        }
                        return out.toString();
                    }
                });
                log("lightinfo " + info);
                continue;
            }
            if (raw.equalsIgnoreCase("lookbook")) { // test only: every built look set out in front, for a screenshot
                String set = onRenderThread(new Callable<String>() {
                    @Override
                    public String call() {
                        BrogueLevel level = (BrogueLevel) Game.instance.level;
                        return level.spawnLookbook(player.cellX(), player.cellY(), player.rot);
                    }
                });
                log("lookbook: " + set);
                continue;
            }
            if (raw.equalsIgnoreCase("status")) { // log Brogue's sidebar as the HUD shows it, and the look line
                Thread.sleep(300L);
                String rows = onRenderThread(new Callable<String>() {
                    @Override
                    public String call() {
                        BrogueSidebar bar = player.sidebar();
                        if (bar == null) {
                            return "(no sidebar)";
                        }
                        StringBuilder b = new StringBuilder();
                        for (String row : bar.shownRows()) {
                            b.append("\n    ").append(row);
                        }
                        int[] cell = player.lookCell((BrogueLevel) Game.instance.level);
                        b.append("\n  look line").append(cell == null ? "" : " (" + cell[0] + "," + cell[1] + ")")
                                .append(": \"").append(bar.lookText()).append('"');
                        return b.toString();
                    }
                });
                log("status:" + rows);
                continue;
            }
            if (raw.equalsIgnoreCase("lookshot")) { // the L key's look window, screenshot, closed again
                pressKey(com.badlogic.gdx.Input.Keys.L);
                Thread.sleep(600L);
                final String file = screenshotBase == null ? null
                        : screenshotBase.replaceAll("(?i)\\.png$", "") + "-look" + i + ".png";
                String text = onRenderThread(new Callable<String>() {
                    @Override
                    public String call() {
                        Object current = OverlayManager.instance.current();
                        if (!(current instanceof BrogueLookOverlay)) {
                            return "(no look window)";
                        }
                        if (file != null) {
                            saveFrontBuffer(file);
                        }
                        String shownText = ((BrogueLookOverlay) current).text();
                        ((BrogueLookOverlay) current).close();
                        return shownText;
                    }
                });
                log("look window: " + text.replace('\n', ' ') + (file != null ? " (" + file + ")" : ""));
                continue;
            }
            if (raw.equalsIgnoreCase("shotbook")) { // test only: every shot look flying slowly ahead, for a screenshot
                String set = onRenderThread(new Callable<String>() {
                    @Override
                    public String call() {
                        BrogueLevel level = (BrogueLevel) Game.instance.level;
                        return BrogueShots.spawnBook(level, player.x, player.y, player.z, player.rot);
                    }
                });
                log("shotbook: " + set);
                continue;
            }
            if (raw.equalsIgnoreCase("flightpic")) { // the next shot (bolt, throw) takes a screenshot mid-flight
                if (screenshotBase != null) {
                    flightPicture = screenshotBase.replaceAll("(?i)\\.png$", "") + "-flight" + i + ".png";
                }
                continue;
            }
            if (raw.equalsIgnoreCase("pic")) { // a screenshot of the current view, without turning
                if (screenshotBase != null) {
                    final String file = screenshotBase.replaceAll("(?i)\\.png$", "") + "-pic" + i + ".png";
                    Thread.sleep(600L);
                    onRenderThread(new Callable<Void>() {
                        @Override
                        public Void call() {
                            saveFrontBuffer(file);
                            return null;
                        }
                    });
                    log("pic after step " + i + ": " + file);
                }
                continue;
            }
            int parsed = parseAction(raw);
            if (parsed == FACE) {
                final int[] d = BrogueNative.MOVE_STEP[parseAction(raw.substring(5))];
                onRenderThread(new Callable<Void>() {
                    @Override
                    public Void call() {
                        player.rot = (float) Math.atan2(d[0], d[1]); // as the mouse would
                        player.yrot = 0f;
                        return null;
                    }
                });
                Thread.sleep(200L);
                continue;
            }
            if (parsed == SHOT) {
                final String file = screenshotBase == null ? null
                        : screenshotBase.replaceAll("(?i)\\.png$", "") + "-step" + i + ".png";
                final int lastStep = lastMove;
                String report = onRenderThread(new Callable<String>() {
                    @Override
                    public String call() {
                        BrogueSnapshot s = ((BrogueLevel) Game.instance.level).snapshot();
                        int toward = stepTowardNearest(s);
                        int face = toward >= 0 ? toward : lastStep;
                        if (face >= 0) {
                            int[] d = BrogueNative.MOVE_STEP[face];
                            player.rot = (float) Math.atan2(d[0], d[1]);
                            player.yrot = 0f;
                        }
                        return toward >= 0 ? "facing the nearest creature" : "no creature in view";
                    }
                });
                Thread.sleep(700L);
                if (file != null) {
                    onRenderThread(new Callable<Void>() {
                        @Override
                        public Void call() {
                            saveFrontBuffer(file);
                            return null;
                        }
                    });
                    log("shot after step " + i + " (" + report + "): " + file);
                }
                continue;
            }
            if (parsed == ROUTE) {
                // A route expands into as many single steps as it needs, each checked.
                String routeToken = steps[i].trim();
                if (routeToken.equalsIgnoreCase("fetch")) {
                    // Fix the target now: after the pickup the "nearest item" would move on.
                    int[] cell = onRenderThread(new Callable<int[]>() {
                        @Override
                        public int[] call() {
                            BrogueSnapshot s = ((BrogueLevel) Game.instance.level).snapshot();
                            return ((BrogueLevel) Game.instance.level).nearestFloorItem(s.playerX(), s.playerY());
                        }
                    });
                    if (cell == null) {
                        log("fetch: no floor item seen");
                        continue;
                    }
                    log("fetch: walking to the item at (" + cell[0] + "," + cell[1] + ")");
                    routeToken = "goto:" + cell[0] + ";" + cell[1];
                }
                final String token = routeToken;
                final int startDepth = onRenderThread(new Callable<Integer>() {
                    @Override
                    public Integer call() {
                        return ((BrogueLevel) Game.instance.level).snapshot().depth();
                    }
                });
                for (int n = 0; ; n++) {
                    if (n >= 400) {
                        throw new IllegalStateException("route '" + token + "' took over 400 steps");
                    }
                    int step = onRenderThread(new Callable<Integer>() {
                        @Override
                        public Integer call() {
                            return routeStep(token, ((BrogueLevel) Game.instance.level).snapshot(), startDepth);
                        }
                    });
                    if (step < 0) {
                        break;
                    }
                    int[] result = walkStep(player, step, token + " #" + (n + 1));
                    failures += result[0];
                    if (result[1] != 0) {
                        moves++;
                        lastMove = step;
                    }
                    if (player.gameEnded()) {
                        break;
                    }
                }
                continue;
            }
            if (parsed == HUNT) {
                parsed = onRenderThread(new Callable<Integer>() {
                    @Override
                    public Integer call() {
                        int a = stepTowardNearest(((BrogueLevel) Game.instance.level).snapshot());
                        return a >= 0 ? a : BrogueNative.ACTION_WAIT;
                    }
                });
            }
            final int action = parsed == YES ? BroguePlayer.CONFIRM : parsed;
            int[] result = walkStep(player, action, "step " + (i + 1) + " " + (parsed == YES ? "yes" : BrogueTurn.actionName(action)));
            failures += result[0];
            if (result[1] != 0 && action < BrogueNative.ACTION_WAIT) {
                moves++;
                lastMove = action;
            }
        }
        if (currentPlayer().gameEnded()) {
            afterGameOver(screenshotBase, steps.length);
            gameOvers++;
            lastMove = -1;
        }
        if (lastMove >= 0) {
            final BroguePlayer player = currentPlayer();
            final int[] d = BrogueNative.MOVE_STEP[lastMove];
            onRenderThread(new Callable<Void>() {
                @Override
                public Void call() {
                    player.rot = (float) Math.atan2(d[0], d[1]); // forward is (sin rot, cos rot)
                    player.yrot = 0f;
                    return null;
                }
            });
        }
        log("walk end: " + stateLine());
        log((failures == 0 ? "WALK PASSED: " : "WALK FAILED: ") + steps.length + " actions, " + moves
                + " moved the player, " + failures + " step(s) out of sync with Brogue"
                + (gameOvers > 0 ? ", " + gameOvers + " game over(s)" : ""));
    }

    private static boolean isItemToken(String t) {
        String k = t.toLowerCase();
        return k.equals("inv") || k.startsWith("invshot") || k.startsWith("equip:") || k.startsWith("remove:")
                || k.startsWith("apply:") || k.startsWith("drop:") || k.startsWith("throw:") || k.startsWith("zap:")
                || k.startsWith("aimthrow:") || k.startsWith("aimzap:") || k.equals("fire") || k.startsWith("choose:");
    }

    /** Logs Brogue's inventory as the player sees it. */
    private static void logInventory() throws Exception {
        String text = onRenderThread(new Callable<String>() {
            @Override
            public String call() {
                BrogueSnapshot s = ((BrogueLevel) Game.instance.level).snapshot();
                StringBuilder b = new StringBuilder();
                for (int i : s.carriedItems()) {
                    b.append("\n    ").append((char) s.item(i, BrogueNative.IT_LETTER)).append(") ").append(s.itemName(i))
                            .append(s.item(i, BrogueNative.IT_EQUIPPED) != 0 ? " (in use)" : "")
                            .append(" [actions 0x").append(Long.toHexString(s.item(i, BrogueNative.IT_ACTIONS))).append("]");
                }
                return b.toString();
            }
        });
        log("inventory:" + text);
    }

    /**
     * Item tokens, each through the same {@link BroguePlayer}/{@link BrogueInventoryOverlay}
     * paths the window and keys use. Returns 1 if the step ended out of sync.
     */
    private static int runItemToken(final BroguePlayer player, String token, String screenshotBase, int stepIndex) throws Exception {
        String k = token.toLowerCase();
        if (k.equals("inv")) {
            logInventory();
            return 0;
        }
        if (k.startsWith("invshot")) {
            final char letter = k.startsWith("invshot:") ? k.charAt(8) : 0;
            final boolean alreadyOpen = onRenderThread(new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return OverlayManager.instance.current() instanceof BrogueInventoryOverlay;
                }
            });
            if (!alreadyOpen) {
                pressKey(com.badlogic.gdx.Input.Keys.I); // the real I key: BroguePlayer opens the Brogue inventory
            }
            waitUntil("the inventory to open", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return OverlayManager.instance.current() instanceof BrogueInventoryOverlay;
                }
            });
            Thread.sleep(400L);
            if (letter != 0) {
                onRenderThread(new Callable<Void>() {
                    @Override
                    public Void call() {
                        ((BrogueInventoryOverlay) OverlayManager.instance.current()).pickLetter(letter);
                        return null;
                    }
                });
            }
            Thread.sleep(500L);
            if (screenshotBase != null) {
                final String file = screenshotBase.replaceAll("(?i)\\.png$", "") + "-inv" + stepIndex + ".png";
                onRenderThread(new Callable<Void>() {
                    @Override
                    public Void call() {
                        saveFrontBuffer(file);
                        return null;
                    }
                });
                log("inventory shot: " + file);
            }
            if (!alreadyOpen) { // leave a window Brogue opened (e.g. a choice) for the next token
                onRenderThread(new Callable<Void>() {
                    @Override
                    public Void call() {
                        OverlayManager.instance.remove(OverlayManager.instance.current());
                        return null;
                    }
                });
            }
            return 0;
        }
        if (k.equals("fire")) {
            pressKey(com.badlogic.gdx.Input.Keys.E); // the real E key while aiming
            return settleAndCheck(player, "fire");
        }
        final String verb = k.substring(0, k.indexOf(':'));
        String arg = k.substring(k.indexOf(':') + 1);
        final char letter = arg.charAt(0);
        final String target = arg.contains("@") ? arg.substring(arg.indexOf('@') + 1) : null;
        String outcome = onRenderThread(new Callable<String>() {
            @Override
            public String call() {
                BrogueLevel level = (BrogueLevel) Game.instance.level;
                BrogueSnapshot s = level.snapshot();
                int index = s.carriedByLetter(letter);
                if (index < 0) {
                    return "no item " + letter;
                }
                long id = s.item(index, BrogueNative.IT_ID);
                String name = s.itemName(index);
                if (verb.equals("choose")) {
                    player.answerChoice(id);
                    return "chose " + name;
                }
                if (verb.equals("aimthrow")) {
                    player.requestItemCommand(BrogueNative.COMMAND_THROW, id, name);
                    return "aiming " + name;
                }
                if (verb.equals("aimzap")) {
                    player.requestItemCommand(s.item(index, BrogueNative.IT_CATEGORY) == BrogueNative.STAFF
                            ? BrogueNative.COMMAND_USE_STAFF : BrogueNative.COMMAND_USE_WAND, id, name);
                    return "aiming " + name;
                }
                int type;
                if (verb.equals("equip")) {
                    type = BrogueNative.COMMAND_EQUIP;
                } else if (verb.equals("remove")) {
                    type = BrogueNative.COMMAND_UNEQUIP;
                } else if (verb.equals("apply")) {
                    type = BrogueNative.COMMAND_APPLY;
                } else if (verb.equals("drop")) {
                    type = BrogueNative.COMMAND_DROP;
                } else if (verb.equals("throw")) {
                    type = BrogueNative.COMMAND_THROW;
                } else {
                    type = s.item(index, BrogueNative.IT_CATEGORY) == BrogueNative.STAFF
                            ? BrogueNative.COMMAND_USE_STAFF : BrogueNative.COMMAND_USE_WAND;
                }
                int tx = 0, ty = 0;
                if (target != null) {
                    if (target.equals("nearest")) {
                        int[] cell = nearestCreatureCell(s);
                        if (cell == null) {
                            return "no creature in view to target";
                        }
                        tx = cell[0];
                        ty = cell[1];
                    } else {
                        String[] xy = target.split(";");
                        tx = Integer.parseInt(xy[0].trim());
                        ty = Integer.parseInt(xy[1].trim());
                    }
                }
                player.requestItemCommand(type, id, tx, ty);
                return BrogueTurn.actionName(BrogueTurn.ITEM_COMMAND + type) + " " + name
                        + (target != null ? " at (" + tx + "," + ty + ")" : "");
            }
        });
        log("item: " + token + " -> " + outcome);
        if (outcome.startsWith("no ")) {
            return 1;
        }
        if (verb.startsWith("aim")) {
            Thread.sleep(300L);
            return 0;
        }
        return settleAndCheck(player, token);
    }

    private static int[] nearestCreatureCell(BrogueSnapshot s) {
        int best = -1, bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < s.creatureCount; i++) {
            if (s.creature(i, BrogueNative.CR_ID) == BrogueNative.PLAYER_ENTITY_ID || s.creature(i, BrogueNative.CR_ALIVE) == 0
                    || s.creature(i, BrogueNative.CR_ALLY) != 0
                    || s.creature(i, BrogueNative.CR_VISIBILITY) != BrogueNative.VISIBILITY_DIRECT) {
                continue;
            }
            int d = Math.max(Math.abs((int) s.creature(i, BrogueNative.CR_X) - s.playerX()),
                    Math.abs((int) s.creature(i, BrogueNative.CR_Y) - s.playerY()));
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best < 0 ? null : new int[] {(int) s.creature(best, BrogueNative.CR_X), (int) s.creature(best, BrogueNative.CR_Y)};
    }

    /** Presses and releases a key through Delver's GameInput (as the keyboard would). */
    private static void pressKey(final int key) throws Exception {
        onRenderThread(new Callable<Void>() {
            @Override
            public Void call() {
                Game.instance.input.keyDown(key);
                return null;
            }
        });
        Thread.sleep(120L);
        onRenderThread(new Callable<Void>() {
            @Override
            public Void call() {
                Game.instance.input.keyUp(key);
                return null;
            }
        });
    }

    private static int settleAndCheck(final BroguePlayer player, String label) throws Exception {
        Thread.sleep(100L);
        waitUntil(label + " to finish", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                return player.isIdle() || player.isPaused();
            }
        });
        if (player.isPaused()) {
            log(label + ": Brogue is waiting for an answer");
            return 0;
        }
        return syncCheck(player, label) != null ? 1 : 0;
    }

    /**
     * Sends one action through {@link BroguePlayer} (the movement keys' path), waits for every
     * glide, and checks sync. Returns {1 if out of sync else 0, 1 if the player moved or changed depth}.
     */
    private static int[] walkStep(final BroguePlayer player, final int action, String label) throws Exception {
        onRenderThread(new Callable<Void>() {
            @Override
            public Void call() {
                player.queueAction(action);
                return null;
            }
        });
        waitUntil(label + " to finish", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                return player.isIdle();
            }
        });
        if (player.gameEnded()) {
            log(label + ": Brogue's game is over");
            return new int[] {0, 0};
        }
        int failed = syncCheck(player, label) != null ? 1 : 0;
        BrogueTurn turn = player.lastTurn();
        boolean moved = turn != null && (turn.get(BrogueNative.T_AFTER_X) != turn.get(BrogueNative.T_BEFORE_X)
                || turn.get(BrogueNative.T_AFTER_Y) != turn.get(BrogueNative.T_BEFORE_Y));
        return new int[] {failed, moved ? 1 : 0};
    }

    /**
     * Presses real keys through Delver's {@code GameInput} (the path a player's keyboard takes):
     * each key is held until {@link BroguePlayer} sends one Brogue action, then released.
     * {@code face:N} (E, S, W, NE …) turns the view first, as the mouse would. With
     * {@code expect} ("x,y") the walk must end on that Brogue cell.
     */
    private static void runKeys(String spec, String expect) throws Exception {
        final BroguePlayer player = onRenderThread(new Callable<BroguePlayer>() {
            @Override
            public BroguePlayer call() {
                return (BroguePlayer) Game.instance.player;
            }
        });
        int failures = 0, presses = 0;
        for (String token : spec.split(",")) {
            token = token.trim();
            if (token.toLowerCase().startsWith("face:")) {
                final int[] d = BrogueNative.MOVE_STEP[parseAction(token.substring(5))];
                onRenderThread(new Callable<Void>() {
                    @Override
                    public Void call() {
                        player.rot = (float) Math.atan2(d[0], d[1]); // forward is (sin rot, cos rot)
                        return null;
                    }
                });
                log("keys: " + token);
                continue;
            }
            // "W" taps W (one action); "W*3" holds W until three actions have been sent (key repeat).
            final int times = token.contains("*") ? Integer.parseInt(token.substring(token.indexOf('*') + 1)) : 1;
            final String keyName = token.contains("*") ? token.substring(0, token.indexOf('*')) : token;
            final int key = com.badlogic.gdx.Input.Keys.valueOf(keyName.toUpperCase());
            if (key < 0) {
                throw new IllegalArgumentException("unknown key '" + keyName + "'");
            }
            final int before = player.actionsTaken();
            onRenderThread(new Callable<Void>() {
                @Override
                public Void call() {
                    Game.instance.input.keyDown(key);
                    return null;
                }
            });
            waitUntil("key " + token + " to send " + times + " Brogue action(s)", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return player.actionsTaken() >= before + times;
                }
            });
            onRenderThread(new Callable<Void>() {
                @Override
                public Void call() {
                    Game.instance.input.keyUp(key);
                    return null;
                }
            });
            waitUntil("the glide after key " + token, new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return player.isIdle();
                }
            });
            presses++;
            BrogueTurn turn = player.lastTurn();
            String label = "key " + token + " -> " + (turn == null ? "?" : BrogueTurn.actionName(turn.action));
            if (player.actionsTaken() != before + times) {
                log(label + "  <-- expected " + times + " action(s), the key sent " + (player.actionsTaken() - before));
                failures++;
            }
            if (syncCheck(player, label) != null) {
                failures++;
            }
        }
        if (expect != null) {
            String[] xy = expect.split(",");
            int ex = Integer.parseInt(xy[0].trim()), ey = Integer.parseInt(xy[1].trim());
            if (player.cellX() != ex || player.cellY() != ey) {
                log("keys ended on (" + player.cellX() + "," + player.cellY() + "), expected (" + ex + "," + ey + ")");
                failures++;
            }
        }
        log((failures == 0 ? "KEYS PASSED: " : "KEYS FAILED: ") + presses + " key presses, " + failures + " problem(s)");
    }

    /**
     * Once the camera has arrived: Delver's player tile must be Brogue's player cell, every door
     * must show Brogue's open/closed state, and HP must be Brogue's. Logs a line; returns the
     * problem or null.
     */
    private static String syncCheck(final BroguePlayer player, final String label) throws Exception {
        return onRenderThread(new Callable<String>() {
            @Override
            public String call() {
                BrogueLevel level = (BrogueLevel) Game.instance.level;
                BrogueSnapshot s = level.snapshot();
                int tileX = (int) Math.floor(player.x), tileY = (int) Math.floor(player.y);
                int[] doors = level.doorCheck();
                StringBuilder shown = new StringBuilder();
                int[] proxies = level.presentationCheck(shown);
                BrogueTurn turn = player.lastTurn();
                String line = label + ": depth " + s.depth() + ", Brogue (" + s.playerX() + "," + s.playerY() + "), Delver tile (" + tileX + ","
                        + tileY + "), HP " + player.hp + "/" + player.maxHp + ", doors " + doors[1] + "/" + doors[0]
                        + " open, " + proxies[0] + " creature(s) shown" + (shown.length() > 0 ? " [" + shown + "]" : "")
                        + ", " + proxies[2] + " floor item(s)"
                        + effectsText(level)
                        + (turn == null || turn.text().isEmpty() ? "" : ", \"" + turn.text().replace('\n', ' ') + "\"");
                // The view's height above the floor it stands on, by Delver's own rule (the highest floor
                // under its footprint, so on a slope it stands on the high side); 0 when standing.
                float viewOff = player.z - (level.maxFloorHeight(player.x, player.y, player.z, player.collision.x) + 0.5f);
                if (Math.abs(viewOff) > 0.02f) {
                    line += String.format(", view %+.2f off the floor", viewOff);
                }
                String problem = null;
                BrogueSnapshot live = BrogueSnapshot.capture(); // Brogue right now, not the level's copy
                if (live.depth() != level.builtDepth()) {
                    problem = "Delver shows depth " + level.builtDepth() + ", Brogue is on depth " + live.depth();
                } else if (tileX != s.playerX() || tileY != s.playerY()) {
                    problem = "player tile differs from Brogue";
                } else if (doors[2] != 0) {
                    problem = doors[2] + " door(s) differ from Brogue";
                } else if (player.hp != s.header(BrogueNative.H_HP)) {
                    problem = "HP differs from Brogue";
                } else if (proxies[1] != 0) {
                    problem = proxies[1] + " creature proxy problem(s)";
                } else if (proxies[3] != 0) {
                    problem = proxies[3] + " floor item proxy problem(s)";
                } else if (level.terrainMismatches(s) != 0) {
                    problem = level.terrainMismatches(s) + " cell(s) built differently from Brogue's terrain";
                } else if (Math.abs(viewOff) > 0.3f) {
                    problem = "the view is stuck " + (viewOff > 0 ? "above" : "below") + " the floor";
                }
                log(line + (problem == null ? "" : "  <-- " + problem));
                return problem;
            }
        });
    }

    /** ", terrain +N (M so far), fire F, gas G" when anything happened. */
    private static String effectsText(BrogueLevel level) {
        int[] fx = level.effectsReport();
        if (fx[0] == 0 && fx[2] == 0 && fx[3] == 0) {
            return "";
        }
        return ", terrain +" + fx[1] + " (" + fx[0] + " so far), fire " + fx[2] + ", gas " + fx[3];
    }

    private static int parseAction(String name) {
        if ("hunt".equalsIgnoreCase(name)) {
            return HUNT;
        }
        if ("shot".equalsIgnoreCase(name)) {
            return SHOT;
        }
        if ("yes".equalsIgnoreCase(name)) {
            return YES;
        }
        if ("down".equalsIgnoreCase(name) || "up".equalsIgnoreCase(name) || "fetch".equalsIgnoreCase(name)
                || name.toLowerCase().startsWith("goto:")) {
            return ROUTE;
        }
        if (name.toLowerCase().startsWith("face:")) {
            return FACE;
        }
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW", "WAIT", "SEARCH"};
        for (int i = 0; i < names.length; i++) {
            if (names[i].equalsIgnoreCase(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException("unknown walk action '" + name + "' (use N, NE … NW, wait, search)");
    }

    /** Reads the last presented frame: runnables run between frames, after the buffer swap. */
    private static void saveFrontBuffer(String file) {
        int w = Gdx.graphics.getBackBufferWidth(), h = Gdx.graphics.getBackBufferHeight();
        GL11.glReadBuffer(GL11.GL_FRONT);
        byte[] pixels;
        try {
            pixels = ScreenUtils.getFrameBufferPixels(0, 0, w, h, true);
        } finally {
            GL11.glReadBuffer(GL11.GL_BACK);
        }
        for (int i = 3; i < pixels.length; i += 4) {
            pixels[i] = (byte) 255; // the frame's alpha channel is not meaningful
        }
        Pixmap pixmap = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        try {
            BufferUtils.copy(pixels, 0, pixmap.getPixels(), pixels.length);
            PixmapIO.writePNG(Gdx.files.absolute(file), pixmap);
        } finally {
            pixmap.dispose();
        }
    }

    /** Waits for the main menu, dismissing the splash screen (which waits for a key) on the way. */
    private static void waitForMainMenu() throws Exception {
        waitUntil("Delver's main menu", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                if (GameApplication.instance == null) {
                    return Boolean.FALSE;
                }
                final Screen screen = GameApplication.instance.getScreen();
                if (screen instanceof SplashScreen) {
                    Gdx.app.postRunnable(new Runnable() {
                        @Override
                        public void run() {
                            ((SplashScreen) screen).goToNextScreen();
                        }
                    });
                }
                return screen instanceof MainMenuScreen;
            }
        });
        Thread.sleep(1000L);
    }

    private static void waitUntil(String what, Callable<Boolean> condition) throws Exception {
        long deadline = System.currentTimeMillis() + STARTUP_TIMEOUT_MS;
        while (true) {
            Boolean ready = Gdx.app == null ? Boolean.FALSE : condition.call();
            if (ready != null && ready.booleanValue()) {
                return;
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("timed out waiting for " + what);
            }
            Thread.sleep(20L);
        }
    }

    /** Runs on Delver's render thread and waits for the result. */
    private static <T> T onRenderThread(final Callable<T> task) throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final Object[] result = new Object[1];
        final Throwable[] failure = new Throwable[1];
        Gdx.app.postRunnable(new Runnable() {
            @Override
            public void run() {
                try {
                    result[0] = task.call();
                } catch (Throwable t) {
                    failure[0] = t;
                } finally {
                    done.countDown();
                }
            }
        });
        if (!done.await(60L, TimeUnit.SECONDS)) {
            throw new IllegalStateException("render thread did not run the task");
        }
        if (failure[0] != null) {
            throw new IllegalStateException("render-thread task failed: " + failure[0], failure[0]);
        }
        @SuppressWarnings("unchecked")
        T value = (T) result[0];
        return value;
    }

    /** Runs a host task off the render thread; a failure is logged and ends the process. */
    private static void background(String name, final Callable<Void> task) {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    task.call();
                } catch (Throwable t) {
                    log("FAILED: " + t);
                    t.printStackTrace();
                    System.out.flush();
                    Runtime.getRuntime().halt(2);
                }
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
    }

    static void log(String message) {
        System.out.println("[brogue-host] " + message);
        System.out.flush();
    }

    /** True in the test modes (--autostart, --walk, --keys, --screenshot, --probe, --trace). */
    static boolean testing() {
        return testing;
    }

    /** Logs only with --trace or --walk. */
    static void trace(String message) {
        if (tracing) {
            log(message);
        }
    }

    /** Test only (the walk's "flightpic"): a screenshot the next shot takes halfway through its flight. */
    private static volatile String flightPicture;

    /** Called by each shot in flight; takes the armed screenshot once one is halfway there. */
    static void shotInFlight(BrogueShot shot, float progress) {
        final String file = flightPicture;
        if (file == null || progress < 0.5f) {
            return;
        }
        flightPicture = null;
        final String what = shot.kind() + " at " + shot.position();
        Gdx.app.postRunnable(new Runnable() { // runs after this frame is shown
            @Override
            public void run() {
                saveFrontBuffer(file);
                log("flight picture (" + what + "): " + file);
            }
        });
    }
}
