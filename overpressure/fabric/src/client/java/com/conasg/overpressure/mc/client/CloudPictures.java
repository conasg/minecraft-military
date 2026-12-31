package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.visual.FireballCloudModel;
import com.conasg.overpressure.mc.Overpressure;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Draws any number of explosion clouds for about the price of a few.
 *
 * <p>Working out a cloud costs a walk through its smoke for every dot of the screen, and most of that is wasted on one
 * that is far away: it is small, and changes slowly. So each such cloud gets a small picture of its own, made by the same
 * shader from where the player's eye really is. Only so many dots are worked out in one frame, on the pictures that need it
 * most: young fires, big clouds, and those the player has moved round. Each new picture fades in over the one before, so
 * nobody sees them change. The finished ones stand in the world as flat boards that land in front still hides.
 *
 * <p>Clouds that look big, or that the player is in or near, are still drawn whole by {@link BlastPostEffect}.
 */
final class CloudPictures {

    /** Dots worked out in one frame, unless a single picture needs more. */
    private static final int BUDGET = 96 * 1024;
    private static final int SMALLEST = 32;
    private static final int LARGEST = 256;
    /** A cloud changes from one way of being drawn to the other this much later than it would, so that it never flickers. */
    private static final double RELUCTANCE = 1.25;
    /** Nearer than this many times its size, a cloud is no longer something flat. */
    private static final double TOO_NEAR = 1.7;
    private static final int BOARD_BYTES = 256;
    private static final int MOST_BOARDS = 128;
    /** A camera's screen is small, and there may be many. */
    private static final int FEED_BUDGET = 24 * 1024;
    private static final int FEED_LARGEST = 128;
    private static final int FEED_BOARDS = 32;
    private static final long FEED_FORGOTTEN = 5_000_000_000L;
    private static final Vector4f NOTHING = new Vector4f();

    private static final BindGroupLayout BOARD_LAYOUT = BindGroupLayout.builder()
            .withUniform("NowSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("OldSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SolidDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("FarSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("CleanSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("Board", UniformType.UNIFORM_BUFFER)
            .build();
    /** The picture holds its own light, and in alpha how much of the scene shows through. */
    private static final RenderPipeline BOARD = RenderPipelines.register(board("pipeline/cloud_picture",
            new BlendFunction(BlendFactor.ONE, BlendFactor.SRC_ALPHA), ColorTargetState.WRITE_COLOR).build());
    /** For thermal sights, how warm it is goes into the alpha of the scene. */
    private static final RenderPipeline HEAT_BOARD = RenderPipelines.register(board("pipeline/cloud_heat",
            new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA), ColorTargetState.WRITE_ALPHA).withShaderDefine("HEAT").build());

    private static RenderPipeline.Builder board(String name, BlendFunction blend, int writes) {
        return RenderPipeline.builder()
                .withLocation(Overpressure.id(name))
                .withVertexShader(Overpressure.id("post/cloud_picture"))
                .withFragmentShader(Overpressure.id("post/cloud_picture"))
                .withBindGroupLayout(BOARD_LAYOUT)
                .withCull(false)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(Optional.of(blend), ColorTargetState.DEFAULT.format(), writes))
                .withDepthStencilState(Optional.empty());
    }

    /** Where the light comes from. */
    record Sky(float sunX, float sunY, float sunZ, float dayLight, float time) {}

    /** Pictures that the cloud shader looks things up in. */
    record Tables(GpuTextureView gas, GpuTextureView noise, GpuTextureView shelter) {}

    /** One picture, and the board it stands on: its middle in the world, and half its width to the right and up. */
    private static final class Picture {
        private void close() {
            target.destroyBuffers();
            TextureTarget own = heat;
            if (own != null) {
                own.destroyBuffers();
            }
        }


        private final TextureTarget target;
        private Vec3 middle = Vec3.ZERO;
        private final Vector3f right = new Vector3f();
        private final Vector3f up = new Vector3f();
        /** How hot it looks to a thermal sight, if one has looked. */
        @Nullable
        private TextureTarget heat;
        private boolean warm;

        private Picture(int size) {
            target = new TextureTarget("Overpressure Cloud Picture", size, size, GpuFormat.RGBA16_FLOAT, null);
        }
    }

    /** What is kept for each cloud. */
    private static final class Entry {
        @Nullable
        private Picture now;
        @Nullable
        private Picture old;
        @Nullable
        private DynamicTexture ground;
        private long taken;
        private double fadeSeconds;
        /** From where it was drawn, seen from the cloud. */
        private Vec3 from = Vec3.ZERO;
        private boolean flat;

        private void close() {
            for (Picture one : new Picture[] {now, old}) {
                if (one != null) {
                    one.close();
                }
            }
            if (ground != null) {
                ground.close();
            }
        }
    }

    /** A ball round everything that a cloud draws. */
    private record Ball(Vec3 middle, double radius) {
        private double distance(Vec3 eye) {
            return middle.distanceTo(eye);
        }
    }

    private record Wish(ClientBlastInstance blast, Entry entry, Ball ball, double urgency, int size) {}

    /** What one picture needs to know is the same for all of them, and only one is made at a time. */
    private static final ByteBuffer PARAMS = ByteBuffer.allocateDirect(BlastPostEffect.UNIFORM_BYTES).order(ByteOrder.nativeOrder());
    @Nullable
    private static GpuBuffer params;
    @Nullable
    private static TextureTarget openSky;

    private static final CloudPictures PLAYER = new CloudPictures(BUDGET, LARGEST, MOST_BOARDS);
    /** Camera feeds, by number. Each looks from somewhere else, so none can use the pictures of another. */
    private static final Map<Long, CloudPictures> FEEDS = new HashMap<>();

    private final int budget;
    private final int largest;
    private final int most;
    private final Map<ClientBlastInstance, Entry> entries = new HashMap<>();
    private final ByteBuffer boardBytes;
    @Nullable
    private GpuBuffer boards;
    /** Boards of this frame, far to near. The first {@link #behind} are farther than every cloud that is drawn whole. */
    private final List<Entry> shown = new ArrayList<>();
    private int behind;
    private final List<Double> distances = new ArrayList<>();
    private double nearestWhole;
    private long used;

    private CloudPictures(int budget, int largest, int most) {
        this.budget = budget;
        this.largest = largest;
        this.most = most;
        boardBytes = ByteBuffer.allocateDirect(BOARD_BYTES * most).order(ByteOrder.nativeOrder());
    }

    static void register() {
        // Loading the class registers the pipelines
    }

    static CloudPictures ofPlayer() {
        return PLAYER;
    }

    static CloudPictures ofFeed(long camera) {
        long now = System.nanoTime();
        FEEDS.values().removeIf(one -> {
            boolean over = now - one.used > FEED_FORGOTTEN;
            if (over) {
                one.close();
            }
            return over;
        });
        CloudPictures one = FEEDS.computeIfAbsent(camera, id -> new CloudPictures(FEED_BUDGET, FEED_LARGEST, FEED_BOARDS));
        one.used = now;
        return one;
    }

    /** Frees all pictures. */
    static void clear() {
        PLAYER.free();
        FEEDS.values().forEach(CloudPictures::close);
        FEEDS.clear();
    }

    private void free() {
        entries.values().forEach(Entry::close);
        entries.clear();
        shown.clear();
        behind = 0;
    }

    private void close() {
        free();
        GpuBuffer own = boards;
        if (own != null) {
            own.close();
            boards = null;
        }
    }

    private static Ball ball(ClientBlastInstance b, float partialTick) {
        FireballCloudModel.State state = b.visualState(partialTick);
        double height = b.interpTorusCenterY(partialTick);
        double wide = b.interpTorusMajorR(partialTick);
        double thick = b.interpTorusMinorR(partialTick);
        double age = (b.ageTicks + partialTick) / 20.0;
        double fire = b.currentFireballRadius(partialTick);
        double drop = b.minTerrainDrop;
        // As in blast.fsh, where each kind of cloud says how far it reaches
        double middle;
        double radius;
        switch (b.volumetricStyle()) {
            case 1 -> {
                double cap = wide * (b.isNuclear ? 1.20 + 0.65 * state.capFlatten() : 1.0 + 0.35 * state.capFlatten())
                        + thick * (b.isNuclear ? 2.5 : 1.6);
                if (b.hasSurfaceContact()) {
                    double surge = (wide * 0.85 + Math.min(age, 18.0) * (2.1 + 0.85 * Math.sqrt(b.plumeScale))) * 1.38
                            + Math.min(28.0, -drop * 1.25) + 14.0 + thick * 1.6;
                    double top = height + thick * 2.7;
                    double bottom = Math.min(-6.0, drop - 6.0);
                    middle = 0.5 * (top + bottom);
                    radius = Math.max((top - bottom) * 0.62, Math.max(cap + thick, surge * 0.96));
                } else {
                    middle = height;
                    radius = cap + thick;
                }
            }
            case 2 -> {
                middle = 0.5 * (Math.max(6.0, Math.min(28.0, height * 0.85 + age * 1.1)) + drop);
                radius = Math.max(Math.max(4.5, wide * 1.85) * 1.35 + 11.0, middle * 1.44 - drop);
            }
            case 3 -> {
                middle = 0.5 * (7.0 + drop);
                radius = Math.max(36.0, (10.0 - drop) * 0.7);
            }
            case 5 -> {
                middle = 0.0;
                radius = Math.max(4.0, wide * 1.4 + Math.min(age, 6.0) * 1.1) * 1.6;
            }
            default -> {
                double r = Math.max(1.4, wide * 1.10);
                double h = Math.max(2.0, height * 1.12);
                double thrown = Math.max(0.6, b.visualModel.earthRadius());
                double top = Math.max(h + r, age < 3.4 ? thrown * 4.6 : 0.0);
                double bottom = Math.min(-4.0, drop - 4.0);
                middle = 0.5 * (top + bottom);
                radius = Math.hypot(Math.max(r * 2.1 + age * 0.8, thrown * 4.9), 0.5 * (top - bottom)) + age * 0.5;
            }
        }
        if (fire > 0.4 && b.fireballStrength(partialTick) > 0.005) {
            // With the glare round the fire
            double glare = Math.max(fire * (b.isNuclear ? 4.8 : 3.2), 3.0);
            radius = Math.max(radius, Math.abs(state.fireballCenterY() - middle) + glare);
        }
        return new Ball(new Vec3(b.spec.origin().x(), b.volumetricOriginY() + middle, b.spec.origin().z()), radius);
    }

    /** How large it looks, as its radius over its distance. */
    static double apparentSize(ClientBlastInstance b, Vec3 eye, float partialTick) {
        Ball ball = ball(b, partialTick);
        return ball.radius / Math.max(1.0, ball.distance(eye));
    }

    /**
     * Chooses which clouds are pictures and brings the most urgent ones up to date.
     *
     * @param whole     the clouds that could be drawn whole
     * @param dotsHigh  how tall the picture is in which whole clouds are drawn
     * @return those that need not be drawn whole
     */
    Set<ClientBlastInstance> update(
            List<ClientBlastInstance> seen, List<ClientBlastInstance> whole, Vec3 eye, Matrix4f projection, Matrix4f viewRot,
            float partialTick, boolean zeroToOne, int dotsHigh, Sky sky, Tables tables, boolean thermal) {
        shown.clear();
        distances.clear();
        behind = 0;
        Set<ClientBlastInstance> active = new HashSet<>(ClientBlastManager.active());
        entries.entrySet().removeIf(e -> {
            boolean over = !active.contains(e.getKey());
            if (over) {
                e.getValue().close();
            }
            return over;
        });

        long time = System.nanoTime();
        double dots = projection.m11() * dotsHigh; // across a cloud that is as wide as it is far away
        Map<ClientBlastInstance, Ball> balls = new HashMap<>();
        Set<ClientBlastInstance> flat = new HashSet<>();
        List<Wish> wishes = new ArrayList<>();
        for (ClientBlastInstance b : seen) {
            Ball ball = ball(b, partialTick);
            balls.put(b, ball);
            Entry entry = entries.computeIfAbsent(b, one -> new Entry());
            double distance = ball.distance(eye);
            double across = distance > ball.radius * 1.2 ? dots * ball.radius / distance : Double.MAX_VALUE;
            double reluctance = entry.flat ? RELUCTANCE : 1.0;
            boolean fits = across < largest * reluctance && distance > ball.radius * TOO_NEAR / reluctance;
            // One that is too large for a picture but not among those drawn whole is better coarse than missing
            entry.flat = b.volumetricStyle() != 4 && distance > ball.radius * 1.2 && (fits || !whole.contains(b));
            if (!entry.flat) {
                continue;
            }
            flat.add(b);
            if (isInView(ball, eye, projection, viewRot)) {
                double urgency = urgency(b, entry, ball, eye, partialTick, time, thermal);
                if (urgency >= 1.0) {
                    wishes.add(new Wish(b, entry, ball, urgency, sizeFor(across)));
                }
            }
        }

        wishes.sort(Comparator.comparingDouble(w -> -w.urgency));
        int left = budget;
        long firsts = wishes.stream().filter(w -> w.entry.now == null).count();
        for (Wish wish : wishes) {
            // When a whole salvo lands at once, every hit shows at once, if only coarsely at first
            int size = wish.entry.now == null && firsts > 2 ? Math.min(wish.size, 64) : wish.size;
            if (left < budget && size * size > left) {
                continue;
            }
            left -= size * size;
            take(wish, size, eye, partialTick, zeroToOne, sky, tables, time, thermal);
        }

        flat.removeIf(b -> {
            Entry entry = entries.get(b);
            return entry == null || entry.now == null;
        });
        layOut(flat, seen, whole, balls, eye, projection, viewRot, zeroToOne, time);
        return flat;
    }

    private int sizeFor(double across) {
        int size = SMALLEST;
        while (size < across && size < largest) {
            size *= 2;
        }
        return size;
    }

    /** At 1 it is time for a new picture. */
    private static double urgency(ClientBlastInstance b, Entry entry, Ball ball, Vec3 eye, float partialTick, long time, boolean thermal) {
        if (entry.now == null) {
            return 1e6;
        }
        if (thermal && !entry.now.warm) { // the sight has just been switched to thermal
            return 1e5;
        }
        double age = (b.ageTicks + partialTick) / 20.0;
        double every = age < 1.0 ? 0.015 : age < 4.0 ? 0.06 : age < 15.0 ? 0.15 : 0.3;
        // Seen from another side it looks different
        double turned = entry.from.dot(eye.subtract(ball.middle).normalize());
        double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, turned))));
        return (time - entry.taken) / 1e9 / every + angle / 1.5;
    }

    private static boolean isInView(Ball ball, Vec3 eye, Matrix4f projection, Matrix4f viewRot) {
        Vector3f at = viewRot.transformPosition(relative(ball.middle, eye), new Vector3f());
        double ahead = -at.z;
        return isBetween(at.x, projection.m00(), ahead, ball.radius) && isBetween(at.y, projection.m11(), ahead, ball.radius);
    }

    private static boolean isBetween(double aside, double focus, double ahead, double radius) {
        return (Math.abs(aside) * focus - ahead) / Math.sqrt(1.0 + focus * focus) <= radius;
    }

    private static Vector3f relative(Vec3 place, Vec3 eye) {
        return new Vector3f((float) (place.x - eye.x), (float) (place.y - eye.y), (float) (place.z - eye.z));
    }

    // --- Making a picture ----------------------------------------------------------------------

    private void take(Wish wish, int size, Vec3 eye, float partialTick, boolean zeroToOne, Sky sky, Tables tables, long time, boolean thermal) {
        Entry entry = wish.entry;
        // The older of the two is painted over
        Picture canvas = entry.old;
        if (canvas == null || canvas.target.width != size) {
            if (canvas != null) {
                canvas.close();
            }
            canvas = new Picture(size);
        }
        GpuTextureView view = canvas.target.getColorTextureView();
        GpuTextureView none = openSky();
        GpuTextureView ground = groundOf(wish.blast, entry);
        if (view == null || none == null || ground == null) {
            canvas.close();
            entry.old = null;
            return;
        }

        double distance = wish.ball.distance(eye);
        Vector3f ahead = relative(wish.ball.middle, eye).normalize();
        Vector3f right = Math.abs(ahead.y) > 0.98f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0).cross(ahead).negate().normalize();
        right.sub(new Vector3f(ahead).mul(right.dot(ahead))).normalize();
        Vector3f up = new Vector3f(right).cross(ahead).normalize();
        // A ball looks a little larger than its radius, more so from nearby
        double sine = Math.min(0.9, wish.ball.radius / distance);
        float half = (float) (sine / Math.sqrt(1.0 - sine * sine));

        Matrix4f view3d = new Matrix4f().setLookAlong(ahead, up);
        Matrix4f inverse = new Matrix4f()
                .setPerspective((float) (2.0 * Math.atan(half)), 1.0f, 4096.0f, 0.05f, zeroToOne) // nearer is greater
                .mul(view3d).invert();
        PARAMS.clear();
        inverse.get(0, PARAMS);
        PARAMS.position(64);
        put(PARAMS, size, size, sky.time, zeroToOne ? 1 : 0);
        put(PARAMS, 0, 0, 0, 0);
        put(PARAMS, 0, 0, 1, thermal ? sky.dayLight + 2 : sky.dayLight);
        put(PARAMS, sky.sunX, sky.sunY, sky.sunZ, 0);
        put(PARAMS, wish.blast.terrainHalfSpan, 32, 32, 32);
        put(PARAMS, wish.blast.minTerrainDrop, 0, 0, 0);
        put(PARAMS, 0, 0, 0, 0);
        BlastPostEffect.putBlast(PARAMS, wish.blast, eye, partialTick, 1.0f, false);
        while (PARAMS.hasRemaining()) {
            PARAMS.putFloat(0);
        }
        PARAMS.flip();

        GpuBuffer filled = params;
        if (filled == null) {
            filled = RenderSystem.getDevice().createBuffer(() -> "Overpressure Cloud Picture",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, BlastPostEffect.UNIFORM_BYTES);
            params = filled;
        }
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToBuffer(filled.slice(), PARAMS);
        GpuSampler smooth = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        GpuSampler exact = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuBuffer inputs = filled;
        BiConsumer<GpuTextureView, RenderPipeline> paint = (onto, pipeline) -> {
            try (RenderPass pass = encoder.createRenderPass(() -> "Overpressure Cloud Picture", onto, Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                pass.setUniform("InSampler", none, exact);
                pass.setUniform("DepthSampler", none, exact);
                pass.setUniform("FarSampler", none, exact);
                pass.setUniform("TerrainSampler", ground, smooth);
                pass.setUniform("GasVolumeSampler", tables.gas, smooth);
                pass.setUniform("NoiseSampler", tables.noise, smooth);
                pass.setUniform("VoxelOccSampler", tables.shelter, exact);
                pass.setUniform("BlastParams", inputs.slice());
                pass.draw(3, 1, 0, 0);
            }
        };
        paint.accept(view, BlastPostEffect.SMOKE_PIPELINE);
        canvas.warm = false;
        if (thermal) {
            TextureTarget heat = canvas.heat;
            if (heat == null) {
                heat = new TextureTarget("Overpressure Cloud Heat", size, size, GpuFormat.RGBA8_UNORM, null);
                canvas.heat = heat;
            }
            GpuTextureView heatView = heat.getColorTextureView();
            if (heatView != null) {
                paint.accept(heatView, BlastPostEffect.HEAT_PIPELINE);
                canvas.warm = true;
            }
        }

        canvas.middle = wish.ball.middle;
        float width = (float) (half * distance);
        right.mul(width, canvas.right);
        up.mul(width, canvas.up);
        entry.old = entry.now;
        entry.now = canvas;
        entry.fadeSeconds = entry.old == null ? 0 : Math.min(0.35, (time - entry.taken) / 1e9);
        entry.taken = time;
        entry.from = eye.subtract(wish.ball.middle).normalize();
    }

    private static void put(ByteBuffer out, float x, float y, float z, float w) {
        out.putFloat(x).putFloat(y).putFloat(z).putFloat(w);
    }

    /** A dot with nothing solid in it, near or far. */
    @Nullable
    private static GpuTextureView openSky() {
        TextureTarget dot = openSky;
        if (dot == null) {
            dot = new TextureTarget("Overpressure Open Sky", 1, 1, GpuFormat.R32_FLOAT, null);
            GpuTexture color = dot.getColorTexture();
            if (color != null) {
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(color, NOTHING);
            }
            openSky = dot;
        }
        return dot.getColorTextureView();
    }

    /** The lie of the land under a cloud. */
    @Nullable
    private static GpuTextureView groundOf(ClientBlastInstance b, Entry entry) {
        DynamicTexture ground = entry.ground;
        if (ground == null) {
            int n = ClientBlastInstance.TERRAIN_GRID_SIZE;
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, n, n, false);
            for (int z = 0; z < n; z++) {
                for (int x = 0; x < n; x++) {
                    image.setPixel(x, z, (b.terrainHeightBytes[z * n + x] & 0xFF) << 16);
                }
            }
            ground = new DynamicTexture(() -> "overpressure_cloud_ground", image);
            ground.upload();
            entry.ground = ground;
        }
        return ground.getTextureView();
    }

    // --- Showing the pictures ------------------------------------------------------------------

    private void layOut(Set<ClientBlastInstance> flat, List<ClientBlastInstance> seen, List<ClientBlastInstance> whole,
                               Map<ClientBlastInstance, Ball> balls, Vec3 eye, Matrix4f projection, Matrix4f viewRot,
                               boolean zeroToOne, long time) {
        nearestWhole = whole.stream().filter(b -> !flat.contains(b)).map(balls::get)
                .mapToDouble(ball -> ball.distance(eye)).min().orElse(0.0);
        Matrix4f viewProj = new Matrix4f(projection).mul(viewRot);
        Matrix4f inverse = new Matrix4f(viewProj).invert();
        boardBytes.clear();
        List<ClientBlastInstance> order = new ArrayList<>(seen);
        order.removeIf(b -> !flat.contains(b) || !isInView(balls.get(b), eye, projection, viewRot));
        order.sort(Comparator.comparingDouble(b -> -balls.get(b).distance(eye)));
        if (order.size() > most) {
            order = order.subList(order.size() - most, order.size());
        }
        for (ClientBlastInstance b : order) {
            Entry entry = entries.get(b);
            Picture now = entry.now;
            if (now == null) {
                continue;
            }
            Picture old = entry.old == null ? now : entry.old;
            Ball ball = balls.get(b);
            int start = shown.size() * BOARD_BYTES;
            viewProj.get(start, boardBytes);
            inverse.get(start + 64, boardBytes);
            boardBytes.position(start + 128);
            Vector3f middle = relative(ball.middle, eye);
            put(boardBytes, middle.x, middle.y, middle.z, (float) ball.radius);
            putBoard(now, eye);
            putBoard(old, eye);
            double fade = entry.fadeSeconds <= 0 ? 1.0 : Math.min(1.0, (time - entry.taken) / 1e9 / entry.fadeSeconds);
            put(boardBytes, (float) fade, zeroToOne ? 1 : 0, 0, 0);
            shown.add(entry);
            distances.add(ball.distance(eye));
            if (ball.distance(eye) >= nearestWhole) {
                behind = shown.size();
            }
        }
        if (shown.isEmpty()) {
            return;
        }
        GpuBuffer filled = boards;
        if (filled == null) {
            filled = RenderSystem.getDevice().createBuffer(() -> "Overpressure Cloud Boards",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, boardBytes.capacity());
            boards = filled;
        }
        boardBytes.position(0).limit(shown.size() * BOARD_BYTES);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(filled.slice(0, boardBytes.limit()), boardBytes);
    }

    private void putBoard(Picture picture, Vec3 eye) {
        Vector3f middle = relative(picture.middle, eye);
        put(boardBytes, middle.x, middle.y, middle.z, 0);
        put(boardBytes, picture.right.x, picture.right.y, picture.right.z, 0);
        put(boardBytes, picture.up.x, picture.up.y, picture.up.z, 0);
    }

    /** Those farther away than some cloud that is drawn whole. Call before drawing that. */
    void drawBehind(FarThings.Frame frame, GpuTextureView clean) {
        draw(frame, clean, 0, behind, Double.MAX_VALUE, nearestWhole);
    }

    /** Those nearer than every cloud that is drawn whole. Call after drawing those. */
    void drawBefore(FarThings.Frame frame, GpuTextureView clean) {
        draw(frame, clean, behind, shown.size(), nearestWhole, 0);
    }

    /** Adds how warm all of them are to a thermal picture. Call last. */
    void drawHeat(FarThings.Frame frame, GpuTextureView clean) {
        drawBoards(frame, clean, 0, shown.size(), HEAT_BOARD);
    }

    /** Draws some of the boards, and between them the {@link FarThings} from one distance to a nearer one. */
    private void draw(FarThings.Frame frame, GpuTextureView clean, int first, int end, double farthest, double nearest) {
        double last = farthest;
        int drawn = first;
        boolean far = this == PLAYER && !frame.thermal(); // for thermal sights they come last
        if (far && FarThings.isWanted()) {
            for (int i = first; i < end; i++) {
                double here = distances.get(i);
                if (FarThings.isAnyBetween(here, last)) {
                    drawBoards(frame, clean, drawn, i, BOARD);
                    drawn = i;
                    FarThings.draw(frame, here, last);
                }
                last = here;
            }
        }
        drawBoards(frame, clean, drawn, end, BOARD);
        if (far) {
            FarThings.draw(frame, nearest, last);
        }
    }

    private void drawBoards(FarThings.Frame frame, GpuTextureView clean, int first, int end, RenderPipeline pipeline) {
        GpuBuffer filled = boards;
        if (first >= end || filled == null) {
            return;
        }
        GpuSampler smooth = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        GpuSampler exact = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "Overpressure Cloud Boards", frame.screen(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            pass.setUniform("SolidDepthSampler", frame.solid(), exact);
            pass.setUniform("FarSampler", frame.far(), exact);
            pass.setUniform("CleanSampler", clean, exact);
            for (int i = first; i < end; i++) {
                Entry entry = shown.get(i);
                Picture now = entry.now;
                Picture old = entry.old;
                GpuTextureView nowView = viewOf(now, pipeline == HEAT_BOARD);
                GpuTextureView last = viewOf(old, pipeline == HEAT_BOARD);
                GpuTextureView oldView = last == null ? nowView : last;
                if (nowView == null || oldView == null) {
                    continue;
                }
                pass.setUniform("NowSampler", nowView, smooth);
                pass.setUniform("OldSampler", oldView, smooth);
                pass.setUniform("Board", filled.slice((long) i * BOARD_BYTES, BOARD_BYTES));
                pass.draw(6, 1, 0, 0);
            }
        }
    }

    @Nullable
    private static GpuTextureView viewOf(@Nullable Picture picture, boolean heat) {
        if (picture == null || (heat && !picture.warm)) {
            return null;
        }
        TextureTarget target = heat ? picture.heat : picture.target;
        return target == null ? null : target.getColorTextureView();
    }
}
