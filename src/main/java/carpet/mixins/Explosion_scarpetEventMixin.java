package carpet.mixins;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.ArrayList;
import java.util.List;

import static carpet.script.CarpetEventServer.Event.EXPLOSION_OUTCOME;

@Mixin(value = ServerExplosion.class, priority = 990)
public abstract class Explosion_scarpetEventMixin {
    @Shadow
    @Final
    private ServerLevel level;
    @Shadow
    @Final
    private Vec3 center;
    @Shadow
    @Final
    private float radius;
    @Shadow
    @Final
    private boolean fire;
    @Shadow
    @Final
    private Explosion.BlockInteraction blockInteraction;
    @Shadow
    @Final
    private @Nullable Entity source;

    @Shadow /*@Nullable*/ public abstract /*@Nullable*/ LivingEntity getIndirectSourceEntity();

    private final List<Entity> affectedEntities = new ArrayList<>();

    @Inject(method = "explode", at = @At("HEAD"))
    private void explodeCM(CallbackInfoReturnable<Integer> cir) {
        this.affectedEntities.clear();
    }

    @Redirect(method = "hurtEntities(Ljava/util/List;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;onExplosionHit(Lnet/minecraft/world/entity/Entity;)V"))
    private void onEntityHit(Entity instance, Entity entity) {
        this.affectedEntities.add(instance);
        instance.onExplosionHit(entity);
    }

    @Inject(method = "explode", locals = LocalCapture.CAPTURE_FAILHARD, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ServerExplosion;hurtEntities(Ljava/util/List;)V", shift = At.Shift.AFTER))
    private void onExplosionDone(CallbackInfoReturnable<Integer> cir, List list) {
        if (EXPLOSION_OUTCOME.isNeeded() && !this.level.isClientSide()) {
            EXPLOSION_OUTCOME.onExplosion(this.level, this.source, this::getIndirectSourceEntity, this.center, this.radius, this.fire, list, this.affectedEntities, this.blockInteraction);
        }
    }
}
