package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.sensing.FarShape;
import com.conasg.modernwarfare.core.sensing.FarTrack;
import com.conasg.modernwarfare.core.sensing.FarTrail;
import com.conasg.modernwarfare.core.sensing.GroundLight;
import com.conasg.modernwarfare.core.vehicle.Beacon;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FarFlights;
import com.conasg.modernwarfare.mc.flight.FarFlightsPayload;
import com.conasg.modernwarfare.mc.flight.FarLightsPayload;
import com.conasg.modernwarfare.mc.flight.FarSparksPayload;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.client.FarThings;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.OptionalDouble;

/**
 * Draws aircraft and missiles that are too far away for the game to know them. The server says where they are
 * ({@link FarFlightsPayload}). They have the shape of the real thing, kept on the graphics card with one plain colour for
 * each face, so nothing jumps when the real one takes over. That is also why both are there for a moment: this one fades.
 */
final class FarFlightsRenderer implements FarThings.Painter {

    private static final Logger LOGGER = LoggerFactory.getLogger(FarFlightsRenderer.class);
    /** Without any news for so many seconds, nothing is known of it any more. */
    private static final double FORGOTTEN = 1.5;
    private static final double FADES = 0.4;
    /** The game shows the real ones this many seconds late. */
    private static final double LATE = 0.15;
    /** How quickly one slides from where this was to where the real one is, or back. */
    private static final double SLIDES = 0.1;
    /** This much of the real one may stand before it, in blocks. */
    private static final double OWN_HULL = 40;
    /** Nothing is drawn smaller than this many dots. It gets fainter instead, or it would flicker. */
    private static final double SMALLEST = 5;
    private static final double FAINTEST = 0.4;
    private static final double FLAME = 0.9;
    private static final double RAIN_HIDES = 0.8;
    private static final double SMALLEST_FLAME = 1.6;
    private static final int MOST = 256;
    private static final int SLOT = 256;
    private static final int MOST_SIZES = 5;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("SolidDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("FarSampler", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("Flight", UniformType.UNIFORM_BUFFER)
            .build();
    /** First only how near each face is, or those behind would show through where it is faint. */
    private static final RenderPipeline HULL_DEPTH = hull("far_flight_depth",
            new ColorTargetState(Optional.empty(), ColorTargetState.DEFAULT.format(), ColorTargetState.WRITE_NONE), true, 0);
    private static final RenderPipeline HULL = hull("far_flight",
            new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), ColorTargetState.DEFAULT.format(), ColorTargetState.WRITE_COLOR), false, 0);
    /** For thermal sights, how warm they are goes into the alpha of the picture. */
    private static final RenderPipeline HULL_WARMTH = hull("far_flight_warmth",
            new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), ColorTargetState.DEFAULT.format(), ColorTargetState.WRITE_ALPHA), false, 0.55f);
    private static final RenderPipeline GLOW = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(ModernWarfare.id("pipeline/far_flame"))
            .withVertexShader(ModernWarfare.id("core/far_flame"))
            .withFragmentShader(ModernWarfare.id("core/far_flame"))
            .withBindGroupLayout(LAYOUT)
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.of(new BlendFunction(BlendFactor.ONE, BlendFactor.ONE)),
                    ColorTargetState.DEFAULT.format(), ColorTargetState.WRITE_COLOR))
            .withDepthStencilState(Optional.empty())
            .build());

    private static RenderPipeline hull(String name, ColorTargetState color, boolean first, float warmth) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(ModernWarfare.id("pipeline/" + name))
                .withVertexShader(ModernWarfare.id("core/far_flight"))
                .withFragmentShader(ModernWarfare.id("core/far_flight"))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR_NORMAL)
                .withBindGroupLayout(LAYOUT)
                .withCull(false)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(color)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, first));
        if (warmth > 0) {
            builder.withShaderDefine("WARMTH", warmth);
        }
        return RenderPipelines.register(builder.build());
    }

    private static final class Flight {
        private final FarTrack track;
        private FarShape shape;
        private VehiclePaint paint;
        private boolean burning;
        private boolean lit;
        private boolean falling;
        private double strength;
        /** Comes and goes with the news of it, whether the real one is there or not. */
        private double fresh;
        private double drawnAt;
        private Vec3 shown;
        private Vec3 gap = Vec3.ZERO;
        private Quat turn;
        private boolean real;
        /** Shot down, landed or gone behind a hill. */
        private boolean gone;

        private Flight(FarFlightsPayload.Far far, double now) {
            track = new FarTrack(place(far), Conv.core(far.velocity()), quat(far.turn()), now);
            shape = far.shape();
            paint = far.paint();
            drawnAt = now;
            shown = Conv.mc(track.at(now));
            turn = track.turn(now);
        }

        private void hear(FarFlightsPayload.Far far, double now) {
            track.report(place(far), Conv.core(far.velocity()), quat(far.turn()), now);
            shape = far.shape();
            paint = far.paint();
            burning = far.burning();
            lit = far.lit();
            falling = far.falling();
            gone = false;
        }

        private static com.conasg.modernwarfare.core.math.Vec3 place(FarFlightsPayload.Far far) {
            return Conv.core(far.at().subtract(far.velocity().scale(LATE)));
        }

        /** Works out what to show now. The real one is followed for as long as there is one, so that they never part. */
        private void move(@Nullable Entity one, double now, float partialTick) {
            double step = Math.clamp(now - drawnAt, 0.0, 1.0);
            drawnAt = now;
            Vec3 at = one != null ? place(one, partialTick) : Conv.mc(track.at(now));
            if (real != (one != null)) {
                real = one != null;
                gap = shown.subtract(at);
                strength = real || !isKnown(now) ? strength : 1; // it was there all along
            }
            gap = gap.lengthSqr() > 10_000 ? Vec3.ZERO : gap.scale(Math.exp(-step / SLIDES));
            shown = at.add(gap);
            turn = one != null ? turn(one, partialTick) : track.turn(now);
            double wanted = one != null ? lostInFog(shown.distanceTo(Minecraft.getInstance().gameRenderer.mainCamera().position())) : isKnown(now) ? 1 : 0;
            double by = gone && one == null ? step / FADES * 4 : step / FADES;
            strength += Math.clamp(wanted - strength, -by, by);
            fresh += Math.clamp((one != null || isKnown(now) ? 1 : 0) - fresh, -by, by);
        }

        private boolean isKnown(double now) {
            return !gone && Math.abs(track.silence(now)) < FORGOTTEN;
        }

        private static Vec3 place(Entity one, float partialTick) {
            return one instanceof VehicleEntity vehicle ? Conv.mc(vehicle.state(partialTick).position()) : one.getPosition(partialTick);
        }

        private static Quat turn(Entity one, float partialTick) {
            return one instanceof VehicleEntity vehicle ? vehicle.state(partialTick).rotation()
                    : quat(FarFlights.missileTurn(Mth.rotLerp(partialTick, one.yRotO, one.getYRot()), Mth.lerp(partialTick, one.xRotO, one.getXRot())));
        }
    }

    /** A shape and its paint, which is part of its mesh. */
    private record Look(FarShape shape, VehiclePaint paint) {
    }

    /** @param flame where that comes out, in its own space */
    private record Mesh(GpuBuffer vertices, int count, Vector3f flame) {
    }

    /** @param slot where in the uniforms it is */
    private record Seen(Mesh mesh, double distance, int slot, boolean burning) {
    }

    private final Map<Integer, Flight> flights = new HashMap<>();
    private final Map<Look, Optional<Mesh>> meshes = new HashMap<>();
    private final ByteBuffer staging = ByteBuffer.allocateDirect(SLOT * MOST).order(ByteOrder.nativeOrder());
    private List<Seen> seen = List.of();
    private boolean written;
    @Nullable
    private GpuBuffer uniforms;
    private final Map<Long, TextureTarget> depths = new HashMap<>();

    private final FarSmoke smoke = new FarSmoke();

    static void register() {
        FarFlightsRenderer renderer = new FarFlightsRenderer();
        FarThings.setPainter(renderer);
        ClientPlayNetworking.registerGlobalReceiver(FarSparksPayload.TYPE, (payload, context) -> context.client().execute(() -> {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                renderer.smoke.hear(payload, now(level, 0));
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(FarLightsPayload.TYPE, (payload, context) -> context.client().execute(() -> {
            renderer.lights = payload.all();
            renderer.lit = Minecraft.getInstance().level;
        }));
        ClientPlayNetworking.registerGlobalReceiver(FarFlightsPayload.TYPE, (payload, context) -> context.client().execute(() -> renderer.hear(payload)));
    }

    private List<FarLightsPayload.Light> lights = List.of();
    /** The world they are in. News of a new one may come before its first picture. */
    @Nullable
    private ClientLevel lit;

    private static Quat quat(Quaternionf q) {
        return new Quat(q.x, q.y, q.z, q.w);
    }

    private static double now(ClientLevel level, float partialTick) {
        return (level.getGameTime() + partialTick) / 20.0;
    }

    private void hear(FarFlightsPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        double now = now(level, 0);
        flights.values().forEach(flight -> flight.gone = true);
        for (FarFlightsPayload.Far far : payload.all()) {
            Flight flight = flights.computeIfAbsent(far.id(), id -> new Flight(far, now));
            flight.hear(far, now);
        }
    }

    // --- What there is to draw -----------------------------------------------------------------

    /** @param strength 0 to 1, as the real one may be there too */
    private record Placed(Flight flight, Vec3 at, double distance, double strength) {
    }

    private List<Placed> placed = List.of();
    @Nullable
    private ClientLevel known;

    @Override
    public boolean prepare(FarThings.View view) {
        Vec3 eye = view.eye();
        float partialTick = view.partialTick();
        ClientLevel level = Minecraft.getInstance().level;
        written = false;
        seen = List.of();
        placed = List.of();
        if (level == null) {
            flights.clear();
            smoke.clear();
            return false;
        }
        if (level != known) { // smoke of another world
            known = level;
            flights.clear();
            smoke.clear();
        }
        LocalPlayer player = Minecraft.getInstance().player;
        double range = CameraFeeds.drawingRange();
        boolean blind = range < 0 && (Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.fogType != FogType.NONE
                || (player != null && (player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.DARKNESS))));
        double now = now(level, partialTick);
        List<Placed> all = new ArrayList<>();
        flights.entrySet().removeIf(e -> {
            Flight flight = e.getValue();
            Entity real = level.getEntity(e.getKey());
            flight.move(real, now, partialTick);
            if (real == null && !flight.isKnown(now) && flight.strength <= 0) {
                return true;
            }
            double distance = flight.shown.distanceTo(eye);
            double strength = range < 0 ? flight.strength : onScreen(flight, distance, range);
            smoke(e.getKey(), flight, strength, level, eye, now, partialTick);
            if (strength > 0 && !blind && flight.shape.hasHull()) {
                all.add(new Placed(flight, flight.shown, distance, strength));
            }
            return false;
        });
        all.sort(Comparator.comparingDouble(one -> -one.distance));
        placed = all.size() > MOST ? all.subList(all.size() - MOST, all.size()) : all;
        contrails(level, eye, now, partialTick);
        groundLights(level, eye);
        FlareSights.fromAfar(smoke, level, eye, now, partialTick);
        boolean anySmoke = smoke.gather(eye, now, view.dot(), view.dayLight(), view.sunX(), view.sunY(), view.sunZ(), level.getRainLevel(partialTick));
        smoky = anySmoke && !blind;
        return !placed.isEmpty() || smoky;
    }

    private boolean smoky;

    /** A camera shows the real one only so far, and then all at once no more. So this one is there before that. */
    private static double onScreen(Flight flight, double distance, double range) {
        double beyond = flight.real ? Math.clamp((distance / range - 0.8) / 0.15, 0.0, 1.0) : 1;
        return beyond * Math.min(1, flight.fresh);
    }

    /** The smoke behind one of them, or over it, and what shines on it. */
    private void smoke(int id, Flight flight, double strength, ClientLevel level, Vec3 eye, double now, float partialTick) {
        if (!flight.isKnown(now)) {
            return;
        }
        Vec3 at = flight.shown;
        if (flight.shape == FarShape.WRECK) {
            smoke.trail(id, FarTrail.Kind.WRECK, at.add(0, 1.5, 0), 1, 1, eye, now);
            double flicker = 0.8 + 0.2 * Math.sin(now * 13 + id) * Math.sin(now * 7.3);
            smoke.lamp(at.add(0, 1.8, 0), 0xFF6A1C, 5.5, strength * flicker);
            smoke.lamp(at.add(0, 5, 0), 0xC23C08, 26, 0.35 * strength * flicker); // on the haze and smoke round it
            return;
        }
        smoke.trail(id, FarTrail.Kind.FALLING, at, 1, flight.falling ? 1 : 0, eye, now);
        if (flight.falling) {
            smoke.lamp(at, 0xFF7420, 5, strength * (0.85 + 0.15 * Math.sin(now * 23 + id)));
        }
        if (flight.shape.isRocket()) {
            Vec3 way = Conv.mc(flight.turn.rotate(new com.conasg.modernwarfare.core.math.Vec3(0, 0, 1)));
            smoke.trail(id, FarTrail.Kind.ROCKET, at.add(way.scale(flight.shape.length() * 0.5)), Math.clamp(flight.shape.length() / 5, 0.7, 1.4), flight.burning ? 1 : 0, eye, now);
        }
        if (flight.lit && strength > 0) {
            for (Beacon lamp : lamps(flight.shape)) {
                if (AirfieldLights.isOn(lamp, id, level.getGameTime() + partialTick)) {
                    smoke.lamp(at.add(Conv.mc(flight.turn.rotate(lamp.at()))), lamp.colour(), lamp.every() > 0 ? 1.5 : 0.8, strength * (lamp.every() > 0 ? 1 : 0.7));
                }
            }
        }
    }

    private static List<Beacon> lamps(FarShape shape) {
        return switch (shape) {
            case GRIPEN -> Vehicles.GRIPEN.fittings().beacons();
            case A400M -> Vehicles.A400M.fittings().beacons();
            case APACHE -> Vehicles.APACHE.fittings().beacons();
            case CHINOOK -> Vehicles.CHINOOK.fittings().beacons();
            case TB2 -> Vehicles.TB2.fittings().beacons();
            default -> List.of();
        };
    }

    /** Runways, and the lamps of a base. */
    private void groundLights(ClientLevel level, Vec3 eye) {
        Set<BlockPos> near = AirfieldLights.takeDrawn();
        if (lit != level) {
            return;
        }
        for (FarLightsPayload.Light light : lights) {
            Vec3 at = Vec3.atBottomCenterOf(light.pos()).add(0, light.kind().isRunway() ? AirfieldLights.LAMP : 0.5, 0);
            double distance = at.distanceTo(eye);
            double strength = light.kind().strength(distance, near.contains(light.pos()) ? GroundLight.near(distance) : 0);
            if (strength > 0) {
                smoke.groundLamp(at, light.kind().colour(), light.kind().size(distance), strength);
            }
        }
    }

    /** Ice behind the engines of every plane high up, near or far. */
    private void contrails(ClientLevel level, Vec3 eye, double now, float partialTick) {
        for (Map.Entry<Integer, Flight> e : flights.entrySet()) {
            Flight flight = e.getValue();
            if (!flight.real && flight.isKnown(now) && !flight.falling) {
                contrail(e.getKey(), flight.shape, flight.shown, flight.turn, eye, now);
            }
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof VehicleEntity plane && plane.isFlying() && !plane.damage().isWreck()) {
                FarShape shape = FarShape.ofVehicle(plane.spec().id());
                if (shape != null) {
                    var state = plane.state(partialTick);
                    contrail(plane.getId(), shape, Conv.mc(state.position()), state.rotation(), eye, now);
                }
            }
        }
    }

    private void contrail(int id, FarShape shape, Vec3 at, Quat turn, Vec3 eye, double now) {
        if (!shape.leavesContrails()) {
            return;
        }
        boolean large = shape == FarShape.A400M;
        double strength = FarTrail.contrail(at.y);
        for (int side = -1; side <= 1; side += 2) {
            Vec3 from = at.add(Conv.mc(turn.rotate(new com.conasg.modernwarfare.core.math.Vec3(side * (large ? 7 : 0.7), large ? 5 : 1.8, large ? -4 : -8))));
            smoke.trail(id * 2 + (side + 1) / 2, FarTrail.Kind.CONTRAIL, from, large ? 1.2 : 0.8, strength, eye, now);
        }
    }

    /** How much of the real one the game hides in the fog at the edge of its land. There this one stays. */
    private static double lostInFog(double distance) {
        FogData fog = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.fogData;
        return Math.clamp((distance - fog.renderDistanceStart) / Math.max(1, fog.renderDistanceEnd - fog.renderDistanceStart), 0.0, 1.0);
    }

    @Override
    public boolean isAnyBetween(double from, double to) {
        for (Placed one : placed) {
            if (one.distance > from && one.distance <= to) {
                return true;
            }
        }
        return smoky && smoke.isAnyBetween(from, to);
    }

    /** Puts all of them into the uniforms, once a frame. */
    private void write(FarThings.Frame frame) {
        ClientLevel level = Minecraft.getInstance().level;
        written = true;
        if (level == null) {
            return;
        }
        Matrix4f viewProj = new Matrix4f(frame.projection()).mul(frame.viewRot());
        Matrix4f inverse = new Matrix4f(viewProj).invert();
        double dot = 2.0 / (frame.projection().m11() * frame.height()); // the height of one, seen from one block away
        List<Seen> all = new ArrayList<>();
        staging.clear();
        for (Placed one : placed) {
            Mesh mesh = meshes.computeIfAbsent(new Look(one.flight.shape, one.flight.paint), FarFlightsRenderer::build).orElse(null);
            if (mesh == null) {
                continue;
            }
            double dots = one.flight.shape.length() / (one.distance * dot);
            double larger = Math.max(1, SMALLEST / dots);
            double alpha = one.strength * (1 - RAIN_HIDES * level.getRainLevel(frame.partialTick())) * Math.max(FAINTEST, 1 / larger);
            Quat turn = one.flight.turn;
            Matrix4f model = new Matrix4f()
                    .translation((float) (one.at.x - frame.eye().x), (float) (one.at.y - frame.eye().y), (float) (one.at.z - frame.eye().z))
                    .rotate(new Quaternionf((float) turn.x(), (float) turn.y(), (float) turn.z(), (float) turn.w()))
                    .scale((float) larger);
            int start = all.size() * SLOT;
            model.get(start, staging);
            viewProj.get(start + 64, staging);
            inverse.get(start + 128, staging);
            staging.position(start + 192);
            staging.putFloat(frame.sunX()).putFloat(frame.sunY()).putFloat(frame.sunZ()).putFloat(frame.dayLight());
            staging.putFloat((float) alpha).putFloat(frame.zeroToOne() ? 1 : 0)
                    .putFloat((float) Math.max(FLAME, SMALLEST_FLAME * dot * one.distance)).putFloat((float) (one.strength * glare(one, mesh, model)));
            staging.putFloat(mesh.flame.x).putFloat(mesh.flame.y).putFloat(mesh.flame.z).putFloat((float) (one.flight.real ? OWN_HULL : 0));
            all.add(new Seen(mesh, one.distance, all.size(), one.flight.burning));
        }
        seen = all;
        if (all.isEmpty()) {
            return;
        }
        GpuBuffer filled = uniforms;
        if (filled == null) {
            filled = RenderSystem.getDevice().createBuffer(() -> "Far Flights", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SLOT * MOST);
            uniforms = filled;
        }
        staging.position(0).limit(all.size() * SLOT);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(filled.slice(0, staging.limit()), staging);
    }

    /** A jet's flame is inside its pipe and hidden from ahead. A rocket's is longer than the rocket. */
    private static double glare(Placed one, Mesh mesh, Matrix4f model) {
        Vector3f back = model.transformDirection(new Vector3f(0, 0, Math.signum(mesh.flame.z)));
        Vector3f here = model.getTranslation(new Vector3f());
        double behind = -back.dot(here.normalize());
        double least = one.flight.shape == FarShape.GRIPEN ? 0 : 0.6;
        return Math.clamp(least + (behind + 0.3) * (1 - least), least, 1.0);
    }

    @Override
    public void draw(FarThings.Frame frame, double from, double to) {
        if (!written) {
            write(frame);
            if (smoky) {
                smoke.upload(frame);
            }
        }
        if (smoky) {
            smoke.drawSmoke(frame, from, to);
        }
        drawHulls(frame, from, to);
        if (smoky) {
            smoke.drawGlow(frame, from, to);
        }
    }

    private void drawHulls(FarThings.Frame frame, double from, double to) {
        List<Seen> some = seen.stream().filter(one -> one.distance > from && one.distance <= to).toList();
        GpuBuffer filled = uniforms;
        GpuTextureView near = depthView(frame.width(), frame.height());
        if (some.isEmpty() || filled == null || near == null) {
            return;
        }
        GpuSampler exact = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (RenderPass pass = encoder.createRenderPass(() -> "Far Flights", frame.screen(), Optional.empty(), near, OptionalDouble.of(0.0))) {
            for (RenderPipeline pipeline : frame.thermal() ? new RenderPipeline[] {HULL_DEPTH, HULL, HULL_WARMTH} : new RenderPipeline[] {HULL_DEPTH, HULL}) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                pass.setUniform("SolidDepthSampler", frame.solid(), exact);
                pass.setUniform("FarSampler", frame.far(), exact);
                for (Seen one : some) {
                    pass.setUniform("Flight", filled.slice((long) one.slot * SLOT, SLOT));
                    pass.setVertexBuffer(0, one.mesh.vertices.slice());
                    pass.draw(one.mesh.count, 1, 0, 0);
                }
            }
        }
        if (some.stream().noneMatch(Seen::burning)) {
            return;
        }
        try (RenderPass pass = encoder.createRenderPass(() -> "Far Flames", frame.screen(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(GLOW));
            pass.setUniform("SolidDepthSampler", frame.solid(), exact);
            pass.setUniform("FarSampler", frame.far(), exact);
            for (Seen one : some) {
                if (one.burning) {
                    pass.setUniform("Flight", filled.slice((long) one.slot * SLOT, SLOT));
                    pass.draw(6, 1, 0, 0);
                }
            }
        }
    }

    /** Which of their own faces is nearer. The game's own depth is too coarse out there. One for each size of picture. */
    @Nullable
    private GpuTextureView depthView(int width, int height) {
        long size = (long) width << 32 | height;
        TextureTarget own = depths.get(size);
        if (own == null) {
            if (depths.size() >= MOST_SIZES) { // somebody has resized the window
                depths.values().forEach(TextureTarget::destroyBuffers);
                depths.clear();
            }
            own = new TextureTarget("Far Flights Depth", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            depths.put(size, own);
        }
        return own.getDepthTextureView();
    }

    // --- Shapes --------------------------------------------------------------------------------

    /** One mesh of a shape, and where it sits. */
    private record Part(String mesh, double x, double y, double z) {
        private static Part of(String mesh) {
            return new Part(mesh, 0, 0, 0);
        }
    }

    /** The parts as their renderers put them together in flight, with the wheels up. What turns too fast to be seen is left out. */
    private static List<Part> parts(FarShape shape) {
        String name = shape.model();
        return switch (shape) {
            case GRIPEN -> List.of(Part.of(name), Part.of(name + "_wing_left"), Part.of(name + "_wing_right"),
                    new Part(name + "_canard_left", 1.05, 2.22, 2.05), new Part(name + "_canard_right", -1.05, 2.22, 2.05),
                    new Part(name + "_elevon_left", 0, 1.98, -3.50), new Part(name + "_elevon_right", 0, 1.98, -3.50));
            case A400M, TB2 -> List.of(Part.of(name), Part.of(name + "_wing_left"), Part.of(name + "_wing_right"));
            case CRUISE -> List.of(Part.of(name), Part.of(name + "_tail"),
                    new Part(name + "_wing_right", 0.096, 0.132, -0.192), new Part(name + "_wing_left", -0.096, 0.132, -0.192));
            case ATTACK_DRONE -> List.of(Part.of(name + "_body"));
            default -> List.of(Part.of(name));
        };
    }

    private static String texture(FarShape shape) {
        return switch (shape) {
            case REENTRY -> "ballistic_missile";
            case GUIDED_ROCKET, TACTICAL_MISSILE -> "rocket_pod";
            default -> shape.model();
        };
    }

    private static Optional<Mesh> build(Look look) {
        FarShape shape = look.shape;
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        Identifier paint = ModernWarfare.id("textures/entity/" + look.paint.texture(texture(shape)) + ".png");
        try (InputStream in = resources.open(paint); NativeImage image = NativeImage.read(in);
             ByteBufferBuilder memory = new ByteBufferBuilder(1 << 18)) {
            BufferBuilder out = new BufferBuilder(memory, PrimitiveTopology.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            int[] count = {0};
            float[] end = {0};
            for (Part part : parts(shape)) {
                ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/" + part.mesh + ".obj")).forEachCorner((x, y, z, nx, ny, nz, u, v) -> {
                    out.addVertex((float) (x + part.x), (float) (y + part.y), (float) (z + part.z)).setColor(colour(image, u, v)).setNormal(nx, ny, nz);
                    count[0]++;
                    end[0] = Math.max(end[0], z);
                });
            }
            try (MeshData mesh = out.build()) {
                if (mesh == null) {
                    return Optional.empty();
                }
                return Optional.of(new Mesh(RenderSystem.getDevice().createBuffer(() -> "Far " + shape, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer()), count[0],
                        shape == FarShape.GRIPEN ? new Vector3f(0, 1.81f, -6.1f) : new Vector3f(0, 0, end[0])));
            }
        } catch (IOException e) {
            LOGGER.warn("No far shape for {}", shape, e);
            return Optional.empty();
        }
    }

    /** The colour round one spot of the paint. */
    private static int colour(NativeImage image, float u, float v) {
        int red = 0;
        int green = 0;
        int blue = 0;
        int count = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                int x = Math.floorMod((int) (u * image.getWidth()) + dx, image.getWidth());
                int y = Math.floorMod((int) (v * image.getHeight()) + dy, image.getHeight());
                int dot = image.getPixel(x, y);
                if (dot >>> 24 > 127) {
                    red += (dot >> 16) & 0xFF;
                    green += (dot >> 8) & 0xFF;
                    blue += dot & 0xFF;
                    count++;
                }
            }
        }
        return count == 0 ? 0xFF707070 : 0xFF000000 | ((red / count) << 16) | ((green / count) << 8) | (blue / count);
    }
}
