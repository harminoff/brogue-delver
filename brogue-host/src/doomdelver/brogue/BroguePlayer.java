package doomdelver.brogue;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.interrupt.dungeoneer.GameApplication;
import com.interrupt.dungeoneer.GameInput;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.dungeoneer.overlays.OverlayManager;

/**
 * Delver's player, with Brogue deciding everything it does. Named by {@code "class"} in the
 * Brogue data folder's player.dat.
 *
 * <p>Controls: movement keys make one Brogue move in the direction you face (W/S/A/D, or two at
 * once for diagonals); Z rests and X searches; I opens Brogue's inventory
 * ({@link BrogueInventoryOverlay}); throwing or zapping aims along your view (E fires, Q
 * cancels); Y/N answer Brogue's yes/no questions. A press is one action; holding repeats after
 * {@link #repeatDelay}.
 *
 * <p>Brogue resolves every turn; the camera then glides to Brogue's new player cell, the level
 * syncs, and stairs and falls rebuild the level for Brogue's new depth. Delver's own walking is
 * off ({@link #getWalkSpeed} is 0); mouse look and the HUD are Delver's.
 */
public class BroguePlayer extends Player {
    /** Seconds the camera takes to glide one cell; also the fastest a held key repeats. */
    public float stepSeconds = 0.14f;

    /** A press takes one action; holding the key repeats it only after this many seconds. */
    public float repeatDelay = 0.3f;

    /** How fast the view follows the floor down (Delver units per 60 Hz frame). */
    static final float DESCEND_PER_FRAME = 0.1f;

    /** Not Brogue actions: "yes" (Y) and "no" (N) to the question Brogue just asked. */
    public static final int CONFIRM = 100, DECLINE = 101;

    private static final int KEY_INVENTORY = Input.Keys.I, KEY_FIRE = Input.Keys.E, KEY_CANCEL = Input.Keys.Q;

    private transient boolean placed;
    private transient int heldAction = -1;
    private transient float heldSeconds;
    private transient float sinceAction = 99f;
    private transient int bufferedAction = -1;
    private transient int cellX, cellY;
    private transient float fromX, fromY, toX, toY;
    private transient float glide = 1f;
    private transient volatile int queuedAction = -1;
    private transient volatile ItemRequest queuedItem;
    private transient volatile boolean idle = true;
    private transient BrogueTurn lastTurn;
    private transient volatile int actionsTaken;

    /** An action whose question the bridge answered no to without pausing, offered again with Y; or −1. */
    private transient int pendingConfirm = -1;
    /** What Brogue is paused on (INTERACTION_CONFIRM or INTERACTION_ITEM_CHOICE; 0 none) and inside which action. */
    private transient volatile int pausedKind;
    private transient int pausedAction = -1;
    private transient long[] pausedChoices;
    private transient String pausedQuestion;
    private transient boolean pausedCancelAllowed;
    /** The window asking the item-choice question, closed whenever the question is answered. */
    private transient BrogueInventoryOverlay choiceWindow;

    /** Aiming a throw or zap: the command and item, or −1 when not aiming. */
    private transient int aimCommand = -1;
    private transient long aimItem;
    private transient String aimName;
    private transient String aimShown;

    /** Brogue's game is over: no more turns; Delver's death (or win) takes over. */
    private transient volatile boolean gameEnded;

    /** Brogue's sidebar in the HUD, and the snapshot it last showed. */
    private transient BrogueSidebar sidebar;
    private transient BrogueSnapshot sidebarShows;
    /** The cell the look line describes, and the snapshot it was described from. */
    private transient int lookX = -1, lookY = -1;
    private transient BrogueSnapshot lookShows;
    private transient int lookFrame;
    private static final int KEY_LOOK = Input.Keys.L;

    /** An item command waiting for the next idle tick. */
    private static final class ItemRequest {
        final int type;
        final long itemId;
        final int targetX, targetY;

        ItemRequest(int type, long itemId, int targetX, int targetY) {
            this.type = type;
            this.itemId = itemId;
            this.targetX = targetX;
            this.targetY = targetY;
        }
    }

    public BroguePlayer() {
        super();
    }

    @Override
    public float getWalkSpeed() {
        return 0f; // Brogue moves the player
    }

    @Override
    public void tick(Level level, float delta, GameInput input) {
        BrogueLevel brogue = level instanceof BrogueLevel ? (BrogueLevel) level : null;
        int requested = -1;
        if (brogue != null && input != null && !isDead && !overlayOpen()) {
            requested = handleKeys(brogue, input);
        }
        super.tick(level, delta, input);
        if (brogue == null) {
            return;
        }
        if (!placed) {
            placeOnBrogueCell(brogue);
        }
        if (pausedKind == BrogueNative.INTERACTION_ITEM_CHOICE && !overlayOpen()) {
            // The choice window was closed (Esc) while Brogue still waits: cancel if Brogue
            // allows it, otherwise ask again, so Brogue never stays paused with no way to answer.
            if (pausedCancelAllowed) {
                cancelChoice();
            } else {
                showChoiceWindow(brogue);
            }
        }

        if (glide < 1f) {
            glide = Math.min(1f, glide + delta / 60f / stepSeconds); // delta is in 60 Hz frames
        }
        float t = glide * glide * (3f - 2f * glide);
        x = fromX + (toX - fromX) * t;
        y = fromY + (toY - fromY) * t;
        xa = 0f;
        ya = 0f;
        // Delver lifts the view up a step; follow the floor down as readily (Delver's gravity is too
        // slow for a glide down a ramp or off a terrace). Brogue's player never jumps or falls by
        // Delver's rules; a fall into a hole is Brogue's depth change.
        float ground = level.maxFloorHeight(x, y, z, collision.x) + 0.5f;
        if (!isDead && z > ground) {
            z = Math.max(ground, z - DESCEND_PER_FRAME * delta);
            za = 0f;
        }

        // Keyboard-style repeat: a fresh press acts once (buffered if it lands mid-glide); a held
        // key repeats only after repeatDelay, at most once per step, so a wall bump or a rest
        // can't fire every frame.
        float seconds = delta / 60f;
        sinceAction += seconds;
        boolean fresh = false;
        if (requested < 0) {
            heldAction = -1;
            heldSeconds = 0f;
        } else if (requested != heldAction) {
            heldAction = requested;
            heldSeconds = 0f;
            fresh = true;
        } else {
            heldSeconds += seconds;
        }
        if (fresh && glide < 1f) {
            bufferedAction = requested;
        }

        if (glide >= 1f && !isDead && !gameEnded && pausedKind != BrogueNative.INTERACTION_ITEM_CHOICE) {
            ItemRequest item = queuedItem;
            if (item != null && pausedKind == 0) {
                queuedItem = null;
                runItemCommand(brogue, item);
                sinceAction = 0f;
            } else {
                int action = -1;
                if (queuedAction >= 0) {
                    action = queuedAction;
                    queuedAction = -1;
                } else if (bufferedAction >= 0) {
                    action = bufferedAction;
                    bufferedAction = -1;
                } else if (fresh) {
                    action = requested;
                } else if (heldAction >= 0 && heldSeconds >= repeatDelay && sinceAction >= stepSeconds) {
                    action = heldAction;
                }
                if (action >= 0) {
                    takeTurn(brogue, action);
                    sinceAction = 0f;
                }
            }
        }
        idle = gameEnded || glide >= 1f && queuedAction < 0 && bufferedAction < 0 && queuedItem == null && brogue.isSettled();
        updateSidebar(brogue);
    }

    // --- Brogue's sidebar and look ---

    /**
     * Keeps the HUD's Brogue sidebar on Brogue's latest state (once the turn's shots have
     * landed, so it doesn't run ahead of what you see), and the look line on what the crosshair
     * is on.
     */
    private void updateSidebar(BrogueLevel brogue) {
        if (sidebar == null) {
            sidebar = BrogueSidebar.shared();
        }
        sidebar.attach();
        BrogueSnapshot s = brogue.snapshot();
        if (s == null || gameEnded) {
            return;
        }
        if (s != sidebarShows && brogue.isSettled()) {
            sidebarShows = s;
            sidebar.refresh(s);
        }
        if (++lookFrame % 4 != 0 && s == lookShows) {
            return; // the ray every few frames is plenty
        }
        int[] cell = overlayOpen() ? null : lookCell(brogue);
        int cx = cell == null ? -1 : cell[0], cy = cell == null ? -1 : cell[1];
        if (cx != lookX || cy != lookY || s != lookShows) {
            lookX = cx;
            lookY = cy;
            lookShows = s;
            String[] look = cell == null ? null : BrogueNative.inspectCell(cx, cy);
            sidebar.showLook(look == null || Integer.parseInt(look[0]) == BrogueNative.LOOK_UNEXPLORED ? null : look[2]);
        }
    }

    /**
     * The Brogue cell under the crosshair: the first wall, closed door, creature or floor the
     * view's line meets (up to 24 cells), or null. Your own cell is skipped.
     */
    public int[] lookCell(BrogueLevel brogue) {
        if (Game.camera == null) {
            return null;
        }
        BrogueSnapshot s = brogue.snapshot();
        float ox = Game.camera.position.x, oy = Game.camera.position.z, oh = Game.camera.position.y;
        float dx = Game.camera.direction.x, dy = Game.camera.direction.z, dh = Game.camera.direction.y;
        for (float t = 0.2f; t <= 24f; t += 0.04f) {
            float px = ox + dx * t, py = oy + dy * t, h = oh + dh * t;
            int cx = (int) Math.floor(px), cy = (int) Math.floor(py);
            if (!s.inBounds(cx, cy)) {
                return null;
            }
            if (cx == cellX && cy == cellY) {
                continue;
            }
            com.interrupt.dungeoneer.tiles.Tile tile = brogue.getTileOrNull(cx, cy);
            if (!BrogueLevel.isOpen(tile) || s.has(cx, cy, BrogueNative.BLOCKS_VISION)) {
                return new int[] {cx, cy}; // a wall, a closed door, a statue
            }
            float floor = tile.getFloorHeight(px, py);
            if (h <= floor || h >= tile.getCeilHeight(px, py)) {
                return new int[] {cx, cy}; // the floor (or the ceiling) of this cell
            }
            BrogueCreature c = brogue.creatureAt(cx, cy);
            if (c != null && (px - c.x) * (px - c.x) + (py - c.y) * (py - c.y) < 0.35f * 0.35f && h < floor + 0.9f) {
                return new int[] {cx, cy};
            }
        }
        return null;
    }

    /** Brogue's full description of what the crosshair is on, in a window (L key). */
    public void openLook(BrogueLevel brogue) {
        int[] cell = lookCell(brogue);
        String[] look = cell == null ? null : BrogueNative.inspectCell(cell[0], cell[1]);
        if (look == null || Integer.parseInt(look[0]) == BrogueNative.LOOK_UNEXPLORED) {
            Game.ShowMessage("Nothing there you know of.", 1.5f);
            return;
        }
        Launcher.trace("look at (" + cell[0] + "," + cell[1] + "): " + look[1] + " - " + look[2]);
        OverlayManager.instance.push(new BrogueLookOverlay(look));
    }

    /** The HUD's Brogue sidebar (for tests). */
    BrogueSidebar sidebar() {
        return sidebar;
    }

    private static boolean overlayOpen() {
        return OverlayManager.instance.current() != null && OverlayManager.instance.current().catchInput;
    }

    /**
     * Keys this host handles before Delver sees them (inventory, aiming), then the Brogue action
     * the held keys ask for, or −1.
     */
    private int handleKeys(BrogueLevel brogue, GameInput input) {
        if (input.keyEvents.contains(KEY_INVENTORY)) {
            input.keyEvents.removeValue(KEY_INVENTORY); // Delver's own inventory would open otherwise
            if (aimCommand < 0 && pausedKind == 0) {
                openInventory(brogue);
            }
            return -1;
        }
        if (input.keyEvents.contains(KEY_LOOK)) {
            input.keyEvents.removeValue(KEY_LOOK);
            if (aimCommand < 0) {
                openLook(brogue);
            }
            return -1;
        }
        if (aimCommand >= 0) {
            int[] target = aimCell(brogue);
            showAim(brogue, target);
            if (input.keyEvents.contains(KEY_CANCEL)) {
                input.keyEvents.removeValue(KEY_CANCEL);
                aimCommand = -1;
                Game.ShowMessage("Cancelled.", 1.5f);
            } else if (input.keyEvents.contains(KEY_FIRE)) {
                input.keyEvents.removeValue(KEY_FIRE);
                if (target == null) {
                    Game.ShowMessage("Nothing to aim at there.", 1.5f);
                } else {
                    queuedItem = new ItemRequest(aimCommand, aimItem, target[0], target[1]);
                    aimCommand = -1;
                }
            }
            return -1; // aiming is modal
        }
        int forward = (input.isMoveForwardPressed() ? 1 : 0) - (input.isMoveBackwardsPressed() ? 1 : 0);
        int strafe = (input.isStrafeLeftPressed() ? 1 : 0) - (input.isStrafeRightPressed() ? 1 : 0);
        int move = BrogueDirections.moveFor(rot, forward, strafe);
        if (move >= 0) {
            return move;
        }
        if (input.keysDown[Input.Keys.Z]) {
            return BrogueNative.ACTION_WAIT;
        }
        if (input.keysDown[Input.Keys.X]) {
            return BrogueNative.ACTION_SEARCH;
        }
        if (input.keysDown[Input.Keys.Y]) {
            return CONFIRM;
        }
        if (input.keysDown[Input.Keys.N]) {
            return DECLINE;
        }
        return -1;
    }

    public void openInventory(BrogueLevel brogue) {
        OverlayManager.instance.push(new BrogueInventoryOverlay(this, brogue, null, null, true));
    }

    // --- Item commands (called on the render thread by the inventory overlay and the launcher) ---

    /**
     * Asks for an item command. Throws and zaps without a target start aiming; everything else
     * runs on the next idle tick.
     */
    public void requestItemCommand(int type, long itemId, String itemName) {
        boolean targeted = type == BrogueNative.COMMAND_THROW || type == BrogueNative.COMMAND_USE_STAFF
                || type == BrogueNative.COMMAND_USE_WAND;
        if (targeted) {
            aimCommand = type;
            aimItem = itemId;
            aimName = itemName;
            aimShown = null;
        } else {
            requestItemCommand(type, itemId, 0, 0);
        }
    }

    /** Asks for an item command with an explicit target cell (for throws and zaps). */
    public void requestItemCommand(int type, long itemId, int targetX, int targetY) {
        idle = false;
        queuedItem = new ItemRequest(type, itemId, targetX, targetY);
    }

    private void showChoiceWindow(BrogueLevel brogue) {
        choiceWindow = new BrogueInventoryOverlay(this, brogue, pausedChoices, pausedQuestion, pausedCancelAllowed);
        OverlayManager.instance.push(choiceWindow);
    }

    private void closeChoiceWindow() {
        if (choiceWindow != null) {
            choiceWindow.close();
            choiceWindow = null;
        }
    }

    /** Answers the item-choice question Brogue is paused on. */
    public void answerChoice(long itemId) {
        if (pausedKind != BrogueNative.INTERACTION_ITEM_CHOICE || !(Game.instance.level instanceof BrogueLevel)) {
            return;
        }
        pausedKind = 0;
        closeChoiceWindow();
        lastTurn = BrogueTurn.chooseItem(pausedAction, itemId);
        finishTurn((BrogueLevel) Game.instance.level);
    }

    /** Declines the item-choice question Brogue is paused on (only if Brogue allows it). */
    public void cancelChoice() {
        if (pausedKind != BrogueNative.INTERACTION_ITEM_CHOICE || !(Game.instance.level instanceof BrogueLevel)) {
            return;
        }
        pausedKind = 0;
        closeChoiceWindow();
        lastTurn = BrogueTurn.respond(pausedAction, BrogueNative.ANSWER_CANCEL);
        finishTurn((BrogueLevel) Game.instance.level);
    }

    /** True while aiming a throw or zap. */
    public boolean isAiming() {
        return aimCommand >= 0;
    }

    /** True while Brogue is paused on a question for the player. */
    public boolean isPaused() {
        return pausedKind != 0;
    }

    /** Aim assist: a creature this close to the view direction (degrees) is targeted. */
    public float aimAssistDegrees = 12f;

    /**
     * Where a throw or zap would go. Like Brogue's auto-target: the creature Brogue shows that is
     * nearest the view direction (within {@link #aimAssistDegrees}, no wall in between, up to
     * 16 cells); otherwise along the view, the first creature or the last open cell before a wall.
     * Null if none.
     */
    public int[] aimCell(BrogueLevel brogue) {
        BrogueSnapshot s = brogue.snapshot();
        float dx = Game.camera != null ? Game.camera.direction.x : (float) Math.sin(rot);
        float dy = Game.camera != null ? Game.camera.direction.z : (float) Math.cos(rot);
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) {
            return null;
        }
        dx /= len;
        dy /= len;

        int[] assisted = null;
        double bestAngle = Math.toRadians(aimAssistDegrees);
        for (BrogueCreature c : brogue.shownCreatures()) {
            float cx = c.cellX + 0.5f - x, cy = c.cellY + 0.5f - y;
            float dist = (float) Math.sqrt(cx * cx + cy * cy);
            if (dist < 0.5f || dist > 16f || !clearLine(s, x, y, c.cellX + 0.5f, c.cellY + 0.5f, c.cellX, c.cellY)) {
                continue;
            }
            double angle = Math.acos(Math.max(-1f, Math.min(1f, (cx * dx + cy * dy) / dist)));
            if (angle < bestAngle) {
                bestAngle = angle;
                assisted = new int[] {c.cellX, c.cellY};
            }
        }
        if (assisted != null) {
            return assisted;
        }
        int[] last = null;
        for (float d = 0.5f; d <= 16f; d += 0.2f) {
            int cx = (int) Math.floor(x + dx * d), cy = (int) Math.floor(y + dy * d);
            if (cx == cellX && cy == cellY) {
                continue;
            }
            if (!s.inBounds(cx, cy) || (s.has(cx, cy, BrogueNative.SOLID) && !s.has(cx, cy, BrogueNative.DOOR))) {
                break;
            }
            if (brogue.creatureAt(cx, cy) != null) {
                return new int[] {cx, cy};
            }
            last = new int[] {cx, cy};
        }
        return last;
    }

    /** True if no wall stands between two points (sampled every 0.2 cells), ignoring the target cell. */
    private static boolean clearLine(BrogueSnapshot s, float x0, float y0, float x1, float y1, int targetX, int targetY) {
        float dx = x1 - x0, dy = y1 - y0;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        for (float d = 0.2f; d < dist; d += 0.2f) {
            int cx = (int) Math.floor(x0 + dx * d / dist), cy = (int) Math.floor(y0 + dy * d / dist);
            if (cx == targetX && cy == targetY) {
                return true;
            }
            if (!s.inBounds(cx, cy) || (s.has(cx, cy, BrogueNative.SOLID) && !s.has(cx, cy, BrogueNative.DOOR))) {
                return false;
            }
        }
        return true;
    }

    private void showAim(BrogueLevel brogue, int[] target) {
        String verb = aimCommand == BrogueNative.COMMAND_THROW ? "Throw" : "Zap";
        String at = "nothing";
        if (target != null) {
            BrogueCreature c = brogue.creatureAt(target[0], target[1]);
            at = c != null ? "the " + c.brogueName : "the floor (" + target[0] + "," + target[1] + ")";
        }
        String text = verb + " " + aimName + " at " + at + "\nE: " + verb.toLowerCase() + ", Q: cancel";
        if (!text.equals(aimShown)) {
            aimShown = text;
            Game.ShowMessage(text, 600f);
        }
    }

    // --- Turns ---

    private void placeOnBrogueCell(BrogueLevel brogue) {
        BrogueSnapshot s = brogue.snapshot();
        cellX = s.playerX();
        cellY = s.playerY();
        fromX = toX = x = cellX + 0.5f;
        fromY = toY = y = cellY + 0.5f;
        glide = 1f;
        syncStats(s);
        placed = true;
        checkGameOver(s);
    }

    private void takeTurn(BrogueLevel brogue, int action) {
        if (pausedKind == BrogueNative.INTERACTION_CONFIRM) {
            // Brogue is paused on a yes/no question: Y says yes, anything else says no.
            pausedKind = 0;
            lastTurn = BrogueTurn.respond(pausedAction, action == CONFIRM ? BrogueNative.ANSWER_YES : BrogueNative.ANSWER_NO);
        } else if (action == CONFIRM || action == DECLINE) {
            if (action == DECLINE || pendingConfirm < 0) {
                pendingConfirm = -1;
                return; // nothing to answer
            }
            int asked = pendingConfirm;
            pendingConfirm = -1;
            lastTurn = BrogueTurn.perform(asked, 1);
        } else {
            pendingConfirm = -1;
            lastTurn = BrogueTurn.perform(action, 0);
        }
        finishTurn(brogue);
    }

    private void runItemCommand(BrogueLevel brogue, ItemRequest request) {
        pendingConfirm = -1;
        lastTurn = BrogueTurn.command(request.type, request.itemId, request.targetX, request.targetY, 0);
        finishTurn(brogue);
    }

    /** Everything after Brogue has answered an action, command or question. */
    private void finishTurn(BrogueLevel brogue) {
        actionsTaken++;
        String text = lastTurn.text();

        if (lastTurn.awaitingAnswer()) {
            int kind = BrogueNative.pendingInteraction();
            String question = BrogueText.clean(BrogueNative.pendingInteractionPrompt());
            Launcher.trace("Brogue asks (" + kind + "): " + question);
            if (kind == BrogueNative.INTERACTION_CONFIRM) {
                pausedKind = kind;
                pausedAction = lastTurn.action;
                Game.ShowMessage((question != null ? question : text) + "\n(Y: yes, N: no)", 30f);
                return; // Brogue is paused until answered; nothing else has changed
            }
            if (kind == BrogueNative.INTERACTION_ITEM_CHOICE) {
                long[] out = new long[BrogueNative.MAX_ITEM_CHOICES + 1];
                int count = BrogueNative.pendingChoices(out);
                long[] choices = new long[Math.max(0, count)];
                System.arraycopy(out, 0, choices, 0, choices.length);
                pausedKind = kind;
                pausedAction = lastTurn.action;
                pausedChoices = choices;
                pausedQuestion = question;
                pausedCancelAllowed = count >= 0 && out[Math.max(0, count)] != 0;
                showChoiceWindow(brogue);
                return;
            }
            // Text and target questions aren't used by these commands; say no so Brogue never stays paused.
            lastTurn = BrogueTurn.respond(lastTurn.action, BrogueNative.ANSWER_CANCEL);
            text = lastTurn.text();
        }

        BrogueSnapshot s = BrogueSnapshot.capture();
        Launcher.trace("turn " + s.header(BrogueNative.H_TURN) + ": " + lastTurn);
        if (!lastTurn.ok() && text.isEmpty()) {
            text = "You can't do that."; // Brogue refused the command (e.g. an item that can't be used that way)
        }

        // A question the bridge answered no to without pausing: offer it again with Y.
        if (lastTurn.prompt != null && !lastTurn.consumedTurn() && lastTurn.action < BrogueTurn.ITEM_COMMAND) {
            pendingConfirm = lastTurn.action;
            text = text + "\n(Y: yes)";
        }

        if (s.depth() != brogue.builtDepth()) {
            // Stairs, a fall or a potion of descent: Brogue has already moved the player and kept the old depth.
            brogue.rebuild(s);
            placeOnBrogueCell(brogue);
            Game.flash(Color.BLACK, 45);
            text = (text.isEmpty() ? "" : text + "\n") + "Depth " + s.depth();
            Game.ShowMessage(text, 4f);
            checkGameOver(s);
            return;
        }

        brogue.syncFromBrogue(s, lastTurn);
        syncStats(s);
        if (!text.isEmpty()) {
            Game.ShowMessage(text, 4f);
        }
        checkGameOver(s);

        int nx = s.playerX(), ny = s.playerY();
        if (nx != cellX || ny != cellY) {
            boolean step = Math.abs(nx - cellX) <= 1 && Math.abs(ny - cellY) <= 1;
            fromX = step ? x : nx + 0.5f; // teleports and blinks snap; steps glide
            fromY = step ? y : ny + 0.5f;
            cellX = nx;
            cellY = ny;
            toX = cellX + 0.5f;
            toY = cellY + 0.5f;
            glide = step ? 0f : 1f;
        }
    }

    private void syncStats(BrogueSnapshot s) {
        maxHp = s.header(BrogueNative.H_MAX_HP);
        hp = s.header(BrogueNative.H_HP);
    }

    /**
     * Brogue's game has ended: show Brogue's own words for it, then hand over to Delver. A death
     * (from any cause, even lava, where Brogue's HP may not reach 0) runs Delver's own death: the
     * fall, then the game over screen, then a new run in the same slot. A win shows Delver's win
     * screen.
     */
    private void checkGameOver(BrogueSnapshot s) {
        if (gameEnded || !s.gameEnded()) {
            return;
        }
        gameEnded = true;
        BrogueSession.recordEnd(s);
        int outcome = (int) s.result(BrogueNative.G_OUTCOME);
        String cause = s.endCause() == null ? "" : BrogueText.clean(s.endCause());
        Launcher.log("Brogue game over: " + outcomeName(outcome) + ", \"" + cause + "\", score "
                + s.result(BrogueNative.G_SCORE) + ", depth " + s.result(BrogueNative.G_DEPTH) + " (deepest "
                + s.result(BrogueNative.G_DEEPEST) + "), turn " + s.result(BrogueNative.G_TURN));
        if (!cause.isEmpty()) {
            Game.ShowMessage(cause, 8f);
        }
        if (outcome == BrogueNative.OUTCOME_VICTORY || outcome == BrogueNative.OUTCOME_SUPER_VICTORY) {
            // Delver's own win (ShowGameOverScreen(true)) would warp to its ending level; Brogue's
            // escape is the whole ending, so go straight to the win screen.
            Game.instance.gameOver = true;
            GameApplication.instance.gameoverScreen.gameOver = false;
            GameApplication.instance.setScreen(GameApplication.instance.winScreen);
        } else {
            hp = 0; // Game.tick sees this and starts Delver's death
        }
    }

    static String outcomeName(int outcome) {
        switch (outcome) {
            case BrogueNative.OUTCOME_DEATH:
                return "death";
            case BrogueNative.OUTCOME_QUIT:
                return "quit";
            case BrogueNative.OUTCOME_VICTORY:
                return "victory";
            case BrogueNative.OUTCOME_SUPER_VICTORY:
                return "super victory";
            default:
                return "outcome " + outcome;
        }
    }

    /** True once Brogue's game is over. */
    public boolean gameEnded() {
        return gameEnded;
    }

    // --- For the launcher's scripted checks (called from other threads) ---

    /** Asks for one Brogue action (or CONFIRM/DECLINE) on the next idle tick. */
    public void queueAction(int action) {
        idle = false;
        queuedAction = action;
    }

    /** True once queued work is done and every glide (player and creatures) has finished. */
    public boolean isIdle() {
        return idle;
    }

    public int cellX() {
        return cellX;
    }

    public int cellY() {
        return cellY;
    }

    public BrogueTurn lastTurn() {
        return lastTurn;
    }

    /** How many Brogue actions, commands and answers this player has sent, including blocked ones. */
    public int actionsTaken() {
        return actionsTaken;
    }
}
