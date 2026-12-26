package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.LampSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The light from vehicles' head lamps, laid over the finished picture, so it works with any shader pack. Each tick we
 * feel out how far every beam gets before it meets a block, and so walls and hills cast shadows.
 */
public final class Headlights {

    /** Vehicles whose beams are followed, and how many of those one picture shows. The shader has both numbers too. */
    private static final int STRIPS = 8;
    private static final int SHOWN = 4;
    private static final int ACROSS = 64;
    private static final int DOWN = 32;
    private static final double WIDE = 0.85;
    private static final double TALL = 0.45;
    private static final double RANGE = 48;
    private static final double SEEN_FROM = 160;
    private static final int UNIFORM_BYTES = 64 + 16 + SHOWN * 7 * 16;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ReachSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("HeadlightParams", UniformType.UNIFORM_BUFFER)
            .build();
    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(ModernWarfare.id("pipeline/headlights"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(ModernWarfare.id("post/headlights"))
            .withBindGroupLayout(LAYOUT)
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(Optional.empty())
            .build());

    /** One vehicle with its lamps on, and where it was when its beams were last followed. */
    private record Beam(VehicleEntity vehicle, int strip, Vec3 from, VehicleState then, float strength) {
    }

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    private static List<Beam> beams = List.of();
    @Nullable
    private static DynamicTexture reach;
    @Nullable
    private static GpuBuffer params;
    @Nullable
    private static TextureTarget ownScene;
    @Nullable
    private static TextureTarget feedScene;

    private Headlights() {
    }

    public static void register() {
        // Loading the class registers the pipeline. The light must land on what is behind a windscreen, not on the glass
        BlastPostEffect.setSolidDepthSupplier(() -> !beams.isEmpty());
    }

    /** Follows every beam again. */
    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            beams = List.of();
            return;
        }
        List<VehicleEntity> lit = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof VehicleEntity vehicle && vehicle.isShining()) {
                lit.add(vehicle);
            }
        }
        if (lit.isEmpty()) {
            beams = List.of();
            return;
        }
        lit.sort(Comparator.comparingDouble(v -> v.distanceToSqr(mc.player)));
        DynamicTexture texture = reach;
        if (texture == null) {
            texture = new DynamicTexture(() -> "modern_warfare_headlights",
                    new NativeImage(NativeImage.Format.RGBA, ACROSS, DOWN * STRIPS, false));
            reach = texture;
        }
        NativeImage image = texture.getPixels();
        if (image == null) {
            return;
        }
        List<Beam> now = new ArrayList<>();
        for (VehicleEntity vehicle : lit.subList(0, Math.min(STRIPS, lit.size()))) {
            List<LampSpec> lamps = vehicle.spec().fittings().lamps();
            VehicleState state = vehicle.state();
            Vec3 from = state.toWorld(lamps.get(0).at().add(lamps.get(1).at()).scale(0.5));
            follow(level, state, from, image, now.size());
            now.add(new Beam(vehicle, now.size(), from, state, strength(level, from)));
        }
        texture.upload();
        beams = List.copyOf(now);
    }

    /** By day, out in the open, they are hardly noticed. */
    private static float strength(ClientLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at.x(), at.y(), at.z());
        float day = Math.clamp(1.0f - level.getSkyDarken() / 11.0f, 0.0f, 1.0f);
        return 1.0f - 0.85f * day * level.getBrightness(LightLayer.SKY, pos) / 15.0f;
    }

    private static void follow(ClientLevel level, VehicleState state, Vec3 from, NativeImage image, int strip) {
        for (int y = 0; y < DOWN; y++) {
            double pitch = ((y + 0.5) / DOWN * 2 - 1) * TALL;
            for (int x = 0; x < ACROSS; x++) {
                double yaw = ((x + 0.5) / ACROSS * 2 - 1) * WIDE;
                Vec3 way = state.rotation().rotate(new Vec3(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch),
                        Math.cos(yaw) * Math.cos(pitch)));
                int far = (int) (distance(level, from, way) / 64 * 65535);
                image.setPixel(x, strip * DOWN + y, 0xFF000000 | far >> 8 << 16 | (far & 0xFF) << 8);
            }
        }
    }

    /** From block to block along a line, to the first that light cannot pass. */
    private static double distance(ClientLevel level, Vec3 from, Vec3 way) {
        double[] at = {from.x(), from.y(), from.z()};
        double[] dir = {way.x(), way.y(), way.z()};
        int[] cell = new int[3];
        double[] next = new double[3];
        double[] each = new double[3];
        for (int i = 0; i < 3; i++) {
            cell[i] = (int) Math.floor(at[i]);
            each[i] = Math.abs(dir[i]) < 1e-9 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dir[i]);
            next[i] = Math.abs(dir[i]) < 1e-9 ? Double.POSITIVE_INFINITY
                    : (dir[i] > 0 ? cell[i] + 1 - at[i] : at[i] - cell[i]) * each[i];
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double gone = 0;
        while (gone < RANGE) {
            int i = next[0] < next[1] ? next[0] < next[2] ? 0 : 2 : next[1] < next[2] ? 1 : 2;
            gone = next[i];
            next[i] += each[i];
            cell[i] += dir[i] > 0 ? 1 : -1;
            if (level.getBlockState(pos.set(cell[0], cell[1], cell[2])).canOcclude()) {
                return Math.min(gone, 63.9);
            }
        }
        return 63.9;
    }

    /** Lights up the player's own view. */
    public static void apply(RenderTarget target, Matrix4f projection, Matrix4f viewRot, net.minecraft.world.phys.Vec3 eye,
                             float partialTick) {
        // A thermal camera sees heat, not light
        if (ClientVision.active() == null || ClientVision.amplifiesLight()) {
            ownScene = draw(target, projection, viewRot, eye, partialTick, false, ownScene);
        }
    }

    /** Lights up a security camera's picture. */
    public static void applyRemote(RenderTarget target, Matrix4f projection, Matrix4f viewRot,
                                   net.minecraft.world.phys.Vec3 eye, float partialTick) {
        feedScene = draw(target, projection, viewRot, eye, partialTick, true, feedScene);
    }

    /** @return the copy of the scene, to use again */
    @Nullable
    private static TextureTarget draw(RenderTarget target, Matrix4f projection, Matrix4f viewRot,
                                      net.minecraft.world.phys.Vec3 eye, float partialTick, boolean remote,
                                      @Nullable TextureTarget old) {
        List<Beam> near = new ArrayList<>();
        for (Beam beam : beams) {
            if (!beam.vehicle.isRemoved() && beam.vehicle.distanceToSqr(eye) < SEEN_FROM * SEEN_FROM) {
                near.add(beam);
            }
        }
        DynamicTexture strips = reach;
        GpuTexture color = target.getColorTexture();
        GpuTextureView view = target.getColorTextureView();
        GpuTextureView solid = BlastPostEffect.solidDepth(remote);
        GpuTextureView depth = solid == null ? target.getDepthTextureView() : solid;
        if (near.isEmpty() || strips == null || color == null || view == null || depth == null) {
            return old;
        }
        near.sort(Comparator.comparingDouble(b -> b.vehicle.distanceToSqr(eye)));
        TextureTarget scene = old;
        if (scene == null || scene.width != target.width || scene.height != target.height) {
            if (scene != null) {
                scene.destroyBuffers();
            }
            scene = new TextureTarget("Headlights Scene", target.width, target.height, GpuFormat.RGBA8_UNORM, null);
        }
        GpuTexture copy = scene.getColorTexture();
        GpuTextureView copyView = scene.getColorTextureView();
        if (copy == null || copyView == null) {
            return scene;
        }
        GpuBuffer buffer = params;
        if (buffer == null) {
            buffer = RenderSystem.getDevice().createBuffer(() -> "Headlight Params",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UNIFORM_BYTES);
            params = buffer;
        }
        fill(near, projection, viewRot, eye, partialTick, target);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(color, copy, 0, 0, 0, 0, 0, target.width, target.height);
        encoder.writeToBuffer(buffer.slice(), STAGING);
        try (RenderPass pass = encoder.createRenderPass(() -> "Headlights", view, Optional.empty())) {
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("InSampler", copyView, nearest);
            pass.setUniform("DepthSampler", depth, nearest);
            pass.setUniform("ReachSampler", strips.getTextureView(), nearest);
            pass.setUniform("HeadlightParams", buffer.slice());
            pass.draw(3, 1, 0, 0);
        }
        return scene;
    }

    private static void fill(List<Beam> near, Matrix4f projection, Matrix4f viewRot, net.minecraft.world.phys.Vec3 eye,
                             float partialTick, RenderTarget target) {
        int count = Math.min(SHOWN, near.size());
        STAGING.clear();
        new Matrix4f(projection).mul(viewRot).invert().get(0, STAGING);
        STAGING.position(64);
        STAGING.putFloat(target.width).putFloat(target.height)
                .putFloat(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0).putFloat(count);
        Vec3 camera = new Vec3(eye.x, eye.y, eye.z);
        Vec3 up = new Vec3(0, 1, 0);
        for (int i = 0; i < SHOWN; i++) {
            if (i >= count) {
                for (int k = 0; k < 28; k++) {
                    STAGING.putFloat(0);
                }
                continue;
            }
            Beam beam = near.get(i);
            VehicleState now = beam.vehicle.state(partialTick);
            List<LampSpec> lamps = beam.vehicle.spec().fittings().lamps();
            put(now.toWorld(lamps.get(0).at()).sub(camera), beam.strip);
            put(now.toWorld(lamps.get(1).at()).sub(camera), beam.strength);
            put(now.forward(), 0);
            put(now.rotation().rotate(up), 0);
            put(beam.from.sub(camera), 0);
            put(beam.then.forward(), 0);
            put(beam.then.rotation().rotate(up), 0);
        }
        STAGING.flip();
    }

    private static void put(Vec3 v, float w) {
        STAGING.putFloat((float) v.x()).putFloat((float) v.y()).putFloat((float) v.z()).putFloat(w);
    }
}
