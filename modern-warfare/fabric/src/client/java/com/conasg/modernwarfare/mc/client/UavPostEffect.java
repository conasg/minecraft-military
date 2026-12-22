package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPipelines;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;

/**
 * RenderPearl 26.3 fullscreen post-process pass for the FPV UAV camera downlink:
 * copies the main colour buffer to a scratch target and redraws it monochrome, downscaled,
 * image-intensified, with signal-dependent grain and blocky datamosh glitches.
 */
public final class UavPostEffect {

    private static final BindGroupLayout UAV_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("UavParams", UniformType.UNIFORM_BUFFER)
            .build();

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/uav_post"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/uav"))
                    .withBindGroupLayout(UAV_LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    @Nullable
    private static TextureTarget scratch;
    @Nullable
    private static GpuBuffer uniformBuffer;
    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());

    private UavPostEffect() {
    }

    public static void register() {
        // Static initializer registers PIPELINE with RenderPipelines.
    }

    public static void apply(RenderTarget mainTarget) {
        // A vision device draws its own link effects.
        if (!FpvController.active() || ClientVision.isActive()) {
            return;
        }
        GpuTexture mainColor = mainTarget.getColorTexture();
        GpuTextureView mainView = mainTarget.getColorTextureView();
        if (mainColor == null || mainView == null) {
            return;
        }

        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }

        TextureTarget localScratch = scratch;
        if (localScratch == null || localScratch.width != width || localScratch.height != height) {
            if (localScratch != null) {
                localScratch.destroyBuffers();
            }
            localScratch = new TextureTarget("ModernWarfare UAV Scratch", width, height, GpuFormat.RGBA8_UNORM, null);
            scratch = localScratch;
        }
        GpuTexture scratchTex = localScratch.getColorTexture();
        GpuTextureView scratchView = localScratch.getColorTextureView();
        if (scratchTex == null || scratchView == null) {
            return;
        }

        GpuBuffer localUniformBuffer = uniformBuffer;
        if (localUniformBuffer == null) {
            localUniformBuffer = RenderSystem.getDevice().createBuffer(
                    () -> "ModernWarfare UAV Params",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    16L);
            uniformBuffer = localUniformBuffer;
        }

        DroneEntity drone = FpvController.drone();
        float signal = drone != null ? drone.signal() : 0.0f;
        float timeSec = (float) ((System.nanoTime() / 1_000_000L) % 1_000_000L) / 1000.0f;

        STAGING.clear();
        STAGING.putFloat((float) width);
        STAGING.putFloat((float) height);
        STAGING.putFloat(timeSec);
        STAGING.putFloat(signal);
        STAGING.flip();

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(mainColor, scratchTex, 0, 0, 0, 0, 0, width, height);
        encoder.writeToBuffer(localUniformBuffer.slice(), STAGING);

        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare UAV Downlink", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", scratchView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("UavParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }
    }
}
