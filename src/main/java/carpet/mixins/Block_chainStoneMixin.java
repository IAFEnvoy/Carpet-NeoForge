package carpet.mixins;

import carpet.CarpetSettings;
import carpet.utils.CarpetTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Block.class)
public abstract class Block_chainStoneMixin implements IBlockExtension {
    @Override
    public boolean isStickyBlock(BlockState state) {
        return (CarpetSettings.chainStone.enabled() && CarpetTags.isChainStoneBlock(state))
                || IBlockExtension.super.isStickyBlock(state);
    }
}
