package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import com.conasg.modernwarfare.mc.client.thermal.ThermalView;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** One camera's live picture: the land it shows, ready to draw, and the texture it is drawn to. */
final class CameraFeed implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger("modern_warfare/cctv");

    /** Triangles of one section on the graphics card. */
    record Mesh(GpuBuffer vertices, int vertexCount) {
    }

    private record Built(long section, long version, Map<ChunkSectionLayer, ByteBuffer> layers) {
    }

    private static final class FeedTexture extends AbstractTexture {
        FeedTexture(TextureTarget target) {
            this.texture = target.getColorTexture();
            this.textureView = target.getColorTextureView();
        }

        @Override
        public void close() {
            // The feed owns the picture and frees it.
            this.texture = null;
            this.textureView = null;
        }
    }

    private static final int PICTURE_HEIGHT = 360;
    private static final int BUILDS_AT_ONCE = 6;
    /** Wait for a burst of neighbouring sections to arrive before building, so each is built once. */
    private static final long SETTLE_NANOS = 60_000_000L;

    final int id;
    final BlockPos camera;
    final ClientLevel level;
    final BlockPos origin;
    final TextureTarget picture;
    final Identifier textureId;
    final Map<Long, Map<ChunkSectionLayer, Mesh>> meshes = new HashMap<>();
    /** Kept while the feed is open, so switching back and forth does not start its exposure again. */
    final ThermalView thermal = ThermalView.forCamera();
    CameraView view;
    FeedPayloads.Status status;
    long lastDrawn;
    long lastShown = System.nanoTime();
    boolean hasPicture;

    /** The view with a margin, so turning does not run into land that is not built yet. */
    private CameraView ready;
    private final Set<Long> chunks = new HashSet<>();
    private final Map<Long, Long> stale = new HashMap<>();
    /** Which build of a section is wanted. Absent when it is out of date or was never built. */
    private final Map<Long, Long> versions = new HashMap<>();
    private long nextVersion = 1;
    private final ConcurrentLinkedQueue<Built> built = new ConcurrentLinkedQueue<>();
    private int building;
    private boolean closed;

    CameraFeed(FeedPayloads.View start, ClientLevel level) {
        this.id = start.feedId();
        this.camera = start.camera();
        this.view = start.view();
        this.ready = view.withMargin();
        this.status = start.status();
        this.level = level;
        this.origin = BlockPos.containing(view.pos().x(), view.pos().y(), view.pos().z());
        int width = Math.clamp(Math.round(PICTURE_HEIGHT * view.aspect()), 64, 1280);
        this.picture = new TextureTarget("ModernWarfare Camera Feed", width, PICTURE_HEIGHT,
                GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        this.textureId = ModernWarfare.id("dynamic/camera_feed_" + id);
        Minecraft.getInstance().getTextureManager().register(textureId, new FeedTexture(picture));
        aim(start);
    }

    /** Re-aims the camera, keeping the land that is still in or near the picture. */
    void aim(FeedPayloads.View p) {
        view = p.view();
        status = p.status();
        ready = view.withMargin();
        thermal.lookFrom(view);
        chunks.clear();
        for (CameraView.Chunk c : ready.chunks(level.getMinY(), level.getMaxY())) {
            chunks.add(ChunkPos.pack(c.x(), c.z()));
        }
        // Changes to land the server no longer sends would be missed, so forget it.
        versions.keySet().removeIf(this::isElsewhere);
        stale.keySet().removeIf(this::isElsewhere);
        meshes.entrySet().removeIf(e -> {
            boolean gone = isElsewhere(e.getKey());
            if (gone) {
                e.getValue().values().forEach(m -> m.vertices.close());
            }
            return gone;
        });
        long now = System.nanoTime();
        for (long key : chunks) {
            int x = ChunkPos.getX(key);
            int z = ChunkPos.getZ(key);
            for (int y = level.getMinSectionY(); y <= level.getMaxSectionY(); y++) {
                long section = SectionPos.asLong(x, y, z);
                if (!versions.containsKey(section) && isNearPicture(x, y, z)) {
                    stale.putIfAbsent(section, now);
                }
            }
        }
    }

    boolean wantsChunk(int x, int z) {
        return chunks.contains(ChunkPos.pack(x, z));
    }

    void onSectionChanged(int x, int y, int z) {
        if (y < level.getMinSectionY() || y > level.getMaxSectionY() || !wantsChunk(x, z)) {
            return;
        }
        long section = SectionPos.asLong(x, y, z);
        if (isNearPicture(x, y, z)) {
            stale.put(section, System.nanoTime());
        } else {
            versions.remove(section); // Built again when the camera turns to it.
        }
    }

    private boolean isNearPicture(int x, int y, int z) {
        return ready.seesBox(x * 16.0, y * 16.0, z * 16.0, x * 16.0 + 16.0, y * 16.0 + 16.0, z * 16.0 + 16.0);
    }

    private boolean isElsewhere(long section) {
        return !wantsChunk(SectionPos.x(section), SectionPos.z(section));
    }

    /** Starts builds for changed sections and takes in finished ones. Render thread only. */
    void updateMeshes() {
        for (Built b = built.poll(); b != null; b = built.poll()) {
            building--;
            if (versions.getOrDefault(b.section, 0L) == b.version) {
                upload(b);
            }
        }
        long now = System.nanoTime();
        RenderRegionCache copies = new RenderRegionCache();
        Iterator<Map.Entry<Long, Long>> it = stale.entrySet().iterator();
        while (it.hasNext() && building < BUILDS_AT_ONCE) {
            Map.Entry<Long, Long> entry = it.next();
            if (now - entry.getValue() < SETTLE_NANOS) {
                continue;
            }
            long section = entry.getKey();
            LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.x(section), SectionPos.z(section));
            if (chunk == null) {
                it.remove(); // Marked again when it arrives.
                continue;
            }
            it.remove();
            long version = nextVersion++;
            versions.put(section, version);
            if (chunk.getSection(chunk.getSectionIndexFromSectionY(SectionPos.y(section))).hasOnlyAir()
                    || isBuried(SectionPos.of(section))) {
                upload(new Built(section, version, Map.of()));
                continue;
            }
            building++;
            RenderSectionRegion region = copies.createRegion(level, section);
            Util.backgroundExecutor().execute(() -> {
                Map<ChunkSectionLayer, ByteBuffer> layers = Map.of();
                try {
                    layers = FeedMesh.build(region, section, origin);
                } catch (RuntimeException e) {
                    LOGGER.warn("Could not build a camera feed section", e);
                } finally {
                    built.add(new Built(section, version, layers));
                }
            });
        }
    }

    private void upload(Built b) {
        Map<ChunkSectionLayer, Mesh> old = meshes.remove(b.section);
        if (old != null) {
            old.values().forEach(m -> m.vertices.close());
        }
        if (b.layers.isEmpty()) {
            return;
        }
        Map<ChunkSectionLayer, Mesh> fresh = new EnumMap<>(ChunkSectionLayer.class);
        b.layers.forEach((layer, data) -> {
            int count = data.remaining() / FeedMesh.VERTEX_BYTES;
            fresh.put(layer, new Mesh(RenderSystem.getDevice().createBuffer(
                    () -> "ModernWarfare Camera Feed Land", GpuBuffer.USAGE_VERTEX, data), count));
        });
        meshes.put(b.section, fresh);
    }

    /** No light in the section or beside it: solid rock, or a sealed cave that no camera outside can see. */
    private boolean isBuried(SectionPos s) {
        return !cameraInDark() && isDark(s)
                && isDark(s.offset(0, 1, 0)) && isDark(s.offset(0, -1, 0))
                && isDark(s.offset(1, 0, 0)) && isDark(s.offset(-1, 0, 0))
                && isDark(s.offset(0, 0, 1)) && isDark(s.offset(0, 0, -1));
    }

    private boolean cameraInDark() {
        return isDark(SectionPos.of(origin));
    }

    private boolean isDark(SectionPos s) {
        return isDark(LightLayer.SKY, s) && isDark(LightLayer.BLOCK, s);
    }

    private boolean isDark(LightLayer layer, SectionPos s) {
        DataLayer data = level.getLightEngine().getLayerListener(layer).getDataLayerData(s);
        if (data == null) {
            return level.getBrightness(layer, s.center()) == 0;
        }
        if (data.isEmpty()) {
            return true;
        }
        for (byte b : data.getData()) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    void forEachBlockEntity(Consumer<BlockEntity> action) {
        for (long key : chunks) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk == null) {
                continue;
            }
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                BlockPos p = be.getBlockPos();
                if (p.equals(camera)) {
                    continue; // The lens cannot see its own housing.
                }
                if (view.seesBox(p.getX() - 2, p.getY() - 2, p.getZ() - 2, p.getX() + 3, p.getY() + 4, p.getZ() + 3)) {
                    action.accept(be);
                }
            }
        }
    }

    /** Sections in view, nearest first. */
    List<Map<ChunkSectionLayer, Mesh>> visibleMeshes(CameraView from) {
        List<Long> keys = new ArrayList<>();
        for (long key : meshes.keySet()) {
            SectionPos s = SectionPos.of(key);
            if (from.seesBox(s.minBlockX(), s.minBlockY(), s.minBlockZ(),
                    s.minBlockX() + 16.0, s.minBlockY() + 16.0, s.minBlockZ() + 16.0)) {
                keys.add(key);
            }
        }
        SectionPos home = SectionPos.of(origin);
        keys.sort(java.util.Comparator.comparingDouble(k -> SectionPos.of(k).distSqr(home)));
        List<Map<ChunkSectionLayer, Mesh>> out = new ArrayList<>(keys.size());
        for (long key : keys) {
            out.add(meshes.get(key));
        }
        return out;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        meshes.values().forEach(layers -> layers.values().forEach(m -> m.vertices.close()));
        meshes.clear();
        Minecraft.getInstance().getTextureManager().release(textureId);
        picture.destroyBuffers();
        thermal.close();
    }
}
