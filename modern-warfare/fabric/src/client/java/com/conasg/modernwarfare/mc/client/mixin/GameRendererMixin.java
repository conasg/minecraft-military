package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.UavPostEffect;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses first-person hand rendering while flying a drone and runs the RenderPearl
 * UAV downlink post-process over the main colour buffer once level rendering finishes.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    public abstract RenderTarget mainRenderTarget();

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void ordnance$hideHandInFpv(CameraRenderState camera, PlayerRenderState player,
                                        GpuTextureView depthTexture, CallbackInfo ci) {
        if (FpvController.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void ordnance$applyUavPostEffect(CallbackInfo ci) {
        UavPostEffect.apply(mainRenderTarget());
    }
}
