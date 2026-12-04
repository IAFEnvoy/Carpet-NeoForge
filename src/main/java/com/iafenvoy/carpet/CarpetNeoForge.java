package com.iafenvoy.carpet;

import carpet.CarpetServer;
import carpet.network.CarpetClientNetwork;
import carpet.network.CarpetNetwork;
import carpet.utils.CarpetRulePrinter;
import com.iafenvoy.carpet.gametest.CarpetGameTests;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(CarpetNeoForge.MOD_ID)
public class CarpetNeoForge {
    public static final String MOD_ID = "carpet";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CarpetNeoForge(IEventBus bus) {
        CarpetServer.onGameStarted();
        CarpetRulePrinter.run();

        bus.addListener(CarpetNetwork::register);
        bus.addListener(CarpetGameTests::register);
        CarpetEvents.register(NeoForge.EVENT_BUS);
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            bus.addListener(CarpetClientNetwork::register);
            CarpetClientEvents.register(NeoForge.EVENT_BUS);
        }
    }
}
