package doomdelver.brogue;

import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.interrupt.dungeoneer.GameManager;
import com.interrupt.dungeoneer.screens.GameOverScreen;

/** Delver's game over screen, with Brogue's own words for the death and its score underneath. */
public class BrogueGameOverScreen extends GameOverScreen {
    public BrogueGameOverScreen(GameManager manager) {
        super(manager);
    }

    @Override
    public void makeDeathText(boolean firstDeath) {
        super.makeDeathText(firstDeath);
        String cause = BrogueSession.lastCause();
        if (cause == null || cause.isEmpty()) {
            return;
        }
        Table bottom = new Table();
        bottom.setFillParent(true);
        bottom.bottom().padBottom(14f);
        Label causeText = new Label(BrogueText.clean(cause), skin.get(Label.LabelStyle.class));
        causeText.setColor(0.85f, 0.85f, 0.85f, 1f);
        causeText.setFontScale(0.8f);
        causeText.setAlignment(1);
        causeText.addAction(Actions.sequence(Actions.fadeOut(1.0E-5f), Actions.delay(5.2f), Actions.fadeIn(0.5f)));
        bottom.add(causeText);
        bottom.row();
        Label scoreText = new Label("Score " + BrogueSession.lastScore(), skin.get(Label.LabelStyle.class));
        scoreText.setColor(0.6f, 0.6f, 0.6f, 1f);
        scoreText.setFontScale(0.6f);
        scoreText.setAlignment(1);
        scoreText.addAction(Actions.sequence(Actions.fadeOut(1.0E-5f), Actions.delay(5.6f), Actions.fadeIn(0.5f)));
        bottom.add(scoreText).padTop(3f);
        ui.addActor(bottom);
        ui.act(1.0E-4f);
    }
}
