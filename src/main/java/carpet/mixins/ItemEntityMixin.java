package carpet.mixins;

import carpet.fakes.ItemEntityInterface;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin implements ItemEntityInterface {
    @Shadow
    private int pickupDelay;

    @Override
    public int getPickupDelayCM() {
        return this.pickupDelay;
    }
}
