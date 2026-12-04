package carpet.mixins;

import carpet.CarpetSettings;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.class)
public class Explosion_xpFromBlocksMixin {

    @WrapOperation(method = "onExplosionHit", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;spawnAfterBreak(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;Z)V"
    ))
    private void spawnXPAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool,
                                  boolean dropExperience, Operation<Void> original, @Local(argsOnly = true) Explosion explosion)
    {
        if (!CarpetSettings.xpFromExplosions)
        {
            original.call(state, level, pos, tool, dropExperience);
            return;
        }

        // NeoForge's ore blocks expose their XP through getExpDrop. Blocks using the
        // vanilla spawnAfterBreak flag can still award XP when getExpDrop returns zero.
        BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        int experience = state.getExpDrop(level, pos, blockEntity, explosion.getIndirectSourceEntity(), tool);
        original.call(state, level, pos, tool, experience <= 0);
        if (experience > 0)
        {
            state.getBlock().popExperience(level, pos, EnchantmentHelper.processBlockExperience(level, tool, experience));
        }
    }
}
