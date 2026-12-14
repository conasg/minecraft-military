package com.conasg.overpressure.mc.client.mixin;

import com.conasg.overpressure.mc.client.BlastPostEffect;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures the exact level projection matrix (including {@code bobHurt}, {@code bobView}, and
 * nausea distortion) and runs Overpressure's depth-aware volumetric &amp; sensory RenderPearl pass
 * immediately after {@code LevelRenderer.render} (and Iris's {@code finalizeLevelRendering}) and
 * immediately BEFORE {@code render3dHud} clears the depth buffer for the first-person hand.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    public abstract RenderTarget mainRenderTarget();

    @Shadow
    public abstract GameRenderState gameRenderState();

    @Unique
    private final Matrix4f overpressure$capturedLevelProj = new Matrix4f();

    @ModifyArg(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
            ),
            index = 0
    )
    private Matrix4f overpressure$captureLevelProjection(Matrix4f projMatrix) {
        this.overpressure$capturedLevelProj.set(projMatrix);
        return projMatrix;
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
            )
    )
    private void overpressure$applyBlastPostEffect(CallbackInfo ci) {
        LevelRenderState levelState = gameRenderState().levelRenderState;
        CameraRenderState camState = levelState.cameraRenderState;
        BlastPostEffect.apply(
                mainRenderTarget(),
                this.overpressure$capturedLevelProj,
                camState.viewRotationMatrix,
                camState.pos,
                levelState.worldPartialTicks
        );
    }
}
