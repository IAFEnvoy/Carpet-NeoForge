package carpet.mixins;

import carpet.CarpetSettings;
import carpet.utils.CarpetTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LiquidBlock.class)
public abstract class LiquidBlock_renewableBlackstoneMixin {
    @Shadow
    @Final
    protected FlowingFluid fluid;

    @Shadow
    protected abstract void fizz(LevelAccessor world, BlockPos pos);

    @Inject(method = "shouldSpreadLiquid", at = @At("TAIL"), cancellable = true)
    private void receiveFluidToBlackstone(Level world, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (!CarpetSettings.renewableBlackstone || !this.fluid.is(FluidTags.LAVA)) return;
        for (Direction direction : Direction.values()) {
            if (direction != Direction.DOWN && world.getBlockState(pos.relative(direction)).is(CarpetTags.RENEWABLE_BLACKSTONE_CATALYSTS)) {
                world.setBlockAndUpdate(pos, Blocks.BLACKSTONE.defaultBlockState());
                this.fizz(world, pos);
                cir.setReturnValue(false);
                return;
            }
        }
    }
}
