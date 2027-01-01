package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.physics.BlastPhysics;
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
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
    private static final int MAX_GAS_VOLUMES = 4;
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
    //   vec4 GasVolumes[12]        = 192 bytes (4 gas volumes x 3 vec4)
    //   vec4 HeatJets[8]           = 128 bytes (4 exhaust jets x 2 vec4)
    // Total                        = 944 bytes
    static final int UNIFORM_BYTES = 944;
    private static final int VEC4_PER_BLAST = 7;

    /** Clouds are soft, so they are drawn no taller than this and enlarged. It keeps their cost off the screen size. */
    private static final int SMOKE_HEIGHT = 600;

    private static final BindGroupLayout SMOKE_LAYOUT = sceneInputs().build();
    private static final BindGroupLayout LAYOUT = sceneInputs()
            .withUniform("SmokeSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("HeatSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("CleanSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SolidDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    private static final List<String> SCENE_SAMPLERS = List.of("InSampler", "DepthSampler", "FarSampler", "TerrainSampler",
            "GasVolumeSampler", "NoiseSampler", "VoxelOccSampler");
    private static final List<String> ALL_SAMPLERS = List.of("InSampler", "DepthSampler", "FarSampler", "TerrainSampler",
            "GasVolumeSampler", "NoiseSampler", "VoxelOccSampler", "SmokeSampler", "HeatSampler", "CleanSampler", "SolidDepthSampler");

    private static BindGroupLayout.Builder sceneInputs() {
        return BindGroupLayout.builder()
                .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("FarSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("TerrainSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("GasVolumeSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("NoiseSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("VoxelOccSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("BlastParams", UniformType.UNIFORM_BUFFER);
    }

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            pipeline("pipeline/blast_post", LAYOUT, ColorTargetState.DEFAULT).build());
    /** The clouds: their light, and in alpha how much of the scene shows through them. */
    static final RenderPipeline SMOKE_PIPELINE = RenderPipelines.register(
            pipeline("pipeline/blast_smoke", SMOKE_LAYOUT, writing(GpuFormat.RGBA16_FLOAT))
                    .withShaderDefine("SMOKE_PASS").build());
    /** The clouds as a thermal camera sees them. */
    static final RenderPipeline HEAT_PIPELINE = RenderPipelines.register(
            pipeline("pipeline/blast_heat", SMOKE_LAYOUT, writing(GpuFormat.RGBA8_UNORM))
                    .withShaderDefine("SMOKE_PASS").withShaderDefine("HEAT").build());

    private static RenderPipeline.Builder pipeline(String name, BindGroupLayout inputs, ColorTargetState output) {
        return RenderPipeline.builder()
                .withLocation(Overpressure.id(name))
                .withVertexShader("core/screenquad")
                .withFragmentShader(Overpressure.id("post/blast"))
                .withBindGroupLayout(inputs)
                .withCull(false)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(output)
                .withDepthStencilState(Optional.empty());
    }

    private static ColorTargetState writing(GpuFormat format) {
        return new ColorTargetState(Optional.empty(), format, ColorTargetState.DEFAULT.writeMask());
    }

    /** The pictures one view needs along the way. */
    private static final class Canvases {
        @Nullable
        private TextureTarget scene;
        /** The scene before anything far away was drawn on it. */
        @Nullable
        private TextureTarget clean;
        @Nullable
        private TextureTarget smoke;
        @Nullable
        private TextureTarget heat;
        /** Depth of the scene before anything see-through was drawn, and in its color what {@link DistantLand} adds. */
        @Nullable
        private TextureTarget solid;
        /** Whether {@link #solid} belongs to the picture being drawn now. */
        private boolean solidReady;

        private static TextureTarget fit(@Nullable TextureTarget old, String name, int width, int height, GpuFormat format) {
            if (old != null && old.width == width && old.height == height) {
                return old;
            }
            if (old != null) {
                old.destroyBuffers();
            }
            return new TextureTarget(name, width, height, format, null);
        }
    }

    private static final Vector4f NO_LAND = new Vector4f();
    private static final Canvases PLAYER = new Canvases();
    private static final Canvases REMOTE = new Canvases();
    @Nullable
    private static GpuBuffer uniformBuffer;
    @Nullable
    private static DynamicTexture terrainHeightTex;
    @Nullable
    private static DynamicTexture gasVolumeTex;
    @Nullable
    private static DynamicTexture noiseVolumeTex;
    private static final int[] LAST_TERRAIN_IDS = {-1, -1, -1, -1};
    private static final long[] LAST_GAS_REVS = {-1L, -1L, -1L, -1L};

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final Matrix4f TMP_VIEW_PROJ = new Matrix4f();
    private static final Matrix4f TMP_INV_VIEW_PROJ = new Matrix4f();
    private static final float[] MAT_FLOATS = new float[16];

    private static final List<BooleanSupplier> SOLID_DEPTH_USERS = new ArrayList<>();
    private static BooleanSupplier thermalActiveSupplier = () -> false;
    private static boolean wroteThermalAlphaThisFrame = false;

    private BlastPostEffect() {}

    public static void register() {
        // Static initializer registers PIPELINE with RenderPipelines.
    }

    /**
     * Draws a few dots with every shader for clouds. The graphics driver only builds a shader when it is first drawn with, and
     * these are so long that the game would stand still for seconds at the first explosion. Call while it is loading.
     */
    static void warmUp() {
        long began = System.nanoTime();
        ensureAuxTextures();
        DynamicTexture noise = noiseVolumeTex;
        GpuTextureView any = noise == null ? null : noise.getTextureView();
        if (any == null) {
            return;
        }
        ByteBuffer nothing = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
        new Matrix4f().get(0, nothing);
        nothing.putFloat(64, 8).putFloat(68, 8);
        TextureTarget screen = new TextureTarget("Overpressure Warm-up", 8, 8, GpuFormat.RGBA8_UNORM, null);
        TextureTarget smoke = new TextureTarget("Overpressure Warm-up Smoke", 8, 8, GpuFormat.RGBA16_FLOAT, null);
        try (GpuBuffer params = RenderSystem.getDevice().createBuffer(() -> "Overpressure Warm-up", GpuBuffer.USAGE_UNIFORM, nothing)) {
            GpuTextureView onScreen = screen.getColorTextureView();
            GpuTextureView onSmoke = smoke.getColorTextureView();
            if (onScreen == null || onSmoke == null) {
                return;
            }
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            var exact = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            for (RenderPipeline pipeline : List.of(SMOKE_PIPELINE, HEAT_PIPELINE, PIPELINE)) {
                GpuTextureView onto = pipeline == SMOKE_PIPELINE ? onSmoke : onScreen;
                try (RenderPass pass = encoder.createRenderPass(() -> "Overpressure Warm-up", onto, Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                    for (String name : pipeline == PIPELINE ? ALL_SAMPLERS : SCENE_SAMPLERS) {
                        pass.setUniform(name, any, exact);
                    }
                    pass.setUniform("BlastParams", params.slice());
                    pass.draw(3, 1, 0, 0);
                }
            }
        } finally {
            screen.destroyBuffers();
            smoke.destroyBuffers();
        }
        Overpressure.LOGGER.info("Built the shaders for explosions in {} ms", (System.nanoTime() - began) / 1_000_000);
    }

    /** Optional hook for downstream thermal vision mods to receive exact volumetric blast heat in alpha. */
    public static void setThermalActiveSupplier(BooleanSupplier supplier) {
        thermalActiveSupplier = supplier != null ? supplier : () -> false;
    }

    /** True if this frame's {@code BlastPostEffect} pass encoded volumetric cloud &amp; flash heat in {@code mainTarget.a}. */
    public static boolean didWriteThermalAlphaThisFrame() {
        return wroteThermalAlphaThisFrame;
    }

    /** Lets another mod's effect ask for the solid depth too, while this is true. It reads it with {@link #solidDepth}. */
    public static void addSolidDepthUser(BooleanSupplier wanted) {
        SOLID_DEPTH_USERS.add(wanted);
    }

    /** How far away everything solid is, behind any glass, or null if it was not kept for this picture. */
    @Nullable
    public static GpuTextureView solidDepth(boolean remote) {
        Canvases canvases = remote ? REMOTE : PLAYER;
        TextureTarget solid = canvases.solidReady ? canvases.solid : null;
        return solid == null ? null : solid.getDepthTextureView();
    }

    /** Whether something needs {@link #keepSolidDepth}, such as clouds to draw. */
    public static boolean wantsSolidDepth() {
        return SOLID_DEPTH_USERS.stream().anyMatch(BooleanSupplier::getAsBoolean) || FarThings.isWantedAnywhere() || !ClientBlastManager.active().isEmpty() || !ClientGasVolumeManager.isEmpty();
    }

    /**
     * Remembers how far away everything solid is. Call between drawing that and drawing glass, water and
     * particles, or clouds will stop short at those and show holes in their shape.
     */
    public static void keepSolidDepth(RenderTarget target, boolean remote) {
        GpuTexture depth = target.getDepthTexture();
        if (depth == null) {
            return;
        }
        Canvases canvases = remote ? REMOTE : PLAYER;
        TextureTarget solid = canvases.solid;
        if (solid == null || solid.width != target.width || solid.height != target.height) {
            if (solid != null) {
                solid.destroyBuffers();
            }
            solid = new TextureTarget("Overpressure Solid Depth", target.width, target.height,
                    DistantLand.DISTANCE, depth.getFormat());
            canvases.solid = solid;
        }
        solid.copyDepthFrom(target);
        GpuTexture distances = solid.getColorTexture();
        if (distances != null) {
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(distances, NO_LAND);
        }
        if (!remote) {
            DistantLand.addTo(solid);
        }
        canvases.solidReady = true;
    }

    public static void apply(
            RenderTarget mainTarget,
            Matrix4f levelProj,
            Matrix4f viewRot,
            Vec3 camPos,
            float partialTick) {
        wroteThermalAlphaThisFrame = draw(mainTarget, levelProj, viewRot, camPos, partialTick, false, 0,
                thermalActiveSupplier.getAsBoolean());
    }

    /**
     * Runs {@code drawing} for a security camera or other view that is not the player's own. Explosions are
     * drawn from there, but without what the player's body feels and without the shelter around the player.
     */
    public static void forRemoteCamera(Runnable drawing) {
        BlastExposureGrid.setRemote(true);
        try {
            drawing.run();
        } finally {
            BlastExposureGrid.setRemote(false);
        }
    }

    /**
     * Draws explosions onto a remote camera's picture. Call inside {@link #forRemoteCamera}.
     *
     * @param camera  a number that stays the same for this camera
     * @param thermal whether to put how hot the explosions are in the picture's alpha
     * @return whether it did; not when there is nothing to draw
     */
    public static boolean applyRemote(
            RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 camPos, float partialTick,
            long camera, boolean thermal) {
        return draw(target, projection, viewRot, camPos, partialTick, true, camera, thermal);
    }

    private static boolean draw(
            RenderTarget mainTarget,
            Matrix4f levelProj,
            Matrix4f viewRot,
            Vec3 camPos,
            float partialTick,
            boolean remote,
            long camera,
            boolean thermalMode) {
        Canvases canvases = remote ? REMOTE : PLAYER;
        TextureTarget solid = canvases.solidReady ? canvases.solid : null;
        canvases.solidReady = false;
        List<ClientBlastInstance> activeBlasts = ClientBlastManager.active();
        if (activeBlasts.isEmpty()) {
            CloudPictures.clear();
        }
        boolean hasTrauma = !remote && ClientTraumaState.hasActivePostEffect();
        boolean hasRad = !remote && ClientRadiationState.hasActiveEffect();
        boolean hasGas = !ClientGasVolumeManager.isEmpty();
        List<HeatHaze.Jet> jets = HeatHaze.drain(camPos);
        Light light = light(partialTick);
        boolean farThings = FarThings.prepare(remote, new FarThings.View(camPos, partialTick,
                2.0 / (levelProj.m11() * Math.max(1, mainTarget.height)), light.x, light.y, light.z, light.day));
        if (!hasTrauma && !hasRad && !hasGas && activeBlasts.isEmpty() && jets.isEmpty() && !farThings) {
            return false;
        }

        GpuTexture mainColor = mainTarget.getColorTexture();
        GpuTextureView mainView = mainTarget.getColorTextureView();
        GpuTextureView depthView = mainTarget.getDepthTextureView();
        if (mainColor == null || mainView == null || depthView == null) {
            return false;
        }

        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return false;
        }

        GpuTextureView kept = solid != null && solid.width == width && solid.height == height
                ? solid.getDepthTextureView() : null;
        GpuTextureView solidView = kept != null ? kept : depthView;
        // Without it any depth picture will do: the shader takes nothing nearer than a block for distant land
        GpuTextureView distances = kept != null ? solid.getColorTextureView() : null;
        GpuTextureView farView = distances != null ? distances : depthView;
        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        FarThings.Frame frame = new FarThings.Frame(levelProj, viewRot, camPos, partialTick, zZeroToOne, width, height,
                mainView, solidView, farView, light.x, light.y, light.z, light.day, thermalMode);
        TextureTarget scene = Canvases.fit(canvases.scene, "Overpressure Blast Scratch", width, height, GpuFormat.RGBA8_UNORM);
        canvases.scene = scene;
        GpuTexture scratchTex = scene.getColorTexture();
        GpuTextureView scratchView = scene.getColorTextureView();
        if (scratchTex == null || scratchView == null) {
            return false;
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
            double maxR = BlastPhysics.sightRangeBlocks(b.spec);
            double dx = b.spec.origin().x() - camPos.x;
            double dy = b.spec.origin().y() - camPos.y;
            double dz = b.spec.origin().z() - camPos.z;
            if (dx * dx + dy * dy + dz * dz <= maxR * maxR) {
                visible.add(b);
            }
        }
        List<ClientGasVolumeManager.ClientGasVolume> gasVolumes =
                ClientGasVolumeManager.nearestVisible(camPos, MAX_GAS_VOLUMES);

        if (!hasTrauma && !hasRad && visible.isEmpty() && gasVolumes.isEmpty() && jets.isEmpty() && !(thermalMode && farThings)) {
            if (farThings) {
                FarThings.draw(frame, 0, Double.MAX_VALUE);
            }
            return false;
        }
        // Only these can be drawn whole. The rest of the clouds are pictures; see CloudPictures.
        List<ClientBlastInstance> seen = visible;
        CloudPictures shelf = remote ? CloudPictures.ofFeed(camera) : CloudPictures.ofPlayer();
        visible = new ArrayList<>(seen);
        visible.sort(Comparator.comparingDouble(b -> -CloudPictures.apparentSize(b, camPos, partialTick)));
        if (visible.size() > MAX_VOLUMETRIC_BLASTS) {
            visible = new ArrayList<>(visible.subList(0, MAX_VOLUMETRIC_BLASTS));
        }
        visible.sort(Comparator.comparingDouble((ClientBlastInstance b) -> -distSq(b, camPos)));

        Minecraft mc = Minecraft.getInstance();
        DynamicTexture localTerrainTex = terrainHeightTex;
        DynamicTexture localGasTex = gasVolumeTex;
        DynamicTexture localNoiseTex = noiseVolumeTex;
        if (localTerrainTex == null || localGasTex == null || localNoiseTex == null) {
            return false;
        }
        syncTerrainHeightTexture(localTerrainTex, visible);
        syncGasVolumeTexture(localGasTex, gasVolumes);
        boolean hasVoxelGrid = !remote && mc.level != null && (hasTrauma || !visible.isEmpty());
        if (hasVoxelGrid) {
            BlastExposureGrid.update(mc.level, camPos);
        }
        GpuTextureView terrainView = localTerrainTex.getTextureView();
        GpuTextureView gasView = localGasTex.getTextureView();
        GpuTextureView noiseView = localNoiseTex.getTextureView();
        GpuTextureView voxelView = BlastExposureGrid.textureView();
        if (terrainView == null || gasView == null || noiseView == null || voxelView == null) {
            return false;
        }

        TMP_VIEW_PROJ.set(levelProj).mul(viewRot);
        TMP_INV_VIEW_PROJ.set(TMP_VIEW_PROJ).invert();
        TMP_INV_VIEW_PROJ.get(MAT_FLOATS);

        float timeSec = (float) ((System.nanoTime() / 1_000_000L) % 1_000_000L) / 1000.0f;


        Set<ClientBlastInstance> pictures = shelf.update(seen, visible, camPos, levelProj, viewRot, partialTick, zZeroToOne,
                        Math.max(1, height / shrinkFor(height)), new CloudPictures.Sky(light.x, light.y, light.z, light.day, timeSec),
                        new CloudPictures.Tables(gasView, noiseView, voxelView), thermalMode);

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
        STAGING.putFloat(remote ? 0.0f : ClientTraumaState.skyFlash());
        STAGING.putFloat(remote ? 0.0f : ClientTraumaState.retinalWhiteout());
        STAGING.putFloat(remote ? 0.0f : ClientTraumaState.concussionBlur());
        STAGING.putFloat(remote ? 0.0f : ClientTraumaState.empFlashTint());
        // 4. ShockwaveAndCounts (w packs +2.0 flag when downstream thermal pass wants exact cloud heat in alpha)
        STAGING.putFloat(remote ? 0.0f : ClientTraumaState.shockwaveRippleStrength());
        STAGING.putFloat(remote ? 0.0f : ClientTraumaState.shockwaveRippleProgress());
        STAGING.putFloat((float) visible.size());
        STAGING.putFloat(thermalMode ? (light.day + 2.0f) : light.day);
        // 5. SunAndRad (xyz = sunDir, w = ionizing radiation speckle intensity [0..1])
        STAGING.putFloat(light.x);
        STAGING.putFloat(light.y);
        STAGING.putFloat(light.z);
        STAGING.putFloat(remote ? 0.0f : ClientRadiationState.speckleIntensity());
        // 6. TerrainSpans
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            STAGING.putFloat(i < visible.size() ? visible.get(i).terrainHalfSpan : 32.0f);
        }
        // 7. TerrainDrops
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            STAGING.putFloat(i < visible.size() ? visible.get(i).minTerrainDrop : 0.0f);
        }
        // 7b. VoxelOrigin (xyz = gridMinWorld - camPos, w = voxelActive)
        STAGING.putFloat(hasVoxelGrid ? (float) (BlastExposureGrid.minX() - camPos.x) : 0.0f);
        STAGING.putFloat(hasVoxelGrid ? (float) (BlastExposureGrid.minY() - camPos.y) : 0.0f);
        STAGING.putFloat(hasVoxelGrid ? (float) (BlastExposureGrid.minZ() - camPos.z) : 0.0f);
        STAGING.putFloat(hasVoxelGrid ? 1.0f : 0.0f);
        // 8. Blasts[28]
        for (int i = 0; i < MAX_VOLUMETRIC_BLASTS; i++) {
            if (i < visible.size()) {
                ClientBlastInstance b = visible.get(i);
                putBlast(STAGING, b, camPos, partialTick, ClientBlastInstance.shareOfLight(visible, b), pictures.contains(b));
            } else {
                for (int k = 0; k < VEC4_PER_BLAST * 4; k++) {
                    STAGING.putFloat(0.0f);
                }
            }
        }
        // 9. GasVolumes[12] (4 active indoor door-seeping 3D voxel gas/smoke volumes x 3 vec4)
        for (int i = 0; i < MAX_GAS_VOLUMES; i++) {
            if (i < gasVolumes.size()) {
                ClientGasVolumeManager.ClientGasVolume gv = gasVolumes.get(i);
                // g0: relMin.xyz, fade
                STAGING.putFloat((float) (gv.minX - camPos.x));
                STAGING.putFloat((float) (gv.minY - camPos.y));
                STAGING.putFloat((float) (gv.minZ - camPos.z));
                STAGING.putFloat(remote ? gv.fade : ClientGasVolumeManager.strength(gv, camPos));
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
        // 10. HeatJets[8] (nozzle relative to the camera + radius, direction + length)
        for (int i = 0; i < HeatHaze.MAX_JETS; i++) {
            HeatHaze.Jet jet = i < jets.size() ? jets.get(i) : null;
            STAGING.putFloat(jet != null ? (float) (jet.nozzle().x - camPos.x) : 0.0f);
            STAGING.putFloat(jet != null ? (float) (jet.nozzle().y - camPos.y) : 0.0f);
            STAGING.putFloat(jet != null ? (float) (jet.nozzle().z - camPos.z) : 0.0f);
            STAGING.putFloat(jet != null ? jet.radius() : 0.0f);
            STAGING.putFloat(jet != null ? (float) jet.direction().x : 0.0f);
            STAGING.putFloat(jet != null ? (float) jet.direction().y : 0.0f);
            STAGING.putFloat(jet != null ? (float) jet.direction().z : 0.0f);
            STAGING.putFloat(jet != null ? jet.length() : 0.0f);
        }
        STAGING.flip();

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuTextureView cleanView = scratchView; // the same picture as below: no difference
        if (!seen.isEmpty()) {
            TextureTarget clean = Canvases.fit(canvases.clean, "Overpressure Clean Scene", width, height, GpuFormat.RGBA8_UNORM);
            canvases.clean = clean;
            GpuTexture cleanTex = clean.getColorTexture();
            GpuTextureView cleanTexView = clean.getColorTextureView();
            if (cleanTex != null && cleanTexView != null) {
                encoder.copyTextureToTexture(mainColor, cleanTex, 0, 0, 0, 0, 0, width, height);
                cleanView = cleanTexView;
            }
        }
        shelf.drawBehind(frame, cleanView);
        encoder.copyTextureToTexture(mainColor, scratchTex, 0, 0, 0, 0, 0, width, height);
        encoder.writeToBuffer(localUniformBuffer.slice(), STAGING);

        GpuBuffer params = localUniformBuffer;
        Consumer<RenderPass> sceneInputs = pass -> {
            pass.setUniform("InSampler", scratchView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("DepthSampler", depthView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("FarSampler", farView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("TerrainSampler", terrainView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("GasVolumeSampler", gasView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("NoiseSampler", noiseView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("VoxelOccSampler", voxelView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("BlastParams", params.slice());
        };

        Consumer<RenderPass> cloudInputs = sceneInputs.andThen(pass -> pass.setUniform("DepthSampler", solidView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)));

        // With nothing to lay over the scene, any picture will do
        GpuTextureView smokeView = scratchView;
        GpuTextureView heatView = scratchView;
        if (!visible.isEmpty() || !gasVolumes.isEmpty()) {
            int shrink = shrinkFor(height);
            int smokeWidth = Math.max(1, width / shrink);
            int smokeHeight = Math.max(1, height / shrink);
            canvases.smoke = Canvases.fit(canvases.smoke, "Overpressure Blast Smoke", smokeWidth, smokeHeight,
                    GpuFormat.RGBA16_FLOAT);
            smokeView = drawClouds(encoder, SMOKE_PIPELINE, canvases.smoke, cloudInputs, scratchView);
            if (thermalMode) {
                canvases.heat = Canvases.fit(canvases.heat, "Overpressure Blast Heat", smokeWidth, smokeHeight,
                        GpuFormat.RGBA8_UNORM);
                heatView = drawClouds(encoder, HEAT_PIPELINE, canvases.heat, cloudInputs, scratchView);
            }
        }

        GpuTextureView unlit = cleanView;
        try (RenderPass pass = encoder.createRenderPass(() -> "Overpressure Blast PostFX", mainView, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            sceneInputs.accept(pass);
            pass.setUniform("CleanSampler", unlit, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("SmokeSampler", smokeView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("HeatSampler", heatView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("SolidDepthSampler", solidView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
        shelf.drawBefore(frame, cleanView);
        if (thermalMode) { // the pass above has just laid out how warm everything is, and these add to it
            shelf.drawHeat(frame, cleanView);
            if (farThings) {
                FarThings.draw(frame, 0, Double.MAX_VALUE);
            }
        }
        return thermalMode;
    }

    /** The way to the sun, or to the moon at night, and how bright the day is. */
    private record Light(float x, float y, float z, float day) {}

    private static Light light(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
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
        return new Light(sunX, sunY, sunZ, dayLight);
    }

    private static int shrinkFor(int height) {
        return (height + SMOKE_HEIGHT - 1) / SMOKE_HEIGHT;
    }

    /** @return the finished picture, or {@code otherwise} if there is none */
    private static GpuTextureView drawClouds(CommandEncoder encoder, RenderPipeline pipeline, TextureTarget target,
                                             Consumer<RenderPass> sceneInputs, GpuTextureView otherwise) {
        GpuTextureView view = target.getColorTextureView();
        if (view == null) {
            return otherwise;
        }
        try (RenderPass pass = encoder.createRenderPass(() -> "Overpressure Blast Clouds", view, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            sceneInputs.accept(pass);
            pass.draw(3, 1, 0, 0);
        }
        return view;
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

    private static int in(byte @Nullable [] volume, int index) {
        return volume == null ? 0 : volume[index] & 0xFF;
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
        // One in each channel
        byte[][] volumes = new byte[MAX_GAS_VOLUMES][];
        for (int i = 0; i < gasVolumes.size(); i++) {
            volumes[i] = gasVolumes.get(i).voxels;
        }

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
                    img.setPixel(uOffset + x, z, in(volumes[3], idx) << 24 | in(volumes[0], idx) << 16 | in(volumes[1], idx) << 8 | in(volumes[2], idx));
                }
            }
        }
        tex.upload();
        for (int i = 0; i < MAX_GAS_VOLUMES; i++) {
            LAST_GAS_REVS[i] = i < gasVolumes.size() ? gasVolumes.get(i).revision : -1L;
        }
    }

    /**
     * Writes one explosion as {@code blast.fsh} wants it.
     *
     * @param onlyLight if its cloud is drawn elsewhere, and only its light, shadow and shock wave are wanted
     */
    static void putBlast(ByteBuffer out, ClientBlastInstance b, Vec3 camPos, float partialTick, float share, boolean onlyLight) {
        float rx = (float) (b.spec.origin().x() - camPos.x);
        float ry = (float) (b.volumetricOriginY() - camPos.y);
        float rz = (float) (b.spec.origin().z() - camPos.z);
        FireballCloudModel.State vs = b.visualState(partialTick);
        int packedStyle = b.volumetricStyle()
                + (b.maritimeSteam ? 16 : 0)
                + (b.hasSurfaceContact() ? 32 : 0)
                + (b.isNuclear ? 64 : 0)
                + (b.spec.profile().isFuelAir() ? 128 : 0)
                + (onlyLight ? 256 : 0);

        out.putFloat(rx);
        out.putFloat(ry);
        out.putFloat(rz);
        out.putFloat((float) packedStyle);

        out.putFloat(b.interpTorusCenterY(partialTick));
        out.putFloat(b.interpTorusMajorR(partialTick));
        out.putFloat(b.interpTorusMinorR(partialTick));
        out.putFloat((float) b.currentFireballRadius(partialTick));

        out.putFloat(b.dustR);
        out.putFloat(b.dustG);
        out.putFloat(b.dustB);
        out.putFloat(b.interpCoreHeat(partialTick));

        out.putFloat((b.ageTicks + partialTick) / 20.0f);
        out.putFloat(Math.min(1.0f, (b.ageTicks + partialTick) / b.maxAgeTicks));
        out.putFloat(b.interpShockwaveRadius(partialTick));
        out.putFloat((float) b.shockwaveMaxRadius);

        out.putFloat((float) b.plumeScale);
        out.putFloat(b.globalFade(partialTick));
        out.putFloat(b.fireballStrength(partialTick));
        out.putFloat(b.skyGlowStrength(partialTick) * share);

        // b5: fireball centre Y, blackbody temperature (K), soot veil, nuclear NO2 tint
        out.putFloat((float) b.lightHeight(vs));
        out.putFloat((float) vs.fireballTemperatureK());
        out.putFloat((float) vs.soot());
        out.putFloat((float) vs.no2Tint());

        // b6: cumulative toroidal roll angle, cap flatten (conventional blasts: thrown-earth
        // radius), per-blast noise phase, fireball turbulence
        out.putFloat((float) vs.rollAngleRad());
        out.putFloat((float) (b.volumetricStyle() == 0 ? b.visualModel.earthRadius() : vs.capFlatten()));
        out.putFloat(b.noisePhase);
        out.putFloat((float) vs.fireballTurbulence());
    }

    private static double distSq(ClientBlastInstance b, Vec3 camPos) {
        double dx = b.spec.origin().x() - camPos.x;
        double dy = b.spec.origin().y() - camPos.y;
        double dz = b.spec.origin().z() - camPos.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
