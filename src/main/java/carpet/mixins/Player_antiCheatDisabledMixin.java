package carpet.mixins;

import carpet.CarpetSettings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class Player_antiCheatDisabledMixin extends LivingEntity {
    protected Player_antiCheatDisabledMixin(final EntityType<? extends LivingEntity> entityType, final Level level) {
        super(entityType, level);
    }

    @Shadow
    public abstract void startFallFlying();

    @Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
    private void allowDeploys(CallbackInfoReturnable<Boolean> cir) {
        if (CarpetSettings.antiCheatDisabled && (Object) this instanceof ServerPlayer sp && sp.level().getServer().isDedicatedServer()) {
            for (EquipmentSlot slot : EquipmentSlot.VALUES) {
                if (canGlideUsing(this.getItemBySlot(slot), slot)) {
                    this.startFallFlying();
                    cir.setReturnValue(true);
                    return;
                }
            }
        }
    }
}
