package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.thermal.ThermalPalette;
import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import com.conasg.overpressure.mc.client.ClientRadiationState;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;

/**
 * Clean, lightweight two-layer LWIR thermal vision pipeline (industry-standard rendered-image base
 * + pixel-exact 3D entity/machine heat mask + soft quarter-res hot-only optical bloom):
 * <ol>
 *   <li><b>3D Heat Mask ({@link ThermalEntityMaskRenderer}):</b> rasterizes living entities, drones,
 *       missiles, and running machines/furnaces depth-tested against the live scene depth buffer.</li>
 *   <li><b>Hot Bloom Extract + Separable Blur ({@code post/thermal_bloom} + {@code post/thermal_blur}):</b>
 *       extracts only blazing heat sources (fire, lava, sun, explosions, rocket plumes) at half/quarter
 *       resolution for soft roaring IR halation without ever blurring or crawling world outlines.</li>
 *   <li><b>1:1 Native Thermal Output ({@code post/thermal}):</b> operates directly on Minecraft's
 *       already TAA-smoothed, anti-aliased frame ({@code InSampler}), preserving crisp zero-crawl
 *       silhouettes, smooth firelight reflections on surroundings, Iris {@code depthtex2} hand
 *       isolation, daytime solar washout, radiation static, and Ironbow / monochrome analog FPV.</li>
 * </ol>
 */
public final class ThermalPostEffect {

    // std140 UBO layout (must match post/thermal.fsh and post/thermal_bloom.fsh):
    //   mat4 InvViewProj     =   64 bytes
    //   vec4 ScreenTimeZ     =   16 bytes
    //   vec4 ModeAndSignal   =   16 bytes
    //   vec4 SunAndSolar     =   16 bytes
    //   vec4 EnvTemps        =   16 bytes
    //   vec4 EnvFlags        =   16 bytes
    //   vec4 Emitters[144]   = 2304 bytes
    // Total                  = 2448 bytes
    private static final int UNIFORM_BYTES = 144 + ClientThermalWorld.MAX_EMITTERS * 3 * 16;
    private static final int BLUR_UNIFORM_BYTES = 16;

    private static final BindGroupLayout BLOOM_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EntityMaskSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalParams", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout BLUR_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalBlurParams", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout MAIN_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("NoHandDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EntityMaskSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("BloomSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalParams", UniformType.UNIFORM_BUFFER)
            .build();

    public static final RenderPipeline BLOOM_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_bloom"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal_bloom"))
                    .withBindGroupLayout(BLOOM_LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    public static final RenderPipeline BLUR_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_blur"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal_blur"))
                    .withBindGroupLayout(BLUR_LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_post"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal"))
                    .withBindGroupLayout(MAIN_LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    @Nullable
    private static TextureTarget scratchTarget;
    @Nullable
    private static TextureTarget bloomExtractTarget;
    @Nullable
    private static TextureTarget bloomBlurTmpTarget;
    @Nullable
    private static TextureTarget bloomOutTarget;

    @Nullable
    private static GpuBuffer uniformBuffer;
    @Nullable
    private static GpuBuffer blurUboH;
    @Nullable
    private static GpuBuffer blurUboV;

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final ByteBuffer BLUR_STAGING = ByteBuffer.allocateDirect(BLUR_UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final Matrix4f TMP_VIEW_PROJ = new Matrix4f();
    private static final Matrix4f TMP_INV_VIEW_PROJ = new Matrix4f();
    private static final float[] MAT_FLOATS = new float[16];

    private ThermalPostEffect() {
    }

    public static void register() {
        // Static initializer registers all thermal RenderPipelines.
    }

    /** True if the active FPV drone has Thermal Optics installed AND switched ON. */
    public static boolean isFpvThermalActive() {
        if (!FpvController.active()) {
            return false;
        }
        DroneEntity drone = FpvController.drone();
        return drone != null && drone.isThermalEnabled();
    }

    /** True if the local player is on foot (not in FPV) with Thermal Helmet goggles flipped down. */
    public static boolean isGogglesThermalActive() {
        if (FpvController.active()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && ThermalHelmetItem.isThermalGogglesActive(mc.player);
    }

    /** True if ANY thermal imaging mode (color goggles or monochrome FPV FLIR) is active right now. */
    public static boolean isAnyThermalActive() {
        return isFpvThermalActive() || isGogglesThermalActive();
    }

    public static void apply(
            RenderTarget mainTarget,
            CameraRenderState camState,
            Matrix4f levelProj,
            Matrix4f viewRot,
            Vec3 camPos,
            float partialTick) {

        boolean fpvThermal = isFpvThermalActive();
        boolean gogglesThermal = !fpvThermal && isGogglesThermalActive();
        if (!fpvThermal && !gogglesThermal) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        GpuTexture mainColor = mainTarget.getColorTexture();
        GpuTextureView mainView = mainTarget.getColorTextureView();
        GpuTextureView depthView = mainTarget.getDepthTextureView();
        if (mainColor == null || mainView == null || depthView == null) {
            return;
        }

        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }

        // Refresh lightweight dynamic aerial emitters & environmental solar/AGC params (zero voxel scan!)
        ClientThermalWorld.updateFrame(mc, mc.level, camPos, partialTick);

        int halfW = Math.max(1, width / 2);
        int halfH = Math.max(1, height / 2);
        int qtrW = Math.max(1, halfW / 2);
        int qtrH = Math.max(1, halfH / 2);

        TextureTarget localScratch = ensureTarget(scratchTarget, "ModernWarfare Thermal Scratch", width, height);
        scratchTarget = localScratch;
        TextureTarget localExtract = ensureTarget(bloomExtractTarget, "ModernWarfare Thermal Bloom Extract", halfW, halfH);
        bloomExtractTarget = localExtract;
        TextureTarget localBlurTmp = ensureTarget(bloomBlurTmpTarget, "ModernWarfare Thermal Bloom Tmp", qtrW, qtrH);
        bloomBlurTmpTarget = localBlurTmp;
        TextureTarget localBloom = ensureTarget(bloomOutTarget, "ModernWarfare Thermal Bloom Out", qtrW, qtrH);
        bloomOutTarget = localBloom;

        GpuTexture scratchTex = localScratch.getColorTexture();
        GpuTextureView scratchView = localScratch.getColorTextureView();
        GpuTextureView extractView = localExtract.getColorTextureView();
        GpuTextureView blurTmpView = localBlurTmp.getColorTextureView();
        GpuTextureView bloomView = localBloom.getColorTextureView();
        if (scratchTex == null || scratchView == null || extractView == null || blurTmpView == null || bloomView == null) {
            return;
        }

        GpuBuffer localUniformBuffer = ensureUbo(uniformBuffer, "ModernWarfare Thermal Params", UNIFORM_BYTES);
        uniformBuffer = localUniformBuffer;
        GpuBuffer localBlurH = ensureUbo(blurUboH, "ModernWarfare Thermal Blur H", BLUR_UNIFORM_BYTES);
        blurUboH = localBlurH;
        GpuBuffer localBlurV = ensureUbo(blurUboV, "ModernWarfare Thermal Blur V", BLUR_UNIFORM_BYTES);
        blurUboV = localBlurV;

        TMP_VIEW_PROJ.set(levelProj).mul(viewRot);
        TMP_INV_VIEW_PROJ.set(TMP_VIEW_PROJ).invert();
        TMP_INV_VIEW_PROJ.get(MAT_FLOATS);

        ThermalSignatureModel.SensorFrameParams frame = ClientThermalWorld.frameParams();
        GpuTextureView entityMaskView = ThermalEntityMaskRenderer.renderEntityMask(
                mc, mc.level, camState, TMP_VIEW_PROJ, camPos, partialTick,
                frame.ambientTempC(), depthView, width, height);
        if (entityMaskView == null) {
            return;
        }

        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        float timeSec = (float) ((System.nanoTime() / 1_000_000L) % 1_000_000L) / 1000.0f;
        boolean irisActive = ThermalIrisBridge.isShaderPackInUse();
        GpuTextureView noHandDepthView = irisActive ? ThermalIrisBridge.getNoHandDepthView(width, height) : null;
        float irisHandMode = (noHandDepthView != null) ? 2.0f : (irisActive ? 1.0f : 0.0f);

        DroneEntity drone = fpvThermal ? FpvController.drone() : null;
        float uavSignal = drone != null ? drone.signal() : 1.0f;
        float modeId = fpvThermal
                ? (float) ThermalPalette.Mode.MONO_WHITE_HOT.shaderId()
                : (float) ThermalPalette.Mode.IRONBOW_COLOR.shaderId();
        float goggleVig = gogglesThermal && mc.options.getCameraType().isFirstPerson() ? 1.0f : 0.0f;

        List<ClientThermalWorld.ThermalEmitter> emitters = ClientThermalWorld.emitters();
        int count = Math.min(ClientThermalWorld.MAX_EMITTERS, emitters.size());

        STAGING.clear();
        for (int i = 0; i < 16; i++) {
            STAGING.putFloat(MAT_FLOATS[i]);
        }
        // vec4 ScreenTimeZ
        STAGING.putFloat((float) width);
        STAGING.putFloat((float) height);
        STAGING.putFloat(timeSec);
        STAGING.putFloat(zZeroToOne ? 1.0f : 0.0f);
        // vec4 ModeAndSignal
        STAGING.putFloat(modeId);
        STAGING.putFloat(uavSignal);
        STAGING.putFloat(goggleVig);
        STAGING.putFloat((float) count);
        // vec4 SunAndSolar
        STAGING.putFloat(ClientThermalWorld.sunDirX());
        STAGING.putFloat(ClientThermalWorld.sunDirY());
        STAGING.putFloat(ClientThermalWorld.sunDirZ());
        STAGING.putFloat(frame.solarWashout());
        // vec4 EnvTemps
        STAGING.putFloat(frame.ambientTempC());
        STAGING.putFloat(frame.skyTempC());
        STAGING.putFloat(frame.minDisplayTempC());
        STAGING.putFloat(frame.maxDisplayTempC());
        // vec4 EnvFlags (x=haze, y=handTempC, z=irisHandMode, w=radiationIntensity)
        STAGING.putFloat(frame.atmosphericHaze());
        STAGING.putFloat(firstPersonHandTempC(mc, frame.ambientTempC()));
        STAGING.putFloat(irisHandMode);
        STAGING.putFloat(ClientRadiationState.speckleIntensity());

        for (int i = 0; i < ClientThermalWorld.MAX_EMITTERS; i++) {
            if (i < count) {
                ClientThermalWorld.ThermalEmitter e = emitters.get(i);
                STAGING.putFloat(e.relX());
                STAGING.putFloat(e.relY());
                STAGING.putFloat(e.relZ());
                STAGING.putFloat(e.tempC());

                STAGING.putFloat(e.p1x());
                STAGING.putFloat(e.p1y());
                STAGING.putFloat(e.p1z());
                STAGING.putFloat(e.shapeAndGlow());

                STAGING.putFloat(e.p2x());
                STAGING.putFloat(e.p2y());
                STAGING.putFloat(e.p2z());
                STAGING.putFloat(e.extra());
            } else {
                for (int k = 0; k < 12; k++) {
                    STAGING.putFloat(0.0f);
                }
            }
        }
        STAGING.flip();

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(mainColor, scratchTex, 0, 0, 0, 0, 0, width, height);
        encoder.writeToBuffer(localUniformBuffer.slice(), STAGING);
        writeBlurUbo(encoder, localBlurH, 1.85f / qtrW, 0.0f);
        writeBlurUbo(encoder, localBlurV, 0.0f, 1.85f / qtrH);

        var nearestClamp = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var linearClamp = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        // Pass 1: Extract only hot bloom energy at half resolution
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal Bloom Extract", extractView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BLOOM_PIPELINE));
            pass.setUniform("InSampler", scratchView, linearClamp);
            pass.setUniform("DepthSampler", depthView, nearestClamp);
            pass.setUniform("EntityMaskSampler", entityMaskView, nearestClamp);
            pass.setUniform("ThermalParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }

        // Pass 2: Fast quarter-res separable Gaussian blur of hot bloom energy
        runBlurPass(encoder, "ModernWarfare Thermal Bloom Blur H", blurTmpView, extractView, localBlurH, linearClamp);
        runBlurPass(encoder, "ModernWarfare Thermal Bloom Blur V", bloomView, blurTmpView, localBlurV, linearClamp);

        // Pass 3: 1:1 native thermal output directly from anti-aliased InSampler + 3D Entity Mask + Bloom
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal FLIR", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", scratchView, linearClamp);
            pass.setUniform("DepthSampler", depthView, nearestClamp);
            pass.setUniform("NoHandDepthSampler", noHandDepthView != null ? noHandDepthView : depthView, nearestClamp);
            pass.setUniform("EntityMaskSampler", entityMaskView, nearestClamp);
            pass.setUniform("BloomSampler", bloomView, linearClamp);
            pass.setUniform("ThermalParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    private static TextureTarget ensureTarget(@Nullable TextureTarget existing, String name, int w, int h) {
        if (existing != null && existing.width == w && existing.height == h) {
            return existing;
        }
        if (existing != null) {
            existing.destroyBuffers();
        }
        return new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, null);
    }

    private static GpuBuffer ensureUbo(@Nullable GpuBuffer existing, String name, int bytes) {
        if (existing != null) {
            return existing;
        }
        return RenderSystem.getDevice().createBuffer(
                () -> name,
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                bytes);
    }

    private static void writeBlurUbo(CommandEncoder encoder, GpuBuffer ubo, float dx, float dy) {
        BLUR_STAGING.clear();
        BLUR_STAGING.putFloat(dx);
        BLUR_STAGING.putFloat(dy);
        BLUR_STAGING.putFloat(0.0f);
        BLUR_STAGING.putFloat(0.0f);
        BLUR_STAGING.flip();
        encoder.writeToBuffer(ubo.slice(), BLUR_STAGING);
    }

    private static void runBlurPass(
            CommandEncoder encoder,
            String label,
            GpuTextureView dest,
            GpuTextureView src,
            GpuBuffer ubo,
            com.mojang.renderpearl.api.textures.GpuSampler linearClamp) {
        try (RenderPass pass = encoder.createRenderPass(() -> label, dest, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BLUR_PIPELINE));
            pass.setUniform("InSampler", src, linearClamp);
            pass.setUniform("ThermalBlurParams", ubo.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    private static float firstPersonHandTempC(Minecraft mc, float ambientC) {
        if (mc.player == null) {
            return 34.5f;
        }
        var main = mc.player.getMainHandItem();
        if (main.isEmpty()) {
            return mc.player.isOnFire() ? 540.0f : 34.5f;
        }
        var item = main.getItem();
        if (item == net.minecraft.world.item.Items.LAVA_BUCKET
                || item == net.minecraft.world.item.Items.BLAZE_ROD
                || item == net.minecraft.world.item.Items.BLAZE_POWDER
                || item == net.minecraft.world.item.Items.MAGMA_BLOCK
                || item == net.minecraft.world.item.Items.MAGMA_CREAM) {
            return 480.0f;
        }
        if (item == net.minecraft.world.item.Items.TORCH
                || item == net.minecraft.world.item.Items.SOUL_TORCH
                || item == net.minecraft.world.item.Items.LANTERN
                || item == net.minecraft.world.item.Items.SOUL_LANTERN
                || item == net.minecraft.world.item.Items.CAMPFIRE
                || item == net.minecraft.world.item.Items.SOUL_CAMPFIRE) {
            return 260.0f;
        }
        return Math.max(21.0f, ambientC + 6.0f);
    }
}
