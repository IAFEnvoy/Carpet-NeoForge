package carpet.mixins;

import carpet.helpers.ParticleDisplay;
import carpet.utils.Messenger;
import carpet.utils.MobAI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;

@Mixin(Villager.class)
public abstract class Villager_aiMixin extends AbstractVillager {
    @Shadow
    protected abstract void setUnhappy();

    @Shadow
    protected abstract int countFoodPointsInInventory();

    @Shadow
    public abstract void eatAndDigestFood();

    int totalFood;
    boolean hasBed;
    int displayAge;

    public Villager_aiMixin(EntityType<? extends AbstractVillager> entityType_1, Level world_1) {
        super(entityType_1, world_1);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void ontick(CallbackInfo ci) {
        if (MobAI.isTracking(this, MobAI.TrackingType.IRON_GOLEM_SPAWNING)) {
            long time;
            Optional<Boolean> last_seen = this.brain.getMemory(MemoryModuleType.GOLEM_DETECTED_RECENTLY);
            if (!last_seen.isPresent()) {
                time = 0;
            } else {
                time = this.brain.getTimeUntilExpiry(MemoryModuleType.GOLEM_DETECTED_RECENTLY);
            }
            boolean recentlySeen = time > 0;
            Optional<Long> optional_11 = this.brain.getMemory(MemoryModuleType.LAST_SLEPT);
            //Optional<Timestamp> optional_22 = this.brain.getOptionalMemory(MemoryModuleType.LAST_WORKED_AT_POI);
            //boolean work = false;
            boolean sleep = false;
            boolean panic = this.brain.isActive(Activity.PANIC);
            long currentTime = this.level().getGameTime();
            if (optional_11.isPresent()) {
                sleep = (currentTime - optional_11.get()) < 24000L;
            }
            //if (optional_22.isPresent()) {
            //    work = (currentTime - optional_22.get().getTime()) < 36000L;
            //}

            this.setCustomName(Messenger.c(
                    (sleep ? "eb " : "fb ") + "\u263d ",
                    //(work?"eb ":"fb ")+"\u2692 ",//"\u26CF ",
                    (panic ? "lb " : "fb ") + "\u2623 ",//"\u2622 \u2620 \u26A1 ",
                    (recentlySeen ? "rb " : "lb ") + time));
            this.setCustomNameVisible(true);
        } else if (MobAI.isTracking(this, MobAI.TrackingType.BREEDING)) {
            if (this.tickCount % 50 == 0 || this.tickCount < 20) {
                this.totalFood = this.countFoodPointsInInventory() / 12;
                this.hasBed = this.brain.getMemory(MemoryModuleType.HOME).isPresent();
                this.displayAge = this.getAge();

            }
            if (Math.abs(this.displayAge) < 100 && this.displayAge != 0) this.displayAge = this.getAge();

            this.setCustomName(Messenger.c(
                    (this.hasBed ? "eb " : "fb ") + "\u2616 ",//"\u263d ",
                    (this.totalFood > 0 ? "eb " : "fb ") + "\u2668", (this.totalFood > 0 ? "e " : "f ") + this.totalFood + " ",
                    (this.displayAge == 0 ? "eb " : "fb ") + "\u2661", (this.displayAge == 0 ? "e " : "f " + this.displayAge)
            ));
            this.setCustomNameVisible(true);
        }
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void onInteract(Player playerEntity_1, InteractionHand hand_1, CallbackInfoReturnable<InteractionResult> cir) {
        if (MobAI.isTracking(this, MobAI.TrackingType.BREEDING)) {
            ItemStack itemStack_1 = playerEntity_1.getItemInHand(hand_1);
            if (itemStack_1.getItem() == Items.EMERALD) {
                GlobalPos bedPos = this.brain.getMemory(MemoryModuleType.HOME).orElse(null);
                if (bedPos == null || bedPos.dimension() != this.level().dimension()) // get Dimension
                {
                    this.setUnhappy();
                    ((ServerLevel) this.level()).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK_MARKER, Blocks.BARRIER.defaultBlockState()), this.getX(), this.getY() + this.getEyeHeight() + 1, this.getZ(), 1, 0.1, 0.1, 0.1, 0.0);
                } else {

                    ParticleDisplay.drawParticleLine((ServerPlayer) playerEntity_1, this.position(), Vec3.atCenterOf(bedPos.pos()), new DustParticleOptions(0xff000000, 1), ParticleTypes.HAPPY_VILLAGER, 100, 0.2); // pos+0.5v
                }
            } else if (itemStack_1.getItem() == Items.ROTTEN_FLESH) {
                while (this.countFoodPointsInInventory() >= 12) this.eatAndDigestFood();

            } else if (itemStack_1.getItem() instanceof BedItem) {
                List<PoiRecord> list_1 = ((ServerLevel) this.level()).getPoiManager().getInRange(
                        type -> type.is(PoiTypes.HOME),
                        this.blockPosition(),
                        48, PoiManager.Occupancy.ANY).toList();
                for (PoiRecord poi : list_1) {
                    Vec3 pv = Vec3.atCenterOf(poi.getPos());
                    if (!poi.hasSpace()) {
                        ((ServerLevel) this.level()).sendParticles(ParticleTypes.HAPPY_VILLAGER,
                                pv.x, pv.y + 1.5, pv.z,
                                50, 0.1, 0.3, 0.1, 0.0);
                    } else if (this.canReachHome((Villager) (Object) this, poi.getPos(), poi))
                        ((ServerLevel) this.level()).sendParticles(ParticleTypes.END_ROD,
                                pv.x, pv.y + 1, pv.z,
                                50, 0.1, 0.3, 0.1, 0.0);
                    else
                        ((ServerLevel) this.level()).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK_MARKER, Blocks.BARRIER.defaultBlockState()),
                                pv.x, pv.y + 1, pv.z,
                                1, 0.1, 0.1, 0.1, 0.0);
                }
            }
            cir.setReturnValue(InteractionResult.FAIL);
            cir.cancel();
        }
    }

    // stolen from VillagerMakeLove
    private boolean canReachHome(Villager villager, BlockPos pos, PoiRecord poi) {
        Path path = villager.getNavigation().createPath(pos, poi.getPoiType().value().validRange());
        return path != null && path.canReach();
    }


    @Inject(method = "spawnGolemIfNeeded", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;inflate(DDD)Lnet/minecraft/world/phys/AABB;",
            shift = At.Shift.AFTER
    ))
    private void particleIt(ServerLevel serverWorld, long l, int i, CallbackInfo ci) {
        if (MobAI.isTracking(this, MobAI.TrackingType.IRON_GOLEM_SPAWNING)) {
            ((ServerLevel) this.level()).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK_MARKER, Blocks.BARRIER.defaultBlockState()), this.getX(), this.getY() + 3, this.getZ(), 1, 0.1, 0.1, 0.1, 0.0);
        }
    }


}
