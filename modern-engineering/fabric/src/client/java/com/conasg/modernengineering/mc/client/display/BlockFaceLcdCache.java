package com.conasg.modernengineering.mc.client.display;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Shared dynamic front-face CRT LCD cache and full-bright quad submitter for industrial machines
 * and generators (Coal Generator in Modern Engineering, Crusher/Mixer/Smelter/Centrifuge in
 * Modern Warfare).
 */
public final class BlockFaceLcdCache {

    private static final long EVICT_AFTER_MS = 15_000L;

    private final String namespace;
    private final String slugPrefix;
    private final int texW;
    private final int texH;
    private final long activeRedrawMs;
    private final Map<BlockPos, Surface> surfaces = new HashMap<>();
    private long lastEvictMs;

    public BlockFaceLcdCache(String namespace, String slugPrefix, int texW, int texH, long activeRedrawMs) {
        this.namespace = namespace;
        this.slugPrefix = slugPrefix;
        this.texW = texW;
        this.texH = texH;
        this.activeRedrawMs = activeRedrawMs;
    }

    /**
     * Fetches or redraws the cached LCD texture for {@code pos}. Redraws whenever {@code stateHash}
     * changes or {@code animate} is true and {@code activeRedrawMs} has elapsed.
     */
    public Identifier getOrUpdate(BlockPos pos, int stateHash, boolean animate, Consumer<CrtCanvas> painter) {
        BlockPos key = pos.immutable();
        Surface surface = surfaces.get(key);
        if (surface == null) {
            surface = createSurface(key);
            surfaces.put(key, surface);
        }

        long now = System.currentTimeMillis();
        surface.lastUsedMs = now;
        boolean animDue = animate && (now - surface.lastRenderMs >= activeRedrawMs);
        if (stateHash != surface.lastHash || animDue) {
            surface.lastHash = stateHash;
            surface.lastRenderMs = now;
            painter.accept(surface.canvas);
            surface.canvas.flushToImage();
            surface.texture.upload();
        }

        if (now - lastEvictMs > 3_000L) {
            lastEvictMs = now;
            evictStale(now);
        }
        return surface.textureId;
    }

    public void clearAll() {
        for (Surface s : surfaces.values()) {
            s.close();
        }
        surfaces.clear();
    }

    /** Submits a crisp full-bright CRT quad flush on the block's front face. */
    public static void submitFrontQuad(PoseStack pose, SubmitNodeCollector collector,
                                       Direction facing, Identifier textureId,
                                       float x1, float y1, float x2, float y2, float frontZ) {
        if (IrisRenderGuard.isShadowPass()) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.rotate(Axis.YP.rotationDegrees(-facing.toYRot()));
        int light = LightCoordsUtil.FULL_BRIGHT;
        collector.submitCustomGeometry(pose, RenderTypes.text(textureId), (entry, vc) ->
                quad(entry.pose(), vc, x1, y1, x2, y2, frontZ, light));
        pose.popPose();
    }

    private static void quad(Matrix4f m, VertexConsumer vc, float x1, float y1, float x2, float y2, float z, int light) {
        vc.addVertex(m, x1, y1, z).setColor(255, 255, 255, 255).setUv(0f, 1f).setLight(light);
        vc.addVertex(m, x2, y1, z).setColor(255, 255, 255, 255).setUv(1f, 1f).setLight(light);
        vc.addVertex(m, x2, y2, z).setColor(255, 255, 255, 255).setUv(1f, 0f).setLight(light);
        vc.addVertex(m, x1, y2, z).setColor(255, 255, 255, 255).setUv(0f, 0f).setLight(light);
    }

    private Surface createSurface(BlockPos pos) {
        NativeImage img = new NativeImage(texW, texH, false);
        DynamicTexture tex = new DynamicTexture(() -> namespace + " LCD " + pos.toShortString(), img);
        String slug = (slugPrefix + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ()).replace('-', 'm');
        Identifier id = Identifier.fromNamespaceAndPath(namespace, "dynamic/" + slug);
        Minecraft.getInstance().getTextureManager().register(id, tex);
        return new Surface(id, tex, new CrtCanvas(img));
    }

    private void evictStale(long now) {
        Iterator<Map.Entry<BlockPos, Surface>> it = surfaces.entrySet().iterator();
        while (it.hasNext()) {
            Surface s = it.next().getValue();
            if (now - s.lastUsedMs > EVICT_AFTER_MS) {
                s.close();
                it.remove();
            }
        }
    }

    private static final class Surface {
        final Identifier textureId;
        final DynamicTexture texture;
        final CrtCanvas canvas;
        int lastHash = Integer.MIN_VALUE;
        long lastRenderMs;
        long lastUsedMs;

        Surface(Identifier textureId, DynamicTexture texture, CrtCanvas canvas) {
            this.textureId = textureId;
            this.texture = texture;
            this.canvas = canvas;
        }

        void close() {
            Minecraft.getInstance().getTextureManager().release(textureId);
            texture.close();
        }
    }
}
