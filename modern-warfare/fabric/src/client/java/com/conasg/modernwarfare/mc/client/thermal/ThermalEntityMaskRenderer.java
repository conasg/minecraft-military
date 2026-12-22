package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.thermal.ThermalPalette;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Renders a pixel-exact 3D entity thermal mask into an offscreen {@code RGBA8} target by replaying
 * Minecraft's actual entity models ({@link EntityRenderDispatcher#submit}) depth-tested directly
 * against the live scene depth buffer ({@code CompareOp.GREATER_THAN_OR_EQUAL}, depth write OFF).
 *
 * <p>Because every animal, player, mob, drone, and missile is rasterized using its real animated
 * geometry against the exact scene depth buffer, protruding heads, ears, tails, wings, and hooves
 * are 100% covered while grass blades, fences, walls, and first-person hands stay completely isolated.
 */
public final class ThermalEntityMaskRenderer {

    private static final int BYTES_PER_VERTEX = 16; // POSITION_COLOR: 3 floats + 4 unsigned bytes
    private static final int INITIAL_VBO_BYTES = 256 * 1024;
    private static final int MAX_VBO_BYTES = 2 * 1024 * 1024;
    private static final int MAX_CACHED_HOT_BLOCKS = 2048;
    private static final Vector4f CLEAR_ZERO = new Vector4f(0f, 0f, 0f, 0f);

    /** Hot non-BlockEntity blocks in one view (charred logs, lava, fire, magma, torches, lanterns, candles). */
    static final class HotBlocks {
        private final int[] x = new int[MAX_CACHED_HOT_BLOCKS];
        private final int[] y = new int[MAX_CACHED_HOT_BLOCKS];
        private final int[] z = new int[MAX_CACHED_HOT_BLOCKS];
        private final byte[] r = new byte[MAX_CACHED_HOT_BLOCKS];
        private final byte[] g = new byte[MAX_CACHED_HOT_BLOCKS];
        private final float[] minX = new float[MAX_CACHED_HOT_BLOCKS];
        private final float[] minY = new float[MAX_CACHED_HOT_BLOCKS];
        private final float[] minZ = new float[MAX_CACHED_HOT_BLOCKS];
        private final float[] maxX = new float[MAX_CACHED_HOT_BLOCKS];
        private final float[] maxY = new float[MAX_CACHED_HOT_BLOCKS];
        private final float[] maxZ = new float[MAX_CACHED_HOT_BLOCKS];
        private int count;
        private int centreX = Integer.MIN_VALUE;
        private int centreZ = Integer.MIN_VALUE;
        private long scannedMs;

        void clear() {
            count = 0;
            centreX = Integer.MIN_VALUE;
        }
    }

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("ThermalEntityParams", UniformType.UNIFORM_BUFFER)
            .build();

    public static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/thermal_entity"))
                    .withVertexShader(ModernWarfare.id("core/thermal_entity"))
                    .withFragmentShader(ModernWarfare.id("core/thermal_entity"))
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                    .withBindGroupLayout(LAYOUT)
                    .withCull(false)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                    .build());

    private static final ByteBuffer UBO_STAGING = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private static ByteBuffer vertexStaging = ByteBuffer.allocateDirect(INITIAL_VBO_BYTES).order(ByteOrder.nativeOrder());
    private static final float[] MAT_FLOATS = new float[16];
    private static final PoseStack POSE_STACK = new PoseStack();
    private static final ThermalMaskCollector COLLECTOR = new ThermalMaskCollector();

    private ThermalEntityMaskRenderer() {
    }

    public static void register() {
        // Static initializer registers PIPELINE with RenderPipelines.
    }

    /**
     * Rasterizes all visible thermal entities into an offscreen mask texture matching
     * {@code (width, height)}, depth-tested against {@code sceneDepthView}, and returns the mask
     * texture view (or {@code null} if allocation failed).
     */
    @Nullable
    public static GpuTextureView renderEntityMask(
            ThermalView view,
            Minecraft mc,
            ClientLevel level,
            CameraRenderState camState,
            Matrix4f viewProj,
            Vec3 camPos,
            Vec3 lookDir,
            float partialTick,
            float ambientC,
            GpuTextureView sceneDepthView,
            int width,
            int height) {

        TextureTarget localMask = view.target("Thermal Entity Mask", width, height);
        GpuTextureView maskView = localMask.getColorTextureView();
        if (maskView == null) {
            return null;
        }

        // Collect all visible entity meshes into vertexStaging
        vertexStaging.clear();
        COLLECTOR.reset();

        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        Entity camEntity = mc.getCameraEntity();
        boolean firstPerson = view.ownEyes && mc.options.getCameraType().isFirstPerson();

        double entityRange = view.entityRange;
        AABB box = new AABB(
                camPos.x - entityRange, camPos.y - 96.0, camPos.z - entityRange,
                camPos.x + entityRange, camPos.y + 128.0, camPos.z + entityRange
        );

        for (Entity entity : level.getEntities((Entity) null, box, Entity::isAlive)) {
            if (entity.isInvisible() || (firstPerson && entity == camEntity)) {
                continue;
            }
            float tempC = ClientThermalWorld.classifyEntityMaskTempC(entity, ambientC, partialTick);
            if (Float.isNaN(tempC)) {
                continue;
            }
            double ex = Mth.lerp(partialTick, entity.xo, entity.getX());
            double ey = Mth.lerp(partialTick, entity.yo, entity.getY());
            double ez = Mth.lerp(partialTick, entity.zo, entity.getZ());
            double rx = ex - camPos.x;
            double ry = ey - camPos.y;
            double rz = ez - camPos.z;
            double distSq = rx * rx + ry * ry + rz * rz;
            if (distSq > entityRange * entityRange) {
                continue;
            }
            // Skip sub-pixel tiny distant mobs to save laptop CPU/GPU draw cost
            if (view.ownEyes && distSq > 58.0 * 58.0 && entity.getBbHeight() < 0.75f && tempC < 120.0f) {
                continue;
            }
            // Cheap frustum half-space reject (keep generous 4m margin for large/close models)
            if (rx * lookDir.x + ry * lookDir.y + rz * lookDir.z < -4.0) {
                continue;
            }

            byte rByte = (byte) Mth.clamp(Math.round(ThermalPalette.encodeVoxelTemp(tempC) * 255.0f), 0, 255);
            byte gByte = (byte) (tempC > 180.0f ? 220 : (tempC > 60.0f ? 90 : 25));
            COLLECTOR.beginEntity(rByte, gByte);

            try {
                EntityRenderState state = dispatcher.extractEntity(entity, partialTick);
                POSE_STACK.pushPose();
                dispatcher.submit(state, camState, rx, ry, rz, POSE_STACK, COLLECTOR);
                POSE_STACK.popPose();
            } catch (Exception ignored) {
                while (!POSE_STACK.isEmpty()) {
                    POSE_STACK.popPose();
                }
            } finally {
                COLLECTOR.endEntity();
            }
        }

        // 2. Rasterize nearby hot block-entities (running radars, generators, furnaces, campfires)
        int camCX = ((int) Math.floor(camPos.x)) >> 4;
        int camCZ = ((int) Math.floor(camPos.z)) >> 4;
        double blockRangeSq = view.blockRange * view.blockRange;
        view.forEachChunk(level, camCX, camCZ, chunk -> {
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                BlockState state = be.getBlockState();
                float tempC = ClientThermalWorld.classifyHotBlockEntityTempC(state);
                if (Float.isNaN(tempC)) {
                    continue;
                }
                var pos = be.getBlockPos();
                double rx = pos.getX() + 0.5 - camPos.x;
                double ry = pos.getY() + 0.5 - camPos.y;
                double rz = pos.getZ() + 0.5 - camPos.z;
                if (rx * rx + ry * ry + rz * rz > blockRangeSq) {
                    continue;
                }
                if (rx * lookDir.x + ry * lookDir.y + rz * lookDir.z < -2.0) {
                    continue;
                }
                var shape = state.getShape(level, pos);
                AABB b = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
                float x0 = (float) (pos.getX() + b.minX - camPos.x - 0.002);
                float y0 = (float) (pos.getY() + b.minY - camPos.y - 0.002);
                float z0 = (float) (pos.getZ() + b.minZ - camPos.z - 0.002);
                float x1 = (float) (pos.getX() + b.maxX - camPos.x + 0.002);
                float y1 = (float) (pos.getY() + b.maxY - camPos.y + 0.002);
                float z1 = (float) (pos.getZ() + b.maxZ - camPos.z + 0.002);

                byte rByte = (byte) Mth.clamp(Math.round(ThermalPalette.encodeVoxelTemp(tempC) * 255.0f), 0, 255);
                byte gByte = (byte) (tempC >= 400.0f ? 225 : (tempC >= 200.0f ? 155 : (tempC >= 110.0f ? 100 : 55)));
                emitBox(x0, y0, z0, x1, y1, z1, rByte, gByte);
            }
        });

        // 3. Fast palette-filtered scan for nearby hot non-BlockEntity blocks (charred logs, lava,
        //    fire, magma, torches, lanterns, candles, lit lamps) cached ~2x/sec (<0.05 ms on laptops)
        HotBlocks hot = view.hotBlocks;
        refreshHotBlocks(view, level, camCX, camCZ);
        for (int i = 0; i < hot.count; i++) {
            double rx = hot.x[i] + 0.5 - camPos.x;
            double ry = hot.y[i] + 0.5 - camPos.y;
            double rz = hot.z[i] + 0.5 - camPos.z;
            if (rx * rx + ry * ry + rz * rz > blockRangeSq) {
                continue;
            }
            if (rx * lookDir.x + ry * lookDir.y + rz * lookDir.z < -2.0) {
                continue;
            }
            float x0 = (float) (hot.x[i] + hot.minX[i] - camPos.x - 0.002);
            float y0 = (float) (hot.y[i] + hot.minY[i] - camPos.y - 0.002);
            float z0 = (float) (hot.z[i] + hot.minZ[i] - camPos.z - 0.002);
            float x1 = (float) (hot.x[i] + hot.maxX[i] - camPos.x + 0.002);
            float y1 = (float) (hot.y[i] + hot.maxY[i] - camPos.y + 0.002);
            float z1 = (float) (hot.z[i] + hot.maxZ[i] - camPos.z + 0.002);
            emitBox(x0, y0, z0, x1, y1, z1, hot.r[i], hot.g[i]);
        }

        int byteCount = vertexStaging.position();
        int vertexCount = byteCount / BYTES_PER_VERTEX;
        vertexStaging.flip();

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if (vertexCount < 3) {
            // Clear mask cleanly to transparent black (zero entities in view)
            var maskColorTex = localMask.getColorTexture();
            if (maskColorTex != null) {
                encoder.clearColorTexture(maskColorTex, CLEAR_ZERO);
            }
            return maskView;
        }

        GpuBuffer localUbo = view.buffer("Thermal Entity UBO", GpuBuffer.USAGE_UNIFORM, 64L);
        GpuBuffer localVbo = view.buffer("Thermal Entity VBO", GpuBuffer.USAGE_VERTEX,
                Math.min(MAX_VBO_BYTES, Math.max(INITIAL_VBO_BYTES, byteCount * (byteCount > INITIAL_VBO_BYTES ? 2L : 1L))));

        viewProj.get(MAT_FLOATS);
        UBO_STAGING.clear();
        for (int i = 0; i < 16; i++) {
            UBO_STAGING.putFloat(MAT_FLOATS[i]);
        }
        UBO_STAGING.flip();

        encoder.writeToBuffer(localUbo.slice(), UBO_STAGING);
        encoder.writeToBuffer(localVbo.slice(0, byteCount), vertexStaging);

        try (RenderPass pass = encoder.createRenderPass(
                () -> "ModernWarfare Thermal Entity Mask",
                maskView,
                Optional.of(CLEAR_ZERO),
                sceneDepthView,
                OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("ThermalEntityParams", localUbo.slice());
            pass.setVertexBuffer(0, localVbo.slice(0, byteCount));
            pass.draw(vertexCount, 1, 0, 0);
        }
        return maskView;
    }

    private static void ensureStagingCapacity(int extraBytes) {
        if (vertexStaging.remaining() >= extraBytes) {
            return;
        }
        int needed = vertexStaging.position() + extraBytes;
        if (needed > MAX_VBO_BYTES) {
            return;
        }
        int nextCap = Math.min(MAX_VBO_BYTES, Math.max(vertexStaging.capacity() * 2, needed + 65536));
        ByteBuffer grown = ByteBuffer.allocateDirect(nextCap).order(ByteOrder.nativeOrder());
        vertexStaging.flip();
        grown.put(vertexStaging);
        vertexStaging = grown;
    }

    private static void refreshHotBlocks(ThermalView view, ClientLevel level, int camCX, int camCZ) {
        HotBlocks hot = view.hotBlocks;
        long nowMs = System.currentTimeMillis();
        if (hot.centreX == camCX && hot.centreZ == camCZ && (nowMs - hot.scannedMs) < 450L) {
            return;
        }
        hot.centreX = camCX;
        hot.centreZ = camCZ;
        hot.scannedMs = nowMs;
        hot.count = 0;
        view.forEachChunk(level, camCX, camCZ, chunk -> findHotBlocks(hot, level, chunk));
    }

    private static void findHotBlocks(HotBlocks hot, ClientLevel level, LevelChunk chunk) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            var section = sections[s];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(ClientThermalWorld::isHotNonBlockEntity)) {
                continue;
            }
            int baseY = (level.getMinSectionY() + s) << 4;
            for (int i = 0; i < 4096; i++) {
                if (hot.count >= MAX_CACHED_HOT_BLOCKS) {
                    return;
                }
                int lx = i & 15;
                int lz = i >> 4 & 15;
                int ly = i >> 8;
                BlockState st = section.getBlockState(lx, ly, lz);
                float tempC = ClientThermalWorld.classifyHotNonBlockEntityTempC(st);
                if (!Float.isNaN(tempC)) {
                    pos.set(chunk.getPos().getMinBlockX() + lx, baseY + ly, chunk.getPos().getMinBlockZ() + lz);
                    addHotBlock(hot, level, pos, st, tempC);
                }
            }
        }
    }

    private static void addHotBlock(HotBlocks hot, ClientLevel level, BlockPos pos, BlockState st, float tempC) {
        int idx = hot.count++;
        hot.x[idx] = pos.getX();
        hot.y[idx] = pos.getY();
        hot.z[idx] = pos.getZ();
        hot.r[idx] = (byte) Mth.clamp(Math.round(ThermalPalette.encodeVoxelTemp(tempC) * 255.0f), 0, 255);
        hot.g[idx] = (byte) (tempC >= 450.0f ? 245 : (tempC >= 200.0f ? 175 : (tempC >= 110.0f ? 115 : 65)));
        var shape = st.getShape(level, pos);
        // Fire / lava fluid: snug cube volume
        AABB b = shape.isEmpty() ? new AABB(0.05, 0.0, 0.05, 0.95, 0.90, 0.95) : shape.bounds();
        hot.minX[idx] = (float) b.minX;
        hot.minY[idx] = (float) b.minY;
        hot.minZ[idx] = (float) b.minZ;
        hot.maxX[idx] = (float) b.maxX;
        hot.maxY[idx] = (float) b.maxY;
        hot.maxZ[idx] = (float) b.maxZ;
    }

    private static void emitBox(
            float x0, float y0, float z0, float x1, float y1, float z1, byte rByte, byte gByte) {
        int bytesNeeded = 36 * BYTES_PER_VERTEX;
        ensureStagingCapacity(bytesNeeded);
        if (vertexStaging.remaining() < bytesNeeded) {
            return;
        }
        // 6 faces x 2 triangles
        emitQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, rByte, gByte); // +Z
        emitQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, rByte, gByte); // -Z
        emitQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, rByte, gByte); // +X
        emitQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, rByte, gByte); // -X
        emitQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, rByte, gByte); // +Y
        emitQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, rByte, gByte); // -Y
    }

    private static void emitQuad(
            float ax, float ay, float az, float bx, float by, float bz,
            float cx, float cy, float cz, float dx, float dy, float dz,
            byte rByte, byte gByte) {
        putRawVert(ax, ay, az, rByte, gByte);
        putRawVert(bx, by, bz, rByte, gByte);
        putRawVert(cx, cy, cz, rByte, gByte);
        putRawVert(ax, ay, az, rByte, gByte);
        putRawVert(cx, cy, cz, rByte, gByte);
        putRawVert(dx, dy, dz, rByte, gByte);
    }

    private static void putRawVert(float x, float y, float z, byte rByte, byte gByte) {
        vertexStaging.putFloat(x);
        vertexStaging.putFloat(y);
        vertexStaging.putFloat(z);
        vertexStaging.put(rByte);
        vertexStaging.put(gByte);
        vertexStaging.put((byte) 255);
        vertexStaging.put((byte) 255);
    }

    /** Captures only solid 3D model geometry emitted by {@link EntityRenderDispatcher#submit}. */
    private static final class ThermalMaskCollector implements SubmitNodeCollector {

        private final ThermalVertexConsumer consumer = new ThermalVertexConsumer();

        void reset() {
            consumer.reset();
        }

        void beginEntity(byte rTemp, byte gGlow) {
            consumer.beginEntity(rTemp, gGlow);
        }

        void endEntity() {
            consumer.flushTrailing();
        }

        @Override
        public OrderedSubmitNodeCollector order(int order) {
            return this;
        }

        @Override
        public <S> void submitModel(Model<? super S> model, S state, PoseStack poseStack, RenderType renderType,
                                    int packedLight, int packedOverlay, int color,
                                    @Nullable UvMapping uvMapping, int outlineColor) {
            model.setupAnim(state);
            model.renderToBuffer(poseStack, consumer, packedLight, packedOverlay, -1);
            consumer.flushTrailing();
        }

        @Override
        public void submitCustomGeometry(PoseStack poseStack, RenderType renderType,
                                         CustomGeometryRenderer renderer) {
            renderer.render(poseStack.last(), consumer);
            consumer.flushTrailing();
        }

        // Non-body overlays (shadows, name tags, text, flames, leashes, held items) are intentionally skipped
        @Override
        public void submitShadow(PoseStack poseStack, float radius, List<EntityRenderState.ShadowPiece> pieces) {}

        @Override
        public void submitNameTag(PoseStack poseStack, Vec3 offset, int yOffset, Component text,
                                  boolean seeThrough, int light, CameraRenderState camera) {}

        @Override
        public void submitText(PoseStack poseStack, float x, float y, FormattedCharSequence text,
                               boolean dropShadow, Font.DisplayMode mode, int light, int color,
                               int bgColor, int outlineColor) {}

        @Override
        public void submitTextBackground(PoseStack poseStack, float x, float y, float w, float h,
                                         int light, Font.DisplayMode mode, int color) {}

        @Override
        public void submitFlame(PoseStack poseStack, EntityRenderState state, Quaternionf rotation) {}

        @Override
        public void submitLeash(PoseStack poseStack, EntityRenderState.LeashState state) {}

        @Override
        public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack poseStack,
                                               RenderType renderType, int packedLight, int packedOverlay,
                                               int color, ModelFeatureRenderer.CrumblingOverlay overlay) {}

        @Override
        public void submitMovingBlock(PoseStack poseStack, MovingBlockRenderState state, int light) {}

        @Override
        public void submitBlockModel(PoseStack poseStack, RenderType renderType,
                                     List<BlockStateModelPart> parts, int[] tints, int light, int overlay, int outline) {}

        @Override
        public void submitBreakingBlockModel(PoseStack poseStack, List<BlockStateModelPart> parts,
                                             int progress, boolean breakable) {}

        @Override
        public void submitShapeOutline(PoseStack poseStack, VoxelShape shape, RenderType renderType,
                                       int color, float lineWidth, boolean depthTest) {}

        @Override
        public void submitItem(PoseStack poseStack, ItemDisplayContext displayContext, int light, int overlay,
                               int outline, int[] tints, ItemQuads quads, ItemStackRenderState.FoilType foil) {}

        @Override
        public void submitQuadParticleGroup(QuadParticleRenderState state) {}

        @Override
        public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera,
                                          boolean alwaysOnTop) {}
    }

    /** Triangulates incoming entity quads (4 verts -> 2 triangles) straight into {@link #vertexStaging}. */
    private static final class ThermalVertexConsumer implements VertexConsumer {
        private final float[] qx = new float[4];
        private final float[] qy = new float[4];
        private final float[] qz = new float[4];
        private int count = 0;
        private byte curR = 0;
        private byte curG = 0;
        private int lastAlpha = 255;

        void reset() {
            count = 0;
            lastAlpha = 255;
        }

        void beginEntity(byte rTemp, byte gGlow) {
            count = 0;
            curR = rTemp;
            curG = gGlow;
            lastAlpha = 255;
        }

        void flushTrailing() {
            if (count == 3) {
                emitTri(0, 1, 2);
            }
            count = 0;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            qx[count] = x;
            qy[count] = y;
            qz[count] = z;
            count++;
            if (count == 4) {
                emitTri(0, 1, 2);
                emitTri(0, 2, 3);
                count = 0;
            }
            return this;
        }

        private void emitTri(int i0, int i1, int i2) {
            if (lastAlpha <= 0) {
                return;
            }
            int bytesNeeded = 3 * BYTES_PER_VERTEX;
            ensureStagingCapacity(bytesNeeded);
            if (vertexStaging.remaining() < bytesNeeded) {
                return;
            }
            putVert(i0);
            putVert(i1);
            putVert(i2);
        }

        private void putVert(int idx) {
            vertexStaging.putFloat(qx[idx]);
            vertexStaging.putFloat(qy[idx]);
            vertexStaging.putFloat(qz[idx]);
            vertexStaging.put(curR);
            vertexStaging.put(curG);
            vertexStaging.put((byte) 255);
            vertexStaging.put((byte) 255);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            this.lastAlpha = a;
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            this.lastAlpha = (color >>> 24) & 0xFF;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.lastAlpha = Math.max(this.lastAlpha, 1);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            this.lastAlpha = Math.max(this.lastAlpha, 1);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            this.lastAlpha = Math.max(this.lastAlpha, 1);
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            this.lastAlpha = Math.max(this.lastAlpha, 1);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            this.lastAlpha = Math.max(this.lastAlpha, 1);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            this.lastAlpha = Math.max(this.lastAlpha, 1);
            return this;
        }
    }
}
