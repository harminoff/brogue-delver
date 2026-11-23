package doomdelver.brogue;

import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.entities.Stairs;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.utils.JsonUtil;

/**
 * Delver's stairs look (ladder sprite; the hatch textures are on the tile) on a Brogue stairs
 * cell. Only Brogue changes level: you walk into the stairs and Brogue takes you; Delver's own
 * "use the stairs" level change is switched off.
 */
public class BrogueStairs extends Stairs {
    public BrogueStairs() {
        super();
    }

    /** A copy of the theme's stairs prefab (or a default) as this class. */
    public static BrogueStairs create(Stairs template, StairDirection direction) {
        BrogueStairs stairs = null;
        if (template != null) {
            stairs = JsonUtil.fromJson(BrogueStairs.class, JsonUtil.toJson(template, Stairs.class));
        }
        if (stairs == null) {
            stairs = new BrogueStairs();
            stairs.tex = 7;
        }
        stairs.direction = direction;
        stairs.tileMaterial = null; // BrogueMapBuilder already put the hatch on the tile
        return stairs;
    }

    @Override
    public void use(Player player, float projx, float projy) {
        Game.ShowMessage("Walk into the stairs to take them.", 2f);
    }

    @Override
    public void changeLevel(Level level) {
        // Brogue decides when the player changes depth.
    }

    @Override
    public void onTrigger(Entity instigator, String value) {
        // Brogue decides when the player changes depth.
    }
}
