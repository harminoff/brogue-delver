package doomdelver.brogue;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.interrupt.dungeoneer.overlays.OverlayManager;
import com.interrupt.dungeoneer.overlays.WindowOverlay;
import com.interrupt.dungeoneer.ui.UiSkin;

/**
 * Brogue's description of one cell (L key): what Brogue shows when you hover the mouse over it.
 * For a creature, its full entry (how hard it hits, how many hits it takes, what it is doing);
 * for an item, Brogue's item text; otherwise Brogue's one-line description of the place.
 */
public class BrogueLookOverlay extends WindowOverlay {
    private final String title, text;
    private boolean closed;
    private boolean firstTick = true;

    /** {@code look} is {@link BrogueNative#inspectCell}'s {kind, title, summary, detail}. */
    public BrogueLookOverlay(String[] look) {
        String detail = orEmpty(BrogueText.clean(look[3]));
        String summary = orEmpty(BrogueText.clean(look[2]));
        this.title = orEmpty(BrogueText.clean(look[1]));
        this.text = detail.isEmpty() ? summary : summary.isEmpty() ? detail : summary + "\n\n" + detail;
    }

    @Override
    public Table makeContent() {
        Skin skin = UiSkin.getSkin();
        Table content = new Table();
        Label titleLabel = new Label(capitalized(title), skin);
        titleLabel.setWrap(true);
        titleLabel.setAlignment(1);
        content.add(titleLabel).width(420f).padBottom(6f).row();
        Label body = new Label(capitalized(text), skin);
        body.setWrap(true);
        body.setFontScale(0.75f);
        content.add(body).width(420f).left().row();
        Label foot = new Label("L or Esc: close", skin);
        foot.setFontScale(0.7f);
        foot.setColor(Color.GRAY);
        content.add(foot).padTop(8f).row();
        return content;
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String capitalized(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Override
    public void tick(float delta) {
        super.tick(delta);
        if (closed) {
            return;
        }
        if (firstTick) {
            firstTick = false; // the L that opened the window is still "just pressed"
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            close();
        }
    }

    /** Closes the window (if it isn't already). */
    public void close() {
        if (!closed) {
            closed = true;
            OverlayManager.instance.remove(this);
        }
    }

    /** The text shown (for tests). */
    public String text() {
        return title + ": " + text;
    }
}
