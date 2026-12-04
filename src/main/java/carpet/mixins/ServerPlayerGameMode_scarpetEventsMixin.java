package carpet.mixins;

import carpet.fakes.ServerPlayerInteractionManagerInterface;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static carpet.script.CarpetEventServer.Event.PLAYER_BREAK_BLOCK;
import static carpet.script.CarpetEventServer.Event.PLAYER_INTERACTS_WITH_BLOCK;


@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerGameMode_scarpetEventsMixin implements ServerPlayerInteractionManagerInterface {
    @Shadow
    public ServerPlayer player;

    @Shadow
    private boolean isDestroyingBlock;

    @Shadow
    private BlockPos destroyPos;

    @Shadow
    private int lastSentState;

    @Shadow
    public ServerLevel level;

    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void onBlockBroken(final BlockPos blockPos, final CallbackInfoReturnable<Boolean> cir) {
        BlockState blockState = this.level.getBlockState(blockPos);
        if (PLAYER_BREAK_BLOCK.onBlockBroken(this.player, blockPos, blockState)) {
            this.level.sendBlockUpdated(blockPos, blockState, blockState, 3);
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "useItemOn", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/advancements/criterion/ItemUsedOnLocationTrigger;trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemInstance;)V",
            shift = At.Shift.BEFORE
    ))
    private void onBlockActivated(ServerPlayer serverPlayerEntity, Level world, ItemStack stack, InteractionHand hand, BlockHitResult hitResult, CallbackInfoReturnable<InteractionResult> cir) {
        PLAYER_INTERACTS_WITH_BLOCK.onBlockHit(this.player, hand, hitResult);
    }

    @Override
    public BlockPos getCurrentBreakingBlock() {
        if (!this.isDestroyingBlock) return null;
        return this.destroyPos;
    }

    @Override
    public int getCurrentBlockBreakingProgress() {
        if (!this.isDestroyingBlock) return -1;
        return this.lastSentState;
    }

    @Override
    public void setBlockBreakingProgress(int progress) {
        this.lastSentState = Mth.clamp(progress, -1, 10);
        this.level.destroyBlockProgress(-1 * this.player.getId(), this.destroyPos, this.lastSentState);
    }
}
