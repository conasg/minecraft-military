package com.conasg.overpressure.mc.mixin;

import com.conasg.overpressure.mc.world.LandNews;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** The holes that TNT and creepers make show from far away too. */
@Mixin(ServerExplosion.class)
abstract class ServerExplosionMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void overpressure$noteCrater(List<BlockPos> blocks, CallbackInfo ci) {
        for (BlockPos pos : blocks) {
            if (!level.getBlockState(pos).isAir()) {
                LandNews.note(level, pos);
            }
        }
    }
}
