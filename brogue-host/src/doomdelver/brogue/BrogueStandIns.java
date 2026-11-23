package doomdelver.brogue;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Placeholder looks: which Delver monster or item sprite stands in for each Brogue kind until
 * Brogue-specific art exists. Presentation only; Brogue still decides everything.
 */
public final class BrogueStandIns {
    private BrogueStandIns() {
    }

    /** A Delver monster template: monsters.dat theme, name, and a size multiplier. */
    public static final class Look {
        public final String theme, name;
        public final float scale;

        Look(String theme, String name, float scale) {
            this.theme = theme;
            this.name = name;
            this.scale = scale;
        }
    }

    private static final Map<String, Look> MONSTERS = new LinkedHashMap<String, Look>();

    private static void m(String brogueName, String theme, String delverName, float scale) {
        MONSTERS.put(brogueName, new Look(theme, delverName, scale));
    }

    static {
        m("rat", "CAVE", "WORM", 0.8f);
        m("kobold", "SEWER", "GOBLIN", 0.8f);
        m("jackal", "CAVE", "WORM", 0.9f);
        m("eel", "CAVE", "WORM", 1.0f);
        m("monkey", "DUNGEON", "THIEF", 0.8f);
        m("bloat", "CAVE", "EYE", 1.0f);
        m("pit bloat", "CAVE", "EYE", 1.0f);
        m("explosive bloat", "CAVE", "EYE", 1.0f);
        m("goblin", "SEWER", "GOBLIN WARRIOR", 1.0f);
        m("goblin conjurer", "DUNGEON", "MAGE", 1.0f);
        m("goblin mystic", "DUNGEON", "DRUID", 1.0f);
        m("goblin totem", "UNDEAD", "ANIMATED SKULL", 1.2f);
        m("goblin warlord", "SEWER", "GOBLIN WARRIOR", 1.2f);
        m("pink jelly", "DUNGEON", "SLIME", 1.0f);
        m("acid mound", "SURPRISE", "RED_SLIME", 0.9f);
        m("acidic jelly", "SURPRISE", "RED_SLIME", 1.1f);
        m("black jelly", "SURPRISE", "RED_SLIME", 1.3f);
        m("toad", "DUNGEON", "SLIME", 0.7f);
        m("vampire bat", "SEWER", "VAMPIRE BAT", 1.0f);
        m("arrow turret", "UNDEAD", "ANIMATED SKULL", 1.0f);
        m("spark turret", "UNDEAD", "ANIMATED SKULL", 1.0f);
        m("dart turret", "UNDEAD", "ANIMATED SKULL", 1.0f);
        m("flame turret", "UNDEAD", "ANIMATED SKULL", 1.0f);
        m("centipede", "CAVE", "WORM", 1.0f);
        m("ogre", "CAVE", "ZOMBIE", 1.3f);
        m("ogre shaman", "DUNGEON", "DRUID", 1.3f);
        m("ogre totem", "UNDEAD", "ANIMATED SKULL", 1.3f);
        m("bog monster", "DUNGEON", "SLIME", 1.2f);
        m("spider", "CAVE", "SPIDER", 1.0f);
        m("will-o-the-wisp", "CAVE", "EYE", 0.7f);
        m("wisp", "CAVE", "EYE", 0.7f);
        m("wraith", "SPECIAL", "GHOST", 1.1f);
        m("zombie", "CAVE", "ZOMBIE", 1.1f);
        m("troll", "CAVE", "ZOMBIE", 1.3f);
        m("naga", "CAVE", "WORM", 1.4f);
        m("salamander", "CAVE", "WORM", 1.3f);
        m("dar blademaster", "DUNGEON", "THIEF2", 1.0f);
        m("dar priestess", "DUNGEON", "DRUIDETTE", 1.0f);
        m("dar battlemage", "DUNGEON", "MAGE", 1.0f);
        m("centaur", "DEBUG", "ARCHER", 1.2f);
        m("underworm", "CAVE", "WORM", 1.6f);
        m("sentinel", "UNDEAD", "ANIMATED SKULL", 1.2f);
        m("kraken", "CAVE", "WORM", 1.7f);
        m("lich", "BOSS", "LICH", 1.0f);
        m("phylactery", "UNDEAD", "ANIMATED SKULL", 0.8f);
        m("pixie", "CAVE", "EYE", 0.6f);
        m("phantom", "SPECIAL", "GHOST", 1.0f);
        m("imp", "SEWER", "GOBLIN", 0.9f);
        m("fury", "SEWER", "VAMPIRE BAT", 1.1f);
        m("revenant", "UNDEAD", "SKELETON", 1.1f);
        m("tentacle horror", "CAVE", "ZOMBIE", 1.6f);
        m("golem", "UNDEAD", "SKELETON", 1.6f);
        m("dragon", "CAVE", "ZOMBIE", 1.8f);
        m("vampire", "DUNGEON", "THIEF2", 1.0f);
        m("flamedancer", "DUNGEON", "MAGE", 1.1f);
        m("spectral blade", "UNDEAD", "ANIMATED SKULL", 0.6f);
        m("spectral sword", "UNDEAD", "ANIMATED SKULL", 0.6f);
        m("stone guardian", "UNDEAD", "SKELETON", 1.4f);
        m("winged guardian", "UNDEAD", "SKELETON", 1.4f);
        m("guardian spirit", "SPECIAL", "GHOST", 1.3f);
        m("Warden of Yendor", "BOSS", "LICH", 1.5f);
        m("eldritch totem", "UNDEAD", "ANIMATED SKULL", 1.3f);
        m("mirrored totem", "UNDEAD", "ANIMATED SKULL", 1.3f);
        m("unicorn", "DUNGEON", "DRUIDETTE", 1.2f);
        m("ifrit", "DUNGEON", "MAGE", 1.3f);
        m("phoenix", "CAVE", "EYE", 1.2f);
        m("phoenix egg", "UNDEAD", "ANIMATED SKULL", 0.7f);
        m("mangrove dryad", "DUNGEON", "DRUID", 1.1f);
    }

    /** The stand-in for a Brogue monster name; unknown kinds get a skeleton. */
    public static Look monster(String brogueName) {
        Look look = brogueName == null ? null : MONSTERS.get(brogueName);
        return look != null ? look : new Look("UNDEAD", "SKELETON", 1.0f);
    }

    // Delver's seven potion sprites, by Brogue potion colour (1-based itemColorsRef order).
    private static final String[] POTION_BY_COLOR = {
        "Red potion", "Red potion", "Gold potion", "Gold potion", "Green potion", "Blue potion", "Blue potion",
        "Purple potion", "Purple potion", "Purple potion", "Red potion", "Blue potion", "Green potion",
        "Dark potion", "Bright potion", "Bright potion", "Purple potion", "Gold potion", "Dark potion",
        "Blue potion", "Dark potion"};
    private static final String[] WEAPONS = {
        "Iron dagger", "Iron sword", "Steel sword", "Steel dagger", "Steel shortsword", "Iron spiked mace",
        "Iron mace", "Iron hammer", "Steel shortsword", "Steel sword", "Steel hammer", "Gilded hammer",
        "Arrows", "Arrows", "Arrows"};
    private static final String[] ARMOR = {
        "Leather armor", "Scalemail", "Chainmail", "Ring mail", "Platemail", "Jeweled platemail"};
    private static final String[] STAFFS = {
        "Storm wand", "Fire wand", "Paralyze wand", "Missile wand", "Ice wand"};

    /** Marker names for items drawn from a Delver class rather than an items.dat entry. */
    public static final String GOLD = "#gold", AMULET = "#amulet", KEY = "#key";

    /** The Delver items.dat name (or a # marker) standing in for a Brogue item. */
    public static String item(int category, int kind, int potionColor) {
        switch (category) {
            case BrogueNative.FOOD:
                return kind == 0 ? "Bread" : "Apple";
            case BrogueNative.WEAPON:
                return kind >= 0 && kind < WEAPONS.length ? WEAPONS[kind] : "Iron sword";
            case BrogueNative.ARMOR:
                return kind >= 0 && kind < ARMOR.length ? ARMOR[kind] : "Leather armor";
            case BrogueNative.POTION:
                return potionColor >= 1 && potionColor <= POTION_BY_COLOR.length ? POTION_BY_COLOR[potionColor - 1] : "Red potion";
            case BrogueNative.SCROLL:
                return "Scroll of Teleport";
            case BrogueNative.STAFF:
                return kind >= 0 && kind < STAFFS.length ? STAFFS[kind] : "Greater missile wand";
            case BrogueNative.WAND:
                return "Lesser missile wand";
            case BrogueNative.RING:
                return "Ring of Protection";
            case BrogueNative.CHARM:
                return "Amulet of Protection";
            case BrogueNative.GEM:
                return "Ring of Greater Protection";
            case BrogueNative.GOLD:
                return GOLD;
            case BrogueNative.AMULET:
                return AMULET;
            case BrogueNative.KEY:
                return KEY;
            default:
                return "Scroll of Teleport";
        }
    }
}
