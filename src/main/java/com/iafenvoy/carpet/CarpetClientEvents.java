package com.iafenvoy.carpet;

import carpet.network.CarpetClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

final class CarpetClientEvents {
    private CarpetClientEvents() {}

    static void register(IEventBus bus) {
        bus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> CarpetClient.gameJoined(event.getPlayer()));
        bus.addListener((ClientPlayerNetworkEvent.Clone event) -> CarpetClient.gameJoined(event.getNewPlayer()));
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> CarpetClient.disconnect());
        bus.addListener(CarpetClientEvents::tickClient);
    }

    private static void tickClient(ClientTickEvent.Pre event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && !level.tickRateManager().runsNormally() && CarpetClient.shapes != null) {
            CarpetClient.shapes.renewShapes();
        }
    }
}
