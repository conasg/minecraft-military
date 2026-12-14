package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Shared generic GPU {@link DynamicTexture} cache for any multi-block wall display across Modern
 * Engineering and Modern Warfare. Auto-resizes when tiles merge/split and evicts idle displays.
 */
public final class WallDisplayCache<T extends BlockEntity & WallDisplayTile, S> {

    @FunctionalInterface
    public interface FrameRenderer<T, S> {
        void render(CrtCanvas canvas, T master, S state, double gameTime);
    }

    public static final class Surface<S> {
        public final Identifier textureId;
        public final DynamicTexture texture;
        public final CrtCanvas canvas;
        public final S state;
        long lastRenderMs;
        long lastUsedMs;

        Surface(Identifier textureId, DynamicTexture texture, CrtCanvas canvas, S state) {
            this.textureId = textureId;
            this.texture = texture;
            this.canvas = canvas;
            this.state = state;
        }

        void close() {
            Minecraft.getInstance().getTextureManager().release(textureId);
            texture.close();
        }
    }

    private final String namespace;
    private final String prefix;
    private final long frameIntervalMs;
    private final long evictAfterMs;
    private final int pixelsPerTile;
    private final int minDim;
    private final int maxW;
    private final int maxH;
    private final Supplier<S> stateFactory;
    private final Predicate<S> isFocusedPredicate;
    private final FrameRenderer<T, S> renderer;

    private final Map<BlockPos, Surface<S>> surfaces = new HashMap<>();
    private long lastEvictMs = 0L;

    public WallDisplayCache(
            String namespace,
            String prefix,
            long frameIntervalMs,
            long evictAfterMs,
            int pixelsPerTile,
            int minDim,
            int maxW,
            int maxH,
            Supplier<S> stateFactory,
            Predicate<S> isFocusedPredicate,
            FrameRenderer<T, S> renderer
    ) {
        this.namespace = namespace;
        this.prefix = prefix;
        this.frameIntervalMs = frameIntervalMs;
        this.evictAfterMs = evictAfterMs;
        this.pixelsPerTile = pixelsPerTile;
        this.minDim = minDim;
        this.maxW = maxW;
        this.maxH = maxH;
        this.stateFactory = stateFactory;
        this.isFocusedPredicate = isFocusedPredicate;
        this.renderer = renderer;
    }

    public Surface<S> getOrRender(T master, double gameTime, boolean forceRedraw) {
        BlockPos key = master.getBlockPos().immutable();
        int[] dims = computeResolution(master.displayWidth(), master.displayHeight());
        int targetW = dims[0];
        int targetH = dims[1];

        Surface<S> surface = surfaces.get(key);
        if (surface != null && (surface.canvas.width() != targetW || surface.canvas.height() != targetH)) {
            S prevState = surface.state;
            surface.close();
            surface = createSurface(key, targetW, targetH, prevState);
            surfaces.put(key, surface);
            forceRedraw = true;
        } else if (surface == null) {
            surface = createSurface(key, targetW, targetH, stateFactory.get());
            surfaces.put(key, surface);
            forceRedraw = true;
        }

        long now = System.currentTimeMillis();
        surface.lastUsedMs = now;
        if (forceRedraw || now - surface.lastRenderMs >= frameIntervalMs) {
            surface.lastRenderMs = now;
            renderer.render(surface.canvas, master, surface.state, gameTime);
            surface.canvas.flushToImage();
            surface.texture.upload();
        }

        if (now - lastEvictMs > 2_500L) {
            lastEvictMs = now;
            evictStale(now);
        }
        return surface;
    }

    public void clearAll() {
        for (Surface<S> s : surfaces.values()) {
            s.close();
        }
        surfaces.clear();
    }

    private void evictStale(long now) {
        Iterator<Map.Entry<BlockPos, Surface<S>>> it = surfaces.entrySet().iterator();
        while (it.hasNext()) {
            Surface<S> s = it.next().getValue();
            if (!isFocusedPredicate.test(s.state) && now - s.lastUsedMs > evictAfterMs) {
                s.close();
                it.remove();
            }
        }
    }

    private Surface<S> createSurface(BlockPos pos, int w, int h, S state) {
        NativeImage img = new NativeImage(w, h, false);
        DynamicTexture tex = new DynamicTexture(() -> namespace + " Display " + pos.toShortString(), img);
        String slug = (prefix + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ() + "_" + w + "x" + h)
                .replace('-', 'm');
        Identifier id = Identifier.fromNamespaceAndPath(namespace, "dynamic/" + slug);
        Minecraft.getInstance().getTextureManager().register(id, tex);
        return new Surface<>(id, tex, new CrtCanvas(img), state);
    }

    private int[] computeResolution(int tileW, int tileH) {
        int rawW = Math.max(minDim, tileW * pixelsPerTile);
        int rawH = Math.max(minDim, tileH * pixelsPerTile);
        double scale = 1.0;
        if (rawW > maxW) scale = Math.min(scale, (double) maxW / rawW);
        if (rawH > maxH) scale = Math.min(scale, (double) maxH / rawH);
        int w = Math.max(minDim, (int) Math.round(rawW * scale));
        int h = Math.max(minDim, (int) Math.round(rawH * scale));
        if (tileW != tileH) {
            double aspect = (double) tileW / tileH;
            if (aspect > 1.0) {
                h = Math.max(160, (int) Math.round(w / aspect));
            } else {
                w = Math.max(160, (int) Math.round(h * aspect));
            }
        }
        return new int[]{w, h};
    }
}
