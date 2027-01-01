package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.overpressure.mc.client.BlastPostEffect;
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The light of flares, laid over the finished picture, so that it works with any shader pack. For its shadows we keep a map of how
 * high the land around the player is, and go over some of it again each tick.
 */
public final class FlareLight {

    /** The shader has these numbers too. */
    private static final int SHOWN = 4;
    private static final int SIZE = 256;
    private static final int LOWEST = 1024;
    private static final int ROWS_A_TICK = 32;
    private static final int UNIFORM_BYTES = 64 + 3 * 16 + SHOWN * 2 * 16;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("HeightSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("FlareParams", UniformType.UNIFORM_BUFFER)
            .build();
    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(ModernWarfare.id("pipeline/flare_light"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(ModernWarfare.id("post/flare_light"))
            .withBindGroupLayout(LAYOUT)
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(Optional.empty())
            .build());

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static final int[] HIGHEST = new int[SIZE];
    @Nullable
    private static DynamicTexture land;
    /** The next row of the map to look at again, or -1 if there is none yet. */
    private static int row = -1;
    private static float night;
    @Nullable
    private static GpuBuffer params;
    @Nullable
    private static TextureTarget ownScene;
    @Nullable
    private static TextureTarget feedScene;

    private FlareLight() {
    }

    /** Loading the class registers the pipeline. */
    static void register() {
        BlastPostEffect.addSolidDepthUser(FlareSights::isAny);
    }

    // --- The map ------------------------------------------------------------------------------

    static void forget() {
        row = -1;
    }

    static void tick(ClientLevel level, Vec3 eye) {
        float day = Math.clamp(1.0f - level.getSkyDarken() / 11.0f, 0.0f, 1.0f);
        night = 1.0f - 0.93f * day;
        DynamicTexture texture = land;
        if (texture == null) {
            texture = new DynamicTexture(() -> "modern_warfare_flare_land", new NativeImage(NativeImage.Format.RGBA, SIZE, SIZE, false));
            land = texture;
        }
        NativeImage image = texture.getPixels();
        if (image == null) {
            return;
        }
        int rows = row < 0 ? SIZE : ROWS_A_TICK;
        row = Math.max(0, row);
        for (int i = 0; i < rows; i++) {
            survey(level, Mth.floor(eye.x) - SIZE / 2, nearest(row, Mth.floor(eye.z)), image);
            row = (row + 1) % SIZE;
        }
        texture.upload();
    }

    /** The place that this row or column of the map stands for, out of all that share it. */
    private static int nearest(int row, int eye) {
        int first = eye - SIZE / 2;
        return first + Math.floorMod(row - first, SIZE);
    }

    private static void survey(ClientLevel level, int firstX, int z, NativeImage image) {
        int top = Integer.MIN_VALUE;
        LevelChunk chunk = null;
        for (int x = firstX; x < firstX + SIZE; x++) {
            if (x == firstX || (x & 15) == 0) {
                chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            }
            // Through leaves it shines, as they are full of holes
            int height = chunk == null ? level.getMinY() : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
            top = Math.max(top, height);
            int held = Math.clamp(height + LOWEST, 0, 65535);
            image.setPixel(x & SIZE - 1, z & SIZE - 1, 0xFF000000 | held >> 8 << 16 | (held & 0xFF) << 8);
        }
        HIGHEST[z & SIZE - 1] = top;
    }

    // --- Drawing ------------------------------------------------------------------------------

    /** Lights up the player's own view. */
    public static void apply(RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick) {
        // A thermal camera sees heat, not light
        if (ClientVision.active() == null || ClientVision.amplifiesLight()) {
            ownScene = draw(target, projection, viewRot, eye, partialTick, false, ownScene);
        }
    }

    /** Lights up a camera's picture. Nobody keeps a map of the land there, so nothing casts a shadow. */
    public static void applyRemote(RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick) {
        feedScene = draw(target, projection, viewRot, eye, partialTick, true, feedScene);
    }

    /** @return the copy of the scene, to use again */
    @Nullable
    private static TextureTarget draw(RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick, boolean remote,
                                      @Nullable TextureTarget old) {
        List<FlareSights.Shining> near = FlareSights.shining(partialTick).stream()
                .sorted(Comparator.comparingDouble(one -> one.at().distanceTo(eye) - one.reach())).limit(SHOWN).toList();
        DynamicTexture map = land;
        GpuTexture color = target.getColorTexture();
        GpuTextureView view = target.getColorTextureView();
        GpuTextureView solid = BlastPostEffect.solidDepth(remote);
        GpuTextureView depth = solid == null ? target.getDepthTextureView() : solid;
        if (near.isEmpty() || map == null || color == null || view == null || depth == null) {
            return old;
        }
        TextureTarget scene = old;
        if (scene == null || scene.width != target.width || scene.height != target.height) {
            if (scene != null) {
                scene.destroyBuffers();
            }
            scene = new TextureTarget("Flare Scene", target.width, target.height, GpuFormat.RGBA8_UNORM, null);
        }
        GpuTexture copy = scene.getColorTexture();
        GpuTextureView copyView = scene.getColorTextureView();
        if (copy == null || copyView == null) {
            return scene;
        }
        GpuBuffer buffer = params;
        if (buffer == null) {
            buffer = RenderSystem.getDevice().createBuffer(() -> "Flare Params", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UNIFORM_BYTES);
            params = buffer;
        }
        fill(near, projection, viewRot, eye, target, !remote && row >= 0);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(color, copy, 0, 0, 0, 0, 0, target.width, target.height);
        encoder.writeToBuffer(buffer.slice(), STAGING);
        try (RenderPass pass = encoder.createRenderPass(() -> "Flare Light", view, Optional.empty())) {
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", copyView, nearest);
            pass.setUniform("DepthSampler", depth, nearest);
            pass.setUniform("HeightSampler", map.getTextureView(), nearest);
            pass.setUniform("FlareParams", buffer.slice());
            pass.draw(3, 1, 0, 0);
        }
        return scene;
    }

    private static void fill(List<FlareSights.Shining> near, Matrix4f projection, Matrix4f viewRot, Vec3 eye, RenderTarget target, boolean mapped) {
        int top = Integer.MIN_VALUE;
        for (int one : HIGHEST) {
            top = Math.max(top, one);
        }
        STAGING.clear();
        new Matrix4f(projection).mul(viewRot).invert().get(0, STAGING);
        STAGING.position(64);
        STAGING.putFloat(target.width).putFloat(target.height)
                .putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0).putFloat(near.size());
        STAGING.putFloat((float) (eye.x - Math.floor(eye.x / SIZE) * SIZE)).putFloat((float) eye.y).putFloat((float) (eye.z - Math.floor(eye.z / SIZE) * SIZE)).putFloat(top);
        STAGING.putFloat(mapped ? 1 : 0).putFloat(night).putFloat(0).putFloat(0);
        for (int i = 0; i < SHOWN; i++) {
            if (i >= near.size()) {
                STAGING.putLong(0).putLong(0).putLong(0).putLong(0);
                continue;
            }
            FlareSights.Shining one = near.get(i);
            Vec3 at = one.at().subtract(eye);
            STAGING.putFloat((float) at.x).putFloat((float) at.y).putFloat((float) at.z).putFloat((float) one.reach());
            STAGING.putFloat((float) one.strength()).putFloat(0).putFloat(0).putFloat(0);
        }
        STAGING.flip();
    }
}
