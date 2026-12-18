package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.thermal.ThermalPalette;
import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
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
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;

/**
 * RenderPearl 26.3 depth-aware LWIR thermal imaging post-process pass.
 *
 * <p>Supports two physically distinct thermal feeds:
 * <ul>
 *   <li><b>Thermal Goggles ({@link ThermalPalette.Mode#IRONBOW_COLOR}):</b> full-color FLIR Ironbow
 *       goggles when wearing a {@link ThermalHelmetItem} flipped down over the eyes (not in FPV).</li>
 *   <li><b>FPV Drone FLIR ({@link ThermalPalette.Mode#MONO_WHITE_HOT}):</b> pure black-and-white
 *       analog White-Hot thermal downlink (with 240-line analog scan, RF grain, and datamosh) when
 *       piloting an FPV drone equipped with a Thermal Optics Module toggled ON.</li>
 * </ul>
 *
 * <p>Runs inside {@code GameRenderer.renderLevel} immediately before {@code render3dHud} so the
 * reversed-Z {@code DepthSampler} contains exact world + entity silhouettes in both Vanilla and
 * Iris Shaders.
 */
public final class ThermalPostEffect {

    // std140 UBO layout (must match thermal.fsh exactly):
    //   mat4 InvViewProj           =   64 bytes (4 vec4)
    //   vec4 ScreenTimeZ           =   16 bytes (x=w, y=h, z=timeSec, w=isZZeroToOne)
    //   vec4 ModeAndSignal         =   16 bytes (x=modeId, y=uavSignal, z=goggleVignette, w=emitterCount)
    //   vec4 CamPosAndPad          =   16 bytes (xyz=camPos, w=0)
    //   vec4 GridOriginAndSize     =   16 bytes (xyz=gridOrigin, w=GRID_X)
    //   vec4 SunAndSolar           =   16 bytes (xyz=sunDir, w=solarWashout)
    //   vec4 EnvTemps              =   16 bytes (x=ambientC, y=skyTempC, z=minDisplayC, w=maxDisplayC)
    //   vec4 EnvSolarHaze          =   16 bytes (x=solarHeatBoostC, y=haze, z=handTempC, w=irisHandMode)
    //   vec4 Emitters[144]         = 2304 bytes (48 emitters x 3 vec4)
    // Total                        = 2480 bytes
    private static final int UNIFORM_BYTES = 176 + ClientThermalWorld.MAX_EMITTERS * 3 * 16;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("NoHandDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("VoxelSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("EntityMaskSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ThermalParams", UniformType.UNIFORM_BUFFER)
            .build();

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_post"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(ModernWarfare.id("post/thermal"))
                    .withBindGroupLayout(LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(Optional.empty())
                    .build());

    @Nullable
    private static TextureTarget scratch;
    @Nullable
    private static GpuBuffer uniformBuffer;
    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final Matrix4f TMP_VIEW_PROJ = new Matrix4f();
    private static final Matrix4f TMP_INV_VIEW_PROJ = new Matrix4f();
    private static final float[] MAT_FLOATS = new float[16];

    private ThermalPostEffect() {
    }

    public static void register() {
        // Static initializer registers PIPELINE with RenderPipelines.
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

        // Refresh local 3D voxel thermal atlas + dynamic entities/motors/explosions + solar params
        ClientThermalWorld.updateFrame(mc, mc.level, camPos, partialTick);
        DynamicTexture voxelTex = ClientThermalWorld.voxelTexture();
        if (voxelTex == null) {
            return;
        }
        GpuTextureView voxelView = voxelTex.getTextureView();
        if (voxelView == null) {
            return;
        }

        TextureTarget localScratch = scratch;
        if (localScratch == null || localScratch.width != width || localScratch.height != height) {
            if (localScratch != null) {
                localScratch.destroyBuffers();
            }
            localScratch = new TextureTarget("ModernWarfare Thermal Scratch", width, height, GpuFormat.RGBA8_UNORM, null);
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
                    () -> "ModernWarfare Thermal Params",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    UNIFORM_BYTES);
            uniformBuffer = localUniformBuffer;
        }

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
        // mat4 InvViewProj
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
        // vec4 CamPosAndPad
        STAGING.putFloat((float) camPos.x);
        STAGING.putFloat((float) camPos.y);
        STAGING.putFloat((float) camPos.z);
        STAGING.putFloat(0.0f);
        // vec4 GridOriginAndSize
        STAGING.putFloat((float) ClientThermalWorld.gridOriginX());
        STAGING.putFloat((float) ClientThermalWorld.gridOriginY());
        STAGING.putFloat((float) ClientThermalWorld.gridOriginZ());
        STAGING.putFloat((float) ClientThermalWorld.GRID_X);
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

        // vec4 Emitters[144] (48 x 3 vec4)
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

        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Thermal FLIR", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", scratchView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("DepthSampler", depthView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("NoHandDepthSampler", noHandDepthView != null ? noHandDepthView : depthView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("VoxelSampler", voxelView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("EntityMaskSampler", entityMaskView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("ThermalParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    /**
     * Realistic surface temperature (Celsius) for the player's own first-person arm / held item
     * when visible in the near hand depth zone (e.g. under Iris Shaders). Bare hands read warm skin
     * temperature (~34.5 C); torches/lava buckets read blazing hot; tools/gear read hand-warmed.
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
        // Held tools/blocks/weapons are slightly warmed by the player's hand (~ambient + 6 C, min 21 C)
        return Math.max(21.0f, ambientC + 6.0f);
    }
}
