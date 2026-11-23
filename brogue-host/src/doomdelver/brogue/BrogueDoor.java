package doomdelver.brogue;

import com.interrupt.dungeoneer.entities.Door;
import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.entities.items.Weapon;
import com.interrupt.dungeoneer.game.Game;

/**
 * A Delver door that only Brogue opens and closes. Brogue opens a door when something steps
 * into it; {@link BrogueLevel} copies that state here after every turn. Delver's own use,
 * lock, stuck and break behaviour is switched off.
 */
public class BrogueDoor extends Door {
    public int cellX, cellY;

    public BrogueDoor() {
        super();
    }

    public BrogueDoor(Door look) {
        super(look);
        doorState = DoorState.CLOSED; // the copy may roll Delver's "stuck" state
        stuckChance = 0f;
        breakable = false;
        isLocked = false;
        takesKey = false;
        triggersId = "";
    }

    /** Matches Brogue: animates open or closed if the state differs. */
    public void setBrogueOpen(boolean open) {
        boolean isOpen = doorState == DoorState.OPEN || doorState == DoorState.OPENING;
        if (open && !isOpen) {
            doOpen(false);
        } else if (!open && isOpen) {
            doClose(false);
        }
    }

    @Override
    public void use(Player p, float projx, float projy) {
        Game.ShowMessage("Walk into the door to open it.", 2f);
    }

    @Override
    public void hit(float projx, float projy, int damage, float knockback, Weapon.DamageType damageType, Entity instigator) {
        // Brogue decides what attacks do.
    }
}
