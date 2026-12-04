package carpet.patches;

import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import org.jspecify.annotations.NonNull;

import java.util.Set;

public class NetHandlerPlayServerFake extends ServerGamePacketListenerImpl {
    public NetHandlerPlayServerFake(final MinecraftServer minecraftServer, final Connection connection, final ServerPlayer serverPlayer, final CommonListenerCookie i) {
        super(minecraftServer, connection, serverPlayer, i);
    }

    @Override
    public void disconnect(Component message) {
        if (message.getContents() instanceof TranslatableContents text && (text.getKey().equals("multiplayer.disconnect.idling") || text.getKey().equals("multiplayer.disconnect.duplicate_login"))) {
            ((EntityPlayerMPFake) this.player).kill(message);
        }
    }

    @Override
    public void teleport(@NonNull PositionMoveRotation positionMoveRotation, @NonNull Set<Relative> set) {
        super.teleport(positionMoveRotation, set);
        if (this.player.level().getPlayerByUUID(this.player.getUUID()) != null) {
            this.resetPosition();
            this.player.level().getChunkSource().move(this.player);
        }
    }

}



