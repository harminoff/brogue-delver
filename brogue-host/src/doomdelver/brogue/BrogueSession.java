package doomdelver.brogue;

import java.io.File;
import java.util.Random;

/**
 * The single Brogue game. Brogue's C state is global, so this is static too.
 *
 * <p>Each Delver save slot holds its own Brogue game, kept in Brogue's own format:
 * <ul>
 *   <li>{@value #SAVE_FILE}: the suspended game, written by Brogue when the player leaves
 *       (quit to the menu, or closing the window). Continuing loads it by replaying it, as
 *       Brogue CE does, and then deletes it, as Brogue CE does.</li>
 *   <li>{@value #WORKING_FILE}: Brogue's recording of the running game.</li>
 * </ul>
 * Delver deletes the whole slot folder when the run ends, so both go with it.
 */
public final class BrogueSession {
    public static final String SAVE_FILE = "brogue.broguesave";
    public static final String WORKING_FILE = "brogue-working.broguerec";
    /** LOAD_STEP replays 32 events per call; this bounds a broken load. */
    private static final int MAX_LOAD_STEPS = 10000000;

    private static boolean initialized;
    private static boolean running;
    private static boolean loadPending;
    private static long seed;
    private static String saveDir;
    private static Long nextSeed;
    private static final Random RANDOM = new Random();

    /** How the last game ended, kept after it is freed (for the game over screen). */
    private static String lastCause, lastSummary;
    private static long lastScore;
    private static int lastOutcome;

    private BrogueSession() {
    }

    /** Loads the bridge and initializes Brogue (no game yet). */
    public static synchronized void init() {
        if (!initialized) {
            BrogueNative.load();
            require(BrogueNative.initialize(), "initialize");
            initialized = true;
        }
    }

    /** The seed of the next new game (from --seed); without one, new games get a random seed. */
    public static synchronized void setNextSeed(long gameSeed) {
        nextSeed = gameSeed;
    }

    /**
     * Brings up the Brogue game for the Delver game in this save folder: continues the Brogue
     * save there if there is one, otherwise starts a new game. Whatever ran before is freed.
     * After a continue, call {@link #finishLoad} once Delver has built the level.
     *
     * @return true when a save was continued
     */
    public static synchronized boolean enter(String dir) {
        init();
        stop();
        saveDir = dir.endsWith("/") || dir.endsWith(File.separator) ? dir : dir + "/";
        new File(saveDir).mkdirs();
        File save = new File(saveDir + SAVE_FILE);
        configure();
        if (save.isFile()) {
            try {
                load(save);
                return true;
            } catch (RuntimeException e) {
                // Keep the file for inspection, out of the way of the next save, and play on.
                File aside = new File(saveDir + SAVE_FILE + ".unreadable-" + System.currentTimeMillis());
                Launcher.log("Could not continue " + save.getPath() + " (" + e.getMessage() + "); moved it to "
                        + aside.getName() + " and starting a new game");
                stop();
                if (!save.renameTo(aside)) {
                    Launcher.log("Could not move " + save.getPath());
                }
                configure();
            }
        }
        long gameSeed = nextSeed != null ? nextSeed.longValue() : randomSeed();
        nextSeed = null;
        require(BrogueNative.startGame(gameSeed), "start_game(" + gameSeed + ")");
        seed = gameSeed;
        running = true;
        Launcher.log("New Brogue game in " + saveDir + ": " + BrogueNative.describeState());
        return false;
    }

    /** Starts a game with no save folder or recording (the --probe self-test). */
    public static synchronized void startUnsaved(long gameSeed) {
        init();
        stop();
        require(BrogueNative.startGame(gameSeed), "start_game(" + gameSeed + ")");
        seed = gameSeed;
        running = true;
    }

    /** Brogue writes its recording of the next game in the save folder. */
    private static void configure() {
        requirePersist(BrogueNative.persist(BrogueNative.PERSIST_CONFIGURE, saveDir + WORKING_FILE, false), "configure");
    }

    /** Replays the save up to the point it was saved; the game resumes in {@link #finishLoad}. */
    private static void load(File save) {
        long started = System.currentTimeMillis();
        requirePersist(BrogueNative.persist(BrogueNative.PERSIST_LOAD_BEGIN, save.getPath(), false), "load " + save.getPath());
        running = true; // the bridge owns a (loading) game now; stop() frees it
        long[] info = new long[BrogueNative.PERSIST_INFO_SIZE];
        int steps = 0;
        while (true) {
            BrogueNative.persistInfo(info);
            if (info[BrogueNative.P_PHASE] == BrogueNative.PHASE_LOAD_READY) {
                break;
            }
            if (++steps > MAX_LOAD_STEPS) {
                throw new IllegalStateException("the save did not finish loading");
            }
            requirePersist(BrogueNative.persist(BrogueNative.PERSIST_LOAD_STEP, null, false), "load step");
        }
        seed = info[BrogueNative.P_SEED];
        loadPending = true;
        Launcher.log("Continuing Brogue game " + save.getPath() + ": seed " + seed + ", replayed "
                + info[BrogueNative.P_COMPLETED_TURNS] + " turns in " + steps + " steps, "
                + (System.currentTimeMillis() - started) + " ms");
    }

    /**
     * Ends a continue once Delver has built the level from the loaded game: Brogue goes back
     * to recording the game, and the save it was loaded from is used up (Brogue CE's rule).
     */
    public static synchronized void finishLoad() {
        if (!loadPending) {
            return;
        }
        loadPending = false;
        requirePersist(BrogueNative.persist(BrogueNative.PERSIST_LOAD_FINISH, null, true), "finish load");
        Launcher.log("Brogue game resumed: " + BrogueNative.describeState());
    }

    /**
     * Saves the running game into its Delver save folder ({@value #SAVE_FILE}) and frees it,
     * as Brogue's own save does. A question Brogue is waiting on is answered "no" first.
     *
     * @return false if there was nothing to save (no game, or it has ended)
     */
    public static synchronized boolean save() {
        if (!running || saveDir == null) {
            return false;
        }
        long[] info = new long[BrogueNative.PERSIST_INFO_SIZE];
        BrogueNative.persist(BrogueNative.PERSIST_STATUS, null, false);
        BrogueNative.persistInfo(info);
        if (info[BrogueNative.P_PHASE] != BrogueNative.PHASE_LIVE) {
            Launcher.log("Not saving: the Brogue game is not live (phase " + info[BrogueNative.P_PHASE] + ")");
            return false;
        }
        if (BrogueSnapshot.capture().gameEnded()) {
            return false;
        }
        int kind = BrogueNative.pendingInteraction();
        if (kind != 0) {
            int answer = kind == BrogueNative.INTERACTION_CONFIRM ? BrogueNative.ANSWER_NO : BrogueNative.ANSWER_CANCEL;
            Launcher.log("Brogue was waiting for an answer (" + kind + "); answering " + answer + " before saving");
            BrogueNative.respond(answer);
        }
        String path = saveDir + SAVE_FILE;
        requirePersist(BrogueNative.persist(BrogueNative.PERSIST_SAVE, path, false), "save " + path);
        BrogueNative.persistInfo(info);
        Launcher.log("Saved the Brogue game to " + path + " (" + new File(path).length() + " bytes, turn "
                + info[BrogueNative.P_COMPLETED_TURNS] + ")");
        stop();
        return true;
    }

    /** The run is over in Delver (death or victory): free the game; Delver deletes the slot. */
    public static synchronized void end() {
        stop();
    }

    /** Keeps how the game ended, for the game over screen after the game is freed. */
    static synchronized void recordEnd(BrogueSnapshot s) {
        lastOutcome = (int) s.result(BrogueNative.G_OUTCOME);
        lastScore = s.result(BrogueNative.G_SCORE);
        lastCause = s.endCause();
        lastSummary = s.endSummary();
    }

    public static synchronized String lastCause() {
        return lastCause;
    }

    public static synchronized String lastSummary() {
        return lastSummary;
    }

    public static synchronized long lastScore() {
        return lastScore;
    }

    public static synchronized int lastOutcome() {
        return lastOutcome;
    }

    private static void stop() {
        if (initialized) {
            BrogueNative.shutdown();
        }
        running = false;
        loadPending = false;
    }

    public static synchronized boolean isRunning() {
        return running;
    }

    public static synchronized long seed() {
        return seed;
    }

    /** Brogue CE seeds are positive; keep them short enough to read and type. */
    private static long randomSeed() {
        return 1L + (RANDOM.nextLong() & 0x7fffffffL);
    }

    static void require(int result, String call) {
        if (result != BrogueNative.OK) {
            throw new IllegalStateException("Brogue " + call + " returned " + BrogueNative.resultName(result));
        }
    }

    private static void requirePersist(int result, String call) {
        if (result != BrogueNative.OK) {
            throw new IllegalStateException("Brogue " + call + " returned " + BrogueNative.resultName(result) + ": "
                    + BrogueNative.persistError());
        }
    }
}
