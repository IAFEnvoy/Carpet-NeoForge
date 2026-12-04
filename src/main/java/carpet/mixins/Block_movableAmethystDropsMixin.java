package carpet.mixins;

import carpet.CarpetSettings;
import carpet.utils.CarpetTags;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

@Mixin(Block.class)
public abstract class Block_movableAmethystDropsMixin {
    @WrapOperation(
            method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemInstance;)Ljava/util/List;")
    )
    private static List<ItemStack> carpet$addSilkTouchDrop(BlockState state, ServerLevel level, BlockPos pos,
                                                          @Nullable BlockEntity blockEntity, @Nullable Entity breaker,
                                                          ItemInstance tool, Operation<List<ItemStack>> original) {
        List<ItemStack> drops = original.call(state, level, pos, blockEntity, breaker, tool);
        if (!CarpetSettings.movableAmethyst || !CarpetTags.isMovableAmethystBlock(state) || !(breaker instanceof Player)
                || !tool.is(ItemTags.PICKAXES) || EnchantmentHelper.getItemEnchantmentLevel(
                level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), tool) == 0) {
            return drops;
        }
        Item item = state.getBlock().asItem();
        if (item == Items.AIR || drops.stream().anyMatch(stack -> stack.is(item))) return drops;
        List<ItemStack> result = new ArrayList<>(drops);
        result.add(item.getDefaultInstance());
        return result;
    }
}
