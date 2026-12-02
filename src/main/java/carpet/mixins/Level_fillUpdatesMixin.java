package carpet.mixins;

import carpet.CarpetSettings;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Level.class)
public abstract class Level_fillUpdatesMixin
{
    // Mirror the old setBlockState flags hack: when fill updates are disabled, skip the
    // neighbour-shape update pass (UPDATE_KNOWN_SHAPE) and direct neighbour updates.
    @ModifyVariable(
            method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"),
            argsOnly = true,
            index = 3
    )
    private int carpet$skipFillUpdates(int updateFlags)
    {
        if (CarpetSettings.impendingFillSkipUpdates.get())
        {
            return (updateFlags | Block.UPDATE_KNOWN_SHAPE) & ~Block.UPDATE_NEIGHBORS;
        }
        return updateFlags;
    }
}
