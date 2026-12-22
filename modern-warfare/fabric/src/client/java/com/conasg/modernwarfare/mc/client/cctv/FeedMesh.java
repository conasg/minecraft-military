package com.conasg.modernwarfare.mc.client.cctv;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3fc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumMap;
import java.util.Map;

/**
 * Turns one section of a feed's land into triangles, off the render thread. Writes its own vertices
 * instead of using the game's chunk builder, whose format Sodium and Iris replace.
 */
final class FeedMesh {

    /** Position 3f, colour 4 bytes, texture 2f, light 2 shorts: the game's POSITION_COLOR_TEX_LIGHTMAP. */
    static final int VERTEX_BYTES = 28;

    private FeedMesh() {
    }

    /**
     * @param land   the section and its neighbours, copied so any thread may read them
     * @param origin the point vertices are measured from, near the camera to keep them precise
     */
    static Map<ChunkSectionLayer, ByteBuffer> build(RenderSectionRegion land, long sectionKey, BlockPos origin) {
        Map<ChunkSectionLayer, Quads> layers = new EnumMap<>(ChunkSectionLayer.class);
        Minecraft mc = Minecraft.getInstance();
        SectionPos at = SectionPos.of(sectionKey);
        float ox = at.minBlockX() - origin.getX();
        float oy = at.minBlockY() - origin.getY();
        float oz = at.minBlockZ() - origin.getZ();
        ModelBlockRenderer blocks = new ModelBlockRenderer(true, true, mc.getBlockColors());
        FluidRenderer fluids = new FluidRenderer(mc.getModelManager().getFluidStateModelSet());
        BlockQuadOutput quadOut = (x, y, z, quad, instance) -> {
            Quads out = layers.computeIfAbsent(quad.materialInfo().layer(), l -> new Quads(ox, oy, oz));
            int glow = quad.materialInfo().lightEmission();
            for (int i = 0; i < 4; i++) {
                Vector3fc p = quad.position(i);
                long uv = quad.packedUV(i);
                out.addVertex(x + p.x(), y + p.y(), z + p.z(), instance.getColor(i),
                        UVPair.unpackU(uv), UVPair.unpackV(uv), 0,
                        instance.getLightCoordsWithEmission(i, glow), 0f, 1f, 0f);
            }
        };
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 4096; i++) {
            int x = i & 15;
            int z = (i >> 4) & 15;
            int y = i >> 8;
            BlockState state = land.getBlockState(pos.set(at.minBlockX() + x, at.minBlockY() + y, at.minBlockZ() + z));
            if (state.isAir()) {
                continue;
            }
            FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) {
                fluids.tesselate(land, pos, l -> layers.computeIfAbsent(l, k -> new Quads(ox, oy, oz)), state, fluid);
            }
            if (state.getRenderShape() == RenderShape.MODEL) {
                blocks.tesselateBlock(quadOut, x, y, z, land, pos, state,
                        mc.getModelManager().getBlockStateModelSet().get(state), state.getSeed(pos));
            }
        }
        Map<ChunkSectionLayer, ByteBuffer> out = new EnumMap<>(ChunkSectionLayer.class);
        layers.forEach((layer, quads) -> {
            if (quads.buffer.position() > 0) {
                out.put(layer, quads.buffer.flip());
            }
        });
        return out;
    }

    /** Collects vertices in a growing native buffer. Fluids call the setters; blocks use the one-shot method. */
    private static final class Quads implements VertexConsumer {
        private final float ox;
        private final float oy;
        private final float oz;
        private ByteBuffer buffer = ByteBuffer.allocateDirect(256 * VERTEX_BYTES).order(ByteOrder.nativeOrder());
        private int vertex;

        Quads(float ox, float oy, float oz) {
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (buffer.remaining() < VERTEX_BYTES) {
                ByteBuffer bigger = ByteBuffer.allocateDirect(buffer.capacity() * 2).order(ByteOrder.nativeOrder());
                bigger.put(buffer.flip());
                buffer = bigger;
            }
            vertex = buffer.position();
            buffer.putFloat(x + ox).putFloat(y + oy).putFloat(z + oz).putInt(-1).putFloat(0f).putFloat(0f).putInt(0);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            buffer.put(vertex + 12, (byte) r).put(vertex + 13, (byte) g).put(vertex + 14, (byte) b).put(vertex + 15, (byte) a);
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            buffer.putFloat(vertex + 16, u).putFloat(vertex + 20, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            buffer.putShort(vertex + 24, (short) u).putShort(vertex + 26, (short) v);
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
