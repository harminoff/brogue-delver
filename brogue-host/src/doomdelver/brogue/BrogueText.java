package doomdelver.brogue;

/** Brogue text adjusted for Delver's fonts. */
public final class BrogueText {
    private BrogueText() {
    }

    /**
     * Delver's font draws '<' and '>' as HUD icons (a heart and a diamond), so Brogue's strength
     * marker "&lt;12&gt;" would read as symbols; it becomes "(str 12)". Other angle brackets become
     * parentheses.
     */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        return text.replaceAll("<(\\d+)>", " (str $1)").replace('<', '(').replace('>', ')');
    }
}
