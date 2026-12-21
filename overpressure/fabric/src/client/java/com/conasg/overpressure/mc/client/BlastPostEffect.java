package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.visual.FireballCloudModel;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.network.GasVolumePayload;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Minecraft 26.3 RenderPearl depth-aware volumetric &amp; sensory post-process pass:
 * <ul>
 *   <li>Uses exact frame {@code levelProj * viewRot} captured from {@code GameRenderer.renderLevel}.</li>
 *   <li>Renders terrain-hugging downhill mushroom/dust/napalm plumes via {@code TerrainSampler} (64×64 RGBA8).</li>
 *   <li>Renders door-exact 3D voxel toxic gas &amp; tactical smoke plumes via {@code GasVolumeSampler} (288×24 RGBA8).</li>
 *   <li>Renders ionizing radiation film speckles, flash blindness, shockwave distortion, and concussion blur.</li>
 * </ul>
 */
public final class BlastPostEffect {

    private static final int MAX_VOLUMETRIC_BLASTS = 4;
    private static final int MAX_GAS_VOLUMES = 2;
    // World-locked 48x24x48 local 3D voxel occlusion & open-sky atlas (8x3 Y-slice tiles = 384x144)
    private static final int VOX_X = 48;
    private static final int VOX_Y = 24;
    private static final int VOX_Z = 48;
    private static final int VOX_ATLAS_W = VOX_X * 8; // 384
    private static final int VOX_ATLAS_H = VOX_Z * 3; // 144

    // std140 layout:
    //   mat4 InvViewProj           =  64 bytes (4 vec4)
    //   vec4 ScreenAndTime         =  16 bytes
    //   vec4 FlashAndBlur          =  16 bytes
    //   vec4 ShockwaveAndCounts    =  16 bytes
    //   vec4 SunAndRad             =  16 bytes (xyz = sunDir, w = radSpeckleIntensity)
    //   vec4 TerrainSpans          =  16 bytes
    //   vec4 TerrainDrops          =  16 bytes
    //   vec4 VoxelOrigin           =  16 bytes (xyz = gridMinWorld - camPos, w = active)
    //   vec4 Blasts[28]            = 448 bytes (4 blasts x 7 vec4)
    //   vec4 GasVolumes[6]         =  96 bytes (2 gas volumes x 3 vec4)
    // Total                        = 720 bytes
    private static final int UNIFORM_BYTES = 720;
    private static final int VEC4_PER_BLAST = 7;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("TerrainSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("GasVolumeSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("NoiseSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("VoxelOccSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("BlastParams", UniformType.UNIFORM_BUFFER)
            .build();

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(Overpressure.id("pipeline/blast_post"))
                    .withVertexShader("core/screenquad")
                    .withFragmentShader(Overpressure.id("post/blast"))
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
    @Nullable
    private static DynamicTexture terrainHeightTex;
    @Nullable
    private static DynamicTexture gasVolumeTex;
    @Nullable
    private static DynamicTexture noiseVolumeTex;
    @Nullable
    private static DynamicTexture voxelOccTex;

    private static final int[] LAST_TERRAIN_IDS = {-1, -1, -1, -1};
    private static final long[] LAST_GAS_REVS = {-1L, -1L};
    private static int lastVoxMinX = Integer.MIN_VALUE;
    private static int lastVoxMinY = Integer.MIN_VALUE;
    private static int lastVoxMinZ = Integer.MIN_VALUE;
    private static long lastVoxSyncMs = 0L;

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final Matrix4f TMP_VIEW_PROJ = new Matrix4f();
    private static final Matrix4f TMP_INV_VIEW_PROJ = new Matrix4f();
    private static final float[] MAT_FLOATS = new float[16];

    private static BooleanSupplier thermalActiveSupplier = () -> false;
    private static boolean wroteThermalAlphaThisFrame = false;

    private BlastPostEffect() {}

    public static void register() {
        // Static initializer registers PIPELINE with RenderPipelines.
    }

    /** Optional hook for downstream thermal vision mods to receive exact volumetric blast heat in alpha. */
    public static void setThermalActiveSupplier(BooleanSupplier supplier) {
        thermalActiveSupplier = supplier != null ? supplier : () -> false;
    }

    /** True if this frame's {@code BlastPostEffect} pass encoded volumetric cloud &amp; flash heat in {@code mainTarget.a}. */
    public static boolean didWriteThermalAlphaThisFrame() {
        return wroteThermalAlphaThisFrame;
    }

    public static void apply(
            RenderTarget mainTarget,
            Matrix4f levelProj,
            Matrix4f viewRot,
            Vec3 camPos,
            float partialTick) {

        wroteThermalAlphaThisFrame = false;
        List<ClientBlastInstance> activeBlasts = ClientBlastManager.active();
        boolean hasTrauma = ClientTraumaState.hasActivePostEffect();
        boolean hasRad = ClientRadiationState.hasActiveEffect();
        boolean hasGas = !ClientGasVolumeManager.isEmpty();
        if (!hasTrauma && !hasRad && !hasGas && activeBlasts.isEmpty()) {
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

        TextureTarget localScratch = scratch;
        if (localScratch == null || localScratch.width != width || localScratch.height != height) {
            if (localScratch != null) {
                localScratch.destroyBuffers();
            }
            localScratch = new TextureTarget("Overpressure Blast Scratch", width, height, GpuFormat.RGBA8_UNORM, null);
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
                    () -> "Overpressure Blast Params",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    UNIFORM_BYTES);
            uniformBuffer = localUniformBuffer;
        }
        ensureAuxTextures();

        // Collect up to 4 visible blasts (far-to-near)
        List<ClientBlastInstance> visible = new ArrayList<>(Math.min(MAX_VOLUMETRIC_BLASTS, activeBlasts.size()));
        for (ClientBlastInstance b : activeBlasts) {
            if (b.volumetricStyle() < 0) {
                continue;
            }
            double maxR = b.radii.visualRange();
            double dx = b.spec.origin().x() - camPos.x;
            double dy = b.spec.origin().y() - camPos.y;
            double dz = b.spec.origin().z() - camPos.z;
            if (dx * dx + dy * dy + dz * dz <= maxR * maxR) {
                visible.add(b);
            }
        }
        List<ClientGasVolumeManager.ClientGasVolume> gasVolumes =
                ClientGasVolumeManager.nearestVisible(camPos, MAX_GAS_VOLUMES);

        if (!hasTrauma && !hasRad && visible.isEmpty() && gasVolumes.isEmpty()) {
            return;
        }
        if (visible.size() > MAX_VOLUMETRIC_BLASTS) {
            visible.sort(Comparator.comparingDouble(b -> distSq(b, camPos)));
            visible = new ArrayList<>(visible.subList(0, MAX_VOLUMETRIC_BLASTS));
        }
        visible.sort(Comparator.comparingDouble((ClientBlastInstance b) -> -distSq(b, camPos)));

        Minecraft mc = Minecraft.getInstance();
        DynamicTexture localTerrainTex = terrainHeightTex;
        DynamicTexture localGasTex = gasVolumeTex;
        DynamicTexture localNoiseTex = noiseVolumeTex;
        DynamicTexture localVoxelTex = voxelOccTex;
        if (localTerrainTex == null || localGasTex == null || localNoiseTex == null || localVoxelTex == null) {
            return;
        }
        syncTerrainHeightTexture(localTerrainTex, visible);
        syncGasVolumeTexture(localGasTex, gasVolumes);
        boolean hasVoxelGrid = mc.level != null && !visible.isEmpty();
        if (hasVoxelGrid) {
            syncVoxelOcclusionTexture(localVoxelTex, mc.level, camPos);
        }
        GpuTextureView terrainView = localTerrainTex.getTextureView();
        GpuTextureView gasView = localGasTex.getTextureView();
        GpuTextureView noiseView = localNoiseTex.getTextureView();
        GpuTextureView voxelView = localVoxelTex.getTextureView();
        if (terrainView == null || gasView == null || noiseView == null || voxelView == null) {
            return;
        }

        TMP_VIEW_PROJ.set(levelProj).mul(viewRot);
        TMP_INV_VIEW_PROJ.set(TMP_VIEW_PROJ).invert();
        TMP_INV_VIEW_PROJ.get(MAT_FLOATS);

        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        float timeSec = (float) ((System.nanoTime() / 1_000_000L) % 1_000_000L) / 1000.0f;

        float dayLight = 1.0f;
        float sunX = 0.45f, sunY = 0.80f, sunZ = 0.38f;
        if (mc.level != null) {
            float skyDark = mc.level.getSkyDarken();
            float rain = mc.level.getRainLevel(partialTick);
            dayLight = Math.max(0.24f, Math.min(1.0f, 1.0f - skyDark * 0.072f - rain * 0.22f));
            float sunDeg = mc.level.environmentAttributes().getDimensionValue(EnvironmentAttributes.SUN_ANGLE);
            double sunRad = Math.toRadians(sunDeg);
            float rawX = (float) -Math.sin(sunRad);
            float rawY = (float) Math.cos(sunRad);
            // Subtle southern inclination matches shaderpacks & keeps noon shadows dimensional
            float rawZ = 0.14f;
            if (rawY < 0.0f) {
                // At night, track the moon across the sky for volumetric cloud rim-lighting
                rawX = -rawX;
                rawY = Math.max(0.12f, -rawY);
            } else {
                rawY = Math.max(0.08f, rawY);
            }
            float len = (float) Math.sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ);
            if (len > 1e-4f) {
                sunX = rawX / len;
                sunY = rawY / len;
                sunZ = rawZ / len;
            }
        }

        STAGING.clear();
        // 1. InvViewProj (mat4)
        for (int i = 0; i < 16; i++) {
            STAGING.putFloat(MAT_FLOATS[i]);
        }
        // 2. ScreenAndTime
        STAGING.putFloat((float) width);
        STAGING.putFloat((float) height);
        STAGING.putFloat(timeSec);
        STAGING.putFloat(zZeroToOne ? 1.0f : 0.0f);
        // 3. FlashAndBlur
        STAGING.putFloat(ClientTraumaState.skyFlash());
        STAGING.putFloat(ClientTraumaState.retinalWhiteout());
        STAGING.putFloat(ClientTraumaState.concussionBlur());
        STAGING.putFloat(ClientTraumaState.empFlashTint());
        boolean thermalMode = thermalActiveSupplier.getAsBoolean();
        // 4. ShockwaveAndCounts (w packs +2.0 flag when downstream thermal pass wants exact cloud heat in alpha)
        STAGING.putFloat(ClientTraumaState.shockwaveRippleStrength());
        STAGING.putFloat(ClientTraumaState.shockwaveRippleProgress());
        STAGING.putFloat((float) visible.size());
        STAGING.putFloat(thermalMode ? (dayLight + 2.0f) : dayLight);
        wroteThermalAlphaThisFrame = thermalMode;
        // 5. SunAndRad (xyz = sunDir, w = ionizing radiation speckle intensity [0..1])
        STAGING.putFloat(sunX);
        STAGING.putFloat(sunY);
        STAGING.putFloat(sunZ);
        STAGING.putFloat(ClientRadiationState.speckleIntensity());
        // 6. TerrainSpans
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            STAGING.putFloat(i < visible.size() ? visible.get(i).terrainHalfSpan : 32.0f);
        }
        // 7. TerrainDrops
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            STAGING.putFloat(i < visible.size() ? visible.get(i).minTerrainDrop : 0.0f);
        }
        // 7b. VoxelOrigin (xyz = gridMinWorld - camPos, w = voxelActive)
        STAGING.putFloat(hasVoxelGrid ? (float) (lastVoxMinX - camPos.x) : 0.0f);
        STAGING.putFloat(hasVoxelGrid ? (float) (lastVoxMinY - camPos.y) : 0.0f);
        STAGING.putFloat(hasVoxelGrid ? (float) (lastVoxMinZ - camPos.z) : 0.0f);
        STAGING.putFloat(hasVoxelGrid ? 1.0f : 0.0f);
        BlockPos camBlock = BlockPos.containing(camPos.x, camPos.y, camPos.z);
        float camSkyExp = mc.level != null
                ? BlastWorldRenderer.measureSkyExposure(mc.level, camPos, camBlock)
                : 1.0f;
        int baseVis4 = Math.min(15, Math.max(0, Math.round(camSkyExp * 15.0f)));

        // 8. Blasts[28]
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            if (i < visible.size()) {
                ClientBlastInstance b = visible.get(i);
                float rx = (float) (b.spec.origin().x() - camPos.x);
                float ry = (float) (b.volumetricOriginY() - camPos.y);
                float rz = (float) (b.spec.origin().z() - camPos.z);
                FireballCloudModel.State vs = b.visualState(partialTick);
                // Genuine sky exposure (walks uphill to distinguish an open tunnel shaft from a closed
                // trapdoor), plus direct visual LOS to the fireball or tall mushroom cap (e.g. windows).
                int vis4 = baseVis4;
                if (vis4 < 15 && mc.level != null && !b.highAltEmp) {
                    double bx = b.spec.origin().x();
                    double bz = b.spec.origin().z();
                    double baseY = b.volumetricOriginY();
                    Vec3 fbTarget = new Vec3(bx, baseY + Math.max(1.5, vs.fireballCenterY()), bz);
                    if (camPos.distanceToSqr(fbTarget) < 420.0 * 420.0) {
                        var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(
                                camPos, fbTarget,
                                net.minecraft.world.level.ClipContext.Block.VISUAL,
                                net.minecraft.world.level.ClipContext.Fluid.NONE,
                                net.minecraft.world.phys.shapes.CollisionContext.empty()));
                        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                                || hit.getLocation().distanceToSqr(fbTarget) < 9.0) {
                            vis4 = 15;
                        } else if (vis4 == 0 && b.interpTorusCenterY(partialTick) > 6.0f) {
                            Vec3 capTarget = new Vec3(bx, baseY + b.interpTorusCenterY(partialTick), bz);
                            var capHit = mc.level.clip(new net.minecraft.world.level.ClipContext(
                                    camPos, capTarget,
                                    net.minecraft.world.level.ClipContext.Block.VISUAL,
                                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
                            if (capHit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                                    || capHit.getLocation().distanceToSqr(capTarget) < 16.0) {
                                vis4 = 15;
                            }
                        }
                    }
                }
                int packedStyle = b.volumetricStyle()
                        + (b.maritimeSteam ? 16 : 0)
                        + (b.hasSurfaceContact() ? 32 : 0)
                        + (b.isNuclear ? 64 : 0)
                        + ((vis4 & 15) << 7);

                STAGING.putFloat(rx);
                STAGING.putFloat(ry);
                STAGING.putFloat(rz);
                STAGING.putFloat((float) packedStyle);

                STAGING.putFloat(b.interpTorusCenterY(partialTick));
                STAGING.putFloat(b.interpTorusMajorR(partialTick));
                STAGING.putFloat(b.interpTorusMinorR(partialTick));
                STAGING.putFloat((float) b.currentFireballRadius(partialTick));

                STAGING.putFloat(b.dustR);
                STAGING.putFloat(b.dustG);
                STAGING.putFloat(b.dustB);
                STAGING.putFloat(b.interpCoreHeat(partialTick));

                STAGING.putFloat((b.ageTicks + partialTick) / 20.0f);
                STAGING.putFloat(Math.min(1.0f, (b.ageTicks + partialTick) / b.maxAgeTicks));
                STAGING.putFloat(b.interpShockwaveRadius(partialTick));
                STAGING.putFloat((float) b.shockwaveMaxRadius);

                STAGING.putFloat((float) b.plumeScale);
                STAGING.putFloat(b.globalFade(partialTick));
                STAGING.putFloat(b.fireballStrength(partialTick));
                STAGING.putFloat(b.skyGlowStrength(partialTick));

                // b5: fireball centre Y, blackbody temperature (K), soot veil, nuclear NO2 tint
                STAGING.putFloat((float) vs.fireballCenterY());
                STAGING.putFloat((float) vs.fireballTemperatureK());
                STAGING.putFloat((float) vs.soot());
                STAGING.putFloat((float) vs.no2Tint());

                // b6: cumulative toroidal roll angle, cap flatten, per-blast noise phase, fireball turbulence
                STAGING.putFloat((float) vs.rollAngleRad());
                STAGING.putFloat((float) vs.capFlatten());
                STAGING.putFloat(b.noisePhase);
                STAGING.putFloat((float) vs.fireballTurbulence());
            } else {
                for (int k = 0; k < VEC4_PER_BLAST * 4; k++) {
                    STAGING.putFloat(0.0f);
                }
            }
        }
        // 9. GasVolumes[6] (2 active indoor door-seeping 3D voxel gas/smoke volumes x 3 vec4)
        for (int i = 0; i < MAX_GAS_VOLUMES; i++) {
            if (i < gasVolumes.size()) {
                ClientGasVolumeManager.ClientGasVolume gv = gasVolumes.get(i);
                // g0: relMin.xyz, fade
                STAGING.putFloat((float) (gv.minX - camPos.x));
                STAGING.putFloat((float) (gv.minY - camPos.y));
                STAGING.putFloat((float) (gv.minZ - camPos.z));
                STAGING.putFloat(gv.fade);
                // g1: worldSize.xyz, active (1.0)
                STAGING.putFloat((float) gv.sizeX);
                STAGING.putFloat((float) gv.sizeY);
                STAGING.putFloat((float) gv.sizeZ);
                STAGING.putFloat(1.0f);
                // g2: colorR, colorG, colorB, slotIndex
                STAGING.putFloat(gv.colorR);
                STAGING.putFloat(gv.colorG);
                STAGING.putFloat(gv.colorB);
                STAGING.putFloat((float) i);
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

        try (RenderPass pass = encoder.createRenderPass(() -> "Overpressure Blast PostFX", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", scratchView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("DepthSampler", depthView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("TerrainSampler", terrainView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("GasVolumeSampler", gasView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("NoiseSampler", noiseView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("VoxelOccSampler", voxelView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("BlastParams", localUniformBuffer.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void ensureAuxTextures() {
        if (terrainHeightTex == null) {
            int n = ClientBlastInstance.TERRAIN_GRID_SIZE;
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, n, n, false);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    img.setPixel(x, y, 0x80808080);
                }
            }
            DynamicTexture tex = new DynamicTexture(() -> "overpressure_terrain_heights", img);
            tex.upload();
            terrainHeightTex = tex;
            Arrays.fill(LAST_TERRAIN_IDS, -1);
        }
        if (gasVolumeTex == null) {
            int atlasW = GasVolumePayload.VOL_X * GasVolumePayload.VOL_Y; // 24 * 12 = 288
            int atlasH = GasVolumePayload.VOL_Z;                          // 24
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, atlasW, atlasH, false);
            DynamicTexture tex = new DynamicTexture(() -> "overpressure_gas_volumes", img);
            tex.upload();
            gasVolumeTex = tex;
            Arrays.fill(LAST_GAS_REVS, -1L);
        }
        if (noiseVolumeTex == null) {
            DynamicTexture tex = new DynamicTexture(() -> "overpressure_cloud_noise", BlastTextures.buildNoiseAtlas());
            tex.upload();
            noiseVolumeTex = tex;
        }
        if (voxelOccTex == null) {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, VOX_ATLAS_W, VOX_ATLAS_H, false);
            for (int y = 0; y < VOX_ATLAS_H; y++) {
                for (int x = 0; x < VOX_ATLAS_W; x++) {
                    img.setPixel(x, y, 0xFF00FF00); // R=0 (air), G=255 (open sky)
                }
            }
            DynamicTexture tex = new DynamicTexture(() -> "overpressure_voxel_occ", img);
            tex.upload();
            voxelOccTex = tex;
            lastVoxMinX = Integer.MIN_VALUE;
            lastVoxMinY = Integer.MIN_VALUE;
            lastVoxMinZ = Integer.MIN_VALUE;
            lastVoxSyncMs = 0L;
        }
    }

    private static boolean isVoxelOccluder(BlockState st) {
        if (st.isAir()) {
            return false;
        }
        if (st.getBlock() instanceof TrapDoorBlock) {
            return !st.getValue(TrapDoorBlock.OPEN);
        }
        if (st.getBlock() instanceof DoorBlock) {
            return !st.getValue(DoorBlock.OPEN);
        }
        return st.isSolidRender();
    }

    private static void syncVoxelOcclusionTexture(DynamicTexture tex, ClientLevel level, Vec3 camPos) {
        // Snap grid origin to 4-block world coordinates so the voxel volume stays rock-steady inside rooms/tunnels
        int minX = (((int) Math.floor(camPos.x)) & ~3) - (VOX_X / 2);
        int minY = (((int) Math.floor(camPos.y)) & ~3) - (VOX_Y / 2);
        int minZ = (((int) Math.floor(camPos.z)) & ~3) - (VOX_Z / 2);
        long now = System.currentTimeMillis();
        if (minX == lastVoxMinX && minY == lastVoxMinY && minZ == lastVoxMinZ && (now - lastVoxSyncMs) < 350L) {
            return;
        }
        NativeImage img = tex.getPixels();
        if (img == null) {
            return;
        }
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        int topCheckY = minY + VOX_Y; // MOTION_BLOCKING returns highestSolidY + 1

        int lastCX = Integer.MIN_VALUE;
        int lastCZ = Integer.MIN_VALUE;
        LevelChunk cachedChunk = null;

        for (int lz = 0; lz < VOX_Z; lz++) {
            int wz = minZ + lz;
            int cz = wz >> 4;
            for (int lx = 0; lx < VOX_X; lx++) {
                int wx = minX + lx;
                int cx = wx >> 4;
                if (cx != lastCX || cz != lastCZ) {
                    lastCX = cx;
                    lastCZ = cz;
                    cachedChunk = level.getChunkSource().getChunkNow(cx, cz);
                }
                int surfY = cachedChunk != null
                        ? cachedChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, wx & 15, wz & 15)
                        : Integer.MIN_VALUE;
                boolean skyOpen = (surfY <= topCheckY);

                for (int ly = VOX_Y - 1; ly >= 0; ly--) {
                    int wy = minY + ly;
                    BlockState st = cachedChunk != null ? cachedChunk.getBlockState(mpos.set(wx, wy, wz)) : air;
                    boolean solid = isVoxelOccluder(st);
                    if (solid) {
                        skyOpen = false;
                    }
                    int r = solid ? 255 : 0;
                    int g = skyOpen ? 255 : 0;
                    int px = (ly & 7) * VOX_X + lx;
                    int py = (ly >> 3) * VOX_Z + lz;
                    img.setPixel(px, py, (0xFF << 24) | (r << 16) | (g << 8));
                }
            }
        }
        tex.upload();
        lastVoxMinX = minX;
        lastVoxMinY = minY;
        lastVoxMinZ = minZ;
        lastVoxSyncMs = now;
    }

    private static void syncTerrainHeightTexture(DynamicTexture tex, List<ClientBlastInstance> visible) {
        boolean dirty = false;
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            int id = i < visible.size() ? visible.get(i).blastId : -1;
            if (LAST_TERRAIN_IDS[i] != id) {
                dirty = true;
            }
        }
        if (!dirty) {
            return;
        }
        int n = ClientBlastInstance.TERRAIN_GRID_SIZE;
        NativeImage img = tex.getPixels();
        if (img == null) {
            return;
        }
        byte[] g0 = visible.size() > 0 ? visible.get(0).terrainHeightBytes : null;
        byte[] g1 = visible.size() > 1 ? visible.get(1).terrainHeightBytes : null;
        byte[] g2 = visible.size() > 2 ? visible.get(2).terrainHeightBytes : null;
        byte[] g3 = visible.size() > 3 ? visible.get(3).terrainHeightBytes : null;

        for (int z = 0; z < n; z++) {
            int row = z * n;
            for (int x = 0; x < n; x++) {
                int idx = row + x;
                int r = g0 != null ? (g0[idx] & 0xFF) : 128;
                int g = g1 != null ? (g1[idx] & 0xFF) : 128;
                int b = g2 != null ? (g2[idx] & 0xFF) : 128;
                int a = g3 != null ? (g3[idx] & 0xFF) : 128;
                img.setPixel(x, z, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
        tex.upload();
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            LAST_TERRAIN_IDS[i] = i < visible.size() ? visible.get(i).blastId : -1;
        }
    }

    private static void syncGasVolumeTexture(DynamicTexture tex, List<ClientGasVolumeManager.ClientGasVolume> gasVolumes) {
        boolean dirty = false;
        for (int i = 0; i < MAX_GAS_VOLUMES; i++) {
            long rev = i < gasVolumes.size() ? gasVolumes.get(i).revision : -1L;
            if (LAST_GAS_REVS[i] != rev) {
                dirty = true;
            }
        }
        if (!dirty) {
            return;
        }
        NativeImage img = tex.getPixels();
        if (img == null) {
            return;
        }
        byte[] v0 = gasVolumes.size() > 0 ? gasVolumes.get(0).voxels : null;
        byte[] v1 = gasVolumes.size() > 1 ? gasVolumes.get(1).voxels : null;

        int vx = GasVolumePayload.VOL_X;
        int vy = GasVolumePayload.VOL_Y;
        int vz = GasVolumePayload.VOL_Z;
        for (int y = 0; y < vy; y++) {
            int sliceBase = y * vx * vz;
            int uOffset = y * vx;
            for (int z = 0; z < vz; z++) {
                int rowBase = sliceBase + z * vx;
                for (int x = 0; x < vx; x++) {
                    int idx = rowBase + x;
                    int r = v0 != null ? (v0[idx] & 0xFF) : 0;
                    int g = v1 != null ? (v1[idx] & 0xFF) : 0;
                    img.setPixel(uOffset + x, z, (255 << 24) | (r << 16) | (g << 8));
                }
            }
        }
        tex.upload();
        for (int i = 0; i < MAX_GAS_VOLUMES; i++) {
            LAST_GAS_REVS[i] = i < gasVolumes.size() ? gasVolumes.get(i).revision : -1L;
        }
    }

    private static double distSq(ClientBlastInstance b, Vec3 camPos) {
        double dx = b.spec.origin().x() - camPos.x;
        double dy = b.spec.origin().y() - camPos.y;
        double dz = b.spec.origin().z() - camPos.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
