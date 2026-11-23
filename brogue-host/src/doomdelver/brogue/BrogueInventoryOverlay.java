package doomdelver.brogue;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.interrupt.dungeoneer.overlays.OverlayManager;
import com.interrupt.dungeoneer.overlays.WindowOverlay;
import com.interrupt.dungeoneer.ui.UiSkin;

/**
 * Brogue's inventory in a Delver window. Two uses:
 * <ul>
 *   <li>Browse (I key): items by Brogue's inventory letter. Press a letter (or click) to see
 *       Brogue's description, then an action key Brogue allows for it: e equip, r remove,
 *       a apply (eat, drink, read, use), t throw, z zap, d drop. Throws and zaps then aim along
 *       your view. I or Esc closes.</li>
 *   <li>Choose: Brogue asked which item (a scroll of identify, a ring to replace…); only the
 *       offered items are listed and picking one answers Brogue. Esc cancels only when Brogue
 *       allows it.</li>
 * </ul>
 * Everything shown comes from the latest Brogue snapshot; every action goes to Brogue.
 */
public class BrogueInventoryOverlay extends WindowOverlay {
    private final BroguePlayer player;
    private final BrogueLevel level;
    private final long[] choices;
    private final String prompt;
    private final boolean cancelAllowed;
    /** Snapshot index of the selected item (browse mode), or −1. */
    private int selected = -1;
    private boolean closed;
    private boolean firstTick = true;

    public BrogueInventoryOverlay(BroguePlayer player, BrogueLevel level, long[] choices, String prompt, boolean cancelAllowed) {
        this.player = player;
        this.level = level;
        this.choices = choices;
        this.prompt = prompt;
        this.cancelAllowed = cancelAllowed;
    }

    private boolean choosing() {
        return choices != null;
    }

    private boolean offered(long id) {
        if (choices == null) {
            return true;
        }
        for (long c : choices) {
            if (c == id) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Table makeContent() {
        Skin skin = UiSkin.getSkin();
        BrogueSnapshot s = level.snapshot();
        Table content = new Table();

        String title = choosing() ? (prompt != null && !prompt.isEmpty() ? prompt : "Choose an item") : "Inventory";
        Label titleLabel = new Label(title, skin);
        titleLabel.setWrap(true);
        titleLabel.setAlignment(1);
        content.add(titleLabel).width(360f).padBottom(6f).row();

        Table list = new Table();
        int shown = 0;
        for (final int i : s.carriedItems()) {
            if (!offered(s.item(i, BrogueNative.IT_ID))) {
                continue;
            }
            char letter = (char) s.item(i, BrogueNative.IT_LETTER);
            boolean equipped = s.item(i, BrogueNative.IT_EQUIPPED) != 0;
            Label row = new Label(letter + ")  " + BrogueText.clean(s.itemName(i)) + (equipped ? "   (in use)" : ""), skin);
            row.setFontScale(0.8f);
            if (i == selected) {
                row.setColor(Color.YELLOW);
            } else if (equipped) {
                row.setColor(new Color(0.75f, 0.9f, 1f, 1f));
            }
            row.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    pick(i);
                }
            });
            list.add(row).left().padBottom(1f).row();
            shown++;
        }
        if (shown == 0) {
            list.add(new Label("(nothing)", skin)).left().row();
        }
        content.add(list).left().row();

        if (!choosing() && selected >= 0) {
            String detail = BrogueText.clean(s.itemDetail(selected));
            if (detail != null && !detail.isEmpty()) {
                Label d = new Label(detail, skin);
                d.setWrap(true);
                d.setFontScale(0.7f);
                d.setColor(new Color(0.85f, 0.85f, 0.85f, 1f));
                content.add(d).width(360f).padTop(6f).row();
            }
            Table actions = new Table();
            int allowed = (int) s.item(selected, BrogueNative.IT_ACTIONS);
            addAction(actions, skin, allowed, BrogueNative.CAN_EQUIP, "e: equip", BrogueNative.COMMAND_EQUIP);
            addAction(actions, skin, allowed, BrogueNative.CAN_UNEQUIP, "r: remove", BrogueNative.COMMAND_UNEQUIP);
            addAction(actions, skin, allowed, BrogueNative.CAN_APPLY, "a: " + applyVerb(s), BrogueNative.COMMAND_APPLY);
            addAction(actions, skin, allowed, BrogueNative.CAN_THROW, "t: throw", BrogueNative.COMMAND_THROW);
            addAction(actions, skin, allowed, BrogueNative.CAN_ZAP_STAFF, "z: zap", BrogueNative.COMMAND_USE_STAFF);
            addAction(actions, skin, allowed, BrogueNative.CAN_ZAP_WAND, "z: zap", BrogueNative.COMMAND_USE_WAND);
            addAction(actions, skin, allowed, BrogueNative.CAN_DROP, "d: drop", BrogueNative.COMMAND_DROP);
            content.add(actions).padTop(6f).row();
        }

        String footer = choosing()
                ? (cancelAllowed ? "Press a letter to choose.  Esc: cancel" : "Press a letter to choose.")
                : (selected >= 0 ? "Another letter: back to the list.  I or Esc: close" : "Press a letter to select.  I or Esc: close");
        Label foot = new Label(footer, skin);
        foot.setFontScale(0.7f);
        foot.setColor(Color.GRAY);
        content.add(foot).padTop(8f).row();
        return content;
    }

    private String applyVerb(BrogueSnapshot s) {
        switch ((int) s.item(selected, BrogueNative.IT_CATEGORY)) {
            case BrogueNative.FOOD:
                return "eat";
            case BrogueNative.POTION:
                return "drink";
            case BrogueNative.SCROLL:
                return "read";
            default:
                return "use";
        }
    }

    private void addAction(Table actions, Skin skin, int allowed, int bit, String text, final int command) {
        if ((allowed & bit) == 0) {
            return;
        }
        TextButton button = new TextButton(text, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                act(command);
            }
        });
        actions.add(button).padLeft(6f).padRight(6f).padTop(2f).padBottom(2f);
    }

    /** Same as pressing an inventory letter in the window (for scripted checks). */
    public void pickLetter(char letter) {
        int index = level.snapshot().carriedByLetter(letter);
        if (index >= 0 && offered(level.snapshot().item(index, BrogueNative.IT_ID))) {
            pick(index);
        }
    }

    /** Selects (browse) or answers with (choose) the item at this snapshot index. */
    private void pick(int index) {
        BrogueSnapshot s = level.snapshot();
        if (choosing()) {
            long id = s.item(index, BrogueNative.IT_ID);
            close();
            player.answerChoice(id);
            return;
        }
        selected = index == selected ? -1 : index;
        makeLayout();
    }

    private void act(int command) {
        if (selected < 0) {
            return;
        }
        BrogueSnapshot s = level.snapshot();
        long id = s.item(selected, BrogueNative.IT_ID);
        String name = s.itemName(selected);
        close();
        player.requestItemCommand(command, id, name);
    }

    @Override
    public void tick(float delta) {
        super.tick(delta);
        if (closed) {
            return;
        }
        if (firstTick) {
            firstTick = false; // the key that opened the window is still "just pressed"
            return;
        }
        if (choosing() && !player.isPaused()) {
            close(); // answered some other way
            return;
        }
        if (!choosing() && Gdx.input.isKeyJustPressed(Input.Keys.I)) {
            close();
            return;
        }
        BrogueSnapshot s = level.snapshot();
        if (!choosing() && selected >= 0) {
            int allowed = (int) s.item(selected, BrogueNative.IT_ACTIONS);
            if (key(Input.Keys.E) && (allowed & BrogueNative.CAN_EQUIP) != 0) {
                act(BrogueNative.COMMAND_EQUIP);
                return;
            } else if (key(Input.Keys.R) && (allowed & BrogueNative.CAN_UNEQUIP) != 0) {
                act(BrogueNative.COMMAND_UNEQUIP);
                return;
            } else if (key(Input.Keys.A) && (allowed & BrogueNative.CAN_APPLY) != 0) {
                act(BrogueNative.COMMAND_APPLY);
                return;
            } else if (key(Input.Keys.T) && (allowed & BrogueNative.CAN_THROW) != 0) {
                act(BrogueNative.COMMAND_THROW);
                return;
            } else if (key(Input.Keys.Z) && (allowed & BrogueNative.CAN_ZAP_STAFF) != 0) {
                act(BrogueNative.COMMAND_USE_STAFF);
                return;
            } else if (key(Input.Keys.Z) && (allowed & BrogueNative.CAN_ZAP_WAND) != 0) {
                act(BrogueNative.COMMAND_USE_WAND);
                return;
            } else if (key(Input.Keys.D) && (allowed & BrogueNative.CAN_DROP) != 0) {
                act(BrogueNative.COMMAND_DROP);
                return;
            }
        }
        for (int k = Input.Keys.A; k <= Input.Keys.Z; k++) {
            if (key(k)) {
                int index = s.carriedByLetter((char) ('a' + (k - Input.Keys.A)));
                if (index >= 0 && offered(s.item(index, BrogueNative.IT_ID))) {
                    pick(index);
                }
                return;
            }
        }
    }

    private static boolean key(int code) {
        return Gdx.input.isKeyJustPressed(code);
    }

    /** Closes the window (if it isn't already). */
    public void close() {
        if (!closed) {
            closed = true;
            OverlayManager.instance.remove(this);
        }
    }
}
