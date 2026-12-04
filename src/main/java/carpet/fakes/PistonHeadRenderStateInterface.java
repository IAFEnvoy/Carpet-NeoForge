package carpet.fakes;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;

public interface PistonHeadRenderStateInterface {
    BlockEntityRenderState getMovedBERenderState();

    void setMovedBERenderState(BlockEntityRenderState state);
}
