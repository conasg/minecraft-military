package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game never draws your own body while you look through another entity. A drone pilot should see theirs. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {

    @ModifyExpressionValue(
            method = "extractVisibleEntities",
            at = @At(value = "CONSTANT", args = "classValue=net/minecraft/client/player/LocalPlayer"))
    private boolean modernWarfare$showPilot(boolean isOwnBody) {
        return isOwnBody && !FpvController.active();
    }
}
