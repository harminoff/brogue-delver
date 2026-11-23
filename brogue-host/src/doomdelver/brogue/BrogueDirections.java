package doomdelver.brogue;

/**
 * Turns Delver's facing plus held movement keys into one of Brogue's eight moves.
 *
 * <p>Delver moves a player by {@code dx = strafe·cos(rot) + forward·sin(rot)},
 * {@code dy = forward·cos(rot) − strafe·sin(rot)} (Player.tick), where strafe is +1 for left.
 * Its tile y grows south like Brogue's, and rot = −π faces north.
 */
public final class BrogueDirections {
    private BrogueDirections() {
    }

    /**
     * @param rot      Delver's {@code Player.rot}, radians
     * @param forward  +1 forward, −1 back, 0 neither
     * @param strafe   +1 left, −1 right, 0 neither
     * @return a {@code BrogueNative.ACTION_MOVE_*} value, or −1 for no movement
     */
    public static int moveFor(float rot, int forward, int strafe) {
        if (forward == 0 && strafe == 0) {
            return -1;
        }
        double dx = strafe * Math.cos(rot) + forward * Math.sin(rot);
        double dy = forward * Math.cos(rot) - strafe * Math.sin(rot);
        double angle = Math.atan2(dy, dx); // 0 = east, π/2 = south
        int sector = (int) Math.round(angle / (Math.PI / 4));
        boolean diagonal = (sector & 1) != 0;
        boolean singleKey = forward == 0 || strafe == 0;
        // With one key held, only face-on diagonals (±15°) step diagonally; cardinals get the
        // wider 60° windows so walking down a corridor doesn't drift into corners.
        if (diagonal && singleKey && Math.abs(angle - sector * Math.PI / 4) > Math.PI / 12) {
            sector = (int) Math.round(angle / (Math.PI / 2)) * 2;
        }
        // Sector 0 east, 1 south-east, 2 south … 6 north, 7 north-east; Brogue's actions start at north.
        return Math.floorMod(sector + 2, 8);
    }
}
