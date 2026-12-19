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
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;

/**
 * RenderPearl 26.3 multi-pass LWIR thermal imaging post-process pipeline:
 * <ol>
 *   <li><b>Sensor pass ({@code post/thermal}):</b> renders linear display signal + hot bloom energy
 *       into a realistic LWIR sensor buffer (~480p max height) using 4-tap rotated-grid supersampling
 *       to eliminate distant grass/fire moire, backed by the pixel-exact 3D entity mask and Iris
 *       {@code depthtex2} hand isolation.</li>
 *   <li><b>Optical PSF &amp; bloom passes ({@code post/thermal_blur}):</b> separable bilinear-optimized
 *       9-tap Gaussian blurs produce both a soft microbolometer PSF (dissolving harsh flame PNG cutouts)
 *       and a wide IR lens halation glow around fire, lava, explosions, rocket plumes, and the sun.</li>
 *   <li><b>Display compose pass ({@code post/thermal_compose}):</b> bilinearly upscales the soft sensor
 *       feed onto {@code mainTarget} with physical bloom, Ironbow colorization (or monochrome 240-line
 *       analog FPV White-Hot), daytime solar washout, subtle NETD noise, and corner vignette.</li>
 * </ol>
 */
public final class ThermalPostEffect {

    // std140 UBO sizes (must match shaders/post/thermal*.fsh exactly)
    private static final int UNIFORM_BYTES = 176 + ClientThermalWorld.MAX_EMITTERS * 3 * 16; // 2480 bytes
    private static final int BLUR_UNIFORM_BYTES = 16;
    private static final int COMPOSE_UNIFORM_BYTES = 112;

    private static final int MAX_GOGGLE_SENSOR_H = 1200;
    private static final int MAX_FPV_SENSOR_H = 240;

    private static final BindGroupLayout SCENE_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("NoHandDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("VoxelSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("HeatFieldSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SurfaceSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EntityMaskSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalParams", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout BLUR_LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalBlurParams", UniformType.UNIFORM_BUFFER)
            .build();

    private static final BindGroupLayout COMPOSE_LAYOUT = BindGroupLayout.builder()
            .withUniform("SensorSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("TightSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("WideSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalComposeParams", UniformType.UNIFORM_BUFFER)
            .build();

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_post"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal"))
                    .withBindGroupLayout(SCENE_LAYOUT)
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

    public static final RenderPipeline COMPOSE_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_compose"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal_compose"))
                    .withBindGroupLayout(COMPOSE_LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    @Nullable
    private static TextureTarget sensorTarget;
    @Nullable
    private static TextureTarget tightTmpTarget;
    @Nullable
    private static TextureTarget tightTarget;
    @Nullable
    private static TextureTarget wideTmpTarget;
    @Nullable
    private static TextureTarget wideTarget;

    @Nullable
    private static GpuBuffer uniformBuffer;
    @Nullable
    private static GpuBuffer blurUboTightH;
    @Nullable
    private static GpuBuffer blurUboTightV;
    @Nullable
    private static GpuBuffer blurUboWideH;
    @Nullable
    private static GpuBuffer blurUboWideV;
    @Nullable
    private static GpuBuffer composeUniformBuffer;

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final ByteBuffer BLUR_STAGING = ByteBuffer.allocateDirect(BLUR_UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final ByteBuffer COMPOSE_STAGING = ByteBuffer.allocateDirect(COMPOSE_UNIFORM_BYTES).order(ByteOrder.nativeOrder());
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

        GpuTextureView mainView = mainTarget.getColorTextureView();
        GpuTextureView depthView = mainTarget.getDepthTextureView();
        if (mainView == null || depthView == null) {
            return;
        }

        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }

        // Refresh local 3D voxel thermal atlas + smooth heat field + wide surface map + dynamic emitters
        ClientThermalWorld.updateFrame(mc, mc.level, camPos, partialTick);
        DynamicTexture voxelTex = ClientThermalWorld.voxelTexture();
        DynamicTexture heatTex = ClientThermalWorld.heatFieldTexture();
        DynamicTexture surfTex = ClientThermalWorld.surfaceTexture();
        if (voxelTex == null || heatTex == null || surfTex == null) {
            return;
        }
        GpuTextureView voxelView = voxelTex.getTextureView();
        GpuTextureView heatView = heatTex.getTextureView();
        GpuTextureView surfView = surfTex.getTextureView();
        if (voxelView == null || heatView == null || surfView == null) {
            return;
        }

        // Match native DepthSampler 1:1 (or exact integer /2 on Retina/4K >1200p) for goggles so
        // outlines never crawl or stair-step from nearest-neighbor depth subsampling!
        int sensorW;
        int sensorH;
        if (fpvThermal) {
            sensorH = Math.min(MAX_FPV_SENSOR_H, Math.max(120, height / 3));
            sensorW = Math.max(1, Math.round(sensorH * ((float) width / (float) height)));
        } else if (height > MAX_GOGGLE_SENSOR_H) {
            sensorW = Math.max(1, width / 2);
            sensorH = Math.max(1, height / 2);
        } else {
            sensorW = width;
            sensorH = height;
        }
        int tightW = Math.max(1, sensorW / 2);
        int tightH = Math.max(1, sensorH / 2);
        int wideW = Math.max(1, tightW / 2);
        int wideH = Math.max(1, tightH / 2);

        TextureTarget localSensor = ensureTarget(sensorTarget, "ModernWarfare Thermal Sensor", sensorW, sensorH);
        sensorTarget = localSensor;
        TextureTarget localTightTmp = ensureTarget(tightTmpTarget, "ModernWarfare Thermal Blur Tmp", tightW, tightH);
        tightTmpTarget = localTightTmp;
        TextureTarget localTight = ensureTarget(tightTarget, "ModernWarfare Thermal Tight Bloom", tightW, tightH);
        tightTarget = localTight;
        TextureTarget localWideTmp = ensureTarget(wideTmpTarget, "ModernWarfare Thermal Wide Tmp", wideW, wideH);
        wideTmpTarget = localWideTmp;
        TextureTarget localWide = ensureTarget(wideTarget, "ModernWarfare Thermal Wide Bloom", wideW, wideH);
        wideTarget = localWide;

        GpuTextureView sensorView = localSensor.getColorTextureView();
        GpuTextureView tightTmpView = localTightTmp.getColorTextureView();
        GpuTextureView tightView = localTight.getColorTextureView();
        GpuTextureView wideTmpView = localWideTmp.getColorTextureView();
        GpuTextureView wideView = localWide.getColorTextureView();
        if (sensorView == null || tightTmpView == null || tightView == null || wideTmpView == null || wideView == null) {
            return;
        }

        GpuBuffer localUniformBuffer = ensureUbo(uniformBuffer, "ModernWarfare Thermal Params", UNIFORM_BYTES);
        uniformBuffer = localUniformBuffer;
        GpuBuffer localTightH = ensureUbo(blurUboTightH, "ModernWarfare Thermal Blur Tight H", BLUR_UNIFORM_BYTES);
        blurUboTightH = localTightH;
        GpuBuffer localTightV = ensureUbo(blurUboTightV, "ModernWarfare Thermal Blur Tight V", BLUR_UNIFORM_BYTES);
        blurUboTightV = localTightV;
        GpuBuffer localWideH = ensureUbo(blurUboWideH, "ModernWarfare Thermal Blur Wide H", BLUR_UNIFORM_BYTES);
        blurUboWideH = localWideH;
        GpuBuffer localWideV = ensureUbo(blurUboWideV, "ModernWarfare Thermal Blur Wide V", BLUR_UNIFORM_BYTES);
        blurUboWideV = localWideV;
        GpuBuffer localComposeUbo = ensureUbo(composeUniformBuffer, "ModernWarfare Thermal Compose", COMPOSE_UNIFORM_BYTES);
        composeUniformBuffer = localComposeUbo;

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
        // vec4 ScreenTimeZ (sensor resolution for exact 4-tap anti-moire footprint)
        STAGING.putFloat((float) sensorW);
        STAGING.putFloat((float) sensorH);
        STAGING.putFloat(timeSec);
        STAGING.putFloat(zZeroToOne ? 1.0f : 0.0f);
        // vec4 ModeAndSignal
        STAGING.putFloat(modeId);
        STAGING.putFloat(uavSignal);
        STAGING.putFloat(goggleVig);
        STAGING.putFloat((float) count);
        // vec4 CamPosAndPad (w = surfaceOriginX)
        STAGING.putFloat((float) camPos.x);
        STAGING.putFloat((float) camPos.y);
        STAGING.putFloat((float) camPos.z);
        STAGING.putFloat((float) ClientThermalWorld.surfaceOriginX());
        // vec4 GridOriginAndSize (w = surfaceOriginZ)
        STAGING.putFloat((float) ClientThermalWorld.gridOriginX());
        STAGING.putFloat((float) ClientThermalWorld.gridOriginY());
        STAGING.putFloat((float) ClientThermalWorld.gridOriginZ());
        STAGING.putFloat((float) ClientThermalWorld.surfaceOriginZ());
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
        // vec4 EnvSolarHaze
        STAGING.putFloat(frame.solarHeatBoostC());
        STAGING.putFloat(frame.atmosphericHaze());
        STAGING.putFloat(firstPersonHandTempC(mc, frame.ambientTempC()));
        STAGING.putFloat(irisHandMode);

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

        COMPOSE_STAGING.clear();
        for (int i = 0; i < 16; i++) {
            COMPOSE_STAGING.putFloat(MAT_FLOATS[i]);
        }
        COMPOSE_STAGING.putFloat((float) width);
        COMPOSE_STAGING.putFloat((float) height);
        COMPOSE_STAGING.putFloat(timeSec);
        COMPOSE_STAGING.putFloat(modeId);
        COMPOSE_STAGING.putFloat(uavSignal);
        COMPOSE_STAGING.putFloat(goggleVig);
        COMPOSE_STAGING.putFloat(frame.solarWashout());
        COMPOSE_STAGING.putFloat(ClientRadiationState.speckleIntensity());
        COMPOSE_STAGING.putFloat(ClientThermalWorld.sunDirX());
        COMPOSE_STAGING.putFloat(ClientThermalWorld.sunDirY());
        COMPOSE_STAGING.putFloat(ClientThermalWorld.sunDirZ());
        COMPOSE_STAGING.putFloat(0.0f);
        COMPOSE_STAGING.flip();

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToBuffer(localUniformBuffer.slice(), STAGING);
        writeBlurUbo(encoder, localTightH, 1.35f / tightW, 0.0f);
        writeBlurUbo(encoder, localTightV, 0.0f, 1.35f / tightH);
        writeBlurUbo(encoder, localWideH, 2.20f / wideW, 0.0f);
        writeBlurUbo(encoder, localWideV, 0.0f, 2.20f / wideH);
        encoder.writeToBuffer(localComposeUbo.slice(), COMPOSE_STAGING);

        var nearestClamp = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var linearClamp = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        // Pass 1: Sensor-resolution thermal signal + bloom energy (reads mainView directly; no full-res copy needed)
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal Sensor", sensorView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", mainView, linearClamp);
            pass.setUniform("DepthSampler", depthView, nearestClamp);
            pass.setUniform("NoHandDepthSampler", noHandDepthView != null ? noHandDepthView : depthView, nearestClamp);
            pass.setUniform("VoxelSampler", voxelView, nearestClamp);
            pass.setUniform("HeatFieldSampler", heatView, linearClamp);
            pass.setUniform("SurfaceSampler", surfView, nearestClamp);
            pass.setUniform("EntityMaskSampler", entityMaskView, nearestClamp);
            pass.setUniform("ThermalParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }

        // Pass 2a: Tight separable Gaussian (LWIR optical PSF + soft glowing flame core)
        runBlurPass(encoder, "ModernWarfare Thermal Blur Tight H", tightTmpView, sensorView, localTightH, linearClamp);
        runBlurPass(encoder, "ModernWarfare Thermal Blur Tight V", tightView, tightTmpView, localTightV, linearClamp);

        // Pass 2b: Wide separable Gaussian (downsampled IR lens halation around fire/lava/blasts/sun)
        runBlurPass(encoder, "ModernWarfare Thermal Blur Wide H", wideTmpView, tightView, localWideH, linearClamp);
        runBlurPass(encoder, "ModernWarfare Thermal Blur Wide V", wideView, wideTmpView, localWideV, linearClamp);

        // Pass 3: Bilinear upscale + Ironbow / Mono FPV analog composite straight to mainView
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal Compose", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(COMPOSE_PIPELINE));
            pass.setUniform("SensorSampler", sensorView, linearClamp);
            pass.setUniform("TightSampler", tightView, linearClamp);
            pass.setUniform("WideSampler", wideView, linearClamp);
            pass.setUniform("ThermalComposeParams", localComposeUbo.slice());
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

    /**
     * Realistic surface temperature (Celsius) for the player's own first-person arm / held item
     * when visible in Iris's compressed hand depth zone. Bare hands read warm skin temperature
     * (~34.5 C); torches/lava buckets read blazing hot; tools/gear read hand-warmed.
     */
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
