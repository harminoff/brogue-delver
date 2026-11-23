package doomdelver.brogue;

import com.badlogic.gdx.graphics.Color;
import com.interrupt.dungeoneer.entities.Entity;
import com.interrupt.dungeoneer.entities.Group;
import com.interrupt.dungeoneer.entities.Model;
import com.interrupt.dungeoneer.entities.Player;
import com.interrupt.dungeoneer.entities.Sprite;
import com.interrupt.dungeoneer.entities.triggers.ButtonModel;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.managers.EntityManager;
import com.interrupt.utils.JsonUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Looks for Brogue features that have no single Delver prefab, built from Delver's own meshes
 * and sprites: levers on wall faces, crystal formations, braziers, portals, webs, nets and the
 * chains around captives. Purely visual: Brogue decides what they do.
 */
final class BrogueLooks {
    /** Turns that point a wall fixture's front toward N, E, S, W (Delver degrees about z). */
    static final float[] FACING_YAW = {180f, 90f, 0f, 270f};
    /** How far in front of its wall face a lever stands (Delver's lever is a floor lever). */
    static final float LEVER_OUT = 0.24f;
    /** Delver draws a model's mesh origin at z − 0.5, so floor + 0.5 stands it on the floor. */
    static final float ON_FLOOR = 0.5f;
    static final float CRYSTAL_SCALE = 1.6f, CRYSTAL_WALL_SCALE = 3.2f, LEVER_SCALE = 1.5f;

    private static final int[][] CARDINALS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // N E S W

    private BrogueLooks() {
    }

    /**
     * The entities for one look at cell (x, y): {@code floor} is the cell's floor height,
     * {@code ceiling} the level's ceiling, {@code facing} the side a wall fixture faces (0..3).
     */
    static List<Entity> make(String look, int x, int y, float floor, float ceiling, int facing) {
        List<Entity> out = new ArrayList<Entity>();
        float cx = x + 0.5f, cy = y + 0.5f;
        if (look.equals("#lever") || look.equals("#lever-pulled")) {
            // Delver's own floor lever, just in front of the wall face, with its handle swapped
            // for one Delver's use key can't move: only Brogue pulls levers.
            int d = facing < 0 ? 2 : facing;
            Entity lever = EntityManager.instance.getEntity("Triggers", "Lever");
            if (lever instanceof Group) {
                Group group = (Group) lever;
                for (int i = 0; i < group.entities.size; i++) {
                    Entity part = group.entities.get(i);
                    part.isSolid = false;
                    part.scale *= LEVER_SCALE; // a Brogue lever is a clue: make it easy to spot
                    if (part instanceof ButtonModel) {
                        LeverHandle handle = JsonUtil.fromJson(LeverHandle.class, JsonUtil.toJson(part, ButtonModel.class));
                        handle.isSolid = false;
                        handle.setPulled(look.equals("#lever-pulled"));
                        group.entities.set(i, handle);
                    }
                }
                place(group, cx + CARDINALS[d][0] * (0.5f + LEVER_OUT), cy + CARDINALS[d][1] * (0.5f + LEVER_OUT), floor + ON_FLOOR);
                group.rotation.set(0f, 0f, FACING_YAW[d]);
                out.add(group);
            }
        } else if (look.equals("#crystal") || look.equals("#crystal-lit") || look.equals("#crystal-wall")) {
            Model crystal = model("meshes/crystal.obj", null, cx, cy, floor + ON_FLOOR);
            crystal.scale = look.equals("#crystal-wall") ? CRYSTAL_WALL_SCALE : CRYSTAL_SCALE;
            if (look.equals("#crystal-lit")) {
                crystal.fullbrite = true;
            }
            out.add(crystal);
        } else if (look.equals("#brazier")) {
            out.add(model("meshes/brazier.obj", "textures/Temple/temple_meshes.png", cx, cy, floor + ON_FLOOR));
        } else if (look.equals("#portal")) {
            Entity sparkle = EntityManager.instance.getEntity("Generator", "Magic Fire Effect");
            if (sparkle != null) {
                place(sparkle, cx, cy, floor + ON_FLOOR);
                out.add(sparkle);
            }
        } else if (look.equals("#web") || look.equals("#net")) {
            Sprite web = new Sprite();
            web.spriteAtlas = "cave_sprite";
            web.tex = 17;
            web.isSolid = false;
            web.isDynamic = false;
            if (look.equals("#net")) {
                web.color = new Color(0.75f, 0.55f, 0.3f, 1f); // Brogue's netting is brown
            }
            place(web, cx, cy, floor + ON_FLOOR);
            out.add(web);
        } else if (look.equals("#chain")) {
            // The chain mesh hangs down from its origin: hang it from the ceiling.
            Model chain = model("meshes/Dungeon/chain_hanging_1.obj", "textures/Dungeon/meshes.png", cx, cy, ceiling + ON_FLOOR - 0.02f);
            chain.bakeLighting = true; // as Delver's own hanging chains
            chain.shader = "swing";
            out.add(chain);
        }
        return out;
    }

    /**
     * The handle of a Brogue lever: Delver's lever handle shown up or pulled, which Delver's use
     * key doesn't move and which fires no Delver triggers. Brogue's lever is pulled by walking
     * into it.
     */
    public static class LeverHandle extends ButtonModel {
        public LeverHandle() {
        }

        /** Shows the handle at the end of Delver's pull animation, or at its start. */
        void setPulled(boolean pulled) {
            try {
                java.lang.reflect.Field time = ButtonModel.class.getDeclaredField("animationTime");
                time.setAccessible(true);
                time.setFloat(this, pulled ? triggerAnimationTime : 0f);
            } catch (Exception e) {
                Launcher.log("Could not set the lever handle's pose: " + e);
            }
        }

        @Override
        public void use(Player p, float projx, float projy) {
            Game.ShowMessage("To pull the lever, walk into it.", 2f);
        }

        @Override
        public void fire(String value) {
        }

        @Override
        public void onTrigger(Entity instigator, String value) {
        }
    }

    private static Model model(String mesh, String texture, float x, float y, float z) {
        Model m = texture == null ? new Model(mesh) : new Model(mesh, texture);
        m.isSolid = false;
        m.isDynamic = false;
        place(m, x, y, z);
        return m;
    }

    private static void place(Entity e, float x, float y, float z) {
        e.x = x;
        e.y = y;
        e.z = z;
    }
}
