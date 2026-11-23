package doomdelver.brogue;

import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Item;
import com.interrupt.dungeoneer.entities.items.Gold;
import com.interrupt.dungeoneer.entities.items.Key;
import com.interrupt.dungeoneer.entities.items.QuestItem;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.dungeoneer.tiles.Tile;

import java.util.HashMap;
import java.util.Map;

/**
 * Shows one Brogue floor item with a Delver item's sprite. It is only a picture: you can't
 * pick it up in Delver; walking onto its cell lets Brogue pick it up, and it disappears when
 * Brogue's floor no longer has it.
 */
public class BrogueFloorItem extends Entity {
    public long brogueId;
    public String brogueName;
    public int cellX, cellY;

    private static final Map<String, Item> LOOKS = new HashMap<String, Item>();

    public BrogueFloorItem() {
        super();
        isSolid = false;
        isDynamic = true;
    }

    /** A sprite matching the Delver item (or # marker) {@code look}; null if Delver has none. */
    public static BrogueFloorItem create(String look) {
        Item template = template(look);
        if (template == null) {
            return null;
        }
        BrogueFloorItem item = new BrogueFloorItem();
        item.artType = template.artType != null ? template.artType : ArtType.item;
        item.spriteAtlas = template.spriteAtlas;
        item.tex = template.tex;
        item.scale = template.scale;
        item.yOffset = template.yOffset;
        item.collision.set(template.collision);
        return item;
    }

    private static Item template(String look) {
        if (LOOKS.containsKey(look)) {
            return LOOKS.get(look);
        }
        Item item;
        if (BrogueStandIns.GOLD.equals(look)) {
            item = new Gold();
        } else if (BrogueStandIns.AMULET.equals(look)) {
            item = new QuestItem();
        } else if (BrogueStandIns.KEY.equals(look)) {
            item = new Key(0f, 0f);
        } else {
            item = Game.GetItemManager().FindItem(look, Item.ItemCondition.normal);
        }
        LOOKS.put(look, item);
        return item;
    }

    public void placeAt(Level level, int x, int y) {
        cellX = x;
        cellY = y;
        this.x = x + 0.5f;
        this.y = y + 0.5f;
        Tile t = level.getTileOrNull(x, y);
        z = (t != null ? BrogueMapBuilder.centreFloor(t) : -0.5f) + 0.5f;
    }

    @Override
    public void tick(Level level, float delta) {
        xa = ya = za = 0f; // a picture: no Delver physics or pickup
    }

    @Override
    public void use(com.interrupt.dungeoneer.entities.Player p, float projx, float projy) {
        Game.ShowMessage(brogueName != null ? brogueName + "\n(walk onto it to pick it up)" : "Walk onto it to pick it up.", 2.5f);
    }
}
