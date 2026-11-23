package doomdelver.brogue;

/** The outcome of one Brogue action, copied out of the bridge. */
public final class BrogueTurn {
    public final int action;
    public final int result;
    private final int[] turn;
    public final String[] messages;
    /** A question Brogue asked (the bridge answers no for now), or null. */
    public final String prompt;
    private final long[] events;
    public final int eventCount;
    /** Each bolt event's name ("lightning"); null for other events. */
    private final String[] eventTexts;

    private BrogueTurn(int action, int result, int[] turn, String[] messages, String prompt, long[] events, int eventCount) {
        this.action = action;
        this.result = result;
        this.turn = turn;
        this.messages = messages;
        this.prompt = prompt;
        this.events = events;
        this.eventCount = eventCount;
        this.eventTexts = new String[eventCount];
        for (int i = 0; i < eventCount; i++) {
            if (event(i, BrogueNative.EV_TYPE) == BrogueNative.EVENT_BOLT) {
                eventTexts[i] = BrogueNative.turnEventText(i);
            }
        }
    }

    /** One of the {@code BrogueNative.EV_*} values for event {@code index}. */
    public long event(int index, int field) {
        return events[index * BrogueNative.EVENT_STRIDE + field];
    }

    /** A bolt event's name ("lightning", "spark", "arrow"), or null. */
    public String eventText(int index) {
        return eventTexts[index];
    }

    /** Takes the action in Brogue. Call on the thread that drives Brogue (Delver's render thread). */
    public static BrogueTurn perform(int action) {
        return perform(action, 0);
    }

    /** Takes the action, answering yes to {@code confirmed} of Brogue's questions about it. */
    public static BrogueTurn perform(int action, int confirmed) {
        return read(action, BrogueNative.performAction(action, confirmed));
    }

    /** Answers the question Brogue paused {@code action} on ({@code BrogueNative.ANSWER_*}) and finishes it. */
    public static BrogueTurn respond(int action, int answer) {
        return read(action, BrogueNative.respond(answer));
    }

    /** Pseudo action number for item commands, so logs can name them: ITEM_COMMAND + command type. */
    public static final int ITEM_COMMAND = 1000;

    /** An item command ({@code BrogueNative.COMMAND_*}) on a carried item, with a target for throws and zaps. */
    public static BrogueTurn command(int type, long itemId, int targetX, int targetY, int confirmed) {
        return read(ITEM_COMMAND + type, BrogueNative.performCommand(type, itemId, targetX, targetY, confirmed));
    }

    /** Answers an item-choice question with one of its items. */
    public static BrogueTurn chooseItem(int action, long itemId) {
        return read(action, BrogueNative.respondItem(itemId));
    }

    /** True if Brogue paused inside this action on a question that needs an answer. */
    public boolean awaitingAnswer() {
        return result == BrogueNative.RESULT_INTERACTION_REQUIRED;
    }

    private static BrogueTurn read(int action, int result) {
        int[] turn = new int[BrogueNative.TURN_SIZE];
        if (BrogueNative.copyTurn(turn) != BrogueNative.OK) {
            turn = new int[BrogueNative.TURN_SIZE];
        }
        String[] messages = BrogueNative.turnMessages();
        long[] events = new long[BrogueNative.MAX_EVENTS * BrogueNative.EVENT_STRIDE];
        int eventCount = Math.max(0, BrogueNative.copyTurnEvents(events));
        return new BrogueTurn(action, result, turn, messages == null ? new String[0] : messages,
                BrogueNative.turnPrompt(), events, eventCount);
    }

    public int get(int field) {
        return turn[field];
    }

    public boolean ok() {
        return result == BrogueNative.OK;
    }

    public boolean consumedTurn() {
        return turn[BrogueNative.T_CONSUMED_TURN] != 0;
    }

    /** True if the player fell (chasm, hole, trap door) rather than took stairs. */
    public boolean fell() {
        for (int i = 0; i < eventCount; i++) {
            if (event(i, BrogueNative.EV_TYPE) == BrogueNative.EVENT_LEVEL_CHANGE_REQUESTED
                    && (event(i, BrogueNative.EV_FLAGS) & BrogueNative.EVENT_FLAG_LEVEL_FALL) != 0) {
                return true;
            }
        }
        return false;
    }

    /** Messages and any prompt, one per line, for Delver's HUD. */
    public String text() {
        return BrogueText.clean(rawText());
    }

    private String rawText() {
        StringBuilder out = new StringBuilder();
        for (String m : messages) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(m);
        }
        if (prompt != null) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(prompt);
        }
        return out.toString();
    }

    @Override
    public String toString() {
        return actionName(action) + ": " + BrogueNative.resultName(result)
                + (consumedTurn() ? ", turn taken" : ", no turn")
                + ", player (" + turn[BrogueNative.T_BEFORE_X] + "," + turn[BrogueNative.T_BEFORE_Y] + ") -> ("
                + turn[BrogueNative.T_AFTER_X] + "," + turn[BrogueNative.T_AFTER_Y] + "), HP "
                + turn[BrogueNative.T_HP] + "/" + turn[BrogueNative.T_MAX_HP] + ", depth " + turn[BrogueNative.T_DEPTH]
                + (text().isEmpty() ? "" : ", \"" + text().replace('\n', ' ') + "\"");
    }

    public static String actionName(int action) {
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW", "wait", "search"};
        String[] commands = {"?", "equip", "remove", "throw", "drop", "apply", "zap staff", "zap wand"};
        if (action >= 0 && action < names.length) {
            return names[action];
        }
        if (action > ITEM_COMMAND && action - ITEM_COMMAND < commands.length) {
            return commands[action - ITEM_COMMAND];
        }
        return "action " + action;
    }
}
