package doomdelver.brogue;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.interrupt.dungeoneer.Audio;
import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Particle;
import com.interrupt.dungeoneer.game.CachePools;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.dungeoneer.gfx.DynamicLight;
import com.interrupt.dungeoneer.gfx.GlRenderer;
import com.interrupt.dungeoneer.gfx.drawables.DrawableBeam;

/**
 * One Brogue projectile in flight: a bolt (staff, wand, monster spell, turret, arrow, web,
 * blink) or a thrown item, flying along Brogue's own path. It is only a picture: Brogue had
 * already resolved the shot when it starts, and {@link BrogueShots} shows the hits when it
 * arrives.
 */
public class BrogueShot extends Entity {
    /** How the shot looks. */
    public enum Kind {
        /** A coloured spell bolt: a glowing head with a trail of motes. */
        MAGIC,
        /** Fire (Brogue's fiery bolts): flames and smoke. */
        FIRE,
        /** Lightning and sparks: fast, crackling. */
        LIGHTNING,
        /** A monster's arrow or dart, as Delver draws its arrows. */
        ARROW,
        /** A spider's web shot. */
        WEB,
        /** A blink: a white streak. */
        BLINK,
        /** Vines along the ground. */
        VINES,
        /** A thrown item that isn't a dart or javelin: its own sprite, tumbling. */
        ITEM,
        /** A thrown dart or javelin: Delver's arrow look. */
        DART
    }

    /** What happens where it stops. */
    public enum Impact {
        /** Nothing (it lands, or it vanishes). */
        NONE,
        /** A burst of light and motes. */
        BURST,
        /** Glass breaking (a potion). */
        SHATTER,
        /** A thrown thing hits a wall or a creature. */
        THUD
    }

    /** Pictures in Delver's particle atlas (particles.png, 8 columns). */
    static final int TEX_FLARE = 1, TEX_ORB = 19, TEX_RING = 14, TEX_SPARKLE = 52, TEX_LEAF = 32, TEX_SMOKE = 88;
    /** Delver's arrow picture in the item atlas. */
    static final int TEX_ARROW = 73;
    /** Seconds the light at the impact lasts. */
    static final float FLASH_SECONDS = 0.28f;

    private final Kind kind;
    private final float[] px, py, pz, along;
    private final float seconds, arc;
    private final Impact impact;
    private final Color tint = new Color(Color.WHITE);
    private final boolean lit;

    private transient float time, trailTimer, flash = -1f;
    private final transient Vector3 direction = new Vector3(1f, 0f, 0f);
    /**
     * The path's z is the height the shot is drawn at. Delver draws beams and particle pictures
     * centred on their entity's z, but item pictures standing on a point 0.5 below it (that is
     * how floor items, at the floor's height + 0.5, rest on the floor); so a thrown item's z is
     * the path's plus this, which puts the middle of a small item on the path.
     */
    static final float ITEM_Z_BIAS = 0.35f;
    private float zBias;
    /** The drawn height now (the path's z). */
    private transient float drawnZ;

    /**
     * @param points  x, y, z of each corner of the path, in order (Delver world units)
     * @param seconds flight time
     * @param arc     how far above the straight path it rises mid-flight (thrown items)
     */
    BrogueShot(Kind kind, float[] points, float seconds, float arc, Color tint, Impact impact) {
        this.kind = kind;
        int n = points.length / 3;
        px = new float[n];
        py = new float[n];
        pz = new float[n];
        along = new float[n];
        for (int i = 0; i < n; i++) {
            px[i] = points[i * 3];
            py[i] = points[i * 3 + 1];
            pz[i] = points[i * 3 + 2];
            if (i > 0) {
                along[i] = along[i - 1] + (float) Math.sqrt(sq(px[i] - px[i - 1]) + sq(py[i] - py[i - 1]) + sq(pz[i] - pz[i - 1]));
            }
        }
        this.seconds = Math.max(0.01f, seconds);
        this.arc = arc;
        this.impact = impact;
        if (tint != null) {
            this.tint.set(tint);
        }
        this.tint.a = 1f;
        lit = kind != Kind.ITEM && kind != Kind.DART && kind != Kind.ARROW && kind != Kind.VINES;
        isSolid = false;
        isDynamic = true;
        floating = true;
        collision.set(0.05f, 0.05f, 0.05f);
        shadowType = ShadowType.NONE;
        color = new Color(this.tint);
        switch (kind) {
            case ARROW:
            case DART:
                // As Delver draws its own arrows (projectiles.Missile): the arrow picture as a beam.
                artType = ArtType.item;
                tex = TEX_ARROW;
                scale = 2f;
                DrawableBeam beam = new DrawableBeam(TEX_ARROW, ArtType.item);
                beam.size = kind == Kind.DART ? 2f : 2.4f;
                beam.beamCrossOffset = 0.016f;
                beam.centerOffset = 0f;
                drawable = beam;
                color = new Color(Color.WHITE);
                break;
            case ITEM:
                zBias = ITEM_Z_BIAS;
                break; // the caller gives it the item's own picture (useItemLook)
            default:
                artType = ArtType.particle;
                tex = TEX_FLARE;
                fullbrite = true;
                scale = kind == Kind.LIGHTNING ? 0.6f : kind == Kind.VINES ? 0.35f : kind == Kind.WEB ? 0.4f
                        : kind == Kind.BLINK ? 0.45f : 0.5f;
                if (kind == Kind.VINES) {
                    tex = TEX_LEAF;
                }
                break;
        }
        place(0f);
    }

    /** Gives a thrown item's shot the picture its floor item has. */
    void useItemLook(BrogueFloorItem look) {
        artType = look.artType;
        spriteAtlas = look.spriteAtlas;
        tex = look.tex;
        scale = look.scale;
        yOffset = look.yOffset;
        fullbrite = false;
        color = new Color(Color.WHITE);
    }

    private static float sq(float v) {
        return v * v;
    }

    @Override
    public HaloMode getHaloMode() {
        return lit && flash < 0f ? HaloMode.BOTH : HaloMode.NONE;
    }

    @Override
    public void tick(Level level, float delta) {
        if (!isActive) {
            return;
        }
        float dt = delta / 60f;
        xa = ya = za = 0f;
        if (flash >= 0f) {
            flash += dt;
            light(1f - flash / FLASH_SECONDS, 2.2f);
            if (flash >= FLASH_SECONDS) {
                isActive = false;
            }
            return;
        }
        time += dt;
        float s = Math.min(1f, time / seconds);
        place(s);
        if (kind == Kind.ITEM) {
            roll += 14f * delta;
        }
        trail(level, dt);
        if (lit) {
            light(1f, kind == Kind.LIGHTNING ? 3.2f : 2.4f);
        }
        updateDrawable();
        if (Launcher.testing()) {
            Launcher.shotInFlight(this, s);
        }
        if (s >= 1f) {
            arrive(level);
        }
    }

    /** Moves to the point a fraction {@code s} of the way along the path. */
    private void place(float s) {
        int n = px.length;
        float total = along[n - 1];
        float d = s * total;
        int i = 0;
        while (i < n - 2 && along[i + 1] < d) {
            i++;
        }
        float span = n > 1 ? along[i + 1] - along[i] : 0f;
        float f = span > 1e-5f ? (d - along[i]) / span : 1f;
        int j = Math.min(n - 1, i + 1);
        float nx = px[i] + (px[j] - px[i]) * f;
        float ny = py[i] + (py[j] - py[i]) * f;
        float nz = pz[i] + (pz[j] - pz[i]) * f + arc * 4f * s * (1f - s);
        if (s > 0f && Math.abs(nx - x) + Math.abs(ny - y) + Math.abs(nz - drawnZ) > 1e-4f) {
            direction.set(nx - x, ny - y, nz - drawnZ).nor();
        } else if (n > 1 && s == 0f) {
            direction.set(px[j] - px[i], py[j] - py[i], pz[j] - pz[i]).nor();
        }
        x = nx;
        y = ny;
        drawnZ = nz;
        z = nz + zBias;
        if (drawable instanceof DrawableBeam) {
            drawable.dir.set(direction.x, direction.z, direction.y); // Delver's drawables are x, up, y
        }
    }

    private void light(float strength, float range) {
        if (strength <= 0f) {
            return;
        }
        DynamicLight light = GlRenderer.getLight();
        if (light != null) {
            light.color.set(tint.r * strength, tint.g * strength, tint.b * strength);
            light.position.set(x, drawnZ, y);
            light.range = range;
        }
    }

    private void trail(Level level, float dt) {
        float every;
        switch (kind) {
            case MAGIC: every = 0.014f; break;
            case FIRE: every = 0.01f; break;
            case LIGHTNING: every = 0.006f; break;
            case WEB: every = 0.03f; break;
            case BLINK: every = 0.008f; break;
            case VINES: every = 0.02f; break;
            default: return;
        }
        trailTimer -= dt;
        while (trailTimer <= 0f) {
            trailTimer += every;
            spawnMote(level);
        }
    }

    /** No motes this close to the player's eye: right in front of the camera they would fill the view. */
    static final float NO_MOTES_NEAR_EYE = 0.9f;

    private void spawnMote(Level level) {
        com.interrupt.dungeoneer.entities.Player eye = Game.instance != null ? Game.instance.player : null;
        if (eye != null && Math.abs(eye.x - x) + Math.abs(eye.y - y) < NO_MOTES_NEAR_EYE) {
            return;
        }
        float jitter = kind == Kind.LIGHTNING ? 0.12f : 0.05f;
        float pz = drawnZ; // particles draw at their z
        Particle p = CachePools.getParticle(x + rand(jitter), y + rand(jitter), pz + rand(jitter), 0f, 0f, 0f, TEX_ORB, tint, true);
        p.floating = true;
        p.checkCollision = false;
        p.rotateAmount = Game.rand.nextFloat() * 0.5f;
        p.roll = Game.rand.nextFloat() * 360f;
        p.haloMode = HaloMode.CORONA_ONLY;
        switch (kind) {
            case FIRE:
                p.color.set(1f, 0.45f + Game.rand.nextFloat() * 0.4f, 0.1f, 1f);
                p.za = 0.003f + Game.rand.nextFloat() * 0.003f;
                p.lifetime = 12f + Game.rand.nextFloat() * 12f;
                p.scale = 0.45f;
                p.endScale = 0f;
                if (Game.rand.nextFloat() < 0.1f) {
                    Particle smoke = CachePools.getParticle(x, y, pz, 0f, 0f, 0f, TEX_SMOKE, new Color(0.2f, 0.18f, 0.17f, 1f), false);
                    smoke.floating = true;
                    smoke.checkCollision = false;
                    smoke.za = 0.002f;
                    smoke.lifetime = 26f;
                    smoke.scale = 0.18f;
                    smoke.startScale = smoke.scale;
                    smoke.endScale = 0.32f;
                    smoke.initialized = false;
                    smoke.haloMode = HaloMode.NONE;
                    level.SpawnNonCollidingEntity(smoke);
                }
                break;
            case LIGHTNING:
                p.tex = TEX_SPARKLE + Game.rand.nextInt(4);
                p.color.set(Math.min(1f, tint.r + 0.3f), Math.min(1f, tint.g + 0.3f), 1f, 1f);
                p.lifetime = 6f + Game.rand.nextFloat() * 8f;
                p.scale = 0.5f + Game.rand.nextFloat() * 0.4f;
                p.endScale = 0f;
                break;
            case VINES:
                p.tex = TEX_LEAF + Game.rand.nextInt(3);
                p.fullbrite = false;
                p.color.set(Color.WHITE);
                p.haloMode = HaloMode.NONE;
                p.lifetime = 40f + Game.rand.nextFloat() * 20f;
                p.scale = 0.6f;
                p.endScale = 0.2f;
                break;
            case BLINK:
                p.lifetime = 10f;
                p.scale = 0.6f;
                p.endScale = 0f;
                break;
            default:
                p.lifetime = 14f + Game.rand.nextFloat() * 14f;
                p.scale = kind == Kind.WEB ? 0.25f : 0.45f;
                p.endScale = 0f;
                break;
        }
        p.startScale = p.scale;
        p.initialized = false;
        level.SpawnNonCollidingEntity(p);
    }

    private static float rand(float spread) {
        return (Game.rand.nextFloat() - 0.5f) * 2f * spread;
    }

    private void arrive(Level level) {
        Vector3 at = new Vector3(x, y, drawnZ);
        switch (impact) {
            case BURST:
                burst(level, kind == Kind.LIGHTNING ? 14 : 10, kind == Kind.LIGHTNING ? TEX_SPARKLE : TEX_ORB, tint, true);
                Particle ring = new Particle(x, y, drawnZ, 0f, 0f, 0f, TEX_RING, tint, true);
                ring.checkCollision = false;
                ring.floating = true;
                ring.lifetime = 16f;
                ring.scale = 0.2f;
                ring.endScale = 2.6f;
                ring.initialized = false;
                ring.haloMode = HaloMode.CORONA_ONLY;
                level.SpawnNonCollidingEntity(ring);
                sound(impactSound(), at, 0.7f);
                break;
            case SHATTER:
                burst(level, 12, TEX_ORB, tint, false);
                sound("break/break_pottery_01.mp3,break/break_pottery_02.mp3,break/break_pottery_03.mp3", at, 0.8f);
                break;
            case THUD:
                burst(level, 4, TEX_ORB, new Color(0.55f, 0.5f, 0.45f, 1f), false);
                sound("clang.mp3,clang_02.mp3,clang_03.mp3,clang_04.mp3", at, 0.45f);
                break;
            default:
                break;
        }
        if (lit && impact == Impact.BURST) {
            flash = 0f;
            scale = 0f; // the head is gone; its light fades out
            updateDrawable();
        } else {
            isActive = false;
        }
    }

    private void burst(Level level, int count, int texture, Color c, boolean bright) {
        for (int i = 0; i < count; i++) {
            Particle p = CachePools.getParticle(x, y, drawnZ, rand(0.02f), rand(0.02f), Game.rand.nextFloat() * 0.025f,
                    texture + (texture == TEX_SPARKLE ? Game.rand.nextInt(4) : 0), c, bright);
            p.floating = !(!bright && texture == TEX_ORB);
            p.checkCollision = false;
            p.lifetime = 14f + Game.rand.nextFloat() * 16f;
            p.scale = bright ? 0.45f : 0.22f;
            p.endScale = 0f;
            p.startScale = p.scale;
            p.initialized = false;
            p.haloMode = bright ? HaloMode.CORONA_ONLY : HaloMode.NONE;
            level.SpawnNonCollidingEntity(p);
        }
    }

    private String impactSound() {
        switch (kind) {
            case FIRE:
                return "magic/mg_fire_impact_01.mp3,magic/mg_fire_impact_02.mp3,magic/mg_fire_impact_03.mp3,magic/mg_fire_impact_04.mp3";
            case LIGHTNING:
                return "magic/mg_ice_impact_01.mp3,magic/mg_ice_impact_02.mp3,magic/mg_ice_impact_03.mp3,magic/mg_ice_impact_04.mp3";
            default:
                return "mg_green_impact_01.mp3,mg_green_impact_02.mp3,mg_green_impact_03.mp3,mg_green_impact_04.mp3";
        }
    }

    /** The sound as it is fired. */
    String launchSound() {
        switch (kind) {
            case FIRE:
                return "magic/mg_fire_shoot_01.mp3,magic/mg_fire_shoot_02.mp3,magic/mg_fire_shoot_03.mp3,magic/mg_fire_shoot_04.mp3";
            case LIGHTNING:
                return "mg_light_shoot_01.mp3,mg_light_shoot_02.mp3,mg_light_shoot_03.mp3,mg_light_shoot_04.mp3";
            case ARROW:
                return "bow.mp3,bow_02.mp3,bow_03.mp3,bow_04.mp3";
            case ITEM:
            case DART:
            case WEB:
            case VINES:
                return "whoosh1.mp3,whoosh1_02.mp3,whoosh1_03.mp3,whoosh1_04.mp3";
            default:
                return "spell-missile-2.mp3,spell-missile-2_02.mp3,spell-missile-2_03.mp3,spell-missile-2_04.mp3";
        }
    }

    static void sound(String files, Vector3 at, float volume) {
        try {
            Audio.playPositionedSound(files, at, volume, 1f, 12f);
        } catch (RuntimeException ignored) {
            // sounds are optional
        }
    }

    /** True once it has arrived and its light has faded. */
    public boolean isDone() {
        return !isActive;
    }

    /** Where it is drawn now (for tests). */
    public Vector3 position() {
        return new Vector3(x, y, drawnZ);
    }

    public Kind kind() {
        return kind;
    }
}
