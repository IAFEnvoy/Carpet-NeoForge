package carpet.mixins;

import carpet.CarpetSettings;
import carpet.fakes.LevelInterface;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Mixin;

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
        if (CarpetSettings.updateSuppressionBlock != -1) {
            if (true/*fromPos.equals(pos.above())*/) { // todo neighbour updates don't have source
                BlockState stateAbove = level.getBlockState(pos.above());
                if (stateAbove.is(Blocks.ACTIVATOR_RAIL) && !stateAbove.getValue(PoweredRailBlock.POWERED)) {
                    level.scheduleTick(pos, this, 1);
                    CollectingNeighborUpdater updater = ((LevelInterface) level).getNeighborUpdater();
                    if (updater instanceof CollectingNeighborUpdaterAccessor cnua)
                        cnua.setCount(cnua.getMaxChainedNeighborUpdates() - CarpetSettings.updateSuppressionBlock);
                }
            }
        }
        super.neighborChanged(state, level, pos, block, fromPos, notify);
    }

    @Override
    public void tick(@NonNull BlockState state, ServerLevel level, BlockPos pos, @NonNull RandomSource random) {
        BlockPos posAbove = pos.above();
        BlockState stateAbove = level.getBlockState(posAbove);
        if (stateAbove.is(Blocks.ACTIVATOR_RAIL) && !stateAbove.getValue(PoweredRailBlock.POWERED)) {
            this.shouldPower = true;
            level.setBlock(posAbove, stateAbove.setValue(PoweredRailBlock.POWERED, true), UPDATE_CLIENTS | UPDATE_NONE);
            this.shouldPower = false;
        }
    }
}
