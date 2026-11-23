package doomdelver.brogue;

import com.interrupt.dungeoneer.entities.Fire;
import com.interrupt.dungeoneer.game.Level;
import com.interrupt.utils.JsonUtil;

/**
 * Delver's fire look (animated flame, light, sparks, crackle) on a cell Brogue says is burning.
 * Delver's own fire rules are off: it never spreads, burns anything or burns out by itself;
 * {@link BrogueLevel} adds and removes it as Brogue's fire changes.
 */
public class BrogueFire extends Fire {
    public int cellX, cellY;

    public BrogueFire() {
        super();
    }

    /**
     * A fire for a cell. {@code burnsOut} and {@code makeSound} are package-private in Fire, so
     * they are set through Delver's JSON reader, which can set them.
     */
    public static BrogueFire create(boolean withSound) {
        BrogueFire fire = JsonUtil.fromJson(BrogueFire.class,
                "{\"burnsOut\":false,\"makeSound\":" + withSound + "}");
        return fire != null ? fire : new BrogueFire();
    }

    @Override
    public void burn(Level level) {
        // Brogue decides what fire hurts.
    }

    @Override
    public void spread(Level level) {
        // Brogue decides where fire spreads.
    }
}
