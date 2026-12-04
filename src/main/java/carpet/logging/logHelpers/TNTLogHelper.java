package carpet.logging.logHelpers;

import carpet.logging.LoggerRegistry;
import carpet.utils.Messenger;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

public class TNTLogHelper {
    public boolean initialized;
    private double primedX, primedY, primedZ;
    private static long lastGametime = 0;
    private static int tntCount = 0;
    private Vec3 primedAngle;

    /**
     * Runs when the TNT is primed. Expects the position and motion angle of the TNT.
     */
    public void onPrimed(double x, double y, double z, Vec3 motion) {
        this.primedX = x;
        this.primedY = y;
        this.primedZ = z;
        this.primedAngle = motion;
        this.initialized = true;
    }

    /**
     * Runs when the TNT explodes. Expects the position of the TNT.
     */
    public void onExploded(double x, double y, double z, long gametime) {
        if (!(lastGametime == gametime)) {
            tntCount = 0;
            lastGametime = gametime;
        }
        tntCount++;
        LoggerRegistry.getLogger("tnt").log((option) -> switch (option) {
            case "brief" -> new Component[]{Messenger.c(
                    "l P ", Messenger.dblt("l", this.primedX, this.primedY, this.primedZ),
                    "w  ", Messenger.dblt("l", this.primedAngle.x, this.primedAngle.y, this.primedAngle.z),
                    "r  E ", Messenger.dblt("r", x, y, z))};
            case "full" -> new Component[]{Messenger.c(
                    "r #" + tntCount,
                    "m @" + gametime,
                    "g : ",
                    "l P ", Messenger.dblf("l", this.primedX, this.primedY, this.primedZ),
                    "w  ", Messenger.dblf("l", this.primedAngle.x, this.primedAngle.y, this.primedAngle.z),
                    "r  E ", Messenger.dblf("r", x, y, z))};
            default -> null;
        });
    }
}
