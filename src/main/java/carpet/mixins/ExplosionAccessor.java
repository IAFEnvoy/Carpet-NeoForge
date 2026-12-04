package carpet.mixins;

import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerExplosion.class)
public interface ExplosionAccessor {
    @Accessor("fire")
    boolean carpet$hasFire();
}
