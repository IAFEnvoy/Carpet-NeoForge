package carpet.mixins;

import carpet.CarpetSettings;
import carpet.helpers.BlockRotator;
import carpet.utils.CarpetTags;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DispenserBlock.class)
public abstract class DispenserBlock_cactusMixin {
    @Unique
    private static final DispenseItemBehavior CARPET_ROTATOR = new BlockRotator.CactusDispenserBehaviour();

    @Inject(method = "getDispenseMethod", at = @At("RETURN"), cancellable = true)
    private void carpet$selectRotator(Level level, ItemStack stack, CallbackInfoReturnable<DispenseItemBehavior> cir) {
        if (CarpetSettings.rotatorBlock && stack.is(CarpetTags.CACTUS_ROTATORS)
                && stack.isItemEnabled(level.enabledFeatures()) && cir.getReturnValue() != DispenseItemBehavior.NOOP) {
            cir.setReturnValue(CARPET_ROTATOR);
        }
    }
}
