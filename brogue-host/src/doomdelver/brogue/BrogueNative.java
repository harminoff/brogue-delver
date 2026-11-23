package doomdelver.brogue;

/**
 * JNI binding to Project Broom's brogue-bridge.dll. Brogue CE decides what happens;
 * Delver only presents the copied result. Layouts mirror brogue-host/native/brogue_jni.c.
 */
public final class BrogueNative {
    /** {@code BrogueBridgeAction} values from BrogueBridge.h: eight moves (N, NE, E … NW), wait, search. */
    public static final int ACTION_MOVE_N = 0, ACTION_MOVE_NE = 1, ACTION_MOVE_E = 2, ACTION_MOVE_SE = 3,
            ACTION_MOVE_S = 4, ACTION_MOVE_SW = 5, ACTION_MOVE_W = 6, ACTION_MOVE_NW = 7;
    public static final int ACTION_WAIT = 8;
    public static final int ACTION_SEARCH = 9;
    /** Grid step for each move action (Brogue's y grows south, like Delver's tile y). */
    public static final int[][] MOVE_STEP = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};

    /** {@link #copyTurn} layout. */
    public static final int TURN_SIZE = 13;
    public static final int T_SUCCESS = 0, T_ACCEPTED = 1, T_CONSUMED_TURN = 2, T_EVENTS = 3, T_BEFORE_X = 4,
            T_BEFORE_Y = 5, T_AFTER_X = 6, T_AFTER_Y = 7, T_HP = 8, T_MAX_HP = 9, T_DEPTH = 10,
            T_LEVEL_CHANGES = 11, T_ERROR = 12;

    /** {@code BROGUE_BRIDGE_OK}. */
    public static final int OK = 0;
    /** {@code BROGUE_BRIDGE_INTERACTION_REQUIRED}: Brogue paused inside the command on a question. */
    public static final int RESULT_INTERACTION_REQUIRED = 14;
    /** {@code BrogueBridgeInteractionKind} values. */
    public static final int INTERACTION_NONE = 0, INTERACTION_CONFIRM = 1, INTERACTION_ITEM_CHOICE = 2,
            INTERACTION_TEXT = 3, INTERACTION_TARGET_LOCATION = 4;
    /** {@code BrogueBridgeInteractionAnswerKind} values. */
    public static final int ANSWER_YES = 0, ANSWER_NO = 1, ANSWER_CANCEL = 5;

    /** {@link #copyHeader} layout. */
    public static final int HEADER_SIZE = 12;
    public static final int H_WIDTH = 0, H_HEIGHT = 1, H_DEPTH = 2, H_PLAYER_X = 3, H_PLAYER_Y = 4,
            H_UP_X = 5, H_UP_Y = 6, H_DOWN_X = 7, H_DOWN_Y = 8, H_HP = 9, H_MAX_HP = 10, H_TURN = 11;

    /** {@link #copyCells} layout: ints per cell, then the meaning of each. */
    public static final int CELL_STRIDE = 10;
    public static final int C_DUNGEON = 0, C_LIQUID = 1, C_GAS = 2, C_SURFACE = 3, C_BITS = 4,
            C_TERRAIN_FLAGS = 5, C_FOREGROUND = 6, C_MACHINE_FEATURE = 7, C_GAS_VOLUME = 8, C_GAS_COLOR = 9;

    /** Semantic bits in {@link #C_BITS}. */
    public static final int SOLID = 1, WALKABLE = 1 << 1, BLOCKS_VISION = 1 << 2, DOOR = 1 << 3,
            SECRET = 1 << 4, LIQUID = 1 << 5, DEEP_WATER = 1 << 6, MUD = 1 << 7, LAVA = 1 << 8,
            FIRE = 1 << 9, GAS = 1 << 10, CHASM = 1 << 11, BRIDGE = 1 << 12, STAIRS_UP = 1 << 13,
            STAIRS_DOWN = 1 << 14, DISCOVERED = 1 << 15, VISIBLE = 1 << 16, MAGIC_MAPPED = 1 << 17;

    /** Brogue's {@code T_AUTO_DESCENT} terrain flag: the cell drops you to the next depth. */
    public static final int T_AUTO_DESCENT = 1 << 7;

    /** Bridges and capacities from BrogueBridge.h. */
    public static final int MAX_CREATURES = 1024, MAX_ITEMS = 1024, MAX_EVENTS = 256;
    /** The player's entity id in events. */
    public static final long PLAYER_ENTITY_ID = 1L;

    /** {@link #copyCreatures} layout. */
    public static final int CREATURE_STRIDE = 12;
    public static final int CR_ID = 0, CR_KIND = 1, CR_PRESENTATION_KIND = 2, CR_X = 3, CR_Y = 4, CR_HP = 5,
            CR_MAX_HP = 6, CR_VISIBILITY = 7, CR_ALLY = 8, CR_LARGE = 9, CR_ALIVE = 10, CR_STATUS = 11;
    public static final int VISIBILITY_HIDDEN = 0, VISIBILITY_SENSED = 1, VISIBILITY_DIRECT = 2;

    /** {@link #copyItems} layout. */
    public static final int ITEM_STRIDE = 14;
    public static final int IT_ID = 0, IT_CATEGORY = 1, IT_KIND = 2, IT_X = 3, IT_Y = 4, IT_QUANTITY = 5,
            IT_CARRIED = 6, IT_VISIBLE = 7, IT_POTION_COLOR = 8, IT_KIND_KNOWN = 9, IT_EQUIPPED = 10, IT_LETTER = 11,
            IT_ACTIONS = 12, IT_SLOT = 13;
    /** Bits of {@link #IT_ACTIONS}: what Brogue allows for the item now. */
    public static final int CAN_EQUIP = 1, CAN_UNEQUIP = 1 << 1, CAN_DROP = 1 << 2, CAN_THROW = 1 << 3,
            CAN_APPLY = 1 << 4, CAN_ZAP_STAFF = 1 << 5, CAN_ZAP_WAND = 1 << 6;
    /** {@code BrogueBridgeCommandType} values for {@link #performCommand}. */
    public static final int COMMAND_EQUIP = 1, COMMAND_UNEQUIP = 2, COMMAND_THROW = 3, COMMAND_DROP = 4,
            COMMAND_APPLY = 5, COMMAND_USE_STAFF = 6, COMMAND_USE_WAND = 7;
    public static final int MAX_ITEM_CHOICES = 64;
    /** Brogue's item category bits. */
    public static final int FOOD = 1, WEAPON = 1 << 1, ARMOR = 1 << 2, POTION = 1 << 3, SCROLL = 1 << 4,
            STAFF = 1 << 5, WAND = 1 << 6, RING = 1 << 7, CHARM = 1 << 8, GOLD = 1 << 9, AMULET = 1 << 10,
            GEM = 1 << 11, KEY = 1 << 12;

    /** {@link #copyTurnEvents} layout and the event types used here. */
    public static final int EVENT_STRIDE = 20;
    public static final int EV_TYPE = 0, EV_ENTITY = 1, EV_SOURCE = 2, EV_TARGET = 3, EV_AMOUNT = 4, EV_FLAGS = 5,
            EV_X = 6, EV_Y = 7, EV_TO_X = 8, EV_TO_Y = 9, EV_FROM_X = 10, EV_FROM_Y = 11, EV_ITEM = 12,
            EV_ITEM_CATEGORY = 13, EV_ITEM_KIND = 14;
    /** {@link #EVENT_BOLT} fields: bounce corners (4 × 16 bits, x | y << 8), back and fore colour (0xRRGGBB, bit 24 set when present), Brogue's BF_* flags, magnitude. */
    public static final int EV_BOLT_CORNERS = 15, EV_BOLT_BACK_COLOR = 16, EV_BOLT_FORE_COLOR = 17, EV_BOLT_FLAGS = 18,
            EV_BOLT_MAGNITUDE = 19;
    public static final int EVENT_CREATURE_MOVED = 4, EVENT_LEVEL_CHANGE_REQUESTED = 11, EVENT_ATTACK_ATTEMPTED = 12,
            EVENT_ENTITY_DAMAGED = 13,
            EVENT_ENTITY_DIED = 14, EVENT_PROJECTILE_MOVED = 17, EVENT_PROJECTILE_IMPACT = 18, EVENT_ITEM_LANDED = 19,
            EVENT_BOLT = 21;
    public static final long EVENT_FLAG_ADMINISTRATIVE = 1L << 2, EVENT_FLAG_LEVEL_FALL = 1L << 9, EVENT_FLAG_SEEN = 1L << 10;
    /** Brogue's bolt effects ({@code BE_*}) in a {@link #EVENT_BOLT}'s {@link #EV_ITEM_CATEGORY}. */
    public static final int BE_NONE = 0, BE_ATTACK = 1, BE_TELEPORT = 2, BE_SLOW = 3, BE_POLYMORPH = 4, BE_NEGATION = 5,
            BE_DOMINATION = 6, BE_BECKONING = 7, BE_PLENTY = 8, BE_INVISIBILITY = 9, BE_EMPOWERMENT = 10, BE_DAMAGE = 11,
            BE_POISON = 12, BE_TUNNELING = 13, BE_BLINKING = 14, BE_ENTRANCEMENT = 15, BE_OBSTRUCTION = 16, BE_DISCORD = 17,
            BE_CONJURATION = 18, BE_HEALING = 19, BE_HASTE = 20, BE_SHIELDING = 21;
    /** Brogue's bolt flags ({@code BF_*}) in {@link #EV_BOLT_FLAGS}. */
    public static final long BF_PASSES_THRU_CREATURES = 1L, BF_FIERY = 1L << 4, BF_ELECTRIC = 1L << 9;

    /** {@code BrogueBridgePersistenceOperation} values for {@link #persist}. */
    public static final int PERSIST_CONFIGURE = 0, PERSIST_PROBE = 1, PERSIST_SAVE = 2, PERSIST_LOAD_BEGIN = 3,
            PERSIST_LOAD_STEP = 4, PERSIST_LOAD_FINISH = 5, PERSIST_LOAD_CANCEL = 6, PERSIST_STATUS = 7;
    /** {@code BrogueBridgeSessionPhase} values. */
    public static final int PHASE_IDLE = 0, PHASE_LIVE = 1, PHASE_LOADING = 2, PHASE_LOAD_READY = 3,
            PHASE_SUSPENDED = 4;
    /** {@link #persistInfo} layout. */
    public static final int PERSIST_INFO_SIZE = 8;
    public static final int P_PHASE = 0, P_SESSION = 1, P_REVISION = 2, P_SEED = 3, P_COMPLETED_TURNS = 4,
            P_TOTAL_TURNS = 5, P_MODE = 6, P_ERROR = 7;
    /** {@code BrogueBridgeGameOutcome} values. */
    public static final int OUTCOME_NONE = 0, OUTCOME_DEATH = 1, OUTCOME_QUIT = 2, OUTCOME_VICTORY = 3,
            OUTCOME_SUPER_VICTORY = 4;
    /** {@link #gameResult} layout. */
    public static final int GAME_RESULT_SIZE = 8;
    public static final int G_OUTCOME = 0, G_SCORE = 1, G_DEPTH = 2, G_DEEPEST = 3, G_TURN = 4, G_ENDED = 5,
            G_ALIVE = 6, G_STATE_HASH = 7;

    private BrogueNative() {
    }

    /** Loads the bridge first so the JNI library's dependency on it resolves by name. */
    public static void load() {
        System.loadLibrary("brogue-bridge");
        System.loadLibrary("brogue-jni");
    }

    public static native int apiVersion();

    public static native int initialize();

    public static native int startGame(long seed);

    /**
     * Takes one Brogue action (ACTION_*); its outcome is then readable with the turn methods.
     * {@code confirmed} answers yes to that many of Brogue's questions (0: the bridge says no and
     * the question comes back as {@link #turnPrompt}; 1: "yes, step into the chasm").
     */
    public static native int performAction(int action, int confirmed);

    /**
     * An item command ({@code COMMAND_*}) on a carried item, with a target cell for throws and
     * zaps; like {@link #performAction} its outcome becomes the last turn and it may pause on a question.
     */
    public static native int performCommand(int type, long itemId, int targetX, int targetY, int confirmed);

    /** Brogue's description of the item at this index of the last refresh, or null. */
    public static native String itemDetail(int index);

    /**
     * The items an item-choice question offers; returns the count, and {@code out[count]} is 1
     * if the question may be cancelled.
     */
    public static native int pendingChoices(long[] out);

    /** Answers an item-choice question with one of its items and finishes the command. */
    public static native int respondItem(long itemId);

    /** The kind of question Brogue is paused on ({@code INTERACTION_*}; 0 = none). */
    public static native int pendingInteraction();

    /** The text of the question Brogue is paused on, or null. */
    public static native String pendingInteractionPrompt();

    /** Answers the paused question ({@code ANSWER_*}); the finished command's outcome becomes the last turn. */
    public static native int respond(int answer);

    /** Fills {@code out} (length at least {@link #TURN_SIZE}) with the last action's outcome. */
    public static native int copyTurn(int[] out);

    /** Brogue's messages from the last action, in order. */
    public static native String[] turnMessages();

    /** A question Brogue asked during the last action (answered no for now), or null. */
    public static native String turnPrompt();

    /** Copies Brogue's current state into the native snapshot that the copy methods read. */
    public static native int refresh();

    /** Fills {@code out} (length at least {@link #HEADER_SIZE}) from the last {@link #refresh}. */
    public static native int copyHeader(int[] out);

    /** Fills {@code out} (width × height × {@link #CELL_STRIDE}) from the last {@link #refresh}. */
    public static native int copyCells(int[] out);

    /** Fills {@code out} with the last refresh's creatures ({@link #CREATURE_STRIDE} each); returns the count. */
    public static native int copyCreatures(long[] out);

    /** Fills {@code out} with the last refresh's items ({@link #ITEM_STRIDE} each); returns the count. */
    public static native int copyItems(long[] out);

    /** Brogue's knowledge-safe name for the item at this index of the last refresh, or null. */
    public static native String itemName(int index);

    /** Brogue's name for a monster kind, or null. */
    public static native String monsterName(int kind);

    /** Fills {@code out} with the last action's events ({@link #EVENT_STRIDE} each); returns the count. */
    public static native int copyTurnEvents(long[] out);

    /** The text of the last action's event {@code index} (a bolt's name), or null. */
    public static native String turnEventText(int index);

    /** {@link #sidebar} row kinds. */
    public static final int SIDEBAR_TITLE = 0, SIDEBAR_BAR = 1, SIDEBAR_TEXT = 2;

    /**
     * Brogue's sidebar rows for the player ({@link #PLAYER_ENTITY_ID}) or a creature the player
     * can see: "kind\tred\tgreen\tblue\tamount\tmaximum\ttext" each; null if it isn't shown.
     */
    public static native String[] sidebar(long entityId);

    /** {@link #inspectCell} kinds. */
    public static final int LOOK_UNEXPLORED = 0, LOOK_TERRAIN = 1, LOOK_PLAYER = 2, LOOK_CREATURE = 3, LOOK_ITEM = 4;

    /**
     * Brogue's look at a cell: {kind, title, summary, detail}. The summary is Brogue's one-line
     * description; the detail is the full text for a creature or item. Null on error.
     */
    public static native String[] inspectCell(int x, int y);

    /** Brogue's enum name for a tile type ({@code "WALL"}, {@code "TORCH_WALL"}…), or null. */
    public static native String tileTypeName(int id);

    /** One line: seed, depth, turn, player cell and HP, counts, stairs and the latest message. */
    public static native String describeState();

    public static native String resultName(int result);

    /**
     * One save/load step ({@code PERSIST_*}). The session and revision it must name are read
     * first. {@code consume}: LOAD_FINISH deletes the save it loaded. Returns the bridge result.
     */
    public static native int persist(int op, String path, boolean consume);

    /** The last {@link #persist} answer, {@link #PERSIST_INFO_SIZE} values ({@code P_*}). */
    public static native int persistInfo(long[] out);

    /** The last {@link #persist} answer's error text, "" if none. */
    public static native String persistError();

    /**
     * Brogue's light on every cell of the current level: red, green, blue per cell, row by row
     * (100 = fully lit), as Brogue's own renderer applies it. Returns the number of cells.
     */
    public static native int copyLight(short[] out);

    /** How the game stands at the last refresh, {@link #GAME_RESULT_SIZE} values ({@code G_*}). */
    public static native int gameResult(long[] out);

    /** Brogue's words for how the game ended at the last refresh: 0 = cause, 1 = summary. */
    public static native String gameResultText(int which);

    public static native void shutdown();
}
