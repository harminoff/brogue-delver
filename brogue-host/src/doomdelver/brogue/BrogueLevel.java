package doomdelver.brogue;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.interrupt.dungeoneer.GameManager;
import com.interrupt.dungeoneer.entities.Door;
import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.dungeoneer.generator.DungeonGenerator;
import com.interrupt.dungeoneer.tiles.Tile;

import com.badlogic.gdx.graphics.Color;
import com.interrupt.dungeoneer.entities.ParticleEmitter;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.entities.Stairs;
import com.interrupt.managers.EntityManager;
import com.interrupt.dungeoneer.entities.items.Weapon;
import com.interrupt.utils.JsonUtil;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * A Delver level whose layout is Brogue's current depth, built live from the bridge.
 * Named by {@code "class"} in the Brogue data folder's dungeons.dat.
 *
 * <p>{@link #load(Level.Source)} replaces Delver's static-level load: instead of reading a
 * .bin it builds the tiles from Brogue, then runs the same setup Delver gives static levels
 * (prefabs, wall decoration, markers to entities, init, map texture). After every Brogue turn,
 * {@link #syncFromBrogue} brings the presentation up to date.
 */
public class BrogueLevel extends Level {
    /** Uniform ceiling height (Delver units); a single ceiling avoids floating wall strips. */
    public float ceilingHeight = 0.8f;

    private transient BrogueSnapshot snapshot;
    private transient int builtDepth;
    private transient Array<BrogueDoor> doors = new Array<BrogueDoor>();
    /** Proxies for the creatures Brogue currently shows the player, by Brogue entity id. */
    private transient Map<Long, BrogueCreature> creatures = new HashMap<Long, BrogueCreature>();
    /** Proxies for floor items the player has seen, by Brogue item id. */
    private transient Map<Long, BrogueFloorItem> floorItems = new HashMap<Long, BrogueFloorItem>();
    private transient Set<Long> seenItems = new HashSet<Long>();
    /** Floor items seen on each depth, kept across rebuilds so revisited depths remember them. */
    private transient Map<Integer, Set<Long>> seenItemsByDepth = new HashMap<Integer, Set<Long>>();
    private static final Map<Integer, String> MONSTER_NAMES = new HashMap<Integer, String>();

    /** What each built cell looks like ({@link BrogueMapBuilder#cellKey}); a changed key means rebuild that cell. */
    private transient long[] cellKeys;
    /** Prop entities by cell index (statues, altars, cages, plants, levers…); a prefab group's parts are all listed. */
    private transient Map<Integer, java.util.List<Entity>> props = new HashMap<Integer, java.util.List<Entity>>();
    /** Fire shown on cells Brogue says are burning, by cell index. */
    private transient Map<Integer, BrogueFire> fires = new HashMap<Integer, BrogueFire>();
    /** Gas shown on cells with Brogue gas, by cell index. */
    private transient Map<Integer, ParticleEmitter> gases = new HashMap<Integer, ParticleEmitter>();
    /** Door looks from the theme, kept for doors Brogue reveals later (secret doors). */
    private transient Array<Door> doorLooks = new Array<Door>();
    /** This depth's vaulted ceilings, uneven floors and daises (see {@link BrogueRelief}). */
    private transient BrogueRelief relief;
    /** Cells rebuilt since this depth was built, and in the last turn (for logs and checks). */
    private transient int terrainChanges, lastTerrainChanges;

    /** Most fire and gas cells shown at once, to keep big fires and clouds cheap. */
    public int maxFires = 48, maxGasCells = 140;

    /** This depth's projectiles in flight and the hits, deaths and landings waiting on them. */
    private transient BrogueShots shots = new BrogueShots();
    /** Thrown items still in the air: their floor pictures appear when they land. */
    private transient Set<Long> landing = new HashSet<Long>();

    public BrogueLevel() {
        generated = false;
        spawnMonsters = false;
    }

    /**
     * Delver is starting a game in a save slot (New Game, Continue, or the next run after a
     * death): continue the slot's Brogue save if it has one, otherwise start a new Brogue game,
     * then build Brogue's current depth.
     */
    @Override
    public void load(Level.Source source) {
        Game game = Game.instance;
        int slot = game != null ? game.getSaveSlot() : 0;
        boolean continuing = BrogueSession.enter(Game.getFile("save/" + slot + "/").path());
        if (game != null) {
            ensureBroguePlayer(game);
        }
        build(source, BrogueSnapshot.capture());
        BrogueSession.finishLoad();
        if (continuing) {
            Game.ShowMessage("Depth " + builtDepth, 4f);
        }
    }

    /** Delver marks a level for saving on every tick; this one never is (see {@link #build}). */
    @Override
    public void tick(float delta) {
        shots().tick(delta / 60f); // before Delver's own tick, so what it spawns ticks this frame
        super.tick(delta);
        needsSaving = false;
    }

    BrogueShots shots() {
        if (shots == null) {
            shots = new BrogueShots();
        }
        return shots;
    }

    /**
     * Delver writes player.dat without the class name, so a continued game reads back a plain
     * Player. Everything that matters lives in Brogue; make a fresh BroguePlayer from the mod's
     * player.dat and keep only where the view was turned.
     */
    private static void ensureBroguePlayer(Game game) {
        Player loaded = game.player;
        if (loaded == null || loaded instanceof BroguePlayer) {
            return;
        }
        Player fresh = null;
        try {
            fresh = JsonUtil.fromJson(Player.class, Game.findInternalFileInMods("data/player.dat"));
        } catch (RuntimeException e) {
            Launcher.log("Could not read data/player.dat: " + e);
        }
        if (!(fresh instanceof BroguePlayer)) {
            fresh = new BroguePlayer();
        }
        fresh.rot = loaded.rot;
        fresh.yrot = loaded.yrot;
        fresh.levelNum = loaded.levelNum;
        fresh.saveVersion = loaded.saveVersion;
        fresh.randomSeed = loaded.randomSeed;
        game.player = fresh;
        Launcher.log("Continued game: replaced the loaded " + loaded.getClass().getSimpleName() + " with a BroguePlayer");
    }

    /**
     * Brogue moved the player to another depth: throw away this depth's tiles and entities and
     * build the new one in place. Brogue keeps every visited depth itself, so going back up
     * rebuilds from Brogue's remembered state; Delver's own level saving isn't involved.
     */
    public void rebuild(BrogueSnapshot latest) {
        disposeAll(entities);
        disposeAll(non_collidable_entities);
        disposeAll(static_entities);
        up = null;
        down = null;
        build(Level.Source.LEVEL_START, latest);
    }

    private static void disposeAll(Array<Entity> list) {
        if (list == null) {
            return;
        }
        for (Entity e : list) {
            if (e != null) {
                e.onDispose();
            }
        }
        list.clear();
    }

    private void build(Level.Source source, BrogueSnapshot latest) {
        // Brogue saves the game itself (BrogueSession.save). Delver must not save this level:
        // with no level file, Continue calls load() again, which rebuilds it from Brogue.
        needsSaving = false;
        isLoaded = true;
        entities = new Array<Entity>();
        non_collidable_entities = new Array<Entity>();
        static_entities = new Array<Entity>();
        doors = new Array<BrogueDoor>();
        creatures = new HashMap<Long, BrogueCreature>();
        floorItems = new HashMap<Long, BrogueFloorItem>();
        props = new HashMap<Integer, java.util.List<Entity>>();
        fires = new HashMap<Integer, BrogueFire>();
        gases = new HashMap<Integer, ParticleEmitter>();
        terrainChanges = 0;
        lastTerrainChanges = 0;
        shots().clear(); // shots from the depth before must not land here
        landing = new HashSet<Long>();
        lightMap = null; // a new depth: its light and what was seen start over
        lastSeenLight = null;
        seenLight = null;
        if (seenItemsByDepth == null) {
            seenItemsByDepth = new HashMap<Integer, Set<Long>>();
        }
        seenItems = seenItemsByDepth.get(latest.depth());
        if (seenItems == null) {
            // First build of this depth in this Delver game: a new depth, or any depth after a
            // continue (Brogue's item ids are new then). Brogue's map remembers items on cells
            // the player has seen, so count those as seen.
            seenItems = new HashSet<Long>();
            seenItemsByDepth.put(latest.depth(), seenItems);
            for (int i = 0; i < latest.itemCount; i++) {
                int x = (int) latest.item(i, BrogueNative.IT_X), y = (int) latest.item(i, BrogueNative.IT_Y);
                if (latest.item(i, BrogueNative.IT_CARRIED) == 0 && latest.inBounds(x, y)
                        && latest.has(x, y, BrogueNative.DISCOVERED)) {
                    seenItems.add(latest.item(i, BrogueNative.IT_ID));
                }
            }
        }

        snapshot = latest;
        builtDepth = snapshot.depth();
        dungeonLevel = builtDepth;
        levelName = "Depth " + builtDepth;
        BrogueMapBuilder builder = new BrogueMapBuilder(snapshot, ceilingHeight);
        // This depth's heights, fixed from its layout now so later changes rebuild cells the same.
        relief = BrogueRelief.compute(snapshot, builder, BrogueSession.seed());
        builder.withRelief(relief);
        BrogueMapBuilder.Result built = builder.build(this);
        cellKeys = new long[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                cellKeys[x + y * width] = builder.cellKey(x, y);
            }
        }
        Launcher.log("Built Brogue depth " + builtDepth + " (" + width + "x" + height + "): " + built
                + "; player at (" + snapshot.playerX() + "," + snapshot.playerY() + ")");
        // In the test modes: a top-down view of what was built, in the working folder, for
        // checking against Brogue.
        if (Launcher.testing()) {
            Gdx.files.local("brogue-seed" + BrogueSession.seed() + "-depth" + builtDepth + ".txt")
                    .writeString(BrogueMapBuilder.asciiMap(this, built), false);
        }

        // The rest mirrors Level.load for a static (non-generated) level.
        genTheme = DungeonGenerator.GetGenData(theme);
        loadSurprises(genTheme);
        Tile.solidWall.wallTex = (byte) defaultWallTex;
        Tile.solidWall.wallBottomTex = (byte) defaultWallTex;
        Tile.solidWall.ceilTex = (byte) defaultCeilTex;
        Tile.solidWall.floorTex = (byte) defaultFloorTex;
        initPrefabs(Level.Source.LEVEL_START);
        decorateLevel();

        Boolean[] canMakeTrap = new Boolean[width * height];
        Arrays.fill(canMakeTrap, Boolean.FALSE); // Brogue owns traps
        addEntitiesFromMarkers(editorMarkers, new Array<Vector2>(), canMakeTrap, new Array<Vector2>(), genTheme, 0, 0);
        doorLooks = new Array<Door>();
        if (genTheme != null && genTheme.doors != null) {
            doorLooks.addAll(genTheme.doors);
        }
        for (BrogueMapBuilder.Prop p : built.props) {
            spawnProp(p);
        }
        for (int[] cell : built.doorCells) {
            spawnDoor(cell[0], cell[1]);
        }
        for (int[] cell : built.stairsCells) {
            spawnStairs(cell[0], cell[1], cell[2] == 1);
        }
        init(source);
        // Stairs.init registers itself as this level's up/down stairs, and Delver then places and
        // turns the player at the up stairs on level start. Brogue places the player instead.
        up = null;
        down = null;
        syncFromBrogue(snapshot, null);

        genTheme = null;
        if (source != Level.Source.EDITOR) {
            editorMarkers.clear();
            GameManager.renderer.makeMapTextureForLevel(this);
        }
    }

    /** Like Delver's door marker, but a {@link BrogueDoor} that only Brogue opens. */
    private void spawnDoor(int x, int y) {
        Door look = null;
        if (doorLooks != null && doorLooks.size > 0) {
            look = doorLooks.get(Game.rand.nextInt(doorLooks.size));
        }
        if (look == null) {
            look = new Door(x + 0.5f, y + 0.5f, 10);
        }
        BrogueDoor door = new BrogueDoor(look);
        door.cellX = x;
        door.cellY = y;
        door.x = x + 0.5f;
        door.y = y + 0.5f;
        door.z = getTile(x, y).getFloorHeight(door.x, door.y) + 0.5f;
        SpawnEntity(door);
        door.placeFromPrefab(this);
        doors.add(door);
    }

    /**
     * The Delver look standing in for a Brogue feature; purely visual. A prefab ("Category/Name")
     * or a look built here ("#lever" …). Every entity it adds is remembered, including a prefab
     * group's parts (a group hands them to the level and switches itself off), so
     * {@link #removeProp} can take all of them away again.
     */
    private void spawnProp(BrogueMapBuilder.Prop p) {
        int x = p.x, y = p.y;
        Tile t = getTileOrNull(x, y);
        float floor = t != null && isOpen(t) ? BrogueMapBuilder.centreFloor(t) : -0.5f;
        java.util.List<Entity> parts = new java.util.ArrayList<Entity>();
        if (p.look.startsWith("#")) {
            parts.addAll(BrogueLooks.make(p.look, x, y, floor, ceilingHeight, p.facing));
        } else {
            String[] name = p.look.split("/", 2);
            Entity prop = EntityManager.instance.getEntity(name[0], name[1]);
            if (prop != null) {
                prop.x = x + 0.5f;
                prop.y = y + 0.5f;
                prop.z = floor + 0.5f;
                parts.add(prop);
            }
        }
        java.util.List<Entity> spawned = new java.util.ArrayList<Entity>();
        for (Entity e : parts) {
            e.isSolid = false; // Brogue keeps the player out of solid cells
            e.updateDrawable();
            if (!e.isDynamic && e.drawable instanceof com.interrupt.dungeoneer.gfx.drawables.DrawableMesh
                    && ((com.interrupt.dungeoneer.gfx.drawables.DrawableMesh) e.drawable).isStaticMesh) {
                // Delver draws static meshes only in each chunk's merged mesh, built from the
                // level's static entities (the chunk is rebuilt after a terrain change).
                e.init(this, Level.Source.SPAWNED);
                static_entities.add(e);
                addEntityToStaticSpatialHash(e);
            } else {
                SpawnEntity(e);
            }
            spawned.add(e);
            if (e instanceof com.interrupt.dungeoneer.entities.Group) {
                spawned.addAll(groupParts((com.interrupt.dungeoneer.entities.Group) e));
            }
        }
        if (!spawned.isEmpty()) {
            props.put(x + y * width, spawned);
        }
    }

    private static java.util.List<Entity> groupParts(com.interrupt.dungeoneer.entities.Group g) {
        java.util.List<Entity> all = new java.util.ArrayList<Entity>();
        for (Entity e : g.entities) {
            all.add(e);
            if (e instanceof com.interrupt.dungeoneer.entities.Group) {
                all.addAll(groupParts((com.interrupt.dungeoneer.entities.Group) e));
            }
        }
        return all;
    }

    /** Takes away everything a prop added; true if that included a light (lighting must be redone). */
    private boolean removeProp(int index) {
        java.util.List<Entity> old = props.remove(index);
        boolean light = false;
        if (old != null) {
            for (Entity e : old) {
                e.isActive = false;
                light |= e instanceof com.interrupt.dungeoneer.entities.Light;
            }
            for (Entity e : old) {
                if (!e.isDynamic) {
                    static_entities.removeValue(e, true);
                }
            }
        }
        return light;
    }

    /**
     * Rebuilds every cell whose look changed this turn: secret doors found, grass burned to
     * ash, floods, collapsing bridges, tunnels, opened cages. Tiles, doors and props on those
     * cells are replaced and the renderer rebuilds the chunks around them.
     */
    private void updateTerrain(BrogueSnapshot s) {
        BrogueMapBuilder builder = new BrogueMapBuilder(s, ceilingHeight).withRelief(relief);
        int changed = 0;
        boolean wallsChanged = false, lightsChanged = false;
        StringBuilder what = new StringBuilder();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = x + y * width;
                long key = builder.cellKey(x, y);
                if (key == cellKeys[i]) {
                    continue;
                }
                changed++;
                boolean stillWall = BrogueMapBuilder.isWallKey(cellKeys[i]) && BrogueMapBuilder.isWallKey(key);
                wallsChanged |= BrogueMapBuilder.isWallKey(cellKeys[i]) != BrogueMapBuilder.isWallKey(key);
                cellKeys[i] = key;
                if (changed <= 3) {
                    what.append(what.length() > 0 ? "; " : "").append("(").append(x).append(',').append(y).append(") ")
                            .append(s.layerName(x, y, BrogueNative.C_DUNGEON)).append('/')
                            .append(s.layerName(x, y, BrogueNative.C_LIQUID)).append('/')
                            .append(s.layerName(x, y, BrogueNative.C_SURFACE));
                }

                // A wall that stays a wall (a lever found or pulled) keeps its decorated solid tile.
                Tile t = stillWall ? tiles[i] : builder.tileFor(x, y);
                tiles[i] = t;
                if (t != null && !stillWall) {
                    t.init(Level.Source.LEVEL_START);
                }
                BrogueDoor door = doorAt(x, y);
                boolean isDoor = t != null && s.has(x, y, BrogueNative.DOOR);
                if (isDoor && door == null) {
                    spawnDoor(x, y);
                } else if (!isDoor && door != null) {
                    door.isActive = false;
                    doors.removeValue(door, true);
                }
                lightsChanged |= removeProp(i);
                BrogueMapBuilder.Prop prop = builder.propFor(x, y);
                if (prop != null) {
                    spawnProp(prop);
                    java.util.List<Entity> added = props.get(i);
                    if (added != null) {
                        for (Entity e : added) {
                            lightsChanged |= e instanceof com.interrupt.dungeoneer.entities.Light;
                        }
                    }
                }
                if (GameManager.renderer != null) {
                    GameManager.renderer.refreshChunksNear(x + 0.5f, y + 0.5f, 1.5f);
                }
            }
        }
        if (changed > 0) {
            if (wallsChanged || lightsChanged) {
                // A wall opened or closed, or a prop's light came or went: redo the static lights.
                cleanupLightCache();
                updateLights(Level.Source.LEVEL_START);
            }
            mapIsDirty = true;
            terrainChanges += changed;
            Launcher.trace("terrain: " + changed + " cell(s) changed" + (wallsChanged ? ", walls changed" : "") + ": " + what
                    + (changed > 3 ? "; …" : ""));
        }
        lastTerrainChanges = changed;
    }

    /** Delver fire on the cells Brogue says are burning and the player can see. */
    private void syncFire(BrogueSnapshot s) {
        Set<Integer> burning = new HashSet<Integer>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (s.has(x, y, BrogueNative.FIRE) && s.has(x, y, BrogueNative.VISIBLE) && isOpenCell(x, y)) {
                    burning.add(x + y * width);
                }
            }
        }
        Iterator<Map.Entry<Integer, BrogueFire>> it = fires.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, BrogueFire> e = it.next();
            if (!burning.contains(e.getKey())) {
                e.getValue().isActive = false;
                it.remove();
            }
        }
        for (Integer i : burning) {
            if (fires.containsKey(i) || fires.size() >= maxFires) {
                continue;
            }
            int x = i % width, y = i / width;
            BrogueFire fire = BrogueFire.create(fires.size() % 4 == 0); // a crackle for every fourth flame
            fire.cellX = x;
            fire.cellY = y;
            fire.x = x + 0.5f;
            fire.y = y + 0.5f;
            fire.z = BrogueMapBuilder.centreFloor(tiles[i]) + 0.5f;
            SpawnEntity(fire);
            fires.put(i, fire);
        }
    }

    /** Smoke tinted with Brogue's gas colour on visible gas cells; denser gas puffs faster. */
    private void syncGas(BrogueSnapshot s) {
        Map<Integer, Integer> volume = new HashMap<Integer, Integer>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int v = s.cell(x, y, BrogueNative.C_GAS_VOLUME);
                if (v > 0 && s.has(x, y, BrogueNative.GAS) && s.has(x, y, BrogueNative.VISIBLE) && isOpenCell(x, y)) {
                    volume.put(x + y * width, v);
                }
            }
        }
        Iterator<Map.Entry<Integer, ParticleEmitter>> it = gases.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, ParticleEmitter> e = it.next();
            if (!volume.containsKey(e.getKey())) {
                e.getValue().isActive = false;
                it.remove();
            }
        }
        for (Map.Entry<Integer, Integer> e : volume.entrySet()) {
            int i = e.getKey(), x = i % width, y = i / width;
            ParticleEmitter gas = gases.get(i);
            if (gas == null) {
                if (gases.size() >= maxGasCells) {
                    continue;
                }
                gas = new ParticleEmitter();
                gas.particleStartTex = 18; // Delver's puff/smoke frames in the particle atlas
                gas.particleEndTex = 23;
                gas.particleLifetime = 60f;
                gas.particleRandomLifetime = 20f;
                gas.particlesCollide = false;
                gas.particlesFloat = true;
                gas.particlesFullbrite = true;
                gas.particleSpread.set(0.45f, 0.45f, 0.25f);
                gas.particleVelocity.set(0f, 0f, 0.003f);
                gas.particleRandomVelocity.set(0.004f, 0.004f, 0.002f);
                gas.particleSpawnCount = 1;
                gas.particleStartScale = 0.9f;
                gas.particleEndScale = 1.6f;
                gas.blendMode = Entity.BlendMode.ALPHA; // see-through puffs that fade out
                gas.particleEndColor = new Color();
                gas.isSolid = false;
                gas.x = x + 0.5f;
                gas.y = y + 0.5f;
                gas.z = BrogueMapBuilder.centreFloor(tiles[i]) + 0.35f;
                SpawnEntity(gas);
                gases.put(i, gas);
            }
            Color tint = gasColor(s, x, y);
            gas.particleColor.set(tint.r, tint.g, tint.b, 0.4f);
            gas.particleEndColor.set(tint.r, tint.g, tint.b, 0f);
            gas.particleSpawnInterval = Math.max(4f, 40f - e.getValue()); // thicker gas, more smoke
        }
    }

    private static Color gasColor(BrogueSnapshot s, int x, int y) {
        int rgb = s.cell(x, y, BrogueNative.C_GAS_COLOR);
        if (rgb != 0) {
            return new Color(((rgb >> 16) & 0xff) / 255f, ((rgb >> 8) & 0xff) / 255f, (rgb & 0xff) / 255f, 1f);
        }
        String gas = s.layerName(x, y, BrogueNative.C_GAS);
        if (gas == null) {
            return new Color(0.7f, 0.7f, 0.7f, 1f);
        }
        if (gas.startsWith("POISON")) {
            return new Color(0.55f, 0.85f, 0.2f, 1f); // caustic
        }
        if (gas.startsWith("CONFUSION")) {
            return new Color(0.7f, 0.45f, 0.95f, 1f);
        }
        if (gas.startsWith("PARALYSIS")) {
            return new Color(0.95f, 0.55f, 0.75f, 1f);
        }
        if (gas.startsWith("DARKNESS")) {
            return new Color(0.08f, 0.08f, 0.12f, 1f);
        }
        if (gas.startsWith("HEALING")) {
            return new Color(1f, 0.4f, 0.5f, 1f);
        }
        return new Color(0.75f, 0.75f, 0.75f, 1f); // methane, rot, steam…
    }

    /** {cells rebuilt this depth, cells rebuilt last turn, fires shown, gas cells shown}. */
    public int[] effectsReport() {
        return new int[] {terrainChanges, lastTerrainChanges, fires.size(), gases.size()};
    }

    /**
     * Cells whose built look differs from what this Brogue state says they should look like
     * (0 when the terrain is in sync).
     */
    public int terrainMismatches(BrogueSnapshot s) {
        BrogueMapBuilder builder = new BrogueMapBuilder(s, ceilingHeight).withRelief(relief);
        int wrong = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (builder.cellKey(x, y) != cellKeys[x + y * width]) {
                    wrong++;
                }
            }
        }
        return wrong;
    }

    /** Delver's stairs look on a Brogue stairs cell; only Brogue uses them. */
    private void spawnStairs(int x, int y, boolean down) {
        Stairs.StairDirection direction = down ? Stairs.StairDirection.down : Stairs.StairDirection.up;
        Stairs template = genTheme == null ? null : (down ? genTheme.exitDown : genTheme.exitUp);
        BrogueStairs stairs = BrogueStairs.create(template, direction);
        Tile t = getTile(x, y);
        stairs.x = x + 0.5f;
        stairs.y = y + 0.5f;
        stairs.z = down ? t.getFloorHeight(stairs.x, stairs.y) : t.ceilHeight; // as Delver's stair markers
        SpawnEntity(stairs);
    }

    /** The Brogue state this level last showed. */
    public BrogueSnapshot snapshot() {
        return snapshot;
    }

    /** The depth these tiles were built from. */
    public int builtDepth() {
        return builtDepth;
    }

    /**
     * Updates the presentation to a newer Brogue state of the same depth: doors, the creatures
     * Brogue shows the player, floor items the player has seen, and the turn's hits and deaths.
     *
     * @param turn the action that led here, for its events; null when there was none
     */
    public void syncFromBrogue(BrogueSnapshot latest, BrogueTurn turn) {
        BrogueSnapshot before = snapshot;
        snapshot = latest;
        if (latest.depth() != builtDepth) {
            return; // a different depth: BroguePlayer rebuilds the level instead
        }
        // Shots first, planned on the level as it was (the wall a bolt hits is still standing).
        BrogueShots.Outcome outcome = shots().play(this, turn, before, latest);
        landing.addAll(outcome.landing);
        if (outcome.worldDelay > 0f) {
            // What the shots did to the dungeon (fire, gas, dug walls, light) shows when they arrive.
            shots().at(outcome.worldDelay, new Runnable() {
                @Override
                public void run() {
                    if (snapshot != null && snapshot.depth() == builtDepth) {
                        syncWorld(snapshot); // the newest state, should another turn have come since
                    }
                }
            });
        } else {
            syncWorld(latest);
        }
        syncCreatures(latest, outcome);
        syncFloorItems(latest);
    }

    /** Terrain, fire, gas, doors and light from Brogue's state. */
    private void syncWorld(BrogueSnapshot s) {
        if (cellKeys != null) {
            updateTerrain(s);
        }
        syncFire(s);
        syncGas(s);
        for (BrogueDoor door : doors) {
            String dungeon = s.layerName(door.cellX, door.cellY, BrogueNative.C_DUNGEON);
            door.setBrogueOpen("OPEN_DOOR".equals(dungeon));
        }
        updateLightMap(s);
    }

    /** The proxy shown now for a Brogue creature, or null. */
    BrogueCreature creatureProxy(long id) {
        return creatures.get(Long.valueOf(id));
    }

    /** A thrown item reached the floor: show its floor picture. */
    void itemLanded(long id) {
        if (landing.remove(Long.valueOf(id)) && snapshot != null && snapshot.depth() == builtDepth) {
            syncFloorItems(snapshot);
        }
    }

    // --- Lighting: Brogue's light map ---

    /**
     * Brogue's light value that shows as the texture's full colour. Brogue multiplies its own,
     * darker, base colours by light/100, and in play its light runs around 120–300 near the
     * player on the first depths, less as its miner's light weakens deeper down; so full
     * brightness sits near the top of that range and light falls off from the player.
     */
    static final float LIGHT_FULL = 230f;
    /** Remembered (seen, not in view now) cells: their light when last seen, dimmed and cooled. */
    static final float REMEMBER_DIM = 0.42f;
    private static final float[] REMEMBER_TINT = {0.78f, 0.84f, 1.0f};
    /** A cell Brogue marks discovered without a light we saw (a depth rebuilt from a save). */
    private static final float[] REMEMBERED_DEFAULT = {0.3f, 0.3f, 0.32f};
    /** Magic-mapped but never seen: Brogue's faint purple. */
    private static final float[] MAGIC_MAPPED_LIGHT = {0.1f, 0.07f, 0.16f};
    /** Never seen: almost black, so the shapes just show. */
    private static final float[] UNSEEN_LIGHT = {0.035f, 0.035f, 0.04f};
    /** A cell whose shown light changes by more than this rebuilds its chunk. */
    static final float LIGHT_CHANGE = 0.03f;
    private static final int CHUNK = 17; // Delver's world chunk size

    /** The light shown on each cell (r, g, b, 0..1); replaced whole, never edited, as Delver may read it while building chunks. */
    private transient volatile float[] lightMap;
    /** Each cell's light when last in view; and whether it has been. */
    private transient float[] lastSeenLight;
    private transient boolean[] seenLight;
    /** Open cells, for blending light without letting it through walls. */
    private transient volatile boolean[] lightOpen;

    /**
     * Works out the light shown on every cell from Brogue's light map and what the player has
     * seen, and rebuilds the chunks whose light changed. Without Brogue's light (an older bridge)
     * the level keeps Delver's own lights.
     */
    private void updateLightMap(BrogueSnapshot s) {
        if (s.light(0, 0, 0) < 0 || s.width != width || s.height != height) {
            lightMap = null;
            return;
        }
        int n = width * height;
        float[] old = lightMap;
        boolean first = old == null || old.length != n * 3 || lastSeenLight == null;
        if (first) {
            lastSeenLight = new float[n * 3];
            seenLight = new boolean[n];
        }
        float[] next = new float[n * 3];
        boolean[] open = new boolean[n];
        int chunksX = (width + CHUNK - 1) / CHUNK, chunksY = (height + CHUNK - 1) / CHUNK;
        boolean[] dirty = new boolean[chunksX * chunksY];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = x + y * width;
                open[i] = isOpenCell(x, y);
                for (int ch = 0; ch < 3; ch++) {
                    float v;
                    if (s.has(x, y, BrogueNative.VISIBLE)) {
                        v = Math.min(1f, Math.max(0f, s.light(x, y, ch) / LIGHT_FULL));
                        lastSeenLight[i * 3 + ch] = v;
                        seenLight[i] = true;
                    } else if (seenLight[i]) {
                        v = lastSeenLight[i * 3 + ch] * REMEMBER_DIM * REMEMBER_TINT[ch];
                    } else if (s.has(x, y, BrogueNative.DISCOVERED)) {
                        v = REMEMBERED_DEFAULT[ch];
                    } else if (s.has(x, y, BrogueNative.MAGIC_MAPPED)) {
                        v = MAGIC_MAPPED_LIGHT[ch];
                    } else {
                        v = UNSEEN_LIGHT[ch];
                    }
                    next[i * 3 + ch] = v;
                    if (!first && Math.abs(v - old[i * 3 + ch]) > LIGHT_CHANGE) {
                        // A vertex blends the cells around it, so a change reaches the next chunk too.
                        for (int dy = -1; dy <= 1; dy++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                int cx = Math.min(chunksX - 1, Math.max(0, (x + dx) / CHUNK));
                                int cy = Math.min(chunksY - 1, Math.max(0, (y + dy) / CHUNK));
                                dirty[cx + cy * chunksX] = true;
                            }
                        }
                    }
                }
            }
        }
        lightOpen = open;
        lightMap = next;
        if (!first && GameManager.renderer != null) {
            int rebuilt = 0;
            for (int cy = 0; cy < chunksY; cy++) {
                for (int cx = 0; cx < chunksX; cx++) {
                    if (dirty[cx + cy * chunksX]) {
                        GameManager.renderer.refreshChunksNear(cx * CHUNK + CHUNK / 2f, cy * CHUNK + CHUNK / 2f, 0f);
                        rebuilt++;
                    }
                }
            }
            lastLightChunks = rebuilt;
            if (rebuilt > 0) {
                Launcher.trace("light: " + rebuilt + " chunk(s) rebuilt");
            }
        }
    }

    /** Chunks rebuilt for light in the last turn (for logs). */
    private transient int lastLightChunks;

    int lastLightChunks() {
        return lastLightChunks;
    }

    /**
     * The light Delver draws with at a point: Brogue's light map, blended between the centres of
     * the open cells around it (walls don't pass light from one side to the other).
     */
    @Override
    public Color getLightColorAt(float x, float y, float z, com.badlogic.gdx.math.Vector3 normal, Color c) {
        float[] map = lightMap;
        boolean[] open = lightOpen;
        if (map == null || open == null) {
            return super.getLightColorAt(x, y, z, normal, c);
        }
        float fx = x - 0.5f, fy = y - 0.5f;
        int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
        float tx = fx - x0, ty = fy - y0;
        float r = 0f, g = 0f, b = 0f, weight = 0f;
        float wr = 0f, wg = 0f, wb = 0f, wallWeight = 0f;
        for (int k = 0; k < 4; k++) {
            int cx = x0 + (k & 1), cy = y0 + (k >> 1);
            if (cx < 0 || cy < 0 || cx >= width || cy >= height) {
                continue;
            }
            float w = ((k & 1) == 1 ? tx : 1f - tx) * ((k >> 1) == 1 ? ty : 1f - ty) + 1e-4f;
            int i = (cx + cy * width) * 3;
            if (open[cx + cy * width]) {
                r += map[i] * w;
                g += map[i + 1] * w;
                b += map[i + 2] * w;
                weight += w;
            } else {
                wr += map[i] * w;
                wg += map[i + 1] * w;
                wb += map[i + 2] * w;
                wallWeight += w;
            }
        }
        if (weight > 0f) {
            c.set(r / weight, g / weight, b / weight, 1f);
        } else if (wallWeight > 0f) {
            c.set(wr / wallWeight, wg / wallWeight, wb / wallWeight, 1f);
        } else {
            c.set(UNSEEN_LIGHT[0], UNSEEN_LIGHT[1], UNSEEN_LIGHT[2], 1f);
        }
        return c;
    }

    /**
     * One proxy per creature Brogue shows directly. A proxy appears where Brogue first shows the
     * creature, glides as it moves, and goes when Brogue stops showing it (out of sight) or it
     * dies (with Delver's death visuals, when the shot that killed it arrives).
     */
    private void syncCreatures(BrogueSnapshot s, BrogueShots.Outcome outcome) {
        Set<Long> died = outcome.died;
        Set<Long> shown = new HashSet<Long>();
        for (int i = 0; i < s.creatureCount; i++) {
            long id = s.creature(i, BrogueNative.CR_ID);
            if (id == BrogueNative.PLAYER_ENTITY_ID || s.creature(i, BrogueNative.CR_ALIVE) == 0
                    || s.creature(i, BrogueNative.CR_VISIBILITY) != BrogueNative.VISIBILITY_DIRECT) {
                continue;
            }
            int x = (int) s.creature(i, BrogueNative.CR_X), y = (int) s.creature(i, BrogueNative.CR_Y);
            int look = (int) s.creature(i, BrogueNative.CR_PRESENTATION_KIND);
            BrogueCreature c = creatures.get(id);
            if (c != null && c.brogueKind != look) { // hallucination or polymorph changed its look
                c.isActive = false;
                c = null;
            }
            if (c == null) {
                String name = monsterName(look);
                c = BrogueCreature.create(BrogueStandIns.monster(name));
                c.brogueId = id;
                c.brogueKind = look;
                c.brogueName = name;
                c.name = name;
                if (s.creature(i, BrogueNative.CR_LARGE) != 0) {
                    c.scale *= 1.2f;
                }
                c.placeAt(this, x, y);
                SpawnEntity(c);
                creatures.put(id, c);
            } else {
                Float delay = outcome.moveDelay.get(id);
                if (delay == null || delay.floatValue() <= 0f) {
                    c.moveTo(this, x, y);
                } else { // it moved after a shot: it waits for the shot to arrive
                    final BrogueCreature mover = c;
                    final int toX = x, toY = y;
                    shots().at(delay.floatValue(), new Runnable() {
                        @Override
                        public void run() {
                            if (mover.isActive) {
                                mover.moveTo(BrogueLevel.this, toX, toY);
                            }
                        }
                    });
                }
            }
            shown.add(id);
        }
        Iterator<Map.Entry<Long, BrogueCreature>> it = creatures.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, BrogueCreature> e = it.next();
            if (!shown.contains(e.getKey())) {
                if (died.contains(e.getKey())) {
                    final BrogueCreature dying = e.getValue();
                    Float delay = outcome.deathDelay.get(e.getKey());
                    if (delay == null || delay.floatValue() <= 0f) {
                        dying.showDeath(this);
                    } else {
                        shots().at(delay.floatValue(), new Runnable() {
                            @Override
                            public void run() {
                                if (dying.isActive) {
                                    dying.showDeath(BrogueLevel.this);
                                }
                            }
                        });
                    }
                } else {
                    e.getValue().isActive = false;
                }
                it.remove();
            }
        }
    }

    /** Floor items appear once the player has seen them and go when Brogue's floor loses them. */
    private void syncFloorItems(BrogueSnapshot s) {
        Set<Long> onFloor = new HashSet<Long>();
        for (int i = 0; i < s.itemCount; i++) {
            if (s.item(i, BrogueNative.IT_CARRIED) != 0) {
                continue;
            }
            long id = s.item(i, BrogueNative.IT_ID);
            int x = (int) s.item(i, BrogueNative.IT_X), y = (int) s.item(i, BrogueNative.IT_Y);
            if (s.item(i, BrogueNative.IT_VISIBLE) != 0 || s.has(x, y, BrogueNative.VISIBLE)) {
                seenItems.add(id);
            }
            if (!seenItems.contains(id)) {
                continue;
            }
            onFloor.add(id);
            BrogueFloorItem item = floorItems.get(id);
            if (item == null && landing != null && landing.contains(id)) {
                continue; // still in the air (BrogueShots shows it landing)
            }
            if (item == null) {
                item = BrogueFloorItem.create(BrogueStandIns.item((int) s.item(i, BrogueNative.IT_CATEGORY),
                        (int) s.item(i, BrogueNative.IT_KIND), (int) s.item(i, BrogueNative.IT_POTION_COLOR)));
                if (item == null) {
                    continue;
                }
                item.brogueId = id;
                item.brogueName = s.itemName(i);
                item.placeAt(this, x, y);
                SpawnEntity(item);
                floorItems.put(id, item);
            } else if (item.cellX != x || item.cellY != y) {
                item.placeAt(this, x, y);
            }
        }
        Iterator<Map.Entry<Long, BrogueFloorItem>> it = floorItems.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, BrogueFloorItem> e = it.next();
            if (!onFloor.contains(e.getKey())) {
                e.getValue().isActive = false;
                it.remove();
            }
        }
    }

    /** The cell of the nearest floor item the player has seen, or null. */
    public int[] nearestFloorItem(int x, int y) {
        int[] best = null;
        int bestDist = Integer.MAX_VALUE;
        for (BrogueFloorItem item : floorItems.values()) {
            int d = Math.max(Math.abs(item.cellX - x), Math.abs(item.cellY - y));
            if (d > 0 && d < bestDist) {
                bestDist = d;
                best = new int[] {item.cellX, item.cellY};
            }
        }
        return best;
    }

    /** The creatures Brogue currently shows the player (their proxies). */
    public java.util.Collection<BrogueCreature> shownCreatures() {
        java.util.List<BrogueCreature> shown = new java.util.ArrayList<BrogueCreature>();
        for (BrogueCreature c : creatures.values()) {
            if (c.isActive) {
                shown.add(c);
            }
        }
        return shown;
    }

    /** The creature Brogue shows on a cell (its proxy), or null. */
    public BrogueCreature creatureAt(int x, int y) {
        for (BrogueCreature c : creatures.values()) {
            if (c.isActive && c.cellX == x && c.cellY == y) {
                return c;
            }
        }
        return null;
    }

    /**
     * Test only (the walk's "lookbook"): sets out every built look in front of the player so one
     * screenshot shows them all, whatever Brogue has on this depth. A lever goes on the first wall
     * straight ahead, the rest on open cells in a row beyond the player. Not Brogue's state:
     * they stay until the level is rebuilt.
     */
    String spawnLookbook(int px, int py, float rot) {
        int fx = (int) Math.round(Math.sin(rot)), fy = (int) Math.round(Math.cos(rot)); // Delver's forward
        if (fx != 0 && fy != 0) {
            fy = 0;
        }
        int rx = -fy, ry = fx;
        StringBuilder done = new StringBuilder();
        // The lever: on the first wall straight ahead, facing back toward the player.
        int wx = px, wy = py;
        for (int n = 0; n < 12 && isOpenCell(wx + fx, wy + fy); n++) {
            wx += fx;
            wy += fy;
        }
        int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int d = 0; d < 4; d++) {
            if (dirs[d][0] == -fx && dirs[d][1] == -fy) {
                spawnProp(new BrogueMapBuilder.Prop(wx + fx, wy + fy, "#lever", false, d));
                done.append("#lever on (").append(wx + fx).append(',').append(wy + fy).append(") [in front: (")
                        .append(wx).append(',').append(wy).append(") ").append(snapshot.layerName(wx, wy, BrogueNative.C_DUNGEON))
                        .append(", wall: ").append(snapshot.layerName(wx + fx, wy + fy, BrogueNative.C_DUNGEON)).append("] ");
                if (!isOpenCell(wx + fx + rx, wy + fy + ry)) {
                    spawnProp(new BrogueMapBuilder.Prop(wx + fx + rx, wy + fy + ry, "#lever-pulled", false, d));
                    done.append("#lever-pulled ");
                }
                // A turret in the wall on the other side, standing on the wall's face as in play.
                int tx = wx + fx - rx, ty = wy + fy - ry;
                if (!isOpenCell(tx, ty)) {
                    BrogueCreature turret = BrogueCreature.create(BrogueStandIns.monster("arrow turret"));
                    turret.placeAt(this, tx, ty);
                    SpawnEntity(turret);
                    done.append("turret in wall (").append(tx).append(',').append(ty).append(") at (")
                            .append(turret.x).append(',').append(turret.y).append(") ");
                }
                // A glyph on the floor in front of the lever.
                Tile glyph = getTileOrNull(wx, wy);
                if (isOpen(glyph)) {
                    glyph.floorTex = (byte) BrogueMapBuilder.TEX_GLYPH;
                    done.append("glyph floor (").append(wx).append(',').append(wy).append(") ");
                }
            }
        }
        String[] looks = {"#crystal-wall", "#crystal", "#crystal-lit", "#brazier", "#portal", "#web", "#net", "#chain"};
        int placed = 0;
        for (int dist = 2; dist <= 4 && placed < looks.length; dist++) {
            for (int side = -3; side <= 3 && placed < looks.length; side++) {
                int cx = px + fx * dist + rx * side, cy = py + fy * dist + ry * side;
                if (!isOpenCell(cx, cy) || props.containsKey(cx + cy * width)) {
                    continue;
                }
                spawnProp(new BrogueMapBuilder.Prop(cx, cy, looks[placed], false));
                done.append(looks[placed]).append(" (").append(cx).append(',').append(cy).append(") ");
                placed++;
            }
        }
        if (GameManager.renderer != null) {
            GameManager.renderer.refreshChunksNear(px + 0.5f, py + 0.5f, 14f);
        }
        return done.toString().trim();
    }

    /**
     * True if the cell is open (not a wall). Delver's level setup gives every wall cell a solid
     * tile, and a rebuilt wall cell has none, so a missing tile alone doesn't mean wall.
     */
    boolean isOpenCell(int x, int y) {
        return isOpen(getTileOrNull(x, y));
    }

    static boolean isOpen(Tile t) {
        return t != null && !t.renderSolid;
    }

    /**
     * True when no creature proxy is still gliding to Brogue's latest cell and no shot, or the
     * hit, death, move or landing waiting on one, is still to show. Like Brogue pausing for its
     * bolt animations, the next action waits for this (a key pressed meanwhile is kept).
     */
    public boolean isSettled() {
        if (shots().busy()) {
            return false;
        }
        for (BrogueCreature c : creatures.values()) {
            if (c.isActive && c.isGliding()) {
                return false;
            }
        }
        return true;
    }

    private static String monsterName(int kind) {
        Integer key = Integer.valueOf(kind);
        if (!MONSTER_NAMES.containsKey(key)) {
            MONSTER_NAMES.put(key, BrogueNative.monsterName(kind));
        }
        return MONSTER_NAMES.get(key);
    }

    /**
     * Checks the creatures and items shown against Brogue (call once glides have finished):
     * {creatures Brogue shows, proxies missing or on the wrong cell or extra, floor items seen,
     * item proxies missing/misplaced/extra}. Also lists what is shown, for logs.
     */
    public int[] presentationCheck(StringBuilder shownOut) {
        BrogueSnapshot s = snapshot;
        int shown = 0, creatureProblems = 0, items = 0, itemProblems = 0;
        Set<Long> expected = new HashSet<Long>();
        for (int i = 0; i < s.creatureCount; i++) {
            long id = s.creature(i, BrogueNative.CR_ID);
            if (id == BrogueNative.PLAYER_ENTITY_ID || s.creature(i, BrogueNative.CR_ALIVE) == 0
                    || s.creature(i, BrogueNative.CR_VISIBILITY) != BrogueNative.VISIBILITY_DIRECT) {
                continue;
            }
            shown++;
            expected.add(id);
            BrogueCreature c = creatures.get(id);
            int x = (int) s.creature(i, BrogueNative.CR_X), y = (int) s.creature(i, BrogueNative.CR_Y);
            float[] stand = BrogueCreature.standPoint(this, x, y); // a turret stands on its wall's face
            if (c == null || !c.isActive || Math.abs(c.x - stand[0]) > 0.01f || Math.abs(c.y - stand[1]) > 0.01f) {
                creatureProblems++;
            }
            if (shownOut != null && c != null) {
                shownOut.append(shownOut.length() > 0 ? ", " : "").append(c.brogueName).append(" (").append(x).append(',')
                        .append(y).append(")");
            }
        }
        for (Long id : creatures.keySet()) {
            if (!expected.contains(id)) {
                creatureProblems++;
            }
        }
        Set<Long> floor = new HashSet<Long>();
        for (int i = 0; i < s.itemCount; i++) {
            long id = s.item(i, BrogueNative.IT_ID);
            if (s.item(i, BrogueNative.IT_CARRIED) != 0 || !seenItems.contains(id)) {
                continue;
            }
            items++;
            floor.add(id);
            BrogueFloorItem item = floorItems.get(id);
            if (item == null && landing != null && landing.contains(id)) {
                continue; // thrown and still in the air: it appears when it lands
            }
            if (item == null || item.cellX != s.item(i, BrogueNative.IT_X) || item.cellY != s.item(i, BrogueNative.IT_Y)) {
                itemProblems++;
            }
        }
        for (Long id : floorItems.keySet()) {
            if (!floor.contains(id)) {
                itemProblems++;
            }
        }
        return new int[] {shown, creatureProblems, items, itemProblems};
    }

    /** {doors, doors shown open, doors whose open state differs from Brogue's}. */
    public int[] doorCheck() {
        int open = 0, wrong = 0;
        for (BrogueDoor door : doors) {
            boolean shownOpen = door.doorState == Door.DoorState.OPEN || door.doorState == Door.DoorState.OPENING;
            boolean brogueOpen = "OPEN_DOOR".equals(snapshot.layerName(door.cellX, door.cellY, BrogueNative.C_DUNGEON));
            if (shownOpen) {
                open++;
            }
            if (shownOpen != brogueOpen) {
                wrong++;
            }
        }
        return new int[] {doors.size, open, wrong};
    }

    /** The door on a cell, or null. */
    public BrogueDoor doorAt(int x, int y) {
        for (BrogueDoor door : doors) {
            if (door.cellX == x && door.cellY == y) {
                return door;
            }
        }
        return null;
    }
}
