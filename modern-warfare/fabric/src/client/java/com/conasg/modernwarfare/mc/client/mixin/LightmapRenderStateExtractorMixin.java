package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.thermal.ThermalPostEffect;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lifts Minecraft's client lightmap brightness when ENVG-B goggles are flipped down so pitch-black
 * caves, unlit rooms, and moonless forests are genuinely amplified like real Gen-3 image-intensifier
 * tubes (without applying a server-side potion effect or HUD icon).
 */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {

    @Shadow
    private boolean needsUpdate;

    @Unique
    private boolean mw$lastEnvgActive = false;

    @Inject(method = "extract", at = @At("HEAD"))
    private void mw$markDirtyOnEnvgToggle(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        boolean active = ThermalPostEffect.isGogglesThermalActive();
        if (active != mw$lastEnvgActive) {
            mw$lastEnvgActive = active;
            this.needsUpdate = true;
        }
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void mw$boostNightVisionLightmap(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (ThermalPostEffect.isGogglesThermalActive()) {
            state.nightVisionEffectIntensity = Math.max(state.nightVisionEffectIntensity, 0.92f);
        }
    }
}
