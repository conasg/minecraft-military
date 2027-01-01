package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.overpressure.mc.client.BlastPostEffect;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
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
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The light of flares, laid over the finished picture, so that it works with any shader pack. {@link FlareLand} is where its
 * shadows come from.
 */
public final class FlareLight {

    /** The shader has these numbers too. */
    private static final int SHOWN = 4;
    /** How many blocks before a camera that looks level the middle of its map is. */
    private static final double AHEAD = 90;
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
    /** Round the player. Each camera has its own. */
    private static final FlareLand LAND = new FlareLand();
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
        ResourceLoader loader = ResourceLoader.get(PackType.CLIENT_RESOURCES);
        Identifier warmUp = ModernWarfare.id("flare_shader");
        loader.registerReloadListener(warmUp, (ResourceManagerReloadListener) resources -> warmUp());
        loader.addListenerOrdering(ResourceReloaderKeys.Client.SHADERS, warmUp);
    }

    /** Draws a few dots while the game loads. The graphics driver only builds the shader then, and the first flare would stop the game for that. */
    private static void warmUp() {
        TextureTarget any = new TextureTarget("Flare Warm-up", 8, 8, GpuFormat.RGBA8_UNORM, null);
        TextureTarget onto = new TextureTarget("Flare Warm-up Screen", 8, 8, GpuFormat.RGBA8_UNORM, null);
        ByteBuffer nothing = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
        new Matrix4f().get(0, nothing);
        try (GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Flare Warm-up", GpuBuffer.USAGE_UNIFORM, nothing)) {
            GpuTextureView from = any.getColorTextureView();
            GpuTextureView to = onto.getColorTextureView();
            if (from != null && to != null) {
                pass(RenderSystem.getDevice().createCommandEncoder(), to, from, from, from, buffer);
            }
        } finally {
            any.destroyBuffers();
            onto.destroyBuffers();
        }
    }

    private static void pass(CommandEncoder encoder, GpuTextureView onto, GpuTextureView scene, GpuTextureView depth, GpuTextureView map, GpuBuffer buffer) {
        try (RenderPass pass = encoder.createRenderPass(() -> "Flare Light", onto, Optional.empty())) {
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", scene, nearest);
            pass.setUniform("DepthSampler", depth, nearest);
            pass.setUniform("HeightSampler", map, nearest);
            pass.setUniform("FlareParams", buffer.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    static void forget() {
        LAND.forget();
    }

    static void tick(ClientLevel level, Vec3 eye) {
        LAND.tick(level, eye);
    }

    // --- Drawing ------------------------------------------------------------------------------

    /** Lights up the player's own view. */
    public static void apply(RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick) {
        // A thermal camera sees heat, not light
        if (ClientVision.active() == null || ClientVision.amplifiesLight()) {
            ownScene = draw(target, projection, viewRot, eye, partialTick, LAND, false, ownScene);
        }
    }

    /** Lights up a camera's picture. The camera keeps {@code land} for its shadows. */
    public static void applyRemote(RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick, FlareLand land) {
        ClientLevel level = Minecraft.getInstance().level;
        List<FlareSights.Shining> all = FlareSights.shining(partialTick);
        if (level == null || all.isEmpty()) {
            land.forget();
            return;
        }
        land.tick(level, middleOf(level, viewRot, eye));
        feedScene = draw(target, projection, viewRot, eye, partialTick, land, true, feedScene);
    }

    /** About where a camera looks at the ground. One that looks far into the distance gets what is before it. */
    private static Vec3 middleOf(ClientLevel level, Matrix4f viewRot, Vec3 eye) {
        Vector3f look = viewRot.transpose(new Matrix4f()).transformDirection(new Vector3f(0, 0, -1));
        LevelChunk chunk = level.getChunkSource().getChunkNow(Mth.floor(eye.x) >> 4, Mth.floor(eye.z) >> 4);
        double ground = chunk == null ? level.getSeaLevel() : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(eye.x) & 15, Mth.floor(eye.z) & 15);
        double above = Math.max(2, eye.y - ground);
        double flat = Math.hypot(look.x, look.z);
        double far = look.y < -0.01 ? Math.min(AHEAD + above, above * flat / -look.y) : AHEAD;
        return flat < 1e-3 ? eye : eye.add(look.x / flat * far, 0, look.z / flat * far);
    }

    /** @return the copy of the scene, to use again */
    @Nullable
    private static TextureTarget draw(RenderTarget target, Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick, FlareLand land, boolean remote,
                                      @Nullable TextureTarget old) {
        List<FlareSights.Shining> near = FlareSights.shining(partialTick).stream()
                .sorted(Comparator.comparingDouble(one -> one.at().distanceTo(eye) - one.reach())).limit(SHOWN).toList();
        GpuTextureView map = (land.isWhole() ? land : LAND).view();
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
        fill(near, projection, viewRot, eye, target, land);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(color, copy, 0, 0, 0, 0, 0, target.width, target.height);
        encoder.writeToBuffer(buffer.slice(), STAGING);
        pass(encoder, view, copyView, depth, map, buffer);
        return scene;
    }

    private static void fill(List<FlareSights.Shining> near, Matrix4f projection, Matrix4f viewRot, Vec3 eye, RenderTarget target, FlareLand land) {
        ClientLevel level = Minecraft.getInstance().level;
        float day = level == null ? 0 : Math.clamp(1.0f - level.getSkyDarken() / 11.0f, 0.0f, 1.0f);
        STAGING.clear();
        new Matrix4f(projection).mul(viewRot).invert().get(0, STAGING);
        STAGING.position(64);
        STAGING.putFloat(target.width).putFloat(target.height)
                .putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0).putFloat(near.size());
        STAGING.putFloat((float) (eye.x - land.firstX())).putFloat((float) eye.y).putFloat((float) (eye.z - land.firstZ())).putFloat(land.highest());
        STAGING.putFloat(land.isWhole() ? 1 : 0).putFloat(1 - 0.93f * day).putFloat(0).putFloat(0);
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
