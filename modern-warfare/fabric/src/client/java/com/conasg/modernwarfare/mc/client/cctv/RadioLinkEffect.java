package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.mc.ModernWarfare;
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

/** Makes a camera's picture look as it does after a radio link: soft at best, torn and snowy as the signal fades. */
final class RadioLinkEffect {

    private static final long PARAMS_BYTES = 16L;

    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(ModernWarfare.id("pipeline/camera_link"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(ModernWarfare.id("post/camera_link"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("LinkParams", UniformType.UNIFORM_BUFFER)
                    .build())
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(Optional.empty())
            .build());

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect((int) PARAMS_BYTES).order(ByteOrder.nativeOrder());

    @Nullable
    private static TextureTarget scratch;
    @Nullable
    private static GpuBuffer params;

    private RadioLinkEffect() {
    }

    static void register() {
        // Loading the class registers the pipeline.
    }

    /** @param signal how much of the signal gets through, 0 to 1 */
    static void apply(RenderTarget picture, float signal) {
        TextureTarget copy = scratch;
        if (copy == null || copy.width != picture.width || copy.height != picture.height) {
            if (copy != null) {
                copy.destroyBuffers();
            }
            copy = new TextureTarget("ModernWarfare Camera Link", picture.width, picture.height, GpuFormat.RGBA8_UNORM, null);
            scratch = copy;
        }
        GpuBuffer ubo = params;
        if (ubo == null) {
            ubo = RenderSystem.getDevice().createBuffer(() -> "ModernWarfare Camera Link Params",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, PARAMS_BYTES);
            params = ubo;
        }
        GpuTexture from = picture.getColorTexture();
        GpuTextureView onto = picture.getColorTextureView();
        GpuTexture copyTexture = copy.getColorTexture();
        GpuTextureView copyView = copy.getColorTextureView();
        if (from == null || onto == null || copyTexture == null || copyView == null) {
            return;
        }
        STAGING.clear();
        STAGING.putFloat((float) picture.width).putFloat((float) picture.height)
                .putFloat(System.nanoTime() / 1_000_000L % 1_000_000L / 1000f).putFloat(signal);
        STAGING.flip();
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(from, copyTexture, 0, 0, 0, 0, 0, picture.width, picture.height);
        encoder.writeToBuffer(ubo.slice(), STAGING);
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Camera Link", onto, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", copyView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("LinkParams", ubo.slice());
            pass.draw(3, 1, 0, 0);
        }
    }
}
