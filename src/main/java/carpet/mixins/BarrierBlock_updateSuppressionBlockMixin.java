package carpet.mixins;

import carpet.CarpetSettings;
import carpet.fakes.LevelInterface;
import carpet.utils.CarpetTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BarrierBlock.class)
public class BarrierBlock_updateSuppressionBlockMixin extends Block {
    private boolean shouldPower = false;

    public BarrierBlock_updateSuppressionBlockMixin(Properties settings) {
        super(settings);
    }

    @Override
    public int getSignal(@NonNull BlockState state, @NonNull BlockGetter level, @NonNull BlockPos pos, @NonNull Direction direction) {
        return (this.shouldPower && direction == Direction.DOWN) ? 15 : 0;
    }

    @Override
    public void neighborChanged(@NonNull BlockState state, @NonNull Level level, @NonNull BlockPos pos, @NonNull Block block, Orientation fromPos, boolean notify) {
        if (CarpetSettings.updateSuppressionBlock != -1 && carpet$isUnpoweredSuppressionRail(level.getBlockState(pos.above()))) {
            level.scheduleTick(pos, this, 1);
            CollectingNeighborUpdater updater = ((LevelInterface) level).getNeighborUpdater();
            if (updater instanceof CollectingNeighborUpdaterAccessor cnua)
                cnua.setCount(cnua.getMaxChainedNeighborUpdates() - CarpetSettings.updateSuppressionBlock);
        }
        super.neighborChanged(state, level, pos, block, fromPos, notify);
    }

    @Override
    public void tick(@NonNull BlockState state, ServerLevel level, BlockPos pos, @NonNull RandomSource random) {
        BlockPos posAbove = pos.above();
        BlockState stateAbove = level.getBlockState(posAbove);
        if (CarpetSettings.updateSuppressionBlock != -1 && carpet$isUnpoweredSuppressionRail(stateAbove)) {
            this.shouldPower = true;
            try {
                level.setBlock(posAbove, stateAbove.setValue(PoweredRailBlock.POWERED, true), UPDATE_CLIENTS | UPDATE_NONE);
            } finally {
                this.shouldPower = false;
            }
        }
    }

    @Unique
    private static boolean carpet$isUnpoweredSuppressionRail(BlockState state) {
        return state.is(CarpetTags.UPDATE_SUPPRESSION_RAILS) && state.hasProperty(PoweredRailBlock.POWERED)
                && !state.getValue(PoweredRailBlock.POWERED);
    }
}
