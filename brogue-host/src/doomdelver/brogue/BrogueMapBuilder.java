package doomdelver.brogue;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import com.interrupt.dungeoneer.editor.EditorMarker;
import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Light;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.dungeoneer.generator.GenInfo;
import com.interrupt.dungeoneer.tiles.Tile;
import com.interrupt.dungeoneer.tiles.TileMaterials;

/**
 * Turns a Brogue depth into Delver tiles, one Brogue cell per Delver tile, same x/y
 * (both grids grow east and south). Geometry only: Brogue keeps every rule, so no tile
 * here may carry Delver gameplay (no hurting lava or pit textures).
 */
public final class BrogueMapBuilder {
    /** Textures in Delver's main "t1" atlas (textures.png, 4 columns). */
    static final int TEX_WALL = 0, TEX_CEILING = 1, TEX_FLOOR = 2, TEX_WATER = 3, TEX_DARK_STONE = 4,
            TEX_HATCH_UP = 8, TEX_HATCH_DOWN = 9, TEX_WOOD = 13, TEX_GLYPH = 17, TEX_ALTAR_TOP = 18, TEX_CARPET = 21, TEX_TRAP_PLATE = 22,
            TEX_LAVA = 25, TEX_GRASS = 27, TEX_PEBBLES = 33, TEX_MARBLE = 39, TEX_GRASS_ROCKS = 40, TEX_DIRT = 41, TEX_MUD = 48;

    /** Floor heights in Delver units (1 = one tile). Delver's default floor is -0.5. */
    static final float FLOOR = -0.5f, SHALLOW_LIQUID = -0.56f, MUD = -0.56f, LAVA = -0.62f,
            DEEP_WATER = -0.78f, CHASM = -2.0f;

    private static final Color TORCH = new Color(1.0f, 0.68f, 0.35f, 1f);
    private static final Color FILL = new Color(0.55f, 0.5f, 0.45f, 1f);
    private static final Color LAVA_GLOW = new Color(1.0f, 0.35f, 0.1f, 1f);
    private static final Color FUNGUS_GLOW = new Color(0.35f, 0.9f, 0.6f, 1f);
    private static final Color STAIRS_GLOW = new Color(0.6f, 0.75f, 1.0f, 1f);

    private static final int[][] CARDINALS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // N E S W

    private final BrogueSnapshot map;
    private final float ceilHeight;

    /** What was built, for logs and tests. */
    public static final class Result {
        public int openTiles, walls, doors, lights, chasms, liquids;
        /** Door cells as {x, y}; {@link BrogueLevel} puts a {@link BrogueDoor} on each. */
        public final Array<int[]> doorCells = new Array<int[]>();
        /** Stairs cells as {x, y, 1 for down / 0 for up}; {@link BrogueLevel} puts {@link BrogueStairs} there. */
        public final Array<int[]> stairsCells = new Array<int[]>();
        /** Props to place: statues, altars, cages, plants… */
        public final Array<Prop> props = new Array<Prop>();
        /** Bridge cells as {x, y} (wooden or stone), for the text map. */
        public final Array<int[]> bridgeCells = new Array<int[]>();

        @Override
        public String toString() {
            return openTiles + " open tiles, " + walls + " wall cells, " + doors + " doors, "
                    + liquids + " liquid tiles, " + chasms + " chasm tiles, " + lights + " lights";
        }
    }

    /**
     * A Delver look standing in for a Brogue feature on a cell: a prefab ("Category/Name"), or
     * one built by {@link BrogueLevel} ("#lever", "#web" …). {@code blocking} props stand on cells
     * Brogue treats as solid (statues, closed cages); the tile under them is open so the prop,
     * not a wall block, is what you see. A wall fixture (a lever) sits on the face of its wall
     * cell toward {@code facing} (0..3 = N E S W), the side it is pulled from.
     */
    public static final class Prop {
        public final int x, y;
        public final String look;
        public final boolean blocking;
        public final int facing;

        Prop(int x, int y, String look, boolean blocking) {
            this(x, y, look, blocking, -1);
        }

        Prop(int x, int y, String look, boolean blocking, int facing) {
            this.x = x;
            this.y = y;
            this.look = look;
            this.blocking = blocking;
            this.facing = facing;
        }
    }

    /** Vaulted ceilings, uneven floors and daises for this depth; null builds it flat. */
    private BrogueRelief relief;

    public BrogueMapBuilder(BrogueSnapshot map, float ceilHeight) {
        this.map = map;
        this.ceilHeight = ceilHeight;
    }

    /** Builds with this depth's heights ({@link BrogueRelief}); the same ones for every rebuild of a cell. */
    BrogueMapBuilder withRelief(BrogueRelief relief) {
        this.relief = relief;
        return this;
    }

    /**
     * Open floor with nothing that sets its own height: not liquid, a hole, a bridge, a door or
     * stairs. Such floor may be a little uneven.
     */
    boolean isPlainFloor(int x, int y) {
        if (isWall(x, y) || isChasmVoid(x, y)) {
            return false;
        }
        if (map.has(x, y, BrogueNative.DOOR | BrogueNative.STAIRS_UP | BrogueNative.STAIRS_DOWN | BrogueNative.BRIDGE
                | BrogueNative.LAVA | BrogueNative.DEEP_WATER | BrogueNative.MUD)) {
            return false;
        }
        String liquid = map.layerName(x, y, BrogueNative.C_LIQUID);
        return liquid == null || !liquid.contains("WATER");
    }

    /** Replaces the level's size, tiles, markers and static lights with this Brogue depth. */
    public Result build(Level level) {
        Result result = new Result();
        int w = map.width, h = map.height;
        level.width = w;
        level.height = h;
        level.tiles = new Tile[w * h];
        level.tileMaterials = new TileMaterials[w * h];
        level.editorMarkers = new Array<EditorMarker>();

        boolean[] lit = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (isWall(x, y)) {
                    result.walls++;
                    if (isTorchWall(x, y)) {
                        result.lights += addTorchLight(level, x, y, lit);
                    }
                    Prop fixture = wallFixture(x, y);
                    if (fixture != null) {
                        result.props.add(fixture);
                    }
                    continue;
                }
                Tile t = openTile(x, y, result);
                level.tiles[x + y * w] = t;
                result.openTiles++;
                if (map.has(x, y, BrogueNative.DOOR)) {
                    result.doorCells.add(new int[] {x, y});
                    result.doors++;
                }
                if (map.has(x, y, BrogueNative.BRIDGE) && !isChasmVoid(x, y)) {
                    result.bridgeCells.add(new int[] {x, y});
                }
                if (map.has(x, y, BrogueNative.STAIRS_DOWN)) {
                    result.stairsCells.add(new int[] {x, y, 1});
                } else if (map.has(x, y, BrogueNative.STAIRS_UP)) {
                    result.stairsCells.add(new int[] {x, y, 0});
                }
                String look = propLook(x, y);
                if (look != null) {
                    result.props.add(new Prop(x, y, look, isBlockingFeature(x, y)));
                }
                result.lights += addFeatureLight(level, x, y, t, lit);
            }
        }
        result.lights += addFillLights(level, lit);

        EditorMarker start = new EditorMarker(GenInfo.Markers.playerStart, map.playerX(), map.playerY());
        start.rot = startRotation(map.playerX(), map.playerY());
        level.editorMarkers.add(start);
        return result;
    }

    /**
     * Top-down text view of the Delver tiles that were built (read back from the level, not from
     * Brogue), for checking against Brogue's own map: {@code #} wall, {@code .} floor, {@code +} door,
     * {@code ~} water, {@code :} lava, {@code ,} mud, {@code =} bridge, space chasm, {@code <}/{@code >} stairs.
     */
    public static String asciiMap(Level level, Result built) {
        boolean[] doors = new boolean[level.width * level.height];
        for (int[] d : built.doorCells) {
            doors[d[0] + d[1] * level.width] = true;
        }
        boolean[] bridges = new boolean[level.width * level.height];
        for (int[] b : built.bridgeCells) {
            bridges[b[0] + b[1] * level.width] = true;
        }
        boolean[] blocked = new boolean[level.width * level.height];
        for (Prop p : built.props) {
            if (p.blocking) {
                blocked[p.x + p.y * level.width] = true; // solid in Brogue: shown as '#' like a wall
            }
        }
        StringBuilder out = new StringBuilder();
        for (int y = 0; y < level.height; y++) {
            for (int x = 0; x < level.width; x++) {
                Tile t = level.tiles[x + y * level.width];
                char c;
                if (t == null || blocked[x + y * level.width]) {
                    c = '#';
                } else if (doors[x + y * level.width]) {
                    c = '+';
                } else if (t.floorHeight == CHASM) {
                    c = ' ';
                } else if (t.floorTex == TEX_HATCH_DOWN) {
                    c = '>';
                } else if (t.ceilTex == TEX_HATCH_UP) {
                    c = '<';
                } else if (t.floorTex == TEX_WATER) {
                    c = '~';
                } else if (t.floorTex == TEX_LAVA) {
                    c = ':';
                } else if (t.floorTex == TEX_MUD && t.floorHeight == MUD) {
                    c = ',';
                } else if (bridges[x + y * level.width]) {
                    c = '=';
                } else {
                    c = '.';
                }
                out.append(c);
            }
            out.append('\n');
        }
        return out.toString();
    }

    /**
     * Secret doors look like wall until Brogue reveals them; doors stay open tiles with a door
     * entity; solid features that aren't walls (statues, cages, pods) are open tiles with a prop.
     */
    boolean isWall(int x, int y) {
        // Brogue's "secret" flag also marks hidden floor traps; only a secret *door* is a wall.
        // Hidden traps look like the floor they hide in until Brogue reveals them.
        if ("SECRET_DOOR".equals(map.layerName(x, y, BrogueNative.C_DUNGEON))) {
            return true;
        }
        if (map.has(x, y, BrogueNative.DOOR | BrogueNative.STAIRS_UP | BrogueNative.STAIRS_DOWN)) {
            return false;
        }
        return map.has(x, y, BrogueNative.SOLID) && isWallType(map.layerName(x, y, BrogueNative.C_DUNGEON));
    }

    /**
     * Brogue dungeon-layer tiles that really are walls (others that are solid get a prop). A
     * crystal wall (scroll of shattering) is see-through in Brogue, so it is crystal props on
     * open tiles, not a wall block.
     */
    private static boolean isWallType(String dungeon) {
        return dungeon == null || dungeon.equals("NOTHING") || dungeon.contains("GRANITE")
                || (dungeon.contains("WALL") && !dungeon.equals("CRYSTAL_WALL"))
                || dungeon.contains("TORCH") || dungeon.contains("PILOT_LIGHT") || dungeon.contains("TURRET")
                || dungeon.equals("SECRET_DOOR");
    }

    /**
     * A lever Brogue shows in this wall cell (found, or never hidden), on the wall face toward
     * the open cell it is pulled from (by walking into it); null for any other cell. A hidden
     * lever is plain wall until Brogue reveals it.
     */
    Prop wallFixture(int x, int y) {
        String n = map.layerName(x, y, BrogueNative.C_DUNGEON);
        String look = "WALL_LEVER".equals(n) || "TURRET_LEVER".equals(n) ? "#lever"
                : "WALL_LEVER_PULLED".equals(n) ? "#lever-pulled" : null;
        if (look == null || !isWall(x, y)) {
            return null;
        }
        for (int d = 0; d < 4; d++) {
            int ox = x + CARDINALS[d][0], oy = y + CARDINALS[d][1];
            if (map.inBounds(ox, oy) && !isWall(ox, oy) && map.has(ox, oy, BrogueNative.WALKABLE)) {
                return new Prop(x, y, look, false, d);
            }
        }
        return null;
    }

    /** What stands on this cell: a wall fixture on a wall, or a prop on an open tile; null if nothing. */
    Prop propFor(int x, int y) {
        if (isWall(x, y)) {
            return wallFixture(x, y);
        }
        String look = propLook(x, y);
        return look == null ? null : new Prop(x, y, look, isBlockingFeature(x, y));
    }

    /** Solid in Brogue, but not a wall: shown as an open tile with a blocking prop. */
    boolean isBlockingFeature(int x, int y) {
        return map.has(x, y, BrogueNative.SOLID) && !isWall(x, y)
                && !map.has(x, y, BrogueNative.DOOR | BrogueNative.STAIRS_UP | BrogueNative.STAIRS_DOWN);
    }

    /**
     * An altar or pedestal you can step onto (to take or place an item): drawn as a raised dais
     * with a carved top, not a mesh that would fill the view while you stand on it.
     */
    boolean isWalkableAltar(int x, int y) {
        String n = map.layerName(x, y, BrogueNative.C_DUNGEON);
        return n != null && (n.contains("ALTAR") || n.equals("PEDESTAL")) && !n.contains("CAGE_CLOSED")
                && !n.equals("ALTAR_CAGE_RETRACTABLE") && !isBlockingFeature(x, y);
    }

    /** The Delver prefab ("Category/Name") standing in for a feature on this cell, or null. */
    String propLook(int x, int y) {
        if (isWalkableAltar(x, y)) {
            return null;
        }
        for (int layer : new int[] {BrogueNative.C_DUNGEON, BrogueNative.C_SURFACE, BrogueNative.C_LIQUID}) {
            String look = lookFor(map.layerName(x, y, layer));
            if (look != null) {
                return look;
            }
        }
        return isBlockingFeature(x, y) ? "Misc Meshes/Obelisk" : null;
    }

    private static String lookFor(String n) {
        if (n == null) {
            return null;
        }
        if (n.contains("STATUE")) {
            return "Misc Meshes/Obelisk";
        }
        if (n.equals("CRYSTAL_WALL")) {
            return "#crystal-wall"; // a cell-filling formation you can see through
        }
        if (n.equals("ELECTRIC_CRYSTAL_OFF")) {
            return "#crystal";
        }
        if (n.equals("ELECTRIC_CRYSTAL_ON")) {
            return "#crystal-lit"; // lightning lit it (the electric crystals vault)
        }
        if (n.equals("BRAZIER")) {
            return "#brazier"; // Brogue's fire on it is drawn like any other fire
        }
        if (n.equals("PORTAL") || n.equals("DUNGEON_PORTAL")) {
            return "#portal";
        }
        if (n.equals("SPIDERWEB")) {
            return "#web";
        }
        if (n.equals("NETTING")) {
            return "#net";
        }
        if (n.equals("MANACLE_T") || n.equals("MANACLE_B") || n.equals("MANACLE_L") || n.equals("MANACLE_R")) {
            return "#chain"; // the chains around a captive
        }
        if (n.contains("CAGE_CLOSED") || n.equals("ALTAR_CAGE_RETRACTABLE") || n.equals("PORTCULLIS_CLOSED")) {
            return "Misc Meshes/Bars";
        }
        if (n.contains("ALTAR")) {
            return "Misc Meshes/Altar";
        }
        if (n.equals("PEDESTAL")) {
            return "Architecture Meshes/Small Column";
        }
        if (n.contains("COFFIN")) {
            return "Misc Meshes/Headstone";
        }
        if (n.contains("BLOODFLOWER") || n.contains("ELECTRIC_CRYSTAL") || n.contains("DEWAR")) {
            return "Cave Sets/Crystal";
        }
        if (n.equals("WOODEN_BARRICADE")) {
            return "Misc Meshes/Wood Beam";
        }
        if ((n.contains("FOLIAGE") || n.equals("FUNGUS_FOREST")) && !n.startsWith("TRAMPLED")) {
            return "Decorations/Grass";
        }
        return null;
    }

    /**
     * What a cell looks like, as one number: wall, or the open tile's floor texture, height and
     * ceiling texture plus door and prop. Two equal keys build the same Delver tile, so
     * {@link BrogueLevel} rebuilds only cells whose key changes after a turn.
     */
    long cellKey(int x, int y) {
        if (isWall(x, y)) {
            // Walls have bit 0 clear: 0 for plain wall, and the fixture's look and side for a lever.
            Prop fixture = wallFixture(x, y);
            return fixture == null ? 0L
                    : (((long) (fixture.look.hashCode() | 1) & 0xffffffL) << 30) | ((long) (fixture.facing + 1) << 1);
        }
        Tile t = openTile(x, y, new Result());
        String look = propLook(x, y);
        long key = 1L;
        key |= (t.floorTex & 0xffL) << 1;
        key |= ((long) Math.round((t.floorHeight + 4f) * 100f) & 0xfffL) << 9;
        key |= (t.ceilTex & 0xffL) << 21;
        key |= (map.has(x, y, BrogueNative.DOOR) ? 1L : 0L) << 29;
        key |= ((long) (look == null ? 0 : look.hashCode() | 1) & 0xffffffL) << 30;
        return key;
    }

    /** True if a {@link #cellKey} is a wall's. */
    static boolean isWallKey(long key) {
        return (key & 1L) == 0L;
    }

    /** The Delver tile for one cell (null for a wall), for patching a changed cell. */
    Tile tileFor(int x, int y) {
        return isWall(x, y) ? null : openTile(x, y, new Result());
    }

    private boolean isTorchWall(int x, int y) {
        String name = map.layerName(x, y, BrogueNative.C_DUNGEON);
        return "TORCH_WALL".equals(name) || "HAUNTED_TORCH".equals(name) || "PILOT_LIGHT".equals(name)
                || "BRAZIER".equals(name);
    }

    /**
     * A hole you can see. The drop must not come from a hidden trap door: Brogue rings revealed
     * trap doors with chasm edge, which can land on a neighbouring trap door that is still
     * hidden, and Brogue shows that cell as chasm edge until you fall through it.
     */
    private boolean isChasmVoid(int x, int y) {
        return map.has(x, y, BrogueNative.CHASM) && !map.has(x, y, BrogueNative.BRIDGE)
                && (map.cell(x, y, BrogueNative.C_TERRAIN_FLAGS) & BrogueNative.T_AUTO_DESCENT) != 0
                && !hasHiddenLayer(x, y);
    }

    private boolean hasHiddenLayer(int x, int y) {
        for (int layer = BrogueNative.C_DUNGEON; layer <= BrogueNative.C_SURFACE; layer++) {
            String name = map.layerName(x, y, layer);
            if (name != null && name.endsWith("_HIDDEN")) {
                return true;
            }
        }
        return false;
    }

    private Tile openTile(int x, int y, Result result) {
        Tile t = new Tile();
        t.renderSolid = false;
        t.blockMotion = false;
        t.tileSpaceType = Tile.TileSpaceType.EMPTY;
        t.ceilHeight = ceilHeight;
        t.ceilTex = (byte) TEX_CEILING;
        t.wallTex = (byte) TEX_WALL;
        t.wallBottomTex = (byte) TEX_WALL;
        t.floorHeight = FLOOR;
        t.floorTex = (byte) floorTexture(x, y);

        String liquid = map.layerName(x, y, BrogueNative.C_LIQUID);
        if (isChasmVoid(x, y)) {
            t.floorHeight = CHASM;
            t.floorTex = (byte) TEX_DARK_STONE;
            t.wallBottomTex = (byte) TEX_DARK_STONE;
            result.chasms++;
        } else if (map.has(x, y, BrogueNative.BRIDGE)) {
            t.floorTex = (byte) ("STONE_BRIDGE".equals(liquid) ? TEX_FLOOR : TEX_WOOD);
        } else if (map.has(x, y, BrogueNative.LAVA)) {
            t.floorHeight = LAVA;
            t.floorTex = (byte) TEX_LAVA;
            result.liquids++;
        } else if (map.has(x, y, BrogueNative.DEEP_WATER)) {
            t.floorHeight = DEEP_WATER;
            t.floorTex = (byte) TEX_WATER;
            result.liquids++;
        } else if (map.has(x, y, BrogueNative.MUD)) {
            t.floorHeight = MUD;
            t.floorTex = (byte) TEX_MUD;
            result.liquids++;
        } else if (liquid != null && liquid.contains("WATER")) {
            t.floorHeight = SHALLOW_LIQUID;
            t.floorTex = (byte) TEX_WATER;
            result.liquids++;
        } else if (map.has(x, y, BrogueNative.STAIRS_DOWN)) {
            t.floorTex = (byte) TEX_HATCH_DOWN; // Delver's look for a way down: a floor hatch
        } else if (map.has(x, y, BrogueNative.STAIRS_UP)) {
            t.ceilTex = (byte) TEX_HATCH_UP;    // and for a way up: a ceiling hatch
        }
        if (relief != null && x < relief.width && y < relief.height) {
            // Delver's tile corners: NE is the tile's (0,0) corner, NW (1,0), SE (0,1), SW (1,1).
            t.ceilSlopeNE = relief.ceiling(x, y);
            t.ceilSlopeNW = relief.ceiling(x + 1, y);
            t.ceilSlopeSE = relief.ceiling(x, y + 1);
            t.ceilSlopeSW = relief.ceiling(x + 1, y + 1);
            if (isPlainFloor(x, y)) {
                if (relief.dais(x, y)) {
                    t.floorHeight += BrogueRelief.DAIS;
                } else {
                    t.floorHeight += relief.terrace(x, y) * BrogueRelief.TERRACE_STEP; // a ledge at its edge
                    t.slopeNE = relief.floor(x, y);
                    t.slopeNW = relief.floor(x + 1, y);
                    t.slopeSE = relief.floor(x, y + 1);
                    t.slopeSW = relief.floor(x + 1, y + 1);
                }
            }
        }
        return t;
    }

    /** The floor height at the middle of a tile, slopes included (the middle lies on Delver's NW–SE diagonal). */
    static float centreFloor(Tile t) {
        return t.floorHeight + (t.slopeNW + t.slopeSE) * 0.5f;
    }

    /** Floor look: a revealed trap or plate first, then the surface layer (grass, debris), then the dungeon layer. */
    private int floorTexture(int x, int y) {
        String dungeon0 = map.layerName(x, y, BrogueNative.C_DUNGEON);
        if (isRevealedTrap(dungeon0)) {
            return TEX_TRAP_PLATE;
        }
        if ("MACHINE_GLYPH".equals(dungeon0) || "MACHINE_GLYPH_INACTIVE".equals(dungeon0) || "SACRED_GLYPH".equals(dungeon0)) {
            return TEX_GLYPH; // "a strange glyph, engraved into the floor"
        }
        if (isWalkableAltar(x, y)) {
            return TEX_ALTAR_TOP;
        }
        String surface = map.layerName(x, y, BrogueNative.C_SURFACE);
        if (surface != null) {
            if (surface.equals("GRASS") || surface.contains("FOLIAGE") || surface.equals("HAY")
                    || surface.equals("LICHEN") || surface.startsWith("ANCIENT_SPIRIT")) {
                return TEX_GRASS;
            }
            if (surface.contains("FUNGUS")) {
                return TEX_GRASS_ROCKS;
            }
            if (surface.equals("DEAD_GRASS") || surface.equals("ASH") || surface.equals("BURNED_CARPET")) {
                return TEX_DIRT;
            }
            if (surface.equals("BONES") || surface.equals("RUBBLE") || surface.equals("JUNK")) {
                return TEX_PEBBLES;
            }
        }
        String liquid = map.layerName(x, y, BrogueNative.C_LIQUID);
        if (liquid != null && (liquid.equals("OBSIDIAN") || liquid.endsWith("BRIMSTONE"))) {
            return TEX_DARK_STONE;
        }
        String dungeon = map.layerName(x, y, BrogueNative.C_DUNGEON);
        if ("CARPET".equals(dungeon)) {
            return TEX_CARPET;
        }
        if ("MARBLE_FLOOR".equals(dungeon)) {
            return TEX_MARBLE;
        }
        if ("MUD_FLOOR".equals(dungeon)) {
            return TEX_MUD;
        }
        return TEX_FLOOR;
    }

    /**
     * A trap, pressure plate or vent the player can see (Brogue's hidden ones end in _HIDDEN and
     * look like floor). Trap doors are holes and are drawn as chasms instead.
     */
    private static boolean isRevealedTrap(String dungeon) {
        if (dungeon == null || dungeon.endsWith("_HIDDEN") || dungeon.startsWith("TRAP_DOOR")) {
            return false;
        }
        return dungeon.contains("TRAP") || dungeon.contains("PRESSURE_PLATE") || dungeon.contains("VENT")
                || dungeon.startsWith("FLAMETHROWER");
    }

    /** A warm light just inside each open cell that faces a torch wall. */
    private int addTorchLight(Level level, int x, int y, boolean[] lit) {
        int added = 0;
        for (int[] d : CARDINALS) {
            int ox = x + d[0], oy = y + d[1];
            if (!map.inBounds(ox, oy) || isWall(ox, oy)) {
                continue;
            }
            float lx = ox + 0.5f - d[0] * 0.4f, ly = oy + 0.5f - d[1] * 0.4f;
            addLight(level, lx, ly, FLOOR + 0.75f, TORCH, 5.5f);
            markLit(lit, ox, oy, 3);
            added++;
        }
        return added;
    }

    private int addFeatureLight(Level level, int x, int y, Tile t, boolean[] lit) {
        if (map.has(x, y, BrogueNative.LAVA) && (x + y) % 3 == 0) {
            addLight(level, x + 0.5f, y + 0.5f, t.floorHeight + 0.35f, LAVA_GLOW, 3.5f);
            markLit(lit, x, y, 2);
            return 1;
        }
        String surface = map.layerName(x, y, BrogueNative.C_SURFACE);
        if ("LUMINESCENT_FUNGUS".equals(surface) && (x + y) % 2 == 0) {
            addLight(level, x + 0.5f, y + 0.5f, t.floorHeight + 0.3f, FUNGUS_GLOW, 2.5f);
            markLit(lit, x, y, 1);
            return 1;
        }
        if (map.has(x, y, BrogueNative.STAIRS_UP | BrogueNative.STAIRS_DOWN)) {
            addLight(level, x + 0.5f, y + 0.5f, t.floorHeight + 0.6f, STAIRS_GLOW, 3.5f);
            markLit(lit, x, y, 1);
            return 1;
        }
        return 0;
    }

    /**
     * Dim lights on a 5-cell grid wherever no other light already reaches, so nothing is pitch
     * black. Under a vault ({@link BrogueRelief}) a fill light is Delver's full-height kind, which
     * lights a tall space top to bottom (it all but ignores height when fading, at about half the
     * strength of a normal light), brighter and wider the taller the vault. A vault gets one even
     * where a wall torch reaches: a torch at hand height barely reaches a high ceiling.
     */
    private int addFillLights(Level level, boolean[] lit) {
        int added = 0;
        for (int y = 2; y < map.height; y += 5) {
            for (int x = 2; x < map.width; x += 5) {
                int bestX = -1, bestY = -1;
                float bestRise = -1f;
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        int cx = x + dx, cy = y + dy;
                        if (map.inBounds(cx, cy) && !isWall(cx, cy) && !isChasmVoid(cx, cy) && riseAt(cx, cy) > bestRise) {
                            bestX = cx; // the highest point near this grid spot: the middle of a vault
                            bestY = cy;
                            bestRise = riseAt(cx, cy);
                        }
                    }
                }
                if (bestX < 0) {
                    continue;
                }
                boolean vaulted = bestRise >= VAULT_LIGHT_RISE;
                boolean alreadyLit = lit[bestX + bestY * map.width];
                if (alreadyLit && !vaulted) {
                    continue;
                }
                if (vaulted) {
                    float strength = alreadyLit ? 1.0f : 1.6f;
                    Color c = new Color(Math.min(1f, FILL.r * strength), Math.min(1f, FILL.g * strength),
                            Math.min(1f, FILL.b * strength), 1f);
                    Light light = addLight(level, bestX + 0.5f, bestY + 0.5f, FLOOR + 0.9f + bestRise * 0.5f, c,
                            5f + bestRise * 1.5f);
                    light.lightFullHeight = true;
                } else {
                    addLight(level, bestX + 0.5f, bestY + 0.5f, FLOOR + 0.9f, FILL, 5f);
                }
                added++;
            }
        }
        return added;
    }

    /** Vaults this high (above the base ceiling) get full-height fill light. */
    static final float VAULT_LIGHT_RISE = 0.45f;

    /** How far the ceiling over the middle of this cell rises above the base ceiling (0 without relief). */
    float riseAt(int x, int y) {
        if (relief == null || x < 0 || y < 0 || x >= relief.width || y >= relief.height) {
            return 0f;
        }
        return (relief.ceiling(x, y) + relief.ceiling(x + 1, y) + relief.ceiling(x, y + 1) + relief.ceiling(x + 1, y + 1)) * 0.25f;
    }

    private void markLit(boolean[] lit, int x, int y, int radius) {
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int cx = x + dx, cy = y + dy;
                if (map.inBounds(cx, cy)) {
                    lit[cx + cy * map.width] = true;
                }
            }
        }
    }

    private static Light addLight(Level level, float x, float y, float z, Color color, float range) {
        Light light = new Light();
        light.x = x;
        light.y = y;
        light.z = z;
        light.isDynamic = false;
        light.lightColor = new Color(color);
        light.range = range;
        level.static_entities.add((Entity) light);
        return light;
    }

    /**
     * Delver's start rotation: 0 faces north (-y), 90 east, 180 south, 270 west (as wad2delver
     * established). Face the first open neighbour that isn't stairs, so you don't start facing a wall.
     */
    private int startRotation(int x, int y) {
        int fallback = -1;
        for (int i = 0; i < CARDINALS.length; i++) {
            int nx = x + CARDINALS[i][0], ny = y + CARDINALS[i][1];
            if (!map.inBounds(nx, ny) || isWall(nx, ny) || isChasmVoid(nx, ny)) {
                continue;
            }
            if (!map.has(nx, ny, BrogueNative.STAIRS_UP | BrogueNative.STAIRS_DOWN)) {
                return i * 90;
            }
            if (fallback < 0) {
                fallback = i * 90;
            }
        }
        return Math.max(fallback, 0);
    }
}
