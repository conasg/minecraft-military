package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.thermal.ThermalPalette;
import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import com.conasg.overpressure.mc.client.BlastPostEffect;
import com.conasg.overpressure.mc.client.ClientRadiationState;
import com.conasg.overpressure.mc.client.ClientTraumaState;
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
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;

/**
 * Clean, lightweight two-layer ENVG-B (AN/PSQ-42) & FPV FLIR vision pipeline:
 * <ol>
 *   <li><b>3D Heat Mask ({@link ThermalEntityMaskRenderer}):</b> rasterizes living entities, drones,
 *       missiles, running machines/furnaces, and palette-filtered hot blocks (smoldering charred logs,
 *       lava, fire, magma, torches, lanterns, candles) depth-tested against the live scene depth buffer.</li>
 *   <li><b>3-Channel Extract &amp; 2-Stage Blur ({@code post/thermal_bloom} + {@code post/thermal_blur}):</b>
 *       produces a pre-smoothed quarter-res thermal field ({@code R}) for smooth ENVG-B Sobel orange
 *       edge detection, tight + wide I² optical bloom &amp; daytime glare ({@code G}), and fiery
 *       thermal halation ({@code B}).</li>
 *   <li><b>Tube-Resolution ENVG-B / FPV Composite ({@code post/thermal}):</b> renders ENVG-B goggles at
 *       authentic lower phosphor-tube resolution (~540p) with white-phosphor I² night vision, blinding
 *       daytime overexposure, phosphor grain, smooth orange thermal outlines (gain-adjustable &amp;
 *       toggleable), volumetric Overpressure blast/mushroom cloud heat, and radiation static — while
 *       keeping FPV drones on their 240-line B&amp;W analog White-Hot FLIR path.</li>
 *   <li><b>Eyepiece Lens Optics ({@code post/thermal_lens}):</b> 9-tap optical PSF upscale from
 *       phosphor tube to full display resolution for authentic soft goggle glass with zero outline crawl.</li>
 * </ol>
 */
public final class ThermalPostEffect {

    private static final int UNIFORM_BYTES = 160 + ClientThermalWorld.MAX_EMITTERS * 3 * 16; // 2464 bytes
    private static final int BLUR_UNIFORM_BYTES = 16;

    private static final BindGroupLayout BLOOM_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("NoHandDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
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
            .withUniform("LwirSmoothSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("TightBloomSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("WideBloomSampler", UniformType.COMBINED_IMAGE_SAMPLER)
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

    public static final RenderPipeline LENS_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_lens"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal_lens"))
                    .withBindGroupLayout(BLUR_LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    @Nullable
    private static TextureTarget scratchTarget;
    @Nullable
    private static TextureTarget thermalOutTarget;
    @Nullable
    private static TextureTarget bloomExtractTarget;
    @Nullable
    private static TextureTarget lwirTmpTarget;
    @Nullable
    private static TextureTarget lwirSmoothTarget;
    @Nullable
    private static TextureTarget tightTmpTarget;
    @Nullable
    private static TextureTarget tightOutTarget;
    @Nullable
    private static TextureTarget wideTmpTarget;
    @Nullable
    private static TextureTarget wideOutTarget;

    @Nullable
    private static GpuBuffer uniformBuffer;
    @Nullable
    private static GpuBuffer blurUboLwirH;
    @Nullable
    private static GpuBuffer blurUboLwirV;
    @Nullable
    private static GpuBuffer blurUboTightH;
    @Nullable
    private static GpuBuffer blurUboTightV;
    @Nullable
    private static GpuBuffer blurUboWideH;
    @Nullable
    private static GpuBuffer blurUboWideV;
    @Nullable
    private static GpuBuffer lensUbo;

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

        ClientThermalWorld.updateFrame(mc, mc.level, camPos, partialTick);

        int halfW = Math.max(1, width / 2);
        int halfH = Math.max(1, height / 2);
        int qtrW = Math.max(1, halfW / 2);
        int qtrH = Math.max(1, halfH / 2);
        int eighthW = Math.max(1, qtrW / 2);
        int eighthH = Math.max(1, qtrH / 2);

        // DPI-independent ~640x380 LWIR microbolometer sensor resolution (matches real ENVG-B 640x480 FPA)
        int lwirH = Math.min(height, 380);
        int lwirW = Math.max(1, Math.round(lwirH * ((float) width / height)));

        // P45 white-phosphor I2 + SXGA micro-display combiner resolution (~768p preserving aspect ratio)
        int tubeH = gogglesThermal ? Math.min(height, Math.max(540, Math.min(768, (height * 3) / 4))) : height;
        int tubeW = gogglesThermal ? Math.max(1, Math.round(tubeH * ((float) width / height))) : width;

        TextureTarget localScratch = ensureTarget(scratchTarget, "ModernWarfare Thermal Scratch", width, height);
        scratchTarget = localScratch;
        TextureTarget localThermalOut = ensureTarget(thermalOutTarget, "ModernWarfare Thermal Out", tubeW, tubeH);
        thermalOutTarget = localThermalOut;
        TextureTarget localExtract = ensureTarget(bloomExtractTarget, "ModernWarfare LWIR Extract", lwirW, lwirH);
        bloomExtractTarget = localExtract;
        TextureTarget localLwirTmp = ensureTarget(lwirTmpTarget, "ModernWarfare LWIR Smooth Tmp", lwirW, lwirH);
        lwirTmpTarget = localLwirTmp;
        TextureTarget localLwirSmooth = ensureTarget(lwirSmoothTarget, "ModernWarfare LWIR Smooth Out", lwirW, lwirH);
        lwirSmoothTarget = localLwirSmooth;
        TextureTarget localTightTmp = ensureTarget(tightTmpTarget, "ModernWarfare Thermal Tight Tmp", qtrW, qtrH);
        tightTmpTarget = localTightTmp;
        TextureTarget localTightOut = ensureTarget(tightOutTarget, "ModernWarfare Thermal Tight Out", qtrW, qtrH);
        tightOutTarget = localTightOut;
        TextureTarget localWideTmp = ensureTarget(wideTmpTarget, "ModernWarfare Thermal Wide Tmp", eighthW, eighthH);
        wideTmpTarget = localWideTmp;
        TextureTarget localWideOut = ensureTarget(wideOutTarget, "ModernWarfare Thermal Wide Out", eighthW, eighthH);
        wideOutTarget = localWideOut;

        GpuTexture scratchTex = localScratch.getColorTexture();
        GpuTextureView scratchView = localScratch.getColorTextureView();
        GpuTextureView thermalOutView = localThermalOut.getColorTextureView();
        GpuTextureView extractView = localExtract.getColorTextureView();
        GpuTextureView lwirTmpView = localLwirTmp.getColorTextureView();
        GpuTextureView lwirSmoothView = localLwirSmooth.getColorTextureView();
        GpuTextureView tightTmpView = localTightTmp.getColorTextureView();
        GpuTextureView tightView = localTightOut.getColorTextureView();
        GpuTextureView wideTmpView = localWideTmp.getColorTextureView();
        GpuTextureView wideView = localWideOut.getColorTextureView();
        if (scratchTex == null || scratchView == null || thermalOutView == null || extractView == null
                || lwirTmpView == null || lwirSmoothView == null
                || tightTmpView == null || tightView == null || wideTmpView == null || wideView == null) {
            return;
        }

        GpuBuffer localUniformBuffer = ensureUbo(uniformBuffer, "ModernWarfare Thermal Params", UNIFORM_BYTES);
        uniformBuffer = localUniformBuffer;
        GpuBuffer localLwirH = ensureUbo(blurUboLwirH, "ModernWarfare LWIR Smooth H", BLUR_UNIFORM_BYTES);
        blurUboLwirH = localLwirH;
        GpuBuffer localLwirV = ensureUbo(blurUboLwirV, "ModernWarfare LWIR Smooth V", BLUR_UNIFORM_BYTES);
        blurUboLwirV = localLwirV;
        GpuBuffer localTightH = ensureUbo(blurUboTightH, "ModernWarfare Thermal Tight H", BLUR_UNIFORM_BYTES);
        blurUboTightH = localTightH;
        GpuBuffer localTightV = ensureUbo(blurUboTightV, "ModernWarfare Thermal Tight V", BLUR_UNIFORM_BYTES);
        blurUboTightV = localTightV;
        GpuBuffer localWideH = ensureUbo(blurUboWideH, "ModernWarfare Thermal Wide H", BLUR_UNIFORM_BYTES);
        blurUboWideH = localWideH;
        GpuBuffer localWideV = ensureUbo(blurUboWideV, "ModernWarfare Thermal Wide V", BLUR_UNIFORM_BYTES);
        blurUboWideV = localWideV;
        GpuBuffer localLensUbo = ensureUbo(lensUbo, "ModernWarfare Thermal Lens", BLUR_UNIFORM_BYTES);
        lensUbo = localLensUbo;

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
        if (BlastPostEffect.didWriteThermalAlphaThisFrame()) {
            irisHandMode += 4.0f;
        }
        float blastFlash = Mth.clamp(
                ClientTraumaState.skyFlash() * 1.15f + ClientTraumaState.retinalWhiteout() * 1.55f,
                0.0f, 1.0f);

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
        // vec4 EnvTemps (y = prompt blast flash / nuclear whiteout)
        STAGING.putFloat(frame.ambientTempC());
        STAGING.putFloat(blastFlash);
        STAGING.putFloat(frame.minDisplayTempC());
        STAGING.putFloat(frame.maxDisplayTempC());
        // vec4 EnvFlags (x=haze, y=handTempC, z=irisHandMode (+4 if BlastPostEffect wrote thermal alpha), w=radiationIntensity)
        STAGING.putFloat(frame.atmosphericHaze());
        STAGING.putFloat(firstPersonHandTempC(mc, frame.ambientTempC()));
        STAGING.putFloat(irisHandMode);
        STAGING.putFloat(ClientRadiationState.speckleIntensity());
        // vec4 EnvgParams (x=envgMode 0..3, y=envgGain, zw=lwirRes)
        STAGING.putFloat((float) EnvgState.mode().shaderId());
        STAGING.putFloat(EnvgState.thermalGain());
        STAGING.putFloat((float) lwirW);
        STAGING.putFloat((float) lwirH);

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

        // Eyepiece lens PSF step in UV space (~0.55 tube-texels for authentic optical glass without smudging outlines)
        float lensStepX = gogglesThermal ? (0.55f / tubeW) : (Math.max(0.75f, height / 1100.0f) / width);
        float lensStepY = gogglesThermal ? (0.55f / tubeH) : (Math.max(0.75f, height / 1100.0f) / height);

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(mainColor, scratchTex, 0, 0, 0, 0, 0, width, height);
        encoder.writeToBuffer(localUniformBuffer.slice(), STAGING);
        // Ultra-tight 0.62-texel LWIR optical PSF smooth: rounds off 1px stair-steps with zero wide smear!
        writeBlurUbo(encoder, localLwirH, 0.62f / lwirW, 0.0f);
        writeBlurUbo(encoder, localLwirV, 0.0f, 0.62f / lwirH);
        writeBlurUbo(encoder, localTightH, 1.85f / qtrW, 0.0f);
        writeBlurUbo(encoder, localTightV, 0.0f, 1.85f / qtrH);
        writeBlurUbo(encoder, localWideH, 2.60f / eighthW, 0.0f);
        writeBlurUbo(encoder, localWideV, 0.0f, 2.60f / eighthH);
        writeBlurUbo(encoder, localLensUbo, lensStepX, lensStepY);

        var nearestClamp = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var linearClamp = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        // Pass 1: Extract calibrated LWIR thermal field + I2 optical bloom + fiery halation at ~676x380
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal Bloom Extract", extractView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(BLOOM_PIPELINE));
            pass.setUniform("InSampler", scratchView, linearClamp);
            pass.setUniform("DepthSampler", depthView, nearestClamp);
            pass.setUniform("NoHandDepthSampler", noHandDepthView != null ? noHandDepthView : depthView, nearestClamp);
            pass.setUniform("EntityMaskSampler", entityMaskView, nearestClamp);
            pass.setUniform("ThermalParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }

        // Pass 1b: Tight 0.85-pixel LWIR lens PSF smooth for crisp, organic, non-smeared ENVG-B outlines
        runBlurPass(encoder, "ModernWarfare LWIR Smooth H", lwirTmpView, extractView, localLwirH, linearClamp);
        runBlurPass(encoder, "ModernWarfare LWIR Smooth V", lwirSmoothView, lwirTmpView, localLwirV, linearClamp);

        // Pass 2a: Quarter-res tight inner optical bloom (I2 + fiery halation)
        runBlurPass(encoder, "ModernWarfare Thermal Tight H", tightTmpView, lwirSmoothView, localTightH, linearClamp);
        runBlurPass(encoder, "ModernWarfare Thermal Tight V", tightView, tightTmpView, localTightV, linearClamp);

        // Pass 2b: Eighth-res wide velvety optical bloom & daytime glare
        runBlurPass(encoder, "ModernWarfare Thermal Wide H", wideTmpView, tightView, localWideH, linearClamp);
        runBlurPass(encoder, "ModernWarfare Thermal Wide V", wideView, wideTmpView, localWideV, linearClamp);

        // Pass 3: Tube-resolution ENVG-B / FPV FLIR composite
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal FLIR", thermalOutView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", scratchView, linearClamp);
            pass.setUniform("DepthSampler", depthView, nearestClamp);
            pass.setUniform("NoHandDepthSampler", noHandDepthView != null ? noHandDepthView : depthView, nearestClamp);
            pass.setUniform("EntityMaskSampler", entityMaskView, nearestClamp);
            pass.setUniform("LwirSmoothSampler", lwirSmoothView, linearClamp);
            pass.setUniform("TightBloomSampler", tightView, linearClamp);
            pass.setUniform("WideBloomSampler", wideView, linearClamp);
            pass.setUniform("ThermalParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }

        // Pass 4: Fast 5-tap Germanium LWIR lens optical softness straight to mainView
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal Lens PSF", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(LENS_PIPELINE));
            pass.setUniform("InSampler", thermalOutView, linearClamp);
            pass.setUniform("ThermalBlurParams", localLensUbo.slice());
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
