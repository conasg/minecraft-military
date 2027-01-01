package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.gun.GunHud;
import com.conasg.modernwarfare.mc.client.gun.GunScope;
import net.minecraft.client.Minecraft;
import com.conasg.modernwarfare.mc.client.FpvHud;
import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import com.conasg.modernwarfare.mc.client.medic.LastView;
import com.conasg.modernwarfare.mc.client.medic.Paddles;
import com.conasg.modernwarfare.mc.client.mortar.MortarHud;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.mc.client.vehicle.CockpitHands;
import com.conasg.modernwarfare.mc.client.vehicle.FlightHud;
import com.conasg.modernwarfare.mc.client.vehicle.LoaderHands;
import com.conasg.modernwarfare.mc.client.vehicle.SightHud;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleKeys;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the vanilla HUD with the analog FPV goggles OSD while an FPV link is active, renders
 * the top-right tactical minimap when a Tablet is equipped, and suppresses the vanilla Tab player
 * list when Tab opens the Tactical Workspace.
 */
@Mixin(Hud.class)
public abstract class HudMixin {

    @Shadow
    private boolean isHidden;

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ordnance$extractFpvHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker,
                                        CallbackInfo ci) {
        if (LastView.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(true)) || FpvHud.extractIfActive(graphics)
                || SightHud.extractIfActive(graphics, deltaTracker.getGameTimeDeltaPartialTick(true))) {
            ci.cancel();
        } else if (!isHidden) {
            GunScope.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
        }
    }

    /** The dot in the gun's sight takes its place. */
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$aimDownTheSight(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if ((GunHands.aimed(1.0f) > 0.3f || MortarSight.isOn()) && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractTabList", at = @At("HEAD"), cancellable = true)
    private void mw$suppressTabListForWorkspace(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker,
                                                CallbackInfo ci) {
        if (ModernWarfareClient.shouldSuppressVanillaTabList()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void ordnance$extractHeldTabletMiniView(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker,
                                                    CallbackInfo ci) {
        if (!this.isHidden) {
            com.conasg.modernwarfare.mc.client.thermal.ThermalHud.renderIfActive(graphics);
            FlightHud.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
            CockpitHands.draw(graphics);
            VehicleKeys.draw(graphics);
            GunHud.draw(graphics);
            Paddles.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
            MortarHud.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
            LoaderHands.draw(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
            com.conasg.modernwarfare.mc.client.map.TacticalTabletHandOverlay.renderIfHeld(graphics, deltaTracker.getGameTimeDeltaPartialTick(true));
        }
    }
}
