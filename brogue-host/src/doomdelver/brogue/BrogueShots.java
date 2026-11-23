package doomdelver.brogue;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.entities.items.Weapon;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.tiles.Tile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plays one Brogue turn's projectiles back in Delver. Brogue's thrown items and bolts fly along
 * Brogue's paths, one after another in the order Brogue resolved them, and the hits, deaths and
 * landed items they caused show when they arrive. Brogue has already decided all of it; this
 * only times the pictures.
 */
final class BrogueShots {
    /** Seconds a shot takes per cell (Brogue's own animation: 16 ms a cell for bolts, 25 ms for throws). */
    static final float BOLT_CELL_SECONDS = 0.032f, FAST_BOLT_CELL_SECONDS = 0.016f, THROW_CELL_SECONDS = 0.05f;
    /** A thrown item's hop from where it hit to where Brogue put it down. */
    static final float HOP_SECONDS = 0.14f;
    /** A turn's shots are sped up to fit in this. */
    static final float MAX_TURN_SECONDS = 1.2f;
    /**
     * Height a shot is drawn at above the floor: chest height, a little under the camera
     * (Delver's eye is 0.62 above the floor).
     */
    static final float SHOT_HEIGHT = 0.42f;
    /**
     * Where a thrown thing that lands ends, above the floor: a dart lies flat; an item's picture
     * ends where its floor picture will stand (z = floor + 0.5, less the item lift).
     */
    static final float DART_LANDED_HEIGHT = 0.05f, ITEM_LANDED_HEIGHT = 0.5f - BrogueShot.ITEM_Z_BIAS;
    /** A shot from the player starts this far ahead of the camera. */
    static final float PLAYER_LEAD = 0.35f;
    private static final int DART = 12, INCENDIARY_DART = 13, JAVELIN = 14;

    private final List<Pending> pending = new ArrayList<Pending>();
    private float clock;
    /** Shots launched (for logs and tests). */
    private int launched;
    private String lastLaunch = "";

    private static final class Pending {
        final float at;
        final Runnable action;

        Pending(float at, Runnable action) {
            this.at = at;
            this.action = action;
        }
    }

    /** What the turn's events add up to for the creatures and items {@link BrogueLevel} syncs. */
    static final class Outcome {
        /** Creatures Brogue says died in combat. */
        final Set<Long> died = new HashSet<Long>();
        /** Seconds after the turn each death shows (when the shot that killed it arrives). */
        final Map<Long, Float> deathDelay = new HashMap<Long, Float>();
        /** Thrown items in flight: their floor pictures wait until they land. */
        final Set<Long> landing = new HashSet<Long>();
        /** Seconds after the turn each creature that moved after a shot starts moving (when that shot arrives). */
        final Map<Long, Float> moveDelay = new HashMap<Long, Float>();
        /** Seconds after the turn the dungeon's changes (fire, gas, terrain, light) show: when the last shot arrives. */
        float worldDelay;
    }

    /** One planned flight. */
    private static final class Flight {
        BrogueShot.Kind kind;
        float[] points;
        float seconds, arc, start;
        Color tint;
        BrogueShot.Impact impact = BrogueShot.Impact.NONE;
        String look;
        Flight hop;
        long landedItem;
        String name;
    }

    /** Forgets everything planned (the level is being rebuilt). */
    void clear() {
        pending.clear();
    }

    /** Runs what is due. Call from the level's tick, on Delver's thread. */
    void tick(float seconds) {
        clock += seconds;
        if (pending.isEmpty()) {
            return;
        }
        List<Pending> due = new ArrayList<Pending>();
        for (int i = 0; i < pending.size(); i++) {
            if (pending.get(i).at <= clock) {
                due.add(pending.remove(i--));
            }
        }
        for (Pending p : due) {
            p.action.run();
        }
    }

    void at(float delaySeconds, Runnable action) {
        pending.add(new Pending(clock + Math.max(0f, delaySeconds), action));
    }

    /** True while something from an earlier turn is still to happen. */
    boolean busy() {
        return !pending.isEmpty();
    }

    int launched() {
        return launched;
    }

    String lastLaunch() {
        return lastLaunch;
    }

    /**
     * Plans the turn's shots, hits and deaths. Hits are shown here (on time); deaths and landed
     * items are returned for the creature and floor-item sync to time.
     */
    Outcome play(final BrogueLevel level, BrogueTurn turn, BrogueSnapshot before, BrogueSnapshot after) {
        Outcome out = new Outcome();
        if (turn == null) {
            return out;
        }
        List<Flight> flights = new ArrayList<Flight>();
        List<float[]> hits = new ArrayList<float[]>(); // time, then the target id in two halves
        List<Long> hitTargets = new ArrayList<Long>();
        float t = 0f;
        boolean[] used = new boolean[turn.eventCount];
        Set<Long> movers = new HashSet<Long>();
        for (int i = 0; i < turn.eventCount; i++) {
            if (used[i]) {
                continue;
            }
            int type = (int) turn.event(i, BrogueNative.EV_TYPE);
            long target = turn.event(i, BrogueNative.EV_TARGET);
            Flight f = null;
            if (type == BrogueNative.EVENT_PROJECTILE_MOVED) {
                f = planThrow(level, turn, i, used, before, after);
            } else if (type == BrogueNative.EVENT_BOLT) {
                f = planBolt(level, turn, i, after);
            } else if (type == BrogueNative.EVENT_ENTITY_DAMAGED && turn.event(i, BrogueNative.EV_AMOUNT) > 0) {
                hits.add(new float[] {t});
                hitTargets.add(Long.valueOf(target));
            } else if (type == BrogueNative.EVENT_ENTITY_DIED
                    && (turn.event(i, BrogueNative.EV_FLAGS) & BrogueNative.EVENT_FLAG_ADMINISTRATIVE) == 0) {
                out.died.add(Long.valueOf(target));
                out.deathDelay.put(Long.valueOf(target), Float.valueOf(t));
            } else if (type == BrogueNative.EVENT_CREATURE_MOVED) {
                // A creature's first move this turn decides when its proxy moves: after the shots
                // Brogue resolved before it. (The bridge may repeat moves at the end of the list.)
                Long mover = Long.valueOf(turn.event(i, BrogueNative.EV_ENTITY));
                if (movers.add(mover) && t > 0f) {
                    out.moveDelay.put(mover, Float.valueOf(t));
                }
            }
            if (f != null) {
                f.start = t;
                flights.add(f);
                t += f.seconds;
                if (f.landedItem != 0) {
                    out.landing.add(Long.valueOf(f.landedItem));
                }
            }
        }
        final float squeeze = t > MAX_TURN_SECONDS ? MAX_TURN_SECONDS / t : 1f;
        out.worldDelay = t * squeeze;
        for (Map.Entry<Long, Float> e : out.deathDelay.entrySet()) {
            e.setValue(Float.valueOf(e.getValue().floatValue() * squeeze));
        }
        for (Map.Entry<Long, Float> e : out.moveDelay.entrySet()) {
            e.setValue(Float.valueOf(e.getValue().floatValue() * squeeze));
        }
        for (int k = 0; k < hits.size(); k++) {
            at(hits.get(k)[0] * squeeze, hitAction(level, hitTargets.get(k).longValue()));
        }
        for (final Flight f : flights) {
            f.seconds *= squeeze;
            at(f.start * squeeze, new Runnable() {
                @Override
                public void run() {
                    launch(level, f, true);
                }
            });
            float lands = f.start * squeeze + f.seconds; // f.seconds is already squeezed
            if (f.hop != null) {
                final Flight hop = f.hop;
                at(lands, new Runnable() {
                    @Override
                    public void run() {
                        launch(level, hop, false);
                    }
                });
                lands += hop.seconds;
            }
            if (f.landedItem != 0) {
                final long id = f.landedItem;
                at(lands, new Runnable() {
                    @Override
                    public void run() {
                        level.itemLanded(id);
                    }
                });
            }
            at(lands, ARRIVED); // the turn isn't over until it has arrived
        }
        return out;
    }

    /** Marks the end of a flight in the schedule (see {@link #busy}). */
    private static final Runnable ARRIVED = new Runnable() {
        @Override
        public void run() {
        }
    };

    /** Shows Brogue's hit on a creature or the player; the creature is the one shown now. */
    private static Runnable hitAction(final BrogueLevel level, long target) {
        if (target == BrogueNative.PLAYER_ENTITY_ID) {
            return new Runnable() {
                @Override
                public void run() {
                    Player player = Game.instance != null ? Game.instance.player : null;
                    if (player != null) {
                        player.hitEffect(level, Weapon.DamageType.PHYSICAL);
                        player.shake(2.5f);
                    }
                }
            };
        }
        final BrogueCreature c = level.creatureProxy(target);
        return new Runnable() {
            @Override
            public void run() {
                if (c != null && c.isActive) {
                    c.showHit(level);
                }
            }
        };
    }

    private void launch(BrogueLevel level, Flight f, boolean withSound) {
        BrogueShot shot = new BrogueShot(f.kind, f.points, f.seconds, f.arc, f.tint, f.impact);
        if (f.look != null) {
            BrogueFloorItem look = BrogueFloorItem.create(f.look);
            if (look != null) {
                if (f.kind == BrogueShot.Kind.ITEM) {
                    shot.useItemLook(look);
                }
            } else if (f.kind == BrogueShot.Kind.ITEM) {
                return; // Delver has no picture for it
            }
        }
        shot.updateDrawable();
        level.SpawnNonCollidingEntity(shot);
        if (withSound) {
            BrogueShot.sound(shot.launchSound(), new Vector3(f.points[0], f.points[1], f.points[2]), 0.6f);
        }
        launched++;
        lastLaunch = f.kind + (f.name != null ? " (" + f.name + ")" : "") + ", " + (f.points.length / 3) + " points, "
                + String.format("%.2f", f.seconds) + " s";
        Launcher.trace("shot: " + lastLaunch);
    }

    /**
     * Test only (the walk's "shotbook"): every shot look flying slowly away from the player in a
     * fan, so one screenshot shows them all. Not Brogue's state.
     */
    static String spawnBook(BrogueLevel level, float px, float py, float standZ, float rot) {
        BrogueShot.Kind[] kinds = BrogueShot.Kind.values();
        Color[] tints = {new Color(0.3f, 0.5f, 1f, 1f), null, new Color(0.65f, 0.75f, 1f, 1f), null, Color.WHITE,
                Color.WHITE, null, null, null};
        float fx = (float) Math.sin(rot), fy = (float) Math.cos(rot); // Delver's forward
        float rx = -fy, ry = fx;
        float z = standZ - 0.5f + SHOT_HEIGHT;
        StringBuilder done = new StringBuilder();
        for (int k = 0; k < kinds.length; k++) {
            float side = (k - (kinds.length - 1) / 2f) * 0.45f;
            float[] points = {px + fx * 2.2f + rx * side, py + fy * 2.2f + ry * side, z,
                    px + fx * 6f + rx * side, py + fy * 6f + ry * side, z};
            BrogueShot.Kind kind = kinds[k];
            Color tint = kind == BrogueShot.Kind.FIRE ? new Color(1f, 0.5f, 0.1f, 1f)
                    : kind == BrogueShot.Kind.VINES ? new Color(0.3f, 0.8f, 0.3f, 1f) : tints[k];
            if (kind == BrogueShot.Kind.VINES) {
                points[2] = points[5] = standZ - 0.5f + 0.08f;
            }
            BrogueShot shot = new BrogueShot(kind, points, 12f, kind == BrogueShot.Kind.ITEM ? 0.3f : 0f, tint,
                    BrogueShot.Impact.NONE);
            if (kind == BrogueShot.Kind.ITEM) {
                BrogueFloorItem look = BrogueFloorItem.create("Red potion");
                if (look != null) {
                    shot.useItemLook(look);
                }
            }
            shot.updateDrawable();
            level.SpawnNonCollidingEntity(shot);
            done.append(done.length() > 0 ? ", " : "").append(kind);
        }
        return done.toString();
    }

    // --- Planning ---

    private Flight planBolt(BrogueLevel level, BrogueTurn turn, int i, BrogueSnapshot after) {
        if ((turn.event(i, BrogueNative.EV_FLAGS) & BrogueNative.EVENT_FLAG_SEEN) == 0) {
            return null; // Brogue showed the player none of it
        }
        int ox = (int) turn.event(i, BrogueNative.EV_FROM_X), oy = (int) turn.event(i, BrogueNative.EV_FROM_Y);
        int ex = (int) turn.event(i, BrogueNative.EV_TO_X), ey = (int) turn.event(i, BrogueNative.EV_TO_Y);
        List<int[]> cells = new ArrayList<int[]>();
        cells.add(new int[] {ox, oy});
        int corners = (int) Math.min(4, Math.max(0, turn.event(i, BrogueNative.EV_AMOUNT)));
        long packed = turn.event(i, BrogueNative.EV_BOLT_CORNERS);
        for (int k = 0; k < corners; k++) {
            long c = packed >>> (16 * k);
            cells.add(new int[] {(int) (c & 0xff), (int) ((c >>> 8) & 0xff)});
        }
        cells.add(new int[] {ex, ey});
        if (ex == ox && ey == oy && corners == 0) {
            return null;
        }
        String name = turn.eventText(i);
        int effect = (int) turn.event(i, BrogueNative.EV_ITEM_CATEGORY);
        long boltFlags = turn.event(i, BrogueNative.EV_BOLT_FLAGS);
        Flight f = new Flight();
        f.name = name;
        f.kind = boltKind(name, effect, boltFlags);
        f.tint = boltColor(turn.event(i, BrogueNative.EV_BOLT_BACK_COLOR), turn.event(i, BrogueNative.EV_BOLT_FORE_COLOR));
        if ("whip".equals(name)) {
            f.tint = new Color(0.7f, 0.55f, 0.35f, 1f);
        }
        float height = f.kind == BrogueShot.Kind.VINES ? 0.08f : SHOT_HEIGHT;
        boolean endsInWall = !BrogueLevel.isOpen(level.getTileOrNull(ex, ey));
        f.points = path(level, cells, height, isPlayerCell(after, ox, oy));
        f.seconds = length(f.points) * (f.kind == BrogueShot.Kind.LIGHTNING || f.kind == BrogueShot.Kind.BLINK
                ? FAST_BOLT_CELL_SECONDS : BOLT_CELL_SECONDS);
        switch (f.kind) {
            case ARROW:
                f.impact = endsInWall ? BrogueShot.Impact.THUD : BrogueShot.Impact.NONE;
                break;
            case BLINK:
            case VINES:
                f.impact = BrogueShot.Impact.NONE;
                break;
            default:
                f.impact = BrogueShot.Impact.BURST;
                break;
        }
        return f;
    }

    static BrogueShot.Kind boltKind(String name, int effect, long flags) {
        if ("spiderweb".equals(name)) {
            return BrogueShot.Kind.WEB;
        }
        if ("growing vines".equals(name)) {
            return BrogueShot.Kind.VINES;
        }
        if (effect == BrogueNative.BE_BLINKING || "whip".equals(name)) {
            return BrogueShot.Kind.BLINK;
        }
        if (effect == BrogueNative.BE_ATTACK) {
            return BrogueShot.Kind.ARROW; // arrows and darts
        }
        if ((flags & BrogueNative.BF_ELECTRIC) != 0) {
            return BrogueShot.Kind.LIGHTNING;
        }
        if ((flags & BrogueNative.BF_FIERY) != 0) {
            return BrogueShot.Kind.FIRE;
        }
        return BrogueShot.Kind.MAGIC;
    }

    /** A bolt's brightest channel is at least this, so dark bolts (and Brogue's grey unknown ones) still glow. */
    static final float MIN_BOLT_BRIGHTNESS = 0.78f;

    /** Brogue's bolt colour (back colour first), brightened so dark ones still glow. */
    static Color boltColor(long back, long fore) {
        long packed = (back & (1L << 24)) != 0 ? back : (fore & (1L << 24)) != 0 ? fore : 0xffffffL;
        Color c = new Color(((packed >> 16) & 0xff) / 255f, ((packed >> 8) & 0xff) / 255f, (packed & 0xff) / 255f, 1f);
        float max = Math.max(c.r, Math.max(c.g, c.b));
        if (max < 0.01f) {
            c.set(MIN_BOLT_BRIGHTNESS, MIN_BOLT_BRIGHTNESS, MIN_BOLT_BRIGHTNESS, 1f);
        } else if (max < MIN_BOLT_BRIGHTNESS) {
            float lift = MIN_BOLT_BRIGHTNESS / max;
            c.set(Math.min(1f, c.r * lift), Math.min(1f, c.g * lift), Math.min(1f, c.b * lift), 1f);
        }
        return c;
    }

    private Flight planThrow(BrogueLevel level, BrogueTurn turn, int i, boolean[] used, BrogueSnapshot before,
                             BrogueSnapshot after) {
        long id = turn.event(i, BrogueNative.EV_ITEM);
        int category = (int) turn.event(i, BrogueNative.EV_ITEM_CATEGORY);
        int kind = (int) turn.event(i, BrogueNative.EV_ITEM_KIND);
        int ox = (int) turn.event(i, BrogueNative.EV_FROM_X), oy = (int) turn.event(i, BrogueNative.EV_FROM_Y);
        List<int[]> steps = new ArrayList<int[]>();
        int j = i;
        while (j < turn.eventCount && turn.event(j, BrogueNative.EV_TYPE) == BrogueNative.EVENT_PROJECTILE_MOVED
                && turn.event(j, BrogueNative.EV_ITEM) == id) {
            steps.add(new int[] {(int) turn.event(j, BrogueNative.EV_TO_X), (int) turn.event(j, BrogueNative.EV_TO_Y)});
            used[j] = true;
            j++;
        }
        int[] impact = null, landed = null;
        for (int k = j; k < turn.eventCount; k++) {
            int type = (int) turn.event(k, BrogueNative.EV_TYPE);
            if (turn.event(k, BrogueNative.EV_ITEM) != id) {
                continue;
            }
            if (type == BrogueNative.EVENT_PROJECTILE_IMPACT && impact == null) {
                impact = new int[] {(int) turn.event(k, BrogueNative.EV_X), (int) turn.event(k, BrogueNative.EV_Y)};
                used[k] = true;
            } else if (type == BrogueNative.EVENT_ITEM_LANDED && landed == null) {
                landed = new int[] {(int) turn.event(k, BrogueNative.EV_X), (int) turn.event(k, BrogueNative.EV_Y)};
                used[k] = true;
            }
        }
        int[] last = steps.isEmpty() ? new int[] {ox, oy} : steps.get(steps.size() - 1);
        if (impact == null) {
            impact = last;
        }
        boolean seen = visible(after, ox, oy) || visible(after, impact[0], impact[1])
                || (landed != null && visible(after, landed[0], landed[1]));
        for (int[] c : steps) {
            seen |= visible(after, c[0], c[1]);
        }
        if (!seen) {
            return null;
        }
        boolean intoWall = (last[0] != impact[0] || last[1] != impact[1]) && !BrogueLevel.isOpen(level.getTileOrNull(last[0], last[1]));
        boolean atCreature = !intoWall && (level.creatureAt(impact[0], impact[1]) != null
                || (isPlayerCell(after, impact[0], impact[1]) && !(impact[0] == ox && impact[1] == oy)));

        Flight f = new Flight();
        boolean dart = category == BrogueNative.WEAPON && (kind == DART || kind == INCENDIARY_DART || kind == JAVELIN);
        f.kind = dart ? BrogueShot.Kind.DART : BrogueShot.Kind.ITEM;
        f.look = BrogueStandIns.item(category, kind, potionColor(before, id, category, kind));
        f.name = f.look;
        // A straight line: the start, where it hits a wall (then back to the cell before), the end.
        List<float[]> pts = new ArrayList<float[]>();
        float[] start = cellPoint(level, ox, oy, SHOT_HEIGHT, Float.NaN);
        float landedHeight = dart ? DART_LANDED_HEIGHT : ITEM_LANDED_HEIGHT;
        float endHeight = atCreature ? SHOT_HEIGHT * 0.9f : landedHeight;
        float[] end = cellPoint(level, impact[0], impact[1], endHeight, start[2]);
        pts.add(start);
        if (intoWall) {
            float[] face = entryPoint(start, last[0], last[1]);
            face[2] = start[2] + (end[2] - start[2]) * 0.8f;
            pts.add(face);
        }
        pts.add(end);
        f.points = flatten(pts);
        if (isPlayerCell(after, ox, oy) || isPlayerCell(before, ox, oy)) {
            lead(f.points);
        }
        float distance = length(f.points);
        f.seconds = Math.max(0.08f, distance * THROW_CELL_SECONDS);
        f.arc = dart ? Math.min(0.2f, 0.02f * distance) : Math.min(0.55f, 0.06f * distance);
        if (category == BrogueNative.POTION && landed == null) {
            f.impact = BrogueShot.Impact.SHATTER;
            f.tint = potionTint(f.look);
        } else if (category == BrogueNative.WEAPON && kind == INCENDIARY_DART) {
            f.impact = BrogueShot.Impact.BURST;
            f.tint = new Color(1f, 0.55f, 0.15f, 1f);
        } else if (intoWall) {
            f.impact = BrogueShot.Impact.THUD;
        }
        if (landed != null) {
            f.landedItem = id;
            if (landed[0] != impact[0] || landed[1] != impact[1]) {
                Flight hop = new Flight();
                hop.kind = f.kind;
                hop.look = f.look;
                hop.points = flatten(java.util.Arrays.asList(end, cellPoint(level, landed[0], landed[1], landedHeight, end[2])));
                hop.seconds = HOP_SECONDS;
                hop.arc = 0.15f;
                f.hop = hop;
            }
        }
        return f;
    }

    private static int potionColor(BrogueSnapshot before, long id, int category, int kind) {
        if (category != BrogueNative.POTION || before == null) {
            return 0;
        }
        int index = before.itemById(id);
        if (index >= 0) {
            return (int) before.item(index, BrogueNative.IT_POTION_COLOR);
        }
        for (int k = 0; k < before.itemCount; k++) {
            if (before.item(k, BrogueNative.IT_CATEGORY) == category && before.item(k, BrogueNative.IT_KIND) == kind) {
                return (int) before.item(k, BrogueNative.IT_POTION_COLOR);
            }
        }
        return 0;
    }

    private static Color potionTint(String look) {
        if (look == null) {
            return new Color(0.8f, 0.8f, 0.9f, 1f);
        }
        if (look.startsWith("Red")) {
            return new Color(0.9f, 0.15f, 0.15f, 1f);
        } else if (look.startsWith("Gold")) {
            return new Color(1f, 0.8f, 0.2f, 1f);
        } else if (look.startsWith("Green")) {
            return new Color(0.3f, 0.9f, 0.3f, 1f);
        } else if (look.startsWith("Blue")) {
            return new Color(0.3f, 0.5f, 1f, 1f);
        } else if (look.startsWith("Purple")) {
            return new Color(0.7f, 0.3f, 0.9f, 1f);
        } else if (look.startsWith("Dark")) {
            return new Color(0.3f, 0.25f, 0.35f, 1f);
        }
        return new Color(1f, 1f, 0.9f, 1f);
    }

    // --- Geometry ---

    private static boolean visible(BrogueSnapshot s, int x, int y) {
        return s != null && s.inBounds(x, y) && s.has(x, y, BrogueNative.VISIBLE);
    }

    private static boolean isPlayerCell(BrogueSnapshot s, int x, int y) {
        return s != null && s.playerX() == x && s.playerY() == y;
    }

    /** The height creatures stand at on a cell (their z), or NaN for a wall. */
    private static float standZ(BrogueLevel level, int x, int y) {
        Tile t = level.getTileOrNull(x, y);
        return BrogueLevel.isOpen(t) ? BrogueMapBuilder.centreFloor(t) + 0.5f : Float.NaN;
    }

    /**
     * Where a shot passes over a cell: where a creature there stands, drawn {@code height} above
     * the floor (or at {@code fallbackZ} over a wall).
     */
    private static float[] cellPoint(BrogueLevel level, int x, int y, float height, float fallbackZ) {
        float[] p = BrogueCreature.standPoint(level, x, y);
        float stand = standZ(level, (int) Math.floor(p[0]), (int) Math.floor(p[1]));
        float z = !Float.isNaN(stand) ? stand - 0.5f + height : Float.isNaN(fallbackZ) ? height - 0.5f : fallbackZ;
        return new float[] {p[0], p[1], z};
    }

    /** The bolt's corners in world space; a last cell in a wall becomes the point it hits the wall face. */
    private static float[] path(BrogueLevel level, List<int[]> cells, float height, boolean fromPlayer) {
        List<float[]> pts = new ArrayList<float[]>();
        float lastZ = Float.NaN;
        for (int k = 0; k < cells.size(); k++) {
            int[] c = cells.get(k);
            float[] p;
            if (k > 0 && !BrogueLevel.isOpen(level.getTileOrNull(c[0], c[1]))) {
                p = entryPoint(pts.get(pts.size() - 1), c[0], c[1]);
                p[2] = lastZ;
            } else {
                p = cellPoint(level, c[0], c[1], height, lastZ);
            }
            lastZ = p[2];
            pts.add(p);
        }
        float[] flat = flatten(pts);
        if (fromPlayer) {
            lead(flat);
        }
        return flat;
    }

    /** Where the line from {@code from} to the centre of a wall cell enters that cell, a little short of it. */
    static float[] entryPoint(float[] from, int cx, int cy) {
        float tx = cx + 0.5f, ty = cy + 0.5f;
        float dx = tx - from[0], dy = ty - from[1];
        float sx = dx > 1e-5f ? (cx - from[0]) / dx : dx < -1e-5f ? (cx + 1 - from[0]) / dx : 0f;
        float sy = dy > 1e-5f ? (cy - from[1]) / dy : dy < -1e-5f ? (cy + 1 - from[1]) / dy : 0f;
        float s = Math.max(0f, Math.min(1f, Math.max(sx, sy)));
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len > 1e-4f) {
            s = Math.max(0f, s - 0.06f / len);
        }
        return new float[] {from[0] + dx * s, from[1] + dy * s, from[2]};
    }

    /** Moves a player's shot's start ahead of the camera, along its first leg. */
    private static void lead(float[] points) {
        if (points.length < 6) {
            return;
        }
        float dx = points[3] - points[0], dy = points[4] - points[1], dz = points[5] - points[2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len <= PLAYER_LEAD * 1.5f) {
            return;
        }
        float s = PLAYER_LEAD / len;
        points[0] += dx * s;
        points[1] += dy * s;
        points[2] += dz * s - 0.08f;
    }

    private static float[] flatten(List<float[]> pts) {
        float[] out = new float[pts.size() * 3];
        for (int k = 0; k < pts.size(); k++) {
            System.arraycopy(pts.get(k), 0, out, k * 3, 3);
        }
        return out;
    }

    private static float length(float[] points) {
        float total = 0f;
        for (int k = 3; k + 2 < points.length; k += 3) {
            float dx = points[k] - points[k - 3], dy = points[k + 1] - points[k - 2], dz = points[k + 2] - points[k - 1];
            total += (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return total;
    }
}
