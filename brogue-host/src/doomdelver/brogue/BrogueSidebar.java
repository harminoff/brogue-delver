package doomdelver.brogue;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.interrupt.dungeoneer.game.Game;
import com.interrupt.dungeoneer.ui.UiSkin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Brogue's sidebar in Delver's HUD (top left): the player's entry, then the creatures in view,
 * nearest first, each as Brogue writes it (name, health, nutrition, status effects with their
 * time left, strength and armour, gold, stealth range; for a monster, what it is doing). Below
 * the crosshair, a line with Brogue's description of what you are looking at.
 *
 * <p>Everything comes from {@link BrogueNative#sidebar} and {@link BrogueNative#inspectCell};
 * this only lays it out. It lives on Delver's HUD stage ({@code Game.ui}), so it shows and hides
 * with Delver's own HUD.
 */
final class BrogueSidebar {
    /** At most this many creatures are listed (Brogue lists as many as its sidebar has room for). */
    static final int MAX_CREATURES = 4;
    /**
     * Sizes in Delver's overlay units (as its windows use: GetUiSize() / 22 pixels each, about
     * 4 pixels at 1080p), so the panel scales with Delver's own UI size option.
     */
    static final float WIDTH = 104f, BAR_HEIGHT = 8.5f, TITLE_SCALE = 0.6f, ROW_SCALE = 0.48f, PAD = 3f;

    private Table root, panel, lookRoot, lookBox;
    private Label lookLabel;
    private TextureRegion white;
    private float scale = 1f;
    /** The rows last shown (for tests and logs). */
    private final List<String> shown = new ArrayList<String>();

    private static BrogueSidebar shared;

    /**
     * The one panel. A continued game or the next run makes a new player, but Delver may keep its
     * HUD stage, so a panel per player would leave the old one showing.
     */
    static BrogueSidebar shared() {
        if (shared == null) {
            shared = new BrogueSidebar();
        }
        return shared;
    }

    private BrogueSidebar() {
    }

    /** Puts the panel on Delver's current HUD stage (which Delver may have replaced). */
    void attach() {
        if (Game.ui == null) {
            return;
        }
        if (root == null) {
            build();
        }
        if (root.getStage() != Game.ui) {
            root.remove();
            lookRoot.remove();
            Game.ui.addActor(root);
            Game.ui.addActor(lookRoot);
        }
    }

    private void build() {
        Pixmap pixel = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixel.setColor(Color.WHITE);
        pixel.fill();
        white = new TextureRegion(new Texture(pixel));
        pixel.dispose();
        scale = Math.max(1f, Game.GetUiSize() / 22f); // pixels per overlay unit

        root = new Table();
        root.setFillParent(true);
        root.top().left();
        root.setTouchable(Touchable.disabled);
        panel = new Table();
        panel.setBackground(new TextureRegionDrawable(white).tint(new Color(0f, 0f, 0f, 0.45f)));
        panel.pad(PAD * scale);
        root.add(panel).padLeft(PAD * scale).padTop(PAD * scale).top().left();

        lookRoot = new Table();
        lookRoot.setFillParent(true);
        lookRoot.bottom();
        lookRoot.setTouchable(Touchable.disabled);
        lookLabel = new Label("", UiSkin.getSkin());
        lookLabel.setFontScale(ROW_SCALE * scale);
        lookLabel.setAlignment(Align.center);
        lookLabel.setColor(new Color(0.85f, 0.85f, 0.85f, 1f));
        lookBox = new Table(); // a dark backing as wide as the text, so it reads over fire and light
        lookBox.setBackground(new TextureRegionDrawable(white).tint(new Color(0f, 0f, 0f, 0.5f)));
        lookBox.pad(1.5f * scale, PAD * scale, 1.5f * scale, PAD * scale);
        lookBox.add(lookLabel);
        lookBox.setVisible(false);
        lookRoot.add(lookBox).padBottom(26f * scale);
    }

    /** Rebuilds the panel from Brogue's current state. Call on the thread that drives Brogue. */
    void refresh(BrogueSnapshot s) {
        attach();
        if (panel == null) {
            return;
        }
        panel.clearChildren();
        shown.clear();
        Skin skin = UiSkin.getSkin();
        Label depth = new Label("Depth " + s.depth(), skin);
        depth.setFontScale(ROW_SCALE * scale);
        depth.setColor(Color.LIGHT_GRAY);
        depth.setAlignment(Align.center);
        panel.add(depth).width(WIDTH * scale).row();
        shown.add("Depth " + s.depth());

        addEntry(skin, BrogueNative.sidebar(BrogueNative.PLAYER_ENTITY_ID));
        for (long id : creaturesInView(s)) {
            addEntry(skin, BrogueNative.sidebar(id));
        }
        panel.pack();
    }

    /** The creatures Brogue shows directly, nearest first, at most {@link #MAX_CREATURES}. */
    private static List<Long> creaturesInView(final BrogueSnapshot s) {
        List<Integer> indexes = new ArrayList<Integer>();
        for (int i = 0; i < s.creatureCount; i++) {
            if (s.creature(i, BrogueNative.CR_ID) != BrogueNative.PLAYER_ENTITY_ID && s.creature(i, BrogueNative.CR_ALIVE) != 0
                    && s.creature(i, BrogueNative.CR_VISIBILITY) == BrogueNative.VISIBILITY_DIRECT) {
                indexes.add(Integer.valueOf(i));
            }
        }
        Collections.sort(indexes, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Integer.compare(distance(s, a.intValue()), distance(s, b.intValue()));
            }
        });
        List<Long> ids = new ArrayList<Long>();
        for (int k = 0; k < indexes.size() && k < MAX_CREATURES; k++) {
            ids.add(Long.valueOf(s.creature(indexes.get(k).intValue(), BrogueNative.CR_ID)));
        }
        return ids;
    }

    private static int distance(BrogueSnapshot s, int i) {
        return Math.max(Math.abs((int) s.creature(i, BrogueNative.CR_X) - s.playerX()),
                Math.abs((int) s.creature(i, BrogueNative.CR_Y) - s.playerY()));
    }

    private void addEntry(Skin skin, String[] rows) {
        if (rows == null) {
            return;
        }
        float width = WIDTH * scale;
        for (int i = 0; i < rows.length; i++) {
            String[] f = rows[i].split("\t", 7);
            if (f.length < 7) {
                continue;
            }
            int kind = Integer.parseInt(f[0]);
            Color c = new Color(Integer.parseInt(f[1]) / 255f, Integer.parseInt(f[2]) / 255f, Integer.parseInt(f[3]) / 255f, 1f);
            int amount = Integer.parseInt(f[4]), maximum = Integer.parseInt(f[5]);
            String text = BrogueText.clean(f[6]);
            shown.add(kind == BrogueNative.SIDEBAR_BAR ? text + " " + amount + "/" + maximum : text);
            Label label = new Label(text, skin);
            label.setAlignment(Align.center);
            if (kind == BrogueNative.SIDEBAR_TITLE) {
                label.setFontScale(TITLE_SCALE * scale);
                label.setColor(brighter(c));
                panel.add(label).width(width).padTop(i == 0 ? PAD * scale : 0f).row();
            } else if (kind == BrogueNative.SIDEBAR_BAR) {
                label.setFontScale(ROW_SCALE * scale);
                label.setColor(Color.WHITE);
                Bar bar = new Bar(white, maximum > 0 ? Math.max(0f, Math.min(1f, amount / (float) maximum)) : 0f, c);
                panel.add(new Stack(bar, label)).width(width).height(BAR_HEIGHT * scale).padTop(0.8f * scale).row();
            } else {
                label.setFontScale(ROW_SCALE * scale);
                label.setColor(c);
                panel.add(label).width(width).padTop(0.8f * scale).row();
            }
        }
    }

    /** Brogue's darker colours lifted a little so they read on the dark panel. */
    private static Color brighter(Color c) {
        float max = Math.max(c.r, Math.max(c.g, c.b));
        if (max < 0.55f) {
            float lift = max > 0.01f ? 0.55f / max : 1f;
            return new Color(Math.min(1f, c.r * lift + (max > 0.01f ? 0f : 0.55f)),
                    Math.min(1f, c.g * lift + (max > 0.01f ? 0f : 0.55f)),
                    Math.min(1f, c.b * lift + (max > 0.01f ? 0f : 0.55f)), 1f);
        }
        return c;
    }

    /** Shows Brogue's one-line description of what you are looking at, or nothing. */
    void showLook(String text) {
        attach();
        if (lookLabel != null) {
            String clean = text == null ? "" : BrogueText.clean(text).trim();
            lookLabel.setText(clean.isEmpty() ? "" : Character.toUpperCase(clean.charAt(0)) + clean.substring(1));
            lookBox.setVisible(!clean.isEmpty());
            lookBox.invalidateHierarchy(); // re-fit the backing to the new text
        }
    }

    /** The text of the look line now (for tests). */
    String lookText() {
        return lookLabel == null ? "" : lookLabel.getText().toString();
    }

    /** The rows shown, one string each (for tests and logs). */
    List<String> shownRows() {
        return new ArrayList<String>(shown);
    }

    /** One of Brogue's progress bars: dark track, filled in Brogue's colour. */
    private static final class Bar extends Actor {
        private final TextureRegion white;
        private final float fraction;
        private final Color fill;

        Bar(TextureRegion white, float fraction, Color fill) {
            this.white = white;
            this.fraction = fraction;
            this.fill = fill;
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            Color old = batch.getColor().cpy();
            batch.setColor(0.08f, 0.08f, 0.1f, 0.8f * parentAlpha);
            batch.draw(white, getX(), getY(), getWidth(), getHeight());
            // Brogue's bar colours are dark backgrounds for white text; lift them for the 3D view.
            batch.setColor(Math.min(1f, fill.r * 1.6f), Math.min(1f, fill.g * 1.6f), Math.min(1f, fill.b * 1.6f),
                    0.95f * parentAlpha);
            batch.draw(white, getX(), getY(), getWidth() * fraction, getHeight());
            batch.setColor(old);
        }
    }
}
