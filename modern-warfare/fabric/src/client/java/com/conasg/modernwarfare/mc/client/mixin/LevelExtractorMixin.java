package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The game never draws your own body while you look through another entity. A drone pilot should see theirs. It also leaves out
 * creatures that are too far off to be made out, which is much farther through a scope.
 */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {

    @ModifyExpressionValue(
            method = "extractVisibleEntities",
            at = @At(value = "CONSTANT", args = "classValue=net/minecraft/client/player/LocalPlayer"))
    private boolean modernWarfare$showPilot(boolean isOwnBody) {
        return isOwnBody && !FpvController.active();
    }

    /** Somebody tumbling sees their own arms and legs go past. */
    @ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean modernWarfare$showFallen(boolean detached) {
        return detached || RagdollView.showsOwnBody();
    }

    @ModifyArg(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;setViewScale(D)V"))
    private double modernWarfare$seeFartherThroughScope(double scale) {
        return scale * Math.max(1, GunnerSight.magnification());
    }
}
