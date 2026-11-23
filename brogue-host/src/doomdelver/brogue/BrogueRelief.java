package doomdelver.brogue;

/**
 * Delver-style height for a flat Brogue depth, purely visual: areas of floor that sit higher or
 * lower with rolls on top (ramps, never steps), ceilings that follow the floor with varying
 * headroom and vault up over open rooms, and a step up under altars and pedestals. Doors,
 * stairs, liquid, holes and bridges keep the base floor. Brogue's map is a flat grid; its rules
 * don't change.
 *
 * <p>Heights are offsets on the grid's vertices ((width + 1) × (height + 1)), so neighbouring
 * tiles share their corners and meet without seams. They are worked out once when a depth is
 * built, from Brogue's walls and doors then and the game seed, so a later change (a secret door
 * found, a wall bursting) rebuilds a cell to the same heights instead of moving the ceiling.
 */
final class BrogueRelief {
    /** Highest a vault rises above the headroom (Delver units), before the per-area variation. */
    static final float VAULT_RISE = 1.6f;
    /** Distance from the nearest wall or door (cells) at which a vault reaches its full height. */
    static final float VAULT_REACH = 5f;
    /** Per-area variation of vault height: 1 ± this. */
    static final float VAULT_VARIATION = 0.4f;
    /** Rough ceilings away from the walls: up to ± this. */
    static final float CEILING_ROUGHNESS = 0.08f;
    /** Areas of the map sit higher or lower than the base floor by up to ± this (broad swells, ~7 cells). */
    static final float TERRAIN_LEVELS = 0.3f;
    /**
     * Terraces: areas one step up or down, with a stone ledge between (under Delver's 0.35 step
     * height, so the view steps onto them). None within this many cells of a door, stairs,
     * liquid, hole, bridge or dais.
     */
    static final float TERRACE_STEP = 0.22f;
    static final int TERRACE_CLEARANCE = 2;
    /** Smaller rolls on top of that: up to ± this. */
    static final float FLOOR_ROLL = 0.08f;
    /** Vertices this many steps from a door, stairs, liquid, hole or bridge ease back to the base floor. */
    static final float LEVEL_EASE = 2.5f;
    /** Headroom (base ceiling above floor) varies by area: + this … − HEADROOM_DROP. */
    static final float HEADROOM_VARIATION = 0.3f, HEADROOM_DROP = 0.15f;
    /** How high an altar or pedestal stands on its dais. */
    static final float DAIS = 0.12f;

    final int width, height;
    private final float[] ceiling, floor;
    private final boolean[] dais;
    private final int[] terrace;

    private BrogueRelief(int width, int height) {
        this.width = width;
        this.height = height;
        ceiling = new float[(width + 1) * (height + 1)];
        floor = new float[(width + 1) * (height + 1)];
        dais = new boolean[width * height];
        terrace = new int[width * height];
    }

    /** The cell's terrace: −1 a step down, 0 level, +1 a step up (plain floor only). */
    int terrace(int x, int y) {
        return terrace[x + y * width];
    }

    /** Ceiling offset at grid vertex (vx, vy), 0 ≤ vx ≤ width. */
    float ceiling(int vx, int vy) {
        return ceiling[vx + vy * (width + 1)];
    }

    /** Floor offset at grid vertex (vx, vy) for plain floor tiles. */
    float floor(int vx, int vy) {
        return floor[vx + vy * (width + 1)];
    }

    /** True if the cell stands on a dais (an altar or pedestal when the depth was built). */
    boolean dais(int x, int y) {
        return dais[x + y * width];
    }

    /** Works out the heights for this depth from Brogue's layout now. */
    static BrogueRelief compute(BrogueSnapshot map, BrogueMapBuilder builder, long gameSeed) {
        int w = map.width, h = map.height;
        BrogueRelief r = new BrogueRelief(w, h);
        long seed = gameSeed * 0x9E3779B97F4A7C15L + map.depth() * 0xC2B2AE3D27D4EB4FL;

        // Walls and doors are where a ceiling comes down; distance (cell centres) to the nearest.
        boolean[] low = new boolean[w * h];
        boolean[] plain = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = x + y * w;
                low[i] = builder.isWall(x, y) || map.has(x, y, BrogueNative.DOOR);
                String dungeon = map.layerName(x, y, BrogueNative.C_DUNGEON);
                r.dais[i] = !low[i] && dungeon != null && (dungeon.contains("ALTAR") || dungeon.equals("PEDESTAL"));
                plain[i] = !low[i] && !r.dais[i] && builder.isPlainFloor(x, y);
            }
        }
        final int reach = (int) Math.ceil(VAULT_REACH) + 2;
        float[] dist = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (low[x + y * w]) {
                    continue;
                }
                float best = reach;
                for (int dy = -reach; dy <= reach; dy++) {
                    for (int dx = -reach; dx <= reach; dx++) {
                        int nx = x + dx, ny = y + dy;
                        boolean source = nx < 0 || ny < 0 || nx >= w || ny >= h || low[nx + ny * w];
                        if (source) {
                            best = Math.min(best, (float) Math.sqrt(dx * dx + dy * dy));
                        }
                    }
                }
                dist[x + y * w] = best;
            }
        }

        // The floor is pinned to its base height around anything with a height of its own (doors,
        // stairs, liquid, holes, bridges, daises), so those stay where Brogue's look needs them;
        // walls don't pin it, so corridors and room edges rise and fall too.
        int vw = w + 1, vh = h + 1;
        int[] fromPin = new int[vw * vh];
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<Integer>();
        for (int vy = 0; vy < vh; vy++) {
            for (int vx = 0; vx < vw; vx++) {
                boolean pinned = false;
                for (int cy = vy - 1; cy <= vy && !pinned; cy++) {
                    for (int cx = vx - 1; cx <= vx && !pinned; cx++) {
                        if (cx >= 0 && cy >= 0 && cx < w && cy < h) {
                            int i = cx + cy * w;
                            pinned = !builder.isWall(cx, cy) && !plain[i];
                        }
                    }
                }
                fromPin[vx + vy * vw] = pinned ? 0 : Integer.MAX_VALUE;
                if (pinned) {
                    queue.add(vx + vy * vw);
                }
            }
        }
        while (!queue.isEmpty()) { // steps to the nearest pinned vertex
            int v = queue.poll(), vx = v % vw, vy = v / vw;
            int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] s : steps) {
                int nx = vx + s[0], ny = vy + s[1];
                if (nx >= 0 && ny >= 0 && nx < vw && ny < vh && fromPin[nx + ny * vw] > fromPin[v] + 1) {
                    fromPin[nx + ny * vw] = fromPin[v] + 1;
                    queue.add(nx + ny * vw);
                }
            }
        }

        computeTerraces(r, map, builder, plain, seed);

        for (int vy = 0; vy <= h; vy++) {
            for (int vx = 0; vx <= w; vx++) {
                // Clearance at a vertex: the nearest of its four cells, less half a cell; and the
                // highest terrace around it (the ceiling rises with it, keeping the headroom).
                float clear = Float.MAX_VALUE;
                int highTerrace = 0;
                for (int cy = vy - 1; cy <= vy; cy++) {
                    for (int cx = vx - 1; cx <= vx; cx++) {
                        boolean inside = cx >= 0 && cy >= 0 && cx < w && cy < h;
                        clear = Math.min(clear, inside ? dist[cx + cy * w] : 0f);
                        if (inside) {
                            highTerrace = Math.max(highTerrace, r.terrace[cx + cy * w]);
                        }
                    }
                }
                clear = Math.max(0f, clear - 0.5f);

                // Floor: broad terrain levels plus smaller rolls, eased to the base near pinned vertices.
                float ease = Math.min(1f, fromPin[vx + vy * vw] / LEVEL_EASE);
                float ground = TERRAIN_LEVELS * (2f * smoothNoise(vx / 7f, vy / 7f, seed + 2) - 1f)
                        + FLOOR_ROLL * (2f * smoothNoise(vx / 2.5f, vy / 2.5f, seed + 3) - 1f);
                float floorOffset = ground * ease;

                // Ceiling: follows the floor, with headroom varying by area, and vaults over open space.
                float headroom = Math.max(-HEADROOM_DROP, HEADROOM_VARIATION * (2f * smoothNoise(vx / 11f, vy / 11f, seed + 4) - 1f));
                float t = Math.min(1f, clear / VAULT_REACH);
                float rise = VAULT_RISE * (1f + VAULT_VARIATION * (2f * smoothNoise(vx / 9f, vy / 9f, seed) - 1f));
                float vault = rise * (1f - (1f - t) * (1f - t)); // rises fast off the wall, then levels
                float rough = CEILING_ROUGHNESS * (2f * hash(vx, vy, seed + 1) - 1f) * Math.min(1f, clear);
                r.floor[vx + vy * (w + 1)] = floorOffset;
                r.ceiling[vx + vy * (w + 1)] = floorOffset + highTerrace * TERRACE_STEP + headroom + Math.max(0f, vault + rough);
            }
        }
        return r;
    }

    /**
     * Terraces on plain floor at least {@link #TERRACE_CLEARANCE} cells from anything with a
     * height of its own: broad smooth noise picks a step down, level or a step up. Neighbours
     * never differ by more than one step, and lone cells are flattened back.
     */
    private static void computeTerraces(BrogueRelief r, BrogueSnapshot map, BrogueMapBuilder builder, boolean[] plain, long seed) {
        int w = r.width, h = r.height;
        int[] fromPinned = new int[w * h];
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<Integer>();
        for (int i = 0; i < w * h; i++) {
            boolean pinned = !plain[i] && !builder.isWall(i % w, i / w);
            fromPinned[i] = pinned ? 0 : Integer.MAX_VALUE;
            if (pinned) {
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) { // 8-way steps to the nearest pinned cell
            int i = queue.poll(), x = i % w, y = i / w;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx >= 0 && ny >= 0 && nx < w && ny < h && fromPinned[nx + ny * w] > fromPinned[i] + 1) {
                        fromPinned[nx + ny * w] = fromPinned[i] + 1;
                        queue.add(nx + ny * w);
                    }
                }
            }
        }
        int[] level = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = x + y * w;
                if (!plain[i] || fromPinned[i] <= TERRACE_CLEARANCE) {
                    continue;
                }
                float n = smoothNoise(x / 6f, y / 6f, seed + 5);
                level[i] = n < 0.36f ? -1 : n > 0.64f ? 1 : 0;
            }
        }
        // One step at most between neighbours; then no lone terrace cells.
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = x + y * w;
                    if (level[i] == 0) {
                        continue;
                    }
                    int same = 0;
                    boolean clash = false;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx, ny = y + dy;
                            if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < w && ny < h) {
                                int other = level[nx + ny * w];
                                clash |= Math.abs(other - level[i]) > 1;
                                same += other == level[i] ? 1 : 0;
                            }
                        }
                    }
                    if (clash || same < 3) {
                        level[i] = 0;
                    }
                }
            }
        }
        System.arraycopy(level, 0, r.terrace, 0, w * h);
    }

    /** Smooth value noise in [0, 1). */
    private static float smoothNoise(float x, float y, long seed) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        fx = fx * fx * (3f - 2f * fx);
        fy = fy * fy * (3f - 2f * fy);
        float a = hash(x0, y0, seed), b = hash(x0 + 1, y0, seed);
        float c = hash(x0, y0 + 1, seed), d = hash(x0 + 1, y0 + 1, seed);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    /** A repeatable number in [0, 1) for a grid point. */
    private static float hash(int x, int y, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 40) / (float) (1L << 24);
    }
}
