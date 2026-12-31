package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.sensing.FarSpark;
import com.conasg.modernwarfare.core.sensing.FarTrail;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FarSparksPayload;
import com.conasg.overpressure.mc.client.ClientBlastManager;
import com.conasg.overpressure.mc.client.FarThings;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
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
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Smoke and light too far away for the game's own: trails of rockets, ice behind high planes, smoke over wrecks and
 * craters, lamps, flares and gunfire. All of it goes to the graphics card in one piece, sorted by distance, so that any stretch
 * of it can be drawn between two clouds.
 *
 * <p>Nearer than {@link #FADES_FROM}, {@link SmokePuffs} draws the same smoke in detail, and this fades out.
 */
final class FarSmoke {

    /** Where the smoke of the game nearby ends, and this begins. Both fade there. */
    static final double FADES_FROM = 360;
    static final double FADES_TO = 460;
    /** No ribbon is drawn thinner than this many dots. It gets fainter instead. */
    private static final double THINNEST = 1.3;
    private static final double FAINT = 0.012;
    /** As in far_smoke.vsh. */
    private static final double GROUND = 10;
    private static final int MOST = 9000;
    private static final int MOST_SPARKS = 700;
    private static final double SMOULDERS_AFTER = 9;
    /** From nearby, the real fires in a crater smoke enough. */
    private static final double SMOULDER_FROM = 220;
    private static final double SMOULDER_TO = 360;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("SolidDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("FarSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("Air", UniformType.UNIFORM_BUFFER)
            .build();
    private static final RenderPipeline SMOKE = pipeline("far_smoke", BlendFunction.TRANSLUCENT).build();
    private static final RenderPipeline GLOW = pipeline("far_glow", new BlendFunction(BlendFactor.ONE, BlendFactor.ONE)).withShaderDefine("GLOW").build();

    static {
        RenderPipelines.register(SMOKE);
        RenderPipelines.register(GLOW);
    }

    private static RenderPipeline.Builder pipeline(String name, BlendFunction blend) {
        return RenderPipeline.builder()
                .withLocation(ModernWarfare.id("pipeline/" + name))
                .withVertexShader(ModernWarfare.id("core/far_smoke"))
                .withFragmentShader(ModernWarfare.id("core/far_smoke"))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withBindGroupLayout(LAYOUT)
                .withCull(false)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(Optional.of(blend), ColorTargetState.DEFAULT.format(), ColorTargetState.WRITE_COLOR))
                .withDepthStencilState(Optional.empty());
    }

    /** One corner of something, in blocks from the eye. */
    private record Corner(float x, float y, float z, float u, float v, int colour) {
    }

    private record Quad(Corner a, Corner b, Corner c, Corner d, double distance) {
    }

    /** Quads of one kind on the graphics card, far to near. */
    private static final class Batch {
        private final String name;
        private final RenderPipeline pipeline;
        private final List<Quad> quads = new ArrayList<>();
        @Nullable
        private GpuBuffer buffer;

        private Batch(String name, RenderPipeline pipeline) {
            this.name = name;
            this.pipeline = pipeline;
        }

        private void upload(ByteBufferBuilder memory) {
            quads.sort(Comparator.comparingDouble(quad -> -quad.distance));
            if (quads.size() > MOST) {
                quads.subList(0, quads.size() - MOST).clear();
            }
            if (quads.isEmpty()) {
                return;
            }
            BufferBuilder out = new BufferBuilder(memory, PrimitiveTopology.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (Quad quad : quads) {
                put(out, quad.a);
                put(out, quad.b);
                put(out, quad.c);
                put(out, quad.a);
                put(out, quad.c);
                put(out, quad.d);
            }
            try (MeshData mesh = out.build()) {
                if (mesh == null) {
                    return;
                }
                ByteBuffer bytes = mesh.vertexBuffer();
                GpuBuffer filled = buffer;
                if (filled == null || filled.size() < bytes.remaining()) {
                    if (filled != null) {
                        filled.close();
                    }
                    filled = RenderSystem.getDevice().createBuffer(() -> name, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 16, bytes.remaining() * 2L));
                    buffer = filled;
                }
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(filled.slice(0, bytes.remaining()), bytes);
            }
        }

        private static void put(BufferBuilder out, Corner corner) {
            out.addVertex(corner.x, corner.y, corner.z).setUv(corner.u, corner.v).setColor(corner.colour);
        }

        /** The first one no farther than this. */
        private int after(double distance) {
            int low = 0;
            int high = quads.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (quads.get(middle).distance > distance) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return low;
        }

        private boolean isAnyBetween(double from, double to) {
            return after(to) < after(from);
        }
    }

    /** @param ground stands on something, so land just before it does not hide half of it */
    private record Lamp(Vec3 at, int colour, double size, double strength, boolean ground) {
    }

    private static final class Spark {
        private final FarSpark kind;
        private final double born;
        private Vec3 at;
        private Vec3 velocity;

        private Spark(FarSparksPayload.Spark one, double now) {
            kind = one.kind();
            born = now - one.ago() / 20.0;
            at = one.at();
            velocity = one.velocity();
            fly(one.ago() / 20.0);
        }

        private void fly(double dt) {
            if (kind == FarSpark.MUZZLE || kind == FarSpark.HIT) {
                return;
            }
            at = at.add(velocity.scale(dt));
            velocity = velocity.add(0, -ShellKind.GRAVITY * dt, 0);
            if (kind == FarSpark.FLARE) {
                velocity = velocity.scale(Math.exp(-0.9 * dt));
            }
        }
    }

    private record Smoulder(FarTrail trail, Vec3 at, double from, double until) {
    }

    private final Map<Long, FarTrail> trails = new HashMap<>();
    private final Map<Integer, Smoulder> smoulders = new HashMap<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<Lamp> lamps = new ArrayList<>();
    private final Batch smoke = new Batch("Far Smoke", SMOKE);
    private final Batch glow = new Batch("Far Glow", GLOW);
    private final ByteBuffer staging = ByteBuffer.allocateDirect(144).order(ByteOrder.nativeOrder());
    @Nullable
    private GpuBuffer uniforms;
    private double before = Double.NaN;

    void clear() {
        trails.clear();
        smoulders.clear();
        sparks.clear();
        lamps.clear();
        smoke.quads.clear();
        glow.quads.clear();
    }

    void hear(FarSparksPayload payload, double now) {
        for (FarSparksPayload.Spark one : payload.all()) {
            if (sparks.size() < MOST_SPARKS) {
                sparks.add(new Spark(one, now));
            }
        }
    }

    // --- What smokes and shines -----------------------------------------------------------------

    /** Something leaves smoke behind it here and now. With no opacity it stops for a while. */
    void trail(int id, FarTrail.Kind kind, Vec3 at, double size, double opacity, Vec3 eye, double now) {
        long key = (long) id << 3 | kind.ordinal();
        if (opacity <= 0) {
            FarTrail there = trails.get(key);
            if (there != null) {
                there.pause(now);
            }
            return;
        }
        trails.computeIfAbsent(key, one -> new FarTrail(kind, size, id * 0.731))
                .leave(Conv.core(at), opacity, Math.max(kind.isColumn() ? 2.5 : 3.5, at.distanceTo(eye) * 0.006) * (kind == FarTrail.Kind.FALLING ? 0.5 : 1), now);
    }

    /** Something shines here in this frame. */
    void lamp(Vec3 at, int colour, double size, double strength) {
        lamps.add(new Lamp(at, colour, size, strength, false));
    }

    /** As {@link #lamp}, for one on the ground. */
    void groundLamp(Vec3 at, int colour, double size, double strength) {
        lamps.add(new Lamp(at, colour, size, strength, true));
    }

    /** Large explosions leave smoke rising long after their cloud has gone. */
    private void smoulder(Vec3 eye, double now) {
        for (ClientBlastManager.Strike strike : ClientBlastManager.strikes()) {
            if (strike.ageSec() < SMOULDERS_AFTER) {
                continue;
            }
            smoulders.computeIfAbsent(strike.id(), id -> {
                double size = Math.clamp(Math.sqrt(strike.scale()), 0.7, 3.0);
                return new Smoulder(new FarTrail(FarTrail.Kind.SMOULDER, size, id * 0.731), new Vec3(strike.x(), strike.y(), strike.z()),
                        now, now + 70 + 60 * size);
            });
        }
        smoulders.values().removeIf(one -> now > one.until && one.trail.isOver(now));
        for (Smoulder one : smoulders.values()) {
            double strength = Math.clamp((now - one.from) / 12, 0.0, 1.0) * Math.clamp((one.until - now) / 30, 0.0, 1.0);
            if (strength > 0.02) {
                one.trail.leave(Conv.core(one.at), strength, Math.max(4, one.at.distanceTo(eye) * 0.01), now);
                lamp(one.at.add(0, 1, 0), 0xD84A12, 9, 0.45 * strength * (1 - ramp(now - one.from, 20, 90)) * ramp(one.at.distanceTo(eye), SMOULDER_FROM, SMOULDER_TO));
            }
        }
    }

    /**
     * Moves everything on to this frame.
     *
     * @param dot how large one dot of the screen is, a block away from the eye
     * @return whether there is anything to draw
     */
    boolean gather(Vec3 eye, double now, double dot, float day, float sunX, float sunY, float sunZ, float rain) {
        double dt = Double.isNaN(before) ? 0 : Math.clamp(now - before, 0.0, 0.25);
        before = Double.isNaN(before) ? now : Math.max(before, now); // cameras are drawn in the same frame
        before = before - now > 1 ? now : before; // another world
        smoke.quads.clear();
        glow.quads.clear();
        smoulder(eye, now);
        trails.values().removeIf(trail -> trail.isOver(now));
        Shine shine = Shine.of(day, sunX, sunY, sunZ, rain);
        for (FarTrail trail : trails.values()) {
            ribbon(trail, eye, now, dot, shine);
        }
        for (Smoulder one : smoulders.values()) {
            ribbon(one.trail, eye, now, dot, shine);
        }
        double dark = (1 - 0.55 * Math.clamp((day - 0.24) / 0.76, 0.0, 1.0)) * (1 - 0.6 * rain);
        for (Lamp lamp : lamps) {
            // By day a lamp on the ground hardly shows
            shine(lamp.at.subtract(eye), lamp.colour, lamp.size, lamp.strength * (lamp.ground ? dark * dark * dark : dark), dot, lamp.ground ? 1.25 : 1.7, lamp.ground);
        }
        lamps.clear();
        sparks.removeIf(spark -> now - spark.born > spark.kind.seconds() || now < spark.born - 5);
        for (Spark spark : sparks) {
            spark.fly(dt);
            draw(spark, eye, now, dot, dark);
        }
        return !smoke.quads.isEmpty() || !glow.quads.isEmpty();
    }

    private void draw(Spark spark, Vec3 eye, double now, double dot, double dark) {
        double left = 1 - (now - spark.born) / spark.kind.seconds();
        Vec3 at = spark.at.subtract(eye);
        double size = spark.kind.glare();
        switch (spark.kind) {
            case FLARE -> {
                double flicker = 0.85 + 0.15 * Math.sin(now * 61 + spark.born * 17);
                shine(at, 0xFFE2B0, size, Math.min(1, left * 3) * flicker, dot, 2.6);
                trail(System.identityHashCode(spark), FarTrail.Kind.ROCKET, spark.at, 0.45, 0.6 * Math.min(1, left * 2), eye, now);
            }
            case MUZZLE -> shine(at, 0xFFB860, size, left, dot, 2.4);
            case HIT -> shine(at, 0xFFC070, size * (1.4 - left * 0.4), left, dot, 3.0);
            default -> {
                if (spark.kind == FarSpark.SHELL && now - spark.born < FarSpark.MUZZLE.seconds()) {
                    shine(at, 0xFFB860, FarSpark.MUZZLE.glare(), 1, dot, 2.4);
                }
                streak(at, spark.velocity, spark.kind == FarSpark.STREAM ? 0xFF8A3A : 0xFFA04A, size, Math.min(1, left * 4) * (0.5 + 0.5 * dark), dot);
            }
        }
    }

    // --- Shapes --------------------------------------------------------------------------------

    /** How smoke is lit: from the sun or moon, and from the sky. */
    private record Shine(Vec3 sun, float red, float green, float blue, float skyRed, float skyGreen, float skyBlue, float clear) {
        private static Shine of(float day, float sunX, float sunY, float sunZ, float rain) {
            float light = Mth.lerp(Mth.sqrt(Math.clamp((day - 0.24f) / 0.76f, 0f, 1f)), 0.20f, 1f);
            // A low sun is orange. At night it is the moon, and that is pale
            float low = (1 - Math.clamp((sunY - 0.05f) / 0.40f, 0f, 1f)) * (day > 0.45f ? 1 : 0) * (1 - rain);
            float direct = light * (1 - 0.7f * rain) * 0.62f;
            return new Shine(new Vec3(sunX, sunY, sunZ), direct * (1.08f + 0.35f * low), direct * (1.03f - 0.30f * low), direct * (0.97f - 0.62f * low),
                    light * 0.42f, light * 0.45f, light * 0.51f, 1 - 0.6f * rain);
        }

        private int on(double shade, double facing, double warm, double opacity) {
            double sunlit = 0.30 + 0.70 * Math.clamp(0.5 + 0.5 * facing, 0.0, 1.0);
            return part(opacity) << 24
                    | part(shade * (skyRed + red * sunlit) + warm) << 16
                    | part(shade * (skyGreen + green * sunlit) + warm * 0.46) << 8
                    | part(shade * (skyBlue + blue * sunlit) + warm * 0.12);
        }
    }

    private static int part(double value) {
        return (int) Math.round(Math.clamp(value, 0.0, 1.0) * 255);
    }

    /** One end of a piece of ribbon: its two edges, and how it looks there. */
    private record Edge(Corner left, Corner right, double distance, double opacity) {
    }

    /** Thick smoke: a soft ball at each place, lit on the side of the sun. */
    private void billows(FarTrail trail, Vec3 eye, double now, double dot, Shine shine) {
        List<FarTrail.Place> places = trail.places(now);
        FarTrail.Kind kind = trail.kind();
        // A column comes and goes as a whole, by how far away its foot is. Its top may be much farther, and would hang in the sky alone
        double foot = kind.isColumn() && !places.isEmpty() ? Conv.mc(places.getLast().at()).distanceTo(eye) : -1;
        for (FarTrail.Place place : places) {
            Vec3 at = Conv.mc(place.at()).subtract(eye);
            double distance = at.length();
            double least = THINNEST * dot * distance;
            double radius = Math.max(place.radius() * 1.35, least);
            double opacity = shine.clear * place.opacity() * Math.min(1, place.radius() * 1.35 / least) * fade(kind, foot < 0 ? distance : foot, place.age());
            if (opacity < FAINT || distance < 1) {
                continue;
            }
            Vec3 ahead = at.scale(1 / distance);
            Vec3 right = ahead.cross(Math.abs(ahead.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
            Vec3 up = right.cross(ahead);
            // Fire at the foot of a column lights it from below
            double warm = kind == FarTrail.Kind.WRECK ? 0.85 * Math.exp(-place.age() / 2.2) : 0;
            int seed = Math.floorMod((int) Math.round(place.along() * 97), 24);
            double turn = place.along() * 40 + place.age() * 0.04 * ((seed & 1) == 0 ? 1 : -1);
            double toward = shine.sun.dot(ahead);
            Corner[] corners = new Corner[4];
            for (int i = 0; i < 4; i++) {
                double u = i == 0 || i == 3 ? -1 : 1;
                double v = i < 2 ? -1 : 1;
                double x = u * Math.cos(turn) - v * Math.sin(turn);
                double y = u * Math.sin(turn) + v * Math.cos(turn);
                Vec3 out = right.scale(x).add(up.scale(y));
                double facing = out.dot(shine.sun) * 0.9 - toward * 0.3;
                corners[i] = corner(at.add(out.scale(radius)), u - 10 - 4 * seed, v, shine.on(kind.shade(), facing, warm, opacity));
            }
            smoke.quads.add(new Quad(corners[0], corners[1], corners[2], corners[3], distance));
        }
    }

    private void ribbon(FarTrail trail, Vec3 eye, double now, double dot, Shine shine) {
        if (trail.kind().billows()) {
            billows(trail, eye, now, dot, shine);
            return;
        }
        List<FarTrail.Place> places = trail.places(now);
        Edge last = null;
        for (int i = 0; i < places.size(); i++) {
            FarTrail.Place place = places.get(i);
            Vec3 at = Conv.mc(place.at()).subtract(eye);
            if (place.opacity() <= 0) {
                last = null;
                continue;
            }
            Vec3 way = Conv.mc(places.get(Math.min(places.size() - 1, i + 1)).at()).subtract(Conv.mc(places.get(Math.max(0, i - 1)).at()));
            double distance = at.length();
            Vec3 across = way.cross(at).normalize();
            if (across.lengthSqr() < 0.5) { // seen exactly from behind
                across = new Vec3(at.z, 0, -at.x).normalize();
            }
            double thinnest = THINNEST * dot * distance * 0.5;
            double radius = Math.max(place.radius(), thinnest);
            double opacity = shine.clear * place.opacity() * Math.min(1, place.radius() / thinnest) * fade(trail.kind(), distance, place.age());
            double facing = across.dot(shine.sun);
            double over = shine.sun.dot(at.scale(-1 / Math.max(1, distance)));
            Edge edge = new Edge(
                    corner(at.add(across.scale(radius)), place.along(), 1, shine.on(trail.kind().shade(), facing + over * 0.4, 0, opacity)),
                    corner(at.subtract(across.scale(radius)), place.along(), -1, shine.on(trail.kind().shade(), -facing + over * 0.4, 0, opacity)),
                    distance, opacity);
            if (last != null && Math.max(last.opacity, opacity) > FAINT) {
                smoke.quads.add(new Quad(last.left, last.right, edge.right, edge.left, (last.distance + distance) / 2));
            }
            last = edge;
        }
    }

    private static double fade(FarTrail.Kind kind, double distance, double age) {
        return switch (kind) {
            // Ice needs a moment to form
            case CONTRAIL -> ramp(age, 0.25, 0.9) * ramp(distance, 4, 30);
            case SMOULDER -> ramp(distance, SMOULDER_FROM, SMOULDER_TO);
            default -> ramp(distance, FADES_FROM, FADES_TO);
        };
    }

    private static double ramp(double x, double from, double to) {
        double t = Math.clamp((x - from) / (to - from), 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }

    private static Corner corner(Vec3 at, double u, double v, int colour) {
        return new Corner((float) at.x, (float) at.y, (float) at.z, (float) u, (float) v, colour);
    }

    /** A round light that faces the eye. It never gets smaller than some dots, but fainter. */
    private void shine(Vec3 at, int colour, double size, double strength, double dot, double dots) {
        shine(at, colour, size, strength, dot, dots, false);
    }

    private void shine(Vec3 at, int colour, double size, double strength, double dot, double dots, boolean ground) {
        double distance = at.length();
        double least = dots * 2.2 * dot * distance;
        double half = Math.max(size, least);
        double shows = strength * Math.max(0.35, Math.min(1, Math.sqrt(size / least)));
        if (shows < FAINT || distance < 1) {
            return;
        }
        Vec3 ahead = at.scale(1 / distance);
        Vec3 right = ahead.cross(Math.abs(ahead.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(half);
        Vec3 up = right.cross(ahead);
        int paint = part(shows) << 24 | colour;
        double one = ground ? GROUND + half : 1; // tells the shader where the middle is
        glow.quads.add(new Quad(corner(at.subtract(right).subtract(up), -one, -one, paint), corner(at.add(right).subtract(up), one, -one, paint),
                corner(at.add(right).add(up), one, one, paint), corner(at.subtract(right).add(up), -one, one, paint), distance));
    }

    private void streak(Vec3 at, Vec3 velocity, int colour, double size, double strength, double dot) {
        double distance = at.length();
        double speed = velocity.length();
        if (speed < 1 || distance < 1) {
            return;
        }
        Vec3 back = velocity.scale(-Math.min(18, speed * 0.03) / speed);
        Vec3 across = velocity.cross(at).normalize();
        if (across.lengthSqr() < 0.5) {
            shine(at, colour, size, strength, dot, 1.4);
            return;
        }
        double least = 1.6 * dot * distance;
        double half = Math.max(size * 0.45, least);
        int paint = part(strength * Math.max(0.4, Math.min(1, size * 0.45 / least))) << 24 | colour;
        Vec3 wide = across.scale(half);
        Vec3 head = at.subtract(back.scale(0.5));
        Vec3 tail = at.add(back.scale(0.5));
        glow.quads.add(new Quad(corner(tail.subtract(wide), -1, -1, paint), corner(head.subtract(wide), 1, -1, paint),
                corner(head.add(wide), 1, 1, paint), corner(tail.add(wide), -1, 1, paint), distance));
    }

    // --- Drawing -------------------------------------------------------------------------------

    boolean isAnyBetween(double from, double to) {
        return smoke.isAnyBetween(from, to) || glow.isAnyBetween(from, to);
    }

    /** Hands all of it to the graphics card, once a frame. */
    void upload(FarThings.Frame frame) {
        try (ByteBufferBuilder memory = new ByteBufferBuilder(1 << 16)) {
            smoke.upload(memory);
        }
        try (ByteBufferBuilder memory = new ByteBufferBuilder(1 << 14)) {
            glow.upload(memory);
        }
        Matrix4f viewProj = new Matrix4f(frame.projection()).mul(frame.viewRot());
        staging.clear();
        viewProj.get(0, staging);
        viewProj.invert(new Matrix4f()).get(64, staging);
        staging.putFloat(128, frame.zeroToOne() ? 1 : 0);
        GpuBuffer filled = uniforms;
        if (filled == null) {
            filled = RenderSystem.getDevice().createBuffer(() -> "Far Air", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, staging.capacity());
            uniforms = filled;
        }
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(filled.slice(), staging);
    }

    void drawSmoke(FarThings.Frame frame, double from, double to) {
        draw(smoke, frame, from, to);
    }

    void drawGlow(FarThings.Frame frame, double from, double to) {
        draw(glow, frame, from, to);
    }

    private void draw(Batch batch, FarThings.Frame frame, double from, double to) {
        int first = batch.after(to);
        int end = batch.after(from);
        GpuBuffer vertices = batch.buffer;
        GpuBuffer filled = uniforms;
        if (first >= end || vertices == null || filled == null) {
            return;
        }
        GpuSampler exact = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> batch.name, frame.screen(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(batch.pipeline));
            pass.setUniform("SolidDepthSampler", frame.solid(), exact);
            pass.setUniform("FarSampler", frame.far(), exact);
            pass.setUniform("Air", filled.slice());
            pass.setVertexBuffer(0, vertices.slice());
            pass.draw((end - first) * 6, 1, first * 6, 0);
        }
    }
}
