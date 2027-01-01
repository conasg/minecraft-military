package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.vision.VisionProfile;
import com.conasg.modernwarfare.mc.client.HiddenThings;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import com.conasg.modernwarfare.mc.client.mixin.CameraAccessor;
import com.conasg.modernwarfare.mc.client.thermal.ThermalPostEffect;
import com.conasg.overpressure.core.physics.MountShake;
import com.conasg.overpressure.mc.client.BlastPostEffect;
import com.conasg.overpressure.mc.client.ClientBlastManager;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws a camera's picture to its own texture, after the main view is finished. Land uses our own meshes
 * and shader, so it is cheap and works the same with Sodium and Iris. Everything else is drawn by whoever
 * draws it in the main view: the game's entity, block entity and particle renderers, and every mod that
 * adds to the world, all of which are handed this camera in place of the player's.
 */
final class CameraFeedRenderer {

    private static final Logger LOGGER = LoggerFactory.getLogger("modern_warfare/cctv");

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("FeedParams", UniformType.UNIFORM_BUFFER)
            .withUniform("Sampler0", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    static final RenderPipeline SOLID = land("camera_solid", 0.1f, false);
    static final RenderPipeline CUTOUT = land("camera_cutout", 0.5f, false);
    static final RenderPipeline TRANSLUCENT = land("camera_translucent", 0f, true);

    private static final RenderPipeline SKY = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(ModernWarfare.id("pipeline/camera_sky"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(ModernWarfare.id("core/camera_sky"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("CloudSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("SkyParams", UniformType.UNIFORM_BUFFER)
                    .build())
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(Optional.empty())
            .build());

    private static final Identifier CLOUD_MAP = Identifier.withDefaultNamespace("textures/environment/clouds.png");
    private static final double CLOUD_HEIGHT = 194.0;
    private static final double CLOUD_BLOCKS_PER_TICK = 0.03;
    private static final int SKY_BYTES = 64 + 4 * 16;
    private static final int PARAMS_BYTES = 64 + 16 + 16 + 16;
    private static final float NEAR = 0.05f;
    private static final VisionProfile WHITE_HOT =
            VisionProfile.of(VisionProfile.Sensor.THERMAL_WHITE_HOT, VisionProfile.Display.SCREEN);
    private static final float THERMAL_LAND_LIGHT = 0.8f;
    /** Far beyond the land, so missiles and mushroom clouds show against the sky. */
    private static final float FAR = 4096f;

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(PARAMS_BYTES).order(ByteOrder.nativeOrder());
    private static final SubmitNodeStorage SUBMITS = new SubmitNodeStorage();
    private static final ByteBuffer SKY_STAGING = ByteBuffer.allocateDirect(SKY_BYTES).order(ByteOrder.nativeOrder());

    @Nullable
    private static Camera standIn;
    @Nullable
    private static CameraFeed drawing;
    @Nullable
    private static WeatherEffectRenderer weather;
    @Nullable
    private static GpuBuffer skyParams;
    @Nullable
    private static GpuBuffer params;
    @Nullable
    private static GpuBuffer noFog;
    @Nullable
    private static ProjectionMatrixBuffer projectionBuffer;

    private CameraFeedRenderer() {
    }

    static void register() {
        // Loading the class registers the pipelines.
        RadioLinkEffect.register();
    }

    private static RenderPipeline land(String name, float cutout, boolean translucent) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(ModernWarfare.id("pipeline/" + name))
                .withVertexShader(ModernWarfare.id("core/camera_land"))
                .withFragmentShader(ModernWarfare.id("core/camera_land"))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP)
                .withBindGroupLayout(LAYOUT)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(translucent
                        ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, !translucent));
        if (cutout > 0f) {
            builder.withShaderDefine("ALPHA_CUTOUT", cutout);
        }
        return RenderPipelines.register(builder.build());
    }

    /** The camera to use in place of the player's right now, or null when no feed is being drawn. */
    @Nullable
    static Camera standInCamera() {
        return standIn;
    }

    static boolean isDrawing(CameraFeed feed) {
        return drawing == feed;
    }

    static boolean isDrawing() {
        return drawing != null;
    }

    /** How far the camera whose picture is being drawn shows creatures and vehicles, or -1 while none is. */
    static double drawingRange() {
        return drawing == null ? -1 : drawing.flies() ? drawing.viewNow().range() : drawing.view.range();
    }

    static void draw(CameraFeed feed) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = feed.level;
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        CameraView view = feed.flies() ? feed.viewNow() : shaken(feed.view, partialTick);

        Projection projection = new Projection();
        projection.setupPerspective(NEAR, FAR, (float) view.fovDeg(), feed.picture.width, feed.picture.height);
        Matrix4f proj = projection.getMatrix(new Matrix4f());
        Matrix4f rotation = rotation(view);
        Vec3 eye = new Vec3(view.pos().x(), view.pos().y(), view.pos().z());

        float rain = level.getRainLevel(partialTick);
        float daylight = Math.max(0.06f, 1.0f - level.getSkyDarken() / 11.0f);
        Vector3f horizon = new Vector3f(0.66f, 0.77f, 0.93f).lerp(new Vector3f(0.55f, 0.57f, 0.60f), rain).mul(daylight);

        GpuBuffer ubo = params;
        if (ubo == null) {
            ubo = RenderSystem.getDevice().createBuffer(() -> "ModernWarfare Camera Feed Params",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, PARAMS_BYTES);
            params = ubo;
        }
        Matrix4f landMatrix = new Matrix4f(proj).mul(rotation).translate(
                (float) (feed.origin.getX() - eye.x), (float) (feed.origin.getY() - eye.y),
                (float) (feed.origin.getZ() - eye.z));
        STAGING.clear();
        landMatrix.get(0, STAGING);
        STAGING.position(64);
        STAGING.putFloat(horizon.x).putFloat(horizon.y).putFloat(horizon.z).putFloat((float) view.range());
        // Heat does not need light: a thermal picture shows the same land day and night.
        boolean thermal = feed.status.optics() == CameraRegistry.Optics.THERMAL_ON;
        STAGING.putFloat(thermal ? THERMAL_LAND_LIGHT : daylight).putFloat(thermal ? THERMAL_LAND_LIGHT : 0.05f)
                .putFloat(thermal ? 1f : 0f).putFloat(0f);
        // The land is measured from where the feed began, and a flying camera has moved on since
        STAGING.putFloat((float) (eye.x - feed.origin.getX())).putFloat((float) (eye.y - feed.origin.getY()))
                .putFloat((float) (eye.z - feed.origin.getZ())).putFloat(0f);
        STAGING.flip();

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToBuffer(ubo.slice(), STAGING);
        encoder.clearColorAndDepthTextures(feed.picture.getColorTexture(),
                new Vector4f(horizon, 1.0f), feed.picture.getDepthTexture(), 0.0);

        GpuBuffer land = ubo;
        standIn = standIn(mc, view, eye);
        drawing = feed;
        try {
            BlastPostEffect.forRemoteCamera(() -> {
                drawSky(level, feed, proj, rotation, eye, horizon, daylight, rain, partialTick);
                List<Map<ChunkSectionLayer, CameraFeed.Mesh>> meshes = feed.visibleMeshes(view);
                drawLand(feed, meshes, land, ChunkSectionLayer.SOLID, SOLID);
                drawLand(feed, meshes, land, ChunkSectionLayer.CUTOUT, CUTOUT);
                HiddenThings.drawAll(() -> drawScene(mc, feed, view, proj, rotation, eye, partialTick));
                drawLand(feed, meshes.reversed(), land, ChunkSectionLayer.TRANSLUCENT, TRANSLUCENT);
                drawWeather(level, feed, proj, rotation, eye, partialTick);
                if (!thermal) {
                    com.conasg.modernwarfare.mc.client.vehicle.Headlights.applyRemote(feed.picture, proj, rotation, eye, partialTick);
                    com.conasg.modernwarfare.mc.client.FlareLight.applyRemote(feed.picture, proj, rotation, eye, partialTick, feed.flareLand);
                }
                boolean blastHeat = BlastPostEffect.applyRemote(feed.picture, proj, rotation, eye, partialTick, feed.id, thermal);
                if (thermal) {
                    ThermalPostEffect.apply(feed.thermal, WHITE_HOT, feed.picture, cameraState(mc, view, proj, rotation, eye),
                            proj, rotation, eye, partialTick, blastHeat);
                }
                if (feed.status.signal() != FeedPayloads.Status.NONE) {
                    RadioLinkEffect.apply(feed.picture, feed.status.signal() / 100f);
                }
            });
        } finally {
            standIn = null;
            drawing = null;
        }
        feed.hasPicture = true;
    }

    /** The camera swings on its bracket when a blast reaches it. */
    private static CameraView shaken(CameraView view, float partialTick) {
        MountShake shake = ClientBlastManager.mountShakeAt(
                view.pos().x(), view.pos().y(), view.pos().z(), view.yawDeg(), partialTick);
        return new CameraView(view.pos(), view.yawDeg() + shake.yawDeg(),
                Math.clamp(view.pitchDeg() + shake.pitchDeg(), -90.0, 90.0),
                view.fovDeg(), view.aspect(), view.range());
    }

    private static Camera standIn(Minecraft mc, CameraView view, Vec3 eye) {
        Camera camera = new Camera();
        if (mc.getCameraEntity() != null) {
            camera.setEntity(mc.getCameraEntity());
        }
        CameraAccessor aim = (CameraAccessor) camera;
        aim.modernWarfare$setPosition(eye);
        aim.modernWarfare$setFov((float) view.fovDeg());
        aim.modernWarfare$setRotation((float) view.yawDeg(), (float) view.pitchDeg());
        return camera;
    }

    private static void drawSky(ClientLevel level, CameraFeed feed, Matrix4f proj, Matrix4f rotation, Vec3 eye,
                                Vector3f horizon, float daylight, float rain, float partialTick) {
        GpuBuffer ubo = skyParams;
        if (ubo == null) {
            ubo = RenderSystem.getDevice().createBuffer(() -> "ModernWarfare Camera Feed Sky",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SKY_BYTES);
            skyParams = ubo;
        }
        double sunAngle = Math.toRadians(level.environmentAttributes().getDimensionValue(EnvironmentAttributes.SUN_ANGLE));
        boolean clouds = level.dimensionType().hasSkyLight();
        double drift = (level.getGameTime() % 102_400L + partialTick) * CLOUD_BLOCKS_PER_TICK;
        SKY_STAGING.clear();
        new Matrix4f(proj).mul(rotation).invert().get(0, SKY_STAGING);
        SKY_STAGING.position(64);
        SKY_STAGING.putFloat(0.42f * daylight * (1f - 0.3f * rain)).putFloat(0.60f * daylight * (1f - 0.4f * rain))
                .putFloat(0.92f * daylight * (1f - 0.5f * rain)).putFloat(1f);
        SKY_STAGING.putFloat(horizon.x).putFloat(horizon.y).putFloat(horizon.z).putFloat(clouds ? 1f : 0f);
        SKY_STAGING.putFloat((float) -Math.sin(sunAngle)).putFloat((float) Math.cos(sunAngle)).putFloat(0f)
                .putFloat(daylight * (1f - rain));
        SKY_STAGING.putFloat((float) (((eye.x + drift) / 12.0) % 256.0)).putFloat((float) ((eye.z / 12.0 + 0.33) % 256.0))
                .putFloat((float) (CLOUD_HEIGHT - eye.y)).putFloat(daylight * (1f - 0.35f * rain));
        SKY_STAGING.flip();
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToBuffer(ubo.slice(), SKY_STAGING);
        var cloudMap = Minecraft.getInstance().getTextureManager().getTexture(CLOUD_MAP).getTextureView();
        try (RenderPass pass = encoder.createRenderPass(() -> "ModernWarfare Camera Feed Sky",
                feed.picture.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(SKY));
            pass.setUniform("CloudSampler", cloudMap, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
            pass.setUniform("SkyParams", ubo.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void drawLand(CameraFeed feed, List<Map<ChunkSectionLayer, CameraFeed.Mesh>> meshes,
                                 GpuBuffer ubo, ChunkSectionLayer layer, RenderPipeline pipeline) {
        int most = 0;
        for (Map<ChunkSectionLayer, CameraFeed.Mesh> m : meshes) {
            CameraFeed.Mesh mesh = m.get(layer);
            most = mesh == null ? most : Math.max(most, mesh.vertexCount());
        }
        if (most == 0) {
            return;
        }
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        indices.requestIndexCount(most / 4 * 6);
        GpuBuffer indexBuffer = indices.getBuffer();
        var atlas = Minecraft.getInstance().getTextureManager()
                .getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "ModernWarfare Camera Feed Land", feed.picture.getColorTextureView(), Optional.empty(),
                feed.picture.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            pass.setUniform("FeedParams", ubo.slice());
            pass.setUniform("Sampler0", atlas, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setIndexBuffer(indexBuffer, indices.type());
            for (Map<ChunkSectionLayer, CameraFeed.Mesh> m : meshes) {
                CameraFeed.Mesh mesh = m.get(layer);
                if (mesh != null) {
                    pass.setVertexBuffer(0, mesh.vertices().slice());
                    pass.drawIndexed(mesh.vertexCount() / 4 * 6, 1, 0, 0, 0);
                }
            }
        }
    }

    private static CameraRenderState cameraState(Minecraft mc, CameraView view, Matrix4f proj, Matrix4f rotation,
                                                 Vec3 eye) {
        CameraRenderState camera = new CameraRenderState();
        camera.pos = eye;
        camera.blockPos = BlockPos.containing(eye);
        camera.xRot = (float) view.pitchDeg();
        camera.yRot = (float) view.yawDeg();
        camera.initialized = true;
        camera.orientation = new Quaternionf(mc.gameRenderer.mainCamera().rotation());
        camera.projectionMatrix = proj;
        camera.viewRotationMatrix = rotation;
        camera.cullFrustum = new Frustum(rotation, proj);
        camera.cullFrustum.prepare(eye.x, eye.y, eye.z);
        return camera;
    }

    /** Creatures, chests, signs, machines, particles, and whatever mods add to the world. */
    private static void drawScene(Minecraft mc, CameraFeed feed, CameraView view, Matrix4f proj, Matrix4f rotation,
                                  Vec3 eye, float partialTick) {
        CameraRenderState camera = cameraState(mc, view, proj, rotation, eye);

        PoseStack pose = new PoseStack();
        EntityRenderDispatcher entities = mc.getEntityRenderDispatcher();
        for (Entity entity : feed.level.entitiesForRendering()) {
            AABB box = entity.getBoundingBox().inflate(2.0);
            if (entity.isSpectator() || (feed.flies() && SurveyPayloads.isOn(entity.getId(), feed.camera)) || !view.seesBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) {
                continue;
            }
            guarded(entity, () -> {
                EntityRenderState state = entities.extractEntity(entity, partialTick);
                state.nameTag = null;
                entities.submit(state, camera, state.x - eye.x, state.y - eye.y, state.z - eye.z, pose, SUBMITS);
            });
        }
        BlockEntityRenderDispatcher blockEntities = mc.getBlockEntityRenderDispatcher();
        blockEntities.prepare(eye);
        feed.forEachBlockEntity(be -> guarded(be, () -> {
            for (boolean global : new boolean[] {false, true}) {
                BlockEntityRenderState state = blockEntities.tryExtractRenderState(be, partialTick, null, global);
                if (state != null) {
                    BlockPos at = state.blockPos;
                    pose.pushPose();
                    pose.translate(at.getX() - eye.x, at.getY() - eye.y, at.getZ() - eye.z);
                    blockEntities.submit(state, pose, SUBMITS, camera);
                    pose.popPose();
                }
            }
        }));

        // The main view has finished with its particles; their holders are shared, so empty them first.
        ParticlesRenderState particles = mc.gameRenderer.gameRenderState().levelRenderState.particlesRenderState;
        particles.reset();
        mc.particleEngine.extract(particles, camera.cullFrustum, mc.gameRenderer.mainCamera(), partialTick);
        particles.submit(SUBMITS, camera);

        LevelRenderEvents.COLLECT_SUBMITS.invoker().collectSubmits(new FeedRenderContext(mc, SUBMITS, new PoseStack()));

        withCamera(mc, proj, rotation, () -> {
            try (FeatureRenderDispatcher.PreparedFrame frame =
                         mc.gameRenderer.featureRenderDispatcher().prepareFrame(SUBMITS)) {
                try (RenderPass pass = scenePass(feed, "ModernWarfare Camera Feed Scene")) {
                    RenderSystem.bindDefaultUniforms(pass);
                    frame.executeSolid(pass);
                }
                // Explosion clouds must not stop at puffs of smoke
                if (BlastPostEffect.wantsSolidDepth()) {
                    BlastPostEffect.keepSolidDepth(feed.picture, true);
                }
                try (RenderPass pass = scenePass(feed, "ModernWarfare Camera Feed See-through")) {
                    RenderSystem.bindDefaultUniforms(pass);
                    frame.executeTranslucent(pass);
                    frame.executeTranslucentAfterTerrain(pass);
                    frame.executeSeeThrough(pass);
                    frame.executeAlwaysOnTop(pass);
                }
            }
        });
        particles.reset();
    }

    private static void drawWeather(ClientLevel level, CameraFeed feed, Matrix4f proj, Matrix4f rotation, Vec3 eye,
                                    float partialTick) {
        WeatherRenderState state = new WeatherRenderState();
        WeatherEffectRenderer renderer = weather;
        if (renderer == null) {
            renderer = new WeatherEffectRenderer();
            weather = renderer;
        }
        renderer.extractRenderState(level, partialTick, eye, state);
        if (state.rainColumns.isEmpty() && state.snowColumns.isEmpty()) {
            return;
        }
        renderer.prepare(eye, state);
        WeatherEffectRenderer ready = renderer;
        withCamera(Minecraft.getInstance(), proj, rotation, () -> {
            try (RenderPass pass = scenePass(feed, "ModernWarfare Camera Feed Weather")) {
                ready.render(state, pass);
            }
        });
    }

    private static RenderPass scenePass(CameraFeed feed, String name) {
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> name,
                feed.picture.getColorTextureView(), Optional.empty(),
                feed.picture.getDepthTextureView(), OptionalDouble.empty());
    }

    /** One thing that cannot be drawn must not cost the viewer the whole picture. */
    private static void guarded(Object what, Runnable drawing) {
        try {
            drawing.run();
        } catch (RuntimeException e) {
            LOGGER.debug("Could not draw {} on a camera feed", what, e);
        }
    }

    /** Points the game's shared drawing state through the feed's camera, and puts it back afterwards. */
    private static void withCamera(Minecraft mc, Matrix4f proj, Matrix4f rotation, Runnable drawing) {
        ProjectionMatrixBuffer matrixBuffer = projectionBuffer;
        if (matrixBuffer == null) {
            matrixBuffer = new ProjectionMatrixBuffer("ModernWarfare Camera Feed");
            projectionBuffer = matrixBuffer;
        }
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog();
        RenderSystem.backupProjectionMatrix();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            modelView.identity().mul(rotation);
            RenderSystem.setProjectionMatrix(matrixBuffer.getBuffer(proj), ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderFog(clearAir());
            mc.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);
            drawing.run();
        } finally {
            modelView.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            if (fogBefore != null) {
                RenderSystem.setShaderFog(fogBefore);
            }
        }
    }

    private static GpuBufferSlice clearAir() {
        GpuBuffer buffer = noFog;
        if (buffer == null) {
            ByteBuffer data = ByteBuffer.allocateDirect(FogRenderer.FOG_UBO_SIZE).order(ByteOrder.nativeOrder());
            data.putFloat(0f).putFloat(0f).putFloat(0f).putFloat(0f);
            while (data.remaining() >= 4) {
                data.putFloat(Float.MAX_VALUE);
            }
            buffer = RenderSystem.getDevice().createBuffer(
                    () -> "ModernWarfare Camera Feed Clear Air", GpuBuffer.USAGE_UNIFORM, data.flip());
            noFog = buffer;
        }
        return buffer.slice(0L, FogRenderer.FOG_UBO_SIZE);
    }

    /** World directions to picture directions: x right, y up, looking along -z. */
    private static Matrix4f rotation(CameraView view) {
        var r = view.right();
        var u = view.up();
        var f = view.forward();
        return new Matrix4f(
                (float) r.x(), (float) u.x(), (float) -f.x(), 0f,
                (float) r.y(), (float) u.y(), (float) -f.y(), 0f,
                (float) r.z(), (float) u.z(), (float) -f.z(), 0f,
                0f, 0f, 0f, 1f);
    }
}
