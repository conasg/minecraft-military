package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One place thermal vision is being looked from: the player's own view, or a camera's. Each keeps its own
 * exposure, scratch pictures and list of hot blocks, so several can be drawn in one frame.
 */
public final class ThermalView implements AutoCloseable {

    private static final int EYE_CHUNK_RADIUS = 5; // +/- 80 blocks
    private static final double EYE_ENTITY_RANGE = 112.0;
    private static final double EYE_BLOCK_RANGE = 84.0;

    public static final ThermalView PLAYER = new ThermalView(true);

    /** Whether this is the player's own view, which leaves out their own body and shows their hands. */
    final boolean ownEyes;
    double entityRange = EYE_ENTITY_RANGE;
    double blockRange = EYE_BLOCK_RANGE;
    @Nullable
    private CameraView camera;

    final ThermalEntityMaskRenderer.HotBlocks hotBlocks = new ThermalEntityMaskRenderer.HotBlocks();
    ThermalSignatureModel.SensorFrameParams frame =
            new ThermalSignatureModel.SensorFrameParams(15f, -15f, 5f, 45f, 0f, 0f, 0.1f);
    /** Negative until the first frame. */
    float hottestC = -1f;

    private final Map<String, TextureTarget> targets = new HashMap<>();
    private final Map<String, GpuBuffer> buffers = new HashMap<>();

    private ThermalView(boolean ownEyes) {
        this.ownEyes = ownEyes;
    }

    public static ThermalView forCamera() {
        return new ThermalView(false);
    }

    /** Points a camera's view, so heat is looked for as far as it can see and nowhere else. */
    public void lookFrom(CameraView view) {
        camera = view;
        entityRange = view.range();
        blockRange = view.range();
    }

    void forEachChunk(ClientLevel level, int centreX, int centreZ, Consumer<LevelChunk> action) {
        CameraView view = camera;
        if (view != null) {
            for (CameraView.Chunk c : view.chunks(level.getMinY(), level.getMaxY())) {
                visit(level, c.x(), c.z(), action);
            }
            return;
        }
        for (int z = centreZ - EYE_CHUNK_RADIUS; z <= centreZ + EYE_CHUNK_RADIUS; z++) {
            for (int x = centreX - EYE_CHUNK_RADIUS; x <= centreX + EYE_CHUNK_RADIUS; x++) {
                visit(level, x, z, action);
            }
        }
    }

    private static void visit(ClientLevel level, int x, int z, Consumer<LevelChunk> action) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
        if (chunk != null) {
            action.accept(chunk);
        }
    }

    void forget() {
        hottestC = -1f;
        hotBlocks.clear();
    }

    TextureTarget target(String name, int width, int height) {
        TextureTarget existing = targets.get(name);
        if (existing != null && existing.width == width && existing.height == height) {
            return existing;
        }
        if (existing != null) {
            existing.destroyBuffers();
        }
        TextureTarget fresh = new TextureTarget("ModernWarfare " + name, width, height, GpuFormat.RGBA8_UNORM, null);
        targets.put(name, fresh);
        return fresh;
    }

    /** A buffer of at least this many bytes. */
    GpuBuffer buffer(String name, int usage, long bytes) {
        GpuBuffer existing = buffers.get(name);
        if (existing != null && existing.size() >= bytes) {
            return existing;
        }
        if (existing != null) {
            existing.close();
        }
        GpuBuffer fresh = RenderSystem.getDevice().createBuffer(() -> "ModernWarfare " + name,
                usage | GpuBuffer.USAGE_COPY_DST, bytes);
        buffers.put(name, fresh);
        return fresh;
    }

    @Override
    public void close() {
        targets.values().forEach(TextureTarget::destroyBuffers);
        targets.clear();
        buffers.values().forEach(GpuBuffer::close);
        buffers.clear();
    }
}
