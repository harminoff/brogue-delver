package doomdelver.brogue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** An immutable copy of Brogue's current depth: header plus every cell. */
public final class BrogueSnapshot {
    private static final Map<Integer, String> NAMES = new HashMap<Integer, String>();

    private final int[] header;
    private final int[] cells;
    private final long[] creatures;
    private final long[] items;
    private final String[] itemNames;
    public final int width;
    public final int height;
    public final int creatureCount;
    public final int itemCount;

    private BrogueSnapshot(int[] header, int[] cells, long[] creatures, int creatureCount, long[] items, int itemCount,
                           String[] itemNames) {
        this.header = header;
        this.cells = cells;
        this.creatures = creatures;
        this.creatureCount = creatureCount;
        this.items = items;
        this.itemCount = itemCount;
        this.itemNames = itemNames;
        this.width = header[BrogueNative.H_WIDTH];
        this.height = header[BrogueNative.H_HEIGHT];
    }

    /** Copies the bridge's current state. Call on the thread that drives Brogue. */
    public static BrogueSnapshot capture() {
        BrogueSession.require(BrogueNative.refresh(), "get_state");
        int[] header = new int[BrogueNative.HEADER_SIZE];
        BrogueSession.require(BrogueNative.copyHeader(header), "copy header");
        int[] cells = new int[header[BrogueNative.H_WIDTH] * header[BrogueNative.H_HEIGHT] * BrogueNative.CELL_STRIDE];
        BrogueSession.require(BrogueNative.copyCells(cells), "copy cells");
        long[] creatures = new long[BrogueNative.MAX_CREATURES * BrogueNative.CREATURE_STRIDE];
        int creatureCount = BrogueNative.copyCreatures(creatures);
        long[] items = new long[BrogueNative.MAX_ITEMS * BrogueNative.ITEM_STRIDE];
        int itemCount = BrogueNative.copyItems(items);
        if (creatureCount < 0 || itemCount < 0) {
            throw new IllegalStateException("Brogue creature/item copy failed");
        }
        String[] names = new String[itemCount];
        String[] details = new String[itemCount];
        for (int i = 0; i < itemCount; i++) {
            // The bridge names items without Brogue's details ("darts"); add the count back.
            String name = BrogueNative.itemName(i);
            long quantity = items[i * BrogueNative.ITEM_STRIDE + BrogueNative.IT_QUANTITY];
            names[i] = name != null && quantity > 1 && !Character.isDigit(name.charAt(0)) ? quantity + " " + name : name;
            if (items[i * BrogueNative.ITEM_STRIDE + BrogueNative.IT_CARRIED] != 0) {
                details[i] = BrogueNative.itemDetail(i);
            }
        }
        BrogueSnapshot s = new BrogueSnapshot(header, cells, creatures, creatureCount, items, itemCount, names);
        s.itemDetails = details;
        BrogueSession.require(BrogueNative.gameResult(s.result), "game result");
        s.light = new short[s.width * s.height * 3];
        if (BrogueNative.copyLight(s.light) != s.width * s.height) {
            s.light = null; // the level is drawn with Delver's own lights then
        }
        if (s.gameEnded()) {
            s.endCause = BrogueNative.gameResultText(0);
            s.endSummary = BrogueNative.gameResultText(1);
        }
        return s;
    }

    private String[] itemDetails;
    private final long[] result = new long[BrogueNative.GAME_RESULT_SIZE];
    private short[] light;

    /** Brogue's light on a cell, one channel (0 red, 1 green, 2 blue; 100 = fully lit), or -1 if not available. */
    public int light(int x, int y, int channel) {
        return light == null ? -1 : light[(x + y * width) * 3 + channel];
    }
    private String endCause, endSummary;

    /** How the game stands ({@code BrogueNative.G_*}): outcome, score, state hash… */
    public long result(int field) {
        return result[field];
    }

    /**
     * A hash of the game state without the bridge's entity ids (renumbered when a save is
     * loaded) or cell colours (Brogue's shimmering colours are cosmetic): depth, turn, player,
     * every cell's terrain and flags, every creature and item. Equal fingerprints before a save
     * and after continuing it, or after the same actions with and without a save in between,
     * mean Brogue's game is the same.
     */
    public long fingerprint() {
        long h = mix(1469598103934665603L, header[BrogueNative.H_DEPTH]);
        for (int i = 3; i < header.length; i++) {
            h = mix(h, header[i]);
        }
        for (int i = 0; i < width * height; i++) {
            int base = i * BrogueNative.CELL_STRIDE;
            for (int f : new int[] {BrogueNative.C_DUNGEON, BrogueNative.C_LIQUID, BrogueNative.C_GAS, BrogueNative.C_SURFACE,
                    BrogueNative.C_BITS, BrogueNative.C_TERRAIN_FLAGS, BrogueNative.C_MACHINE_FEATURE, BrogueNative.C_GAS_VOLUME}) {
                h = mix(h, cells[base + f]);
            }
        }
        long[] parts = new long[creatureCount + itemCount];
        for (int i = 0; i < creatureCount; i++) {
            long c = 17;
            for (int f = 1; f < BrogueNative.CREATURE_STRIDE; f++) {
                c = mix(c, creature(i, f));
            }
            parts[i] = c;
        }
        for (int i = 0; i < itemCount; i++) {
            long c = 31;
            for (int f = 1; f < BrogueNative.ITEM_STRIDE; f++) {
                c = mix(c, item(i, f));
            }
            parts[creatureCount + i] = c;
        }
        Arrays.sort(parts); // list order may change with the ids
        for (long p : parts) {
            h = mix(h, p);
        }
        return h;
    }

    private static long mix(long hash, long value) {
        return (hash ^ value) * 1099511628211L;
    }

    /** True once Brogue's game is over (death or victory). */
    public boolean gameEnded() {
        return result[BrogueNative.G_ENDED] != 0;
    }

    /** Brogue's own words for how the game ended ("Killed by a jackal on depth 3"), or null. */
    public String endCause() {
        return endCause;
    }

    /** Brogue's longer end-of-game summary, or null. */
    public String endSummary() {
        return endSummary;
    }

    /** Brogue's description of a carried item, or null. */
    public String itemDetail(int index) {
        return itemDetails[index];
    }

    /** Indexes of carried items in inventory-letter order. */
    public int[] carriedItems() {
        java.util.List<Integer> carried = new java.util.ArrayList<Integer>();
        for (int i = 0; i < itemCount; i++) {
            if (item(i, BrogueNative.IT_CARRIED) != 0) {
                carried.add(Integer.valueOf(i));
            }
        }
        java.util.Collections.sort(carried, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Long.compare(item(a.intValue(), BrogueNative.IT_LETTER), item(b.intValue(), BrogueNative.IT_LETTER));
            }
        });
        int[] out = new int[carried.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = carried.get(i).intValue();
        }
        return out;
    }

    /** The index of the carried item with this inventory letter, or −1. */
    public int carriedByLetter(char letter) {
        for (int i = 0; i < itemCount; i++) {
            if (item(i, BrogueNative.IT_CARRIED) != 0 && item(i, BrogueNative.IT_LETTER) == letter) {
                return i;
            }
        }
        return -1;
    }

    /** The index of the item with this Brogue id, or −1. */
    public int itemById(long id) {
        for (int i = 0; i < itemCount; i++) {
            if (item(i, BrogueNative.IT_ID) == id) {
                return i;
            }
        }
        return -1;
    }

    /** One of the {@code BrogueNative.CR_*} values for creature {@code index}. */
    public long creature(int index, int field) {
        return creatures[index * BrogueNative.CREATURE_STRIDE + field];
    }

    /** One of the {@code BrogueNative.IT_*} values for item {@code index}. */
    public long item(int index, int field) {
        return items[index * BrogueNative.ITEM_STRIDE + field];
    }

    /** Brogue's name for an item ("3 rations of food", "a scroll entitled …"), or null. */
    public String itemName(int index) {
        return itemNames[index];
    }

    public int header(int index) {
        return header[index];
    }

    public int depth() {
        return header[BrogueNative.H_DEPTH];
    }

    public int playerX() {
        return header[BrogueNative.H_PLAYER_X];
    }

    public int playerY() {
        return header[BrogueNative.H_PLAYER_Y];
    }

    public boolean inBounds(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    /** One of the {@code BrogueNative.C_*} values for a cell. */
    public int cell(int x, int y, int field) {
        return cells[(y * width + x) * BrogueNative.CELL_STRIDE + field];
    }

    public boolean has(int x, int y, int bits) {
        return (cell(x, y, BrogueNative.C_BITS) & bits) != 0;
    }

    /** Brogue's tile type name for one of the four layers (C_DUNGEON … C_SURFACE). */
    public String layerName(int x, int y, int layer) {
        return name(cell(x, y, layer));
    }

    public static String name(int tileType) {
        Integer key = Integer.valueOf(tileType);
        String name = NAMES.get(key);
        if (name == null && !NAMES.containsKey(key)) {
            name = BrogueNative.tileTypeName(tileType);
            NAMES.put(key, name);
        }
        return name;
    }
}
