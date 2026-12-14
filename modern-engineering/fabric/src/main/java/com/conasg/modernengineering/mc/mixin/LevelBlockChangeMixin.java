package com.conasg.modernengineering.mc.mixin;

import com.conasg.modernengineering.mc.CableWorldManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks every server block change (player place/break, pistons, explosions, falling sand,
 * commands) so cables watching the modified block wake up and re-settle automatically.
 */
@Mixin(Level.class)
public abstract class LevelBlockChangeMixin {

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void modern_engineering$onSetBlock(BlockPos pos, BlockState state, int flags, int recursionLeft,
                                       CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && (Object) this instanceof ServerLevel serverLevel) {
            CableWorldManager.onBlockChanged(serverLevel, pos);
        }
    }
}
