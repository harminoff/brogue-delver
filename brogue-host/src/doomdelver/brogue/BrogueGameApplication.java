package doomdelver.brogue;

import com.badlogic.gdx.Screen;
import com.interrupt.dungeoneer.GameApplication;
import com.interrupt.dungeoneer.game.Game;

/**
 * Delver's application with Brogue's save hooked in. Delver saves a game when its game screen
 * is left (quit to the menu, the game over screen); Brogue's game is saved, or freed if it is
 * over, just before that. Delver doesn't save on closing the window, but the Brogue game would
 * be lost, so closing the window leaves the game screen first, which saves both.
 */
public class BrogueGameApplication extends GameApplication {
    @Override
    public void create() {
        super.create();
        gameoverScreen = new BrogueGameOverScreen(gameManager);
    }

    @Override
    public void setScreen(Screen next) {
        Screen current = getScreen();
        if (current != null && current == mainScreen && next != mainScreen) {
            leavingGame();
        }
        super.setScreen(next);
    }

    @Override
    public void dispose() {
        if (mainScreen != null && getScreen() == mainScreen) {
            leavingGame();
            mainScreen.hide(); // Delver's own save, as on quitting to the menu
        }
        super.dispose();
    }

    private static void leavingGame() {
        Game game = Game.instance;
        if (game == null || !(game.level instanceof BrogueLevel)) {
            return;
        }
        try {
            if (game.gameOver) {
                BrogueSession.end();
            } else {
                BrogueSession.save();
            }
        } catch (RuntimeException e) {
            Launcher.log("Saving the Brogue game failed: " + e.getMessage());
        }
    }
}
