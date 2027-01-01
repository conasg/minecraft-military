package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.LampSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.client.gun.GunLights;
import com.conasg.modernwarfare.mc.gun.GunItem;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The light from vehicles' head lamps and the torches on guns, laid over the finished picture, so it works with any shader pack. Each tick we
 * feel out how far every beam gets before it meets a block, and so walls and hills cast shadows.
 */
public final class Headlights {

    /** Vehicles and torches whose beams are followed, and how many of those one picture shows. The shader has both numbers too. */
    private static final int STRIPS = 8;
    private static final int SHOWN = 4;
    private static final int ACROSS = 64;
    private static final int DOWN = 32;
    private static final double WIDE = 0.85;
    private static final double TALL = 0.45;
    private static final double RANGE = 48;
    private static final double SEEN_FROM = 200;
    /** An aircraft's landing light shines so many times farther, and is aimed at least this far down, as the nose is high then. */
    private static final double LANDING = 2.6;
    private static final double AIMS_DOWN = Math.toRadians(3);
    private static final double TILTS = Math.toRadians(14);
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

    /** A torch does not shine as far as a car. */
    private static final double TORCH = 0.8;

    /** Somebody or something that shines: a vehicle with its two head lamps, or a person with a torch on their gun. */
    private record Shiner(Entity who) {
        private boolean isTorch() {
            return !(who instanceof VehicleEntity);
        }

        /** Both lamps. A torch is one, which counts twice. */
        Vec3[] lamps(float partialTick) {
            if (who instanceof VehicleEntity vehicle) {
                List<LampSpec> lamps = vehicle.spec().fittings().lamps();
                VehicleState now = vehicle.state(partialTick);
                return new Vec3[] {now.toWorld(lamps.get(0).at()), now.toWorld(lamps.get(1).at())};
            }
            Vec3 lamp = Conv.core(GunLights.lamp((Player) who, partialTick));
            return new Vec3[] {lamp, lamp};
        }

        Way way(float partialTick) {
            if (who instanceof VehicleEntity vehicle) {
                return Way.of(vehicle, vehicle.state(partialTick));
            }
            net.minecraft.world.phys.Vec3 way = GunLights.way((Player) who, partialTick);
            return new Way(Conv.core(way), Conv.core(GunLights.up(way)));
        }

        double strong() {
            return !(who instanceof VehicleEntity vehicle) ? TORCH : vehicle.spec().flies() ? LANDING : 1;
        }
    }

    /** One of them, and where it was when its beams were last followed. */
    private record Beam(Shiner shiner, int strip, Vec3 from, Way then, float strength) {
        double distanceToSqr(net.minecraft.world.phys.Vec3 eye) {
            return shiner.who.distanceToSqr(eye);
        }
    }

    /** Which way a vehicle's lamps point. */
    private record Way(Vec3 forward, Vec3 up) {
        static Way of(VehicleEntity vehicle, VehicleState state) {
            Vec3 f = state.forward();
            Vec3 u = state.rotation().rotate(new Vec3(0, 1, 0));
            if (!vehicle.spec().flies()) {
                return new Way(f, u);
            }
            double down = Math.clamp(Math.asin(Math.clamp(f.y(), -1.0, 1.0)) + AIMS_DOWN, 0.0, TILTS);
            return new Way(f.scale(Math.cos(down)).sub(u.scale(Math.sin(down))), u.scale(Math.cos(down)).add(f.scale(Math.sin(down))));
        }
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
        List<Shiner> lit = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if ((entity instanceof VehicleEntity vehicle && vehicle.isShining()) || (entity instanceof Player player && GunItem.shines(player) == Attachment.TORCH)) {
                lit.add(new Shiner(entity));
            }
        }
        if (lit.isEmpty()) {
            beams = List.of();
            return;
        }
        lit.sort(Comparator.comparingDouble(v -> v.who.distanceToSqr(mc.player)));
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
        for (Shiner shiner : lit.subList(0, Math.min(STRIPS, lit.size()))) {
            Vec3[] lamps = shiner.lamps(1);
            Vec3 from = lamps[0].add(lamps[1]).scale(0.5);
            Way way = shiner.way(1);
            follow(new Walk(level), way, from, shiner.strong(), image, now.size());
            now.add(new Beam(shiner, now.size(), from, way, strength(level, from)));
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

    private static void follow(Walk walk, Way aim, Vec3 from, double strong, NativeImage image, int strip) {
        Vec3 left = aim.up.cross(aim.forward);
        for (int y = 0; y < DOWN; y++) {
            double pitch = ((y + 0.5) / DOWN * 2 - 1) * TALL;
            for (int x = 0; x < ACROSS; x++) {
                double yaw = ((x + 0.5) / ACROSS * 2 - 1) * WIDE;
                Vec3 way = left.scale(Math.sin(yaw) * Math.cos(pitch)).add(aim.up.scale(Math.sin(pitch))).add(aim.forward.scale(Math.cos(yaw) * Math.cos(pitch)));
                int far = (int) (walk.distance(from, way, RANGE * strong, 63.9 * strong) / (64 * strong) * 65535);
                image.setPixel(x, strip * DOWN + y, 0xFF000000 | far >> 8 << 16 | (far & 0xFF) << 8);
            }
        }
    }

    /** Looks at the blocks along many lines close together, sixteen blocks at a time where there is only air. */
    private static final class Walk {
        private final ClientLevel level;
        private int x = Integer.MIN_VALUE;
        private int y;
        private int z;
        @Nullable
        private LevelChunkSection here;

        Walk(ClientLevel level) {
            this.level = level;
        }

        private boolean stops(int[] cell) {
            if (cell[0] >> 4 != x || cell[1] >> 4 != y || cell[2] >> 4 != z) {
                x = cell[0] >> 4;
                y = cell[1] >> 4;
                z = cell[2] >> 4;
                here = null;
                if (y >= level.getMinSectionY() && y <= level.getMaxSectionY()) {
                    LevelChunkSection section = level.getChunk(x, z).getSection(level.getSectionIndexFromSectionY(y));
                    here = section.hasOnlyAir() ? null : section;
                }
            }
            return here != null && here.getBlockState(cell[0] & 15, cell[1] & 15, cell[2] & 15).canOcclude();
        }

        /** From block to block along a line, to the first that light cannot pass. */
        double distance(Vec3 from, Vec3 way, double range, double free) {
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
            double gone = 0;
            while (gone < range) {
                int i = next[0] < next[1] ? next[0] < next[2] ? 0 : 2 : next[1] < next[2] ? 1 : 2;
                gone = next[i];
                next[i] += each[i];
                cell[i] += dir[i] > 0 ? 1 : -1;
                if (stops(cell)) {
                    return Math.min(gone, free);
                }
            }
            return free;
        }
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
            if (!beam.shiner.who.isRemoved() && beam.distanceToSqr(eye) < SEEN_FROM * SEEN_FROM) {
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
        near.sort(Comparator.comparingDouble(b -> b.distanceToSqr(eye)));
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
        for (int i = 0; i < SHOWN; i++) {
            if (i >= count) {
                for (int k = 0; k < 28; k++) {
                    STAGING.putFloat(0);
                }
                continue;
            }
            Beam beam = near.get(i);
            Vec3[] lamps = beam.shiner.lamps(partialTick);
            put(lamps[0].sub(camera), beam.strip);
            put(lamps[1].sub(camera), beam.strength);
            Way way = beam.shiner.way(partialTick);
            put(way.forward, (float) beam.shiner.strong());
            put(way.up, beam.shiner.isTorch() ? 1 : 0);
            put(beam.from.sub(camera), 0);
            put(beam.then.forward, 0);
            put(beam.then.up, 0);
        }
        STAGING.flip();
    }

    private static void put(Vec3 v, float w) {
        STAGING.putFloat((float) v.x()).putFloat((float) v.y()).putFloat((float) v.z()).putFloat(w);
    }
}
