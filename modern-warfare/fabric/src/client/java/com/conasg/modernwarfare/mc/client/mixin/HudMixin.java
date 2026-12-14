package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the vanilla HUD with the analog FPV goggles OSD while an FPV link is active
 * (or fading out with static after signal loss).
 */
@Mixin(Hud.class)
public abstract class HudMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ordnance$extractFpvHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker,
                                        CallbackInfo ci) {
        if (FpvHud.extractIfActive(graphics)) {
            ci.cancel();
        }
    }
}
