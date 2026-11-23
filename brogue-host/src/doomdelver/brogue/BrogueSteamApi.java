package doomdelver.brogue;

import com.badlogic.gdx.utils.Array;
import com.interrupt.dungeoneer.steamapi.SteamDesktopApi;

/**
 * Delver's Steam layer for a Brogue game. When the host is started by Steam (the launch option),
 * the Steam API comes up as for Delver, with two differences:
 * <ul>
 *   <li>no Workshop mods: a subscribed Delver mod could replace the files the Brogue host loads
 *       (dungeons.dat, player.dat …), so only the host's own mod folder is used;</li>
 *   <li>no Delver achievements: dying or winning in Brogue isn't dying or winning in Delver.</li>
 * </ul>
 * Started outside Steam, the API doesn't start, as with Delver.
 */
public class BrogueSteamApi extends SteamDesktopApi {
    @Override
    public Array<String> getWorkshopFolders() {
        return new Array<String>();
    }

    @Override
    public void achieve(String achievementName) {
    }

    @Override
    public void achieve(String achievementName, int numProgress, int maxProgress) {
    }

    @Override
    public void uploadToWorkshop(Long workshopId, String modImagePath, String modTitle, String modFolderPath) {
    }
}
