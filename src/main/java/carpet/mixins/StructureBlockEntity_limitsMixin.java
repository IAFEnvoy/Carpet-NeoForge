package carpet.mixins;

import carpet.CarpetSettings;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import java.util.LinkedHashSet;
import java.util.List;

@Mixin(StructureBlockEntity.class)
public abstract class StructureBlockEntity_limitsMixin {
    @ModifyConstant(
            method = "loadAdditional",
            constant = @Constant(intValue = StructureBlockEntity.MAX_SIZE_PER_AXIS)
    )
    private int positiveLimit(int original) {
        return CarpetSettings.structureBlockLimit;
    }

    @ModifyConstant(
            method = "loadAdditional",
            constant = @Constant(intValue = -StructureBlockEntity.MAX_SIZE_PER_AXIS)
    )
    private int negativeLimit(int original) {
        return -CarpetSettings.structureBlockLimit;
    }

    @WrapOperation(
            method = "saveStructure(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/resources/Identifier;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Vec3i;ZLjava/lang/String;ZLjava/util/List;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate;fillFromWorld(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Vec3i;ZLjava/util/List;)V"
            )
    )
    private static void carpet$saveWithIgnoredBlocks(StructureTemplate template, Level level, BlockPos pos, Vec3i size,
                                                    boolean includeEntities, List<Block> ignored, Operation<Void> original) {
        List<Block> configured = CarpetSettings.resolveStructureIgnoredBlocks(level.registryAccess(), CarpetSettings.structureBlockIgnored)
                .orElseGet(List::of);
        if (ignored.containsAll(configured)) {
            original.call(template, level, pos, size, includeEntities, ignored);
        } else {
            var combined = new LinkedHashSet<>(ignored);
            combined.addAll(configured);
            original.call(template, level, pos, size, includeEntities, List.copyOf(combined));
        }
    }
}
