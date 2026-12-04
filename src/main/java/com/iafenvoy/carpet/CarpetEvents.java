package com.iafenvoy.carpet;

import carpet.CarpetServer;
import carpet.CarpetSettings;
import carpet.fakes.EntityInterface;
import carpet.helpers.BlockRotator;
import carpet.mixins.ExplosionAccessor;
import carpet.script.CarpetEventServer.Event;
import carpet.script.EntityEventsGroup;
import carpet.utils.CarpetProfiler;
import carpet.utils.CarpetTags;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

final class CarpetEvents {
    private CarpetEvents() {}

    static void register(IEventBus bus) {
        bus.addListener(CarpetEvents::registerCommands);
        bus.addListener((ServerAboutToStartEvent event) -> CarpetServer.onServerLoaded(event.getServer()));
        bus.addListener((ServerStartingEvent event) -> CarpetServer.onServerLoadedWorlds(event.getServer()));
        bus.addListener((ServerStoppingEvent event) -> CarpetServer.onServerClosed(event.getServer()));
        bus.addListener(CarpetEvents::serverStopped);
        bus.addListener(CarpetEvents::tickServer);
        bus.addListener(CarpetEvents::tickScripts);
        bus.addListener(CarpetEvents::playerLoggedIn);
        bus.addListener(CarpetEvents::datapacksSynced);
        bus.addListener(EventPriority.LOWEST, CarpetEvents::tickEntity);
        bus.addListener(EventPriority.LOWEST, CarpetEvents::livingDeath);
        bus.addListener(CarpetEvents::attackEntity);
        bus.addListener(CarpetEvents::breakBlock);
        bus.addListener(CarpetEvents::chunkUnloaded);
        bus.addListener(CarpetEvents::explosionStarted);
        bus.addListener(EventPriority.LOW, CarpetEvents::rotateBlock);
        bus.addListener(CarpetEvents::blockDrops);
        bus.addListener(EventPriority.LOW, CarpetEvents::lightningStrike);
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        CarpetServer.registerCarpetCommands(event.getDispatcher(), event.getCommandSelection(), event.getBuildContext());
    }

    private static void serverStopped(ServerStoppedEvent event) {
        MinecraftServer server = event.getServer();
        try {
            // NeoForge can skip ServerStoppingEvent when startup or the server loop fails.
            CarpetServer.onServerClosed(server);
        } finally {
            CarpetServer.onServerDoneClosing(server);
        }
    }

    private static void tickServer(ServerTickEvent.Pre event) {
        CarpetProfiler.ProfilerToken token = CarpetProfiler.start_section(null, "Carpet", CarpetProfiler.TYPE.GENERAL);
        try {
            CarpetServer.tick(event.getServer());
        } finally {
            CarpetProfiler.end_current_section(token);
        }
    }

    private static void tickScripts(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.tickRateManager().runsNormally()) Event.TICK.onTick(server);
    }

    private static void playerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) CarpetServer.onPlayerLoggedIn(player);
    }

    private static void datapacksSynced(OnDatapackSyncEvent event) {
        MinecraftServer server = event.getPlayerList().getServer();
        if (event.getPlayer() == null && CarpetServer.minecraft_server == server) CarpetServer.onReload(server);
    }

    private static void tickEntity(EntityTickEvent.Pre event) {
        if (event.getEntity().level() instanceof ServerLevel) {
            ((EntityInterface) event.getEntity()).getEventContainer().onEvent(EntityEventsGroup.Event.ON_TICK);
        }
    }

    private static void livingDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel)) return;
        ((EntityInterface) event.getEntity()).getEventContainer().onEvent(EntityEventsGroup.Event.ON_DEATH, event.getSource().getMsgId());
        if (event.getEntity() instanceof ServerPlayer player && Event.PLAYER_DIES.isNeeded()) Event.PLAYER_DIES.onPlayerEvent(player);
    }

    private static void attackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget().isAttackable() && Event.PLAYER_ATTACKS_ENTITY.isNeeded()
                && Event.PLAYER_ATTACKS_ENTITY.onEntityHandAction(player, event.getTarget(), null)) {
            event.setCanceled(true);
        }
    }

    private static void breakBlock(BreakBlockEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && Event.PLAYER_BREAK_BLOCK.isNeeded()
                && Event.PLAYER_BREAK_BLOCK.onBlockBroken(player, event.getPos(), event.getState())) {
            event.setNotifyClient(true);
            event.setCanceled(true);
        }
    }

    private static void chunkUnloaded(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && Event.CHUNK_UNLOADED.isNeeded()) {
            Event.CHUNK_UNLOADED.onChunkEvent(level, event.getChunk().getPos(), false);
        }
    }

    private static void explosionStarted(ExplosionEvent.Start event) {
        if (!Event.EXPLOSION.isNeeded()) return;
        var explosion = event.getExplosion();
        if (Event.EXPLOSION.onExplosion(explosion.level(), explosion.getDirectSourceEntity(), null, explosion.center(),
                explosion.radius(), ((ExplosionAccessor) explosion).carpet$hasFire(), null, null, explosion.getBlockInteraction())) {
            event.setCanceled(true);
        }
    }

    private static void rotateBlock(UseItemOnBlockEvent event) {
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.BLOCK || !(event.getPlayer() instanceof ServerPlayer player)
                || !CarpetSettings.flippinCactus || event.getFace() == null) return;
        var context = event.getUseOnContext();
        var hit = new BlockHitResult(context.getClickLocation(), event.getFace(), event.getPos(), context.isInside());
        if (BlockRotator.flipBlockWithCactus(event.getLevel().getBlockState(event.getPos()), event.getLevel(), player, event.getHand(), hit)) {
            event.cancelWithResult(InteractionResult.SUCCESS);
        }
    }

    private static void blockDrops(BlockDropsEvent event) {
        if (!CarpetSettings.movableAmethyst || !CarpetTags.isMovableAmethystBlock(event.getState())
                || !(event.getBreaker() instanceof Player) || !event.getTool().is(ItemTags.PICKAXES)) return;

        ServerLevel level = event.getLevel();
        if (!level.getGameRules().get(GameRules.BLOCK_DROPS) || level.restoringBlockSnapshots
                || EnchantmentHelper.getItemEnchantmentLevel(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH), event.getTool()) == 0) return;

        var item = event.getState().getBlock().asItem();
        if (item == Items.AIR || event.getDrops().stream().anyMatch(drop -> drop.getItem().is(item))) return;
        var pos = event.getPos();
        var random = level.getRandom();
        double x = pos.getX() + 0.5 + Mth.nextDouble(random, -0.25, 0.25);
        double y = pos.getY() + 0.5 + Mth.nextDouble(random, -0.25, 0.25) - EntityType.ITEM.getHeight() / 2;
        double z = pos.getZ() + 0.5 + Mth.nextDouble(random, -0.25, 0.25);
        var drop = new ItemEntity(level, x, y, z, item.getDefaultInstance());
        drop.setDefaultPickUpDelay();
        event.getDrops().add(drop);
    }

    private static void lightningStrike(EntityStruckByLightningEvent event) {
        if (CarpetSettings.lightningKillsDropsFix && event.getEntity() instanceof ItemEntity item && item.getAge() <= 8) {
            event.setCanceled(true);
            return;
        }
        if (!CarpetSettings.renewableSponges || !(event.getEntity() instanceof Guardian guardian)
                || guardian instanceof ElderGuardian || guardian.isRemoved() || !(guardian.level() instanceof ServerLevel level)) return;

        var elder = new ElderGuardian(EntityType.ELDER_GUARDIAN, level);
        elder.snapTo(guardian.getX(), guardian.getY(), guardian.getZ(), guardian.getYRot(), guardian.getXRot());
        elder.finalizeSpawn(level, level.getCurrentDifficultyAt(elder.blockPosition()), EntitySpawnReason.CONVERSION, null);
        elder.setNoAi(guardian.isNoAi());
        if (guardian.hasCustomName()) {
            elder.setCustomName(guardian.getCustomName());
            elder.setCustomNameVisible(guardian.isCustomNameVisible());
        }
        if (level.addFreshEntity(elder)) {
            guardian.discard();
            event.setCanceled(true);
        }
    }
}
