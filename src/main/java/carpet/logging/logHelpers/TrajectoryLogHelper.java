package carpet.logging.logHelpers;

import carpet.logging.Logger;
import carpet.logging.LoggerRegistry;
import carpet.utils.Messenger;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A generic log helper for logging the trajectory of things like blocks and throwables.
 */
public class TrajectoryLogHelper {
    private static final int MAX_TICKS_PER_LINE = 20;

    private boolean doLog;
    private final Logger logger;

    private final ArrayList<Vec3> positions = new ArrayList<>();
    private final ArrayList<Vec3> motions = new ArrayList<>();

    public TrajectoryLogHelper(String logName) {
        this.logger = LoggerRegistry.getLogger(logName);
        this.doLog = this.logger.hasOnlineSubscribers();
    }

    public void onTick(double x, double y, double z, Vec3 velocity) {
        if (!this.doLog) return;
        this.positions.add(new Vec3(x, y, z));
        this.motions.add(velocity);
    }

    public void onFinish() {
        if (!this.doLog) return;
        this.logger.log((option) -> {
            List<Component> comp = new ArrayList<>();
            switch (option) {
                case "brief" -> {
                    comp.add(Messenger.s(""));
                    List<String> line = new ArrayList<>();
                    for (int i = 0; i < this.positions.size(); i++) {
                        Vec3 pos = this.positions.get(i);
                        Vec3 mot = this.motions.get(i);
                        line.add("w  x");
                        line.add(String.format("^w Tick: %d\nx: %f\ny: %f\nz: %f\n------------\nmx: %f\nmy: %f\nmz: %f",
                                i, pos.x, pos.y, pos.z, mot.x, mot.y, mot.z));
                        if ((((i + 1) % MAX_TICKS_PER_LINE) == 0) || i == this.positions.size() - 1) {
                            comp.add(Messenger.c(line.toArray(new Object[0])));
                            line.clear();
                        }
                    }
                }
                case "full" -> {
                    comp.add(Messenger.c("w ---------"));
                    for (int i = 0; i < this.positions.size(); i++) {
                        Vec3 pos = this.positions.get(i);
                        Vec3 mot = this.motions.get(i);
                        comp.add(Messenger.c(
                                String.format("w tick: %3d pos", i), Messenger.dblt("w", pos.x, pos.y, pos.z),
                                "w   mot", Messenger.dblt("w", mot.x, mot.y, mot.z)));
                    }
                }
            }
            return comp.toArray(new Component[0]);
        });
        this.doLog = false;
    }
}

