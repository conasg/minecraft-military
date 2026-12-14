package com.conasg.acoustics.mc.client.mixin;

import com.conasg.acoustics.mc.client.AcousticsDebugHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Renders the optional {@code /acoustics debug on} telemetry HUD on top of the vanilla HUD. */
@Mixin(Hud.class)
public abstract class HudDebugMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void acoustics$renderDebugHud(
            GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        AcousticsDebugHud.render(graphics);
    }
}
