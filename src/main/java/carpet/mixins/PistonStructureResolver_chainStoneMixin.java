package carpet.mixins;

import carpet.CarpetSettings;
import carpet.utils.CarpetTags;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PistonStructureResolver.class)
public abstract class PistonStructureResolver_chainStoneMixin {
    @Shadow @Final private Level level;
    @Shadow @Final private Direction pushDirection;

    @WrapOperation(method = "addBranchingBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;canStickTo(Lnet/minecraft/world/level/block/state/BlockState;)Z",
            ordinal = 1))
    private boolean carpet$canChainStickSideways(BlockState state, BlockState neighbor, Operation<Boolean> original,
                                                 @Local Direction direction, @Local(ordinal = 1) BlockPos neighborPos) {
        return original.call(state, neighbor) && carpet$canChainStick(state, neighbor, neighborPos, direction);
    }

    @WrapOperation(method = "addBlockLine", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;canStickTo(Lnet/minecraft/world/level/block/state/BlockState;)Z",
            ordinal = 0))
    private boolean carpet$canChainStickBehind(BlockState state, BlockState neighbor, Operation<Boolean> original,
                                               @Local(ordinal = 1) BlockPos neighborPos) {
        return original.call(state, neighbor) && carpet$canChainStick(state, neighbor, neighborPos, pushDirection.getOpposite());
    }

    @Unique
    private boolean carpet$canChainStick(BlockState state, BlockState neighbor, BlockPos neighborPos, Direction direction) {
        if (!CarpetSettings.chainStone.enabled() || !CarpetTags.isChainStoneBlock(state)) return true;
        Direction.Axis axis = state.getValue(BlockStateProperties.AXIS);
        if (axis != direction.getAxis()) return false;
        if (CarpetSettings.chainStone == CarpetSettings.ChainStoneMode.STICK_TO_ALL) return true;
        if (CarpetTags.isChainStoneBlock(neighbor)) return axis == neighbor.getValue(BlockStateProperties.AXIS);
        if (neighbor.is(CarpetTags.CHAIN_STONE_CONNECTORS)) {
            if (neighbor.hasProperty(BlockStateProperties.FACING)) {
                return axis == neighbor.getValue(BlockStateProperties.FACING).getAxis();
            }
            if (neighbor.hasProperty(BlockStateProperties.AXIS)) return axis == neighbor.getValue(BlockStateProperties.AXIS);
        }
        return Block.canSupportCenter(level, neighborPos, direction.getOpposite());
    }
}
