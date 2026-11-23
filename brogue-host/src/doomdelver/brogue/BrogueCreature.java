package doomdelver.brogue;

import com.badlogic.gdx.math.Vector3;
import com.interrupt.dungeoneer.Audio;
import com.interrupt.dungeoneer.entities.Corpse;
import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Monster;
import com.interrupt.dungeoneer.entities.ProjectedDecal;
import com.interrupt.dungeoneer.entities.items.Weapon;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.dungeoneer.tiles.Tile;
import com.interrupt.utils.JsonUtil;

import java.lang.reflect.Field;

/**
 * Shows one Brogue creature with a Delver monster's sprite. Delver's AI, damage and death
 * logic never run: {@link #tick} only animates and glides to Brogue's cell, {@link #hit}
 * ignores Delver attacks, and Brogue's damage and death events drive {@link #showHit} and
 * {@link #showDeath}.
 */
public class BrogueCreature extends Monster {
    public long brogueId;
    public int brogueKind;
    public String brogueName;
    /** Seconds a move between cells takes to glide. */
    public float glideSeconds = 0.14f;

    public transient int cellX, cellY;
    private transient float fromX, fromY, toX, toY;
    private transient float glide = 1f;
    private transient float hover;

    public BrogueCreature() {
        super();
    }

    /** A creature that looks like the Delver monster {@code look} stands in for. */
    public static BrogueCreature create(BrogueStandIns.Look look) {
        Monster template = Game.GetMonsterManager().GetMonster(look.theme, look.name);
        BrogueCreature c = null;
        if (template != null) {
            // Delver's own serializer copies every data field; with Monster as the known type no
            // "class" tag is written, so it reads back as this subclass.
            c = JsonUtil.fromJson(BrogueCreature.class, JsonUtil.toJson(template, Monster.class));
        }
        if (c == null) {
            c = new BrogueCreature();
        }
        c.scale *= look.scale;
        c.givesExp = false; // die() is never called, but keep Delver rewards off regardless
        c.loot = null;
        c.hostile = false;
        c.isSolid = false; // Brogue already keeps the player out of occupied cells
        c.hover = c.floating ? 0.25f : 0f;
        return c;
    }

    /** Puts the creature on a cell without gliding (first sight, or back in view). */
    public void placeAt(Level level, int x, int y) {
        cellX = x;
        cellY = y;
        float[] p = standPoint(level, x, y);
        fromX = toX = this.x = p[0];
        fromY = toY = this.y = p[1];
        glide = 1f;
        z = floorAt(level, (int) Math.floor(p[0]), (int) Math.floor(p[1]));
    }

    /** Glides to Brogue's new cell. */
    public void moveTo(Level level, int x, int y) {
        if (x == cellX && y == cellY) {
            return;
        }
        fromX = this.x;
        fromY = this.y;
        cellX = x;
        cellY = y;
        float[] p = standPoint(level, x, y);
        toX = p[0];
        toY = p[1];
        glide = 0f;
    }

    private static final int[][] CARDINALS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /**
     * Where the creature stands for Brogue's cell: its centre, or for a creature in a wall
     * (turrets, which Brogue keeps inside wall cells), just in front of the wall face toward the
     * open side, so it can be seen.
     */
    static float[] standPoint(Level level, int x, int y) {
        if (BrogueLevel.isOpen(level.getTileOrNull(x, y))) {
            return new float[] {x + 0.5f, y + 0.5f};
        }
        for (int[] d : CARDINALS) {
            if (BrogueLevel.isOpen(level.getTileOrNull(x + d[0], y + d[1]))) {
                return new float[] {x + 0.5f + d[0] * 0.62f, y + 0.5f + d[1] * 0.62f};
            }
        }
        return new float[] {x + 0.5f, y + 0.5f};
    }

    /** True while gliding between cells. */
    public boolean isGliding() {
        return glide < 1f;
    }

    private float floorAt(Level level, int x, int y) {
        Tile t = level.getTileOrNull(x, y);
        return (t != null ? BrogueMapBuilder.centreFloor(t) : -0.5f) + 0.5f + hover;
    }

    @Override
    public void tick(Level level, float delta) {
        if (!isActive) {
            return;
        }
        if (glide < 1f) {
            glide = Math.min(1f, glide + delta / 60f / glideSeconds);
            float t = glide * glide * (3f - 2f * glide);
            x = fromX + (toX - fromX) * t;
            y = fromY + (toY - fromY) * t;
        }
        // The floor right under it, slopes included, so it walks up and down ramps and steps up ledges.
        Tile under = level.getTileOrNull((int) Math.floor(x), (int) Math.floor(y));
        z = (BrogueLevel.isOpen(under) ? under.getFloorHeight(x, y) : floorAt(level, (int) Math.floor(x), (int) Math.floor(y)) - 0.5f - hover)
                + 0.5f + hover;
        xa = ya = za = 0f;
        editorTick(level, delta); // Delver's walk animation, no AI
    }

    @Override
    public void hit(float projx, float projy, int damage, float knockback, Weapon.DamageType damageType, Entity instigator) {
        // Brogue decides what attacks do.
    }

    /** Brogue says this creature was damaged. */
    public void showHit(Level level) {
        hitEffect(level, Weapon.DamageType.PHYSICAL);
        sound("hurtSound", 0.8f);
        if (bloodSplatterDecal != null && bloodSplatterDecal.isActive) {
            ProjectedDecal decal = new ProjectedDecal(bloodSplatterDecal);
            decal.x = x;
            decal.y = y;
            decal.z = z + 0.2f;
            decal.direction = new Vector3(Game.rand.nextFloat() - 0.5f, Game.rand.nextFloat() - 0.5f, Game.rand.nextFloat() - 1f).nor();
            decal.roll = Game.rand.nextFloat() * 360f;
            decal.end = 1f;
            decal.start = 0.01f;
            decal.isOrtho = true;
            level.entities.add(decal);
        }
    }

    /** Brogue says this creature died: Delver's death visuals, without Delver's loot or XP. */
    public void showDeath(Level level) {
        dieEffect(level);
        sound("dieSound", 0.9f);
        if (bloodPoolDecal != null && bloodPoolDecal.isActive) {
            ProjectedDecal decal = new ProjectedDecal(bloodPoolDecal);
            decal.x = x;
            decal.y = y;
            decal.z = z + 0.2f;
            decal.direction = new Vector3(0.05f, 0f, -0.95f).nor();
            decal.roll = Game.rand.nextFloat() * 360f;
            decal.end = 1f;
            decal.start = 0.01f;
            decal.isOrtho = true;
            level.entities.add(decal);
        }
        if (dieAnimation != null) {
            level.entities.add(new Corpse(this));
        }
        isActive = false;
    }

    /** Plays one of Monster's private sound lists (comma-separated file names), if set. */
    private void sound(String field, float volume) {
        try {
            Field f = Monster.class.getDeclaredField(field);
            f.setAccessible(true);
            Object files = f.get(this);
            if (files instanceof String && !((String) files).isEmpty()) {
                Audio.playPositionedSound((String) files, new Vector3(x, y, z), volume, 1f, 12f);
            }
        } catch (Exception ignored) {
            // sounds are optional
        }
    }
}
