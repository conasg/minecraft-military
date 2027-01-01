package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.core.vision.VisionProfile;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.PilotEars;
import com.conasg.modernwarfare.mc.client.UavPostEffect;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.thermal.ThermalPostEffect;
import com.conasg.modernwarfare.mc.client.thermal.ThermalView;
import com.conasg.modernwarfare.mc.client.FlareLight;
import com.conasg.modernwarfare.mc.client.vehicle.Headlights;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.overpressure.mc.client.BlastPostEffect;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses first-person hand rendering while flying a drone, captures the level projection matrix
 * for depth-aware LWIR thermal vision (both Vanilla and Iris-compatible), and runs the RenderPearl
 * thermal &amp; UAV downlink post-process passes.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    public abstract RenderTarget mainRenderTarget();

    @Shadow
    public abstract GameRenderState gameRenderState();

    @Unique
    private final Matrix4f modernWarfare$capturedLevelProj = new Matrix4f();

    /** Drawn once the main view is finished, so the two never share state. */
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void modernWarfare$drawCameraFeeds(CallbackInfo ci) {
        CameraFeeds.drawDue();
    }

    /**
     * While a feed is drawn, everything that asks where the viewer is gets the security camera. Sound code
     * asking on behalf of a drone pilot gets the pilot's own head.
     */
    @Inject(method = "mainCamera", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$standInCamera(CallbackInfoReturnable<Camera> cir) {
        Camera ears = PilotEars.forCaller();
        Camera camera = ears != null ? ears : CameraFeeds.standInCamera();
        if (camera != null) {
            cir.setReturnValue(camera);
        }
    }

    @ModifyArg(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
            ),
            index = 0
    )
    private Matrix4f modernWarfare$captureLevelProjection(Matrix4f projMatrix) {
        this.modernWarfare$capturedLevelProj.set(projMatrix);
        return projMatrix;
    }

    /**
     * Provides Gen-3 image-intensifier light amplification to both Vanilla and Iris shaderpacks
     * while the active vision device intensifies light. Must inject at HEAD because vanilla's
     * {@code nightVisionScale} dereferences {@code getEffect(NIGHT_VISION)} and throws NPE when
     * no potion effect is active (which Iris catches and maps to 0.0).
     */
    @Inject(method = "nightVisionScale", at = @At("HEAD"), cancellable = true)
    private static void modernWarfare$envgNightVisionScale(
            LivingEntity entity, float partialTick, CallbackInfoReturnable<Float> cir) {
        if (ClientVision.amplifiesLight()) {
            cir.setReturnValue(1.0f);
        }
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void ordnance$hideHandInFpv(CameraRenderState camera, PlayerRenderState player,
                                        GpuTextureView depthTexture, CallbackInfo ci) {
        if (FpvController.active()) {
            ci.cancel();
        }
    }

    /**
     * Runs the depth-aware Thermal FLIR post-process immediately BEFORE {@code render3dHud} clears
     * the reversed-Z depth buffer (and after Overpressure's volumetric blast pass has drawn into
     * the color buffer), guaranteeing exact world + entity silhouettes in both Vanilla and Iris.
     */
    @Inject(
            method = "renderLevel",
            order = 1100,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
            )
    )
    private void modernWarfare$applyThermalPostEffect(CallbackInfo ci) {
        VisionProfile vision = ClientVision.active();
        if (vision == null) {
            return;
        }
        LevelRenderState levelState = gameRenderState().levelRenderState;
        CameraRenderState camState = levelState.cameraRenderState;
        ThermalPostEffect.apply(
                ThermalView.PLAYER,
                vision,
                mainRenderTarget(),
                camState,
                this.modernWarfare$capturedLevelProj,
                camState.viewRotationMatrix,
                camState.pos,
                levelState.worldPartialTicks,
                BlastPostEffect.didWriteThermalAlphaThisFrame()
        );
    }

    /** Before the clouds of explosions, which hide the light, and before night vision, which sees it. */
    @Inject(
            method = "renderLevel",
            order = 900,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
            )
    )
    private void modernWarfare$applyHeadlights(CallbackInfo ci) {
        LevelRenderState levelState = gameRenderState().levelRenderState;
        CameraRenderState camState = levelState.cameraRenderState;
        Headlights.apply(mainRenderTarget(), this.modernWarfare$capturedLevelProj, camState.viewRotationMatrix,
                camState.pos, levelState.worldPartialTicks);
        FlareLight.apply(mainRenderTarget(), this.modernWarfare$capturedLevelProj, camState.viewRotationMatrix,
                camState.pos, levelState.worldPartialTicks);
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void ordnance$applyUavPostEffect(CallbackInfo ci) {
        UavPostEffect.apply(mainRenderTarget());
    }
}
