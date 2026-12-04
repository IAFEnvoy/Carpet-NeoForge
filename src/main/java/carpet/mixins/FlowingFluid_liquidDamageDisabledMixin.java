package carpet.mixins;

import carpet.CarpetSettings;
import carpet.utils.CarpetTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlowingFluid.class)
public class FlowingFluid_liquidDamageDisabledMixin {
    @Inject(
            method = "canHoldAnyFluid",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;blocksMotion()Z"
            ),
            cancellable = true
    )
    private static void stopBreakingBlock(final BlockState state, final CallbackInfoReturnable<Boolean> cir) {
        if (CarpetSettings.liquidDamageDisabled) {
            cir.setReturnValue(state.isAir() || state.is(CarpetTags.LIQUID_DAMAGE_DISABLED_REPLACEABLE));
        }
    }
}
