package carpet.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class CarpetNetwork
{
    private CarpetNetwork()
    {
    }

    public static void register(final RegisterPayloadHandlersEvent event)
    {
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playBidirectional(
                CarpetClient.CarpetPayload.TYPE,
                CarpetClient.CarpetPayload.STREAM_CODEC,
                (payload, context) -> {
                    ServerPlayer player = (ServerPlayer) context.player();
                    context.enqueueWork(() -> ServerNetworkHandler.onClientData(player, payload.data()));
                }
        );
    }
}
