package com.conasg.modernengineering.mc.mixin;

import com.conasg.modernengineering.mc.SteelTrussBlock;
import com.conasg.modernengineering.mc.SteelTrussColumnBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Allows entities to climb the exterior faces of solid {@link SteelTrussBlock} and
 * {@link SteelTrussColumnBlock} lattice towers (since vanilla {@code onClimbable} only checks
 * the block containing the entity's center point, which solid blocks keep the player outside of).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbTrussMixin {

    @Shadow
    private Optional<BlockPos> lastClimbablePos;

    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void modern_engineering$climbAdjacentTruss(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) {
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.isSpectator() || self.isFallFlying()) {
            return;
        }
        if (self instanceof Player player && player.getAbilities().flying) {
            return;
        }

        AABB box = self.getBoundingBox();
        double minX = box.minX - 0.06;
        double maxX = box.maxX + 0.06;
        double minY = box.minY + 0.05;
        double maxY = Math.min(box.maxY - 0.08, box.minY + 1.25);
        double minZ = box.minZ - 0.06;
        double maxZ = box.maxZ + 0.06;

        int x0 = Mth.floor(minX);
        int x1 = Mth.floor(maxX);
        int y0 = Mth.floor(minY);
        int y1 = Mth.floor(maxY);
        int z0 = Mth.floor(minZ);
        int z1 = Mth.floor(maxZ);

        Level level = self.level();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.getBlock() instanceof SteelTrussBlock
                            || state.getBlock() instanceof SteelTrussColumnBlock) {
                        AABB shapeBounds = state.getShape(level, cursor).bounds().move(x, y, z);
                        if (maxX >= shapeBounds.minX && minX <= shapeBounds.maxX
                                && maxZ >= shapeBounds.minZ && minZ <= shapeBounds.maxZ
                                && maxY >= shapeBounds.minY && minY <= shapeBounds.maxY) {
                            this.lastClimbablePos = Optional.of(cursor.immutable());
                            cir.setReturnValue(true);
                            return;
                        }
                    }
                }
            }
        }
    }
}
