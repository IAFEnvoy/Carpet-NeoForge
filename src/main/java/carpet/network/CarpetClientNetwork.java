package carpet.network;

import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

public final class CarpetClientNetwork
{
    private CarpetClientNetwork()
    {
    }

    public static void register(final RegisterClientPayloadHandlersEvent event)
    {
        event.register(CarpetClient.CarpetPayload.TYPE, (payload, context) -> {
            LocalPlayer player = (LocalPlayer) context.player();
            context.enqueueWork(() -> ClientNetworkHandler.onServerData(payload.data(), player));
        });
    }
}
