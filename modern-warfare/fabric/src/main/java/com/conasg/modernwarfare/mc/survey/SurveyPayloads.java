package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Between a Drone Terminal and whoever sits at it. */
public final class SurveyPayloads {

    private SurveyPayloads() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Shows.TYPE, Shows.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Order.TYPE, Order.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Order.TYPE, (p, ctx) -> TerminalSessions.handle(ctx.player(), p));
    }

    private static void write(FriendlyByteBuf buf, Route route) {
        buf.writeVarInt(route.points().size());
        for (Vec3 p : route.points()) {
            buf.writeInt(Mth.floor(p.x())).writeInt(Mth.floor(p.z()));
        }
        buf.writeEnum(route.shape());
        buf.writeVarInt(route.laps());
        buf.writeEnum(route.height());
    }

    private static Route readRoute(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        if (size < 0 || size > Route.MOST_POINTS) {
            throw new IllegalArgumentException("Too many points: " + size);
        }
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            points.add(new Vec3(buf.readInt() + 0.5, 0, buf.readInt() + 0.5));
        }
        return new Route(points, buf.readEnum(Route.Shape.class), buf.readVarInt(), buf.readEnum(Route.Height.class));
    }

    private static List<Pad> readPads(FriendlyByteBuf buf) {
        List<Pad> pads = new ArrayList<>();
        for (int i = buf.readVarInt(); i > 0; i--) {
            pads.add(Pad.read(buf));
        }
        return pads;
    }

    /**
     * How a drone is getting on.
     *
     * @param ago    seconds since it was last heard
     * @param home   where it will land
     * @param unsent map tiles it is carrying that have not arrived
     */
    public record Drone(int entity, net.minecraft.world.phys.Vec3 at, float heading, float speed, SurveyPilot.Phase phase, float litres, float along, boolean finished,
                        int signal, int ago, net.minecraft.world.phys.Vec3 home, String operator, Optional<Route> route, int found, int unsent, Optional<net.minecraft.world.phys.Vec3> watched) {

        Drone asOf(int nowSignal, int seconds, int stillUnsent) {
            return new Drone(entity, at, heading, speed, phase, litres, along, finished, nowSignal, seconds, home, operator, route, found, stillUnsent, watched);
        }

        public boolean isAway() {
            return phase != SurveyPilot.Phase.STANDING;
        }

        /** Stands in for a block, which is what tells camera feeds apart. No camera can be so far below the world. */
        public BlockPos camera() {
            return cameraOf(entity);
        }

        private static void write(FriendlyByteBuf buf, Drone d) {
            buf.writeVarInt(d.entity);
            net.minecraft.world.phys.Vec3.STREAM_CODEC.encode(buf, d.at);
            buf.writeFloat(d.heading).writeFloat(d.speed);
            buf.writeEnum(d.phase);
            buf.writeFloat(d.litres).writeFloat(d.along).writeBoolean(d.finished);
            buf.writeVarInt(d.signal);
            buf.writeVarInt(d.ago);
            net.minecraft.world.phys.Vec3.STREAM_CODEC.encode(buf, d.home);
            buf.writeUtf(d.operator);
            buf.writeOptional(d.route, SurveyPayloads::write);
            buf.writeVarInt(d.found);
            buf.writeVarInt(d.unsent);
            buf.writeOptional(d.watched, net.minecraft.world.phys.Vec3.STREAM_CODEC);
        }

        private static Drone read(FriendlyByteBuf buf) {
            return new Drone(buf.readVarInt(), net.minecraft.world.phys.Vec3.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(), buf.readEnum(SurveyPilot.Phase.class), buf.readFloat(), buf.readFloat(), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), net.minecraft.world.phys.Vec3.STREAM_CODEC.decode(buf), buf.readUtf(), buf.readOptional(SurveyPayloads::readRoute), buf.readVarInt(), buf.readVarInt(),
                    buf.readOptional(net.minecraft.world.phys.Vec3.STREAM_CODEC));
        }
    }

    private static final int BELOW = -2000;

    public static BlockPos cameraOf(int entity) {
        return new BlockPos(entity, BELOW, 0);
    }

    /** The second camera of a drone that somebody flies from a screen: the one in its nose. */
    public static BlockPos noseOf(int entity) {
        return new BlockPos(entity, BELOW, 1);
    }

    /** Whether a feed is from either camera of this drone. */
    public static boolean isOn(int entity, BlockPos camera) {
        return isDrone(camera) && camera.getX() == entity;
    }

    /** Whether the camera of a feed is on a drone. */
    public static boolean isDrone(BlockPos camera) {
        return camera.getY() == BELOW;
    }

    /** A pad that the terminal is cabled to. */
    public record Pad(BlockPos at, String name, float diesel, boolean bereaved, Optional<Drone> drone) {
        private static void write(FriendlyByteBuf buf, Pad p) {
            buf.writeBlockPos(p.at);
            buf.writeUtf(p.name);
            buf.writeFloat(p.diesel);
            buf.writeBoolean(p.bereaved);
            buf.writeOptional(p.drone, Drone::write);
        }

        private static Pad read(FriendlyByteBuf buf) {
            return new Pad(buf.readBlockPos(), buf.readUtf(), buf.readFloat(), buf.readBoolean(), buf.readOptional(Drone::read));
        }
    }

    /**
     * Server to whoever works at the screen or stands in front of it: everything on it.
     *
     * @param opens  whether to put the screen up
     * @param last   the route that was flown last from here
     * @param answer what became of the last order, as the end of a key in the language file, or empty
     * @param shown  the pad whose drone is on the wall
     * @param picture whether the wall shows what its camera sees, and not the map
     */
    public record Shows(BlockPos terminal, boolean opens, List<Pad> pads, Optional<Route> last, String answer, Optional<BlockPos> shown, boolean picture) implements CustomPacketPayload {
        public static final Type<Shows> TYPE = new Type<>(ModernWarfare.id("drone_terminal"));
        static final StreamCodec<RegistryFriendlyByteBuf, Shows> CODEC = StreamCodec.ofMember((p, buf) -> {
            buf.writeBlockPos(p.terminal);
            buf.writeBoolean(p.opens);
            buf.writeVarInt(p.pads.size());
            p.pads.forEach(pad -> Pad.write(buf, pad));
            buf.writeOptional(p.last, SurveyPayloads::write);
            buf.writeUtf(p.answer);
            buf.writeOptional(p.shown, BlockPos.STREAM_CODEC);
            buf.writeBoolean(p.picture);
        }, buf -> new Shows(buf.readBlockPos(), buf.readBoolean(), readPads(buf), buf.readOptional(SurveyPayloads::readRoute), buf.readUtf(), buf.readOptional(BlockPos.STREAM_CODEC), buf.readBoolean()));

        @Override
        public Type<Shows> type() {
            return TYPE;
        }
    }

    public enum Act {
        /** Still at the screen. {@code a} is 1 while they look through the camera. */
        STAY,
        /** Take off, or fly this route from now on. */
        FLY, RECALL, TAKE, LET_GO,
        /** {@code a} turns left, {@code b} climbs, and {@code c} above 0 hangs still. */
        STEER,
        /** {@code a} and {@code b} are where the camera should point, in the game's degrees. */
        LOOK, AHEAD, ZOOM, THERMAL,
        /** Puts what is in the middle of the picture on the map, exactly. */
        MARK, CLOSE
    }

    /**
     * To the server.
     *
     * @param pad the pad whose drone it is for
     * @param eye where the camera was in the picture that somebody clicked, as it has flown on since
     */
    public record Order(BlockPos terminal, BlockPos pad, Act act, float a, float b, float c, Optional<Route> route, Optional<net.minecraft.world.phys.Vec3> eye) implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(ModernWarfare.id("drone_order"));
        static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = StreamCodec.ofMember((p, buf) -> {
            buf.writeBlockPos(p.terminal);
            buf.writeBlockPos(p.pad);
            buf.writeEnum(p.act);
            buf.writeFloat(p.a).writeFloat(p.b).writeFloat(p.c);
            buf.writeOptional(p.route, SurveyPayloads::write);
            buf.writeOptional(p.eye, net.minecraft.world.phys.Vec3.STREAM_CODEC);
        }, buf -> new Order(buf.readBlockPos(), buf.readBlockPos(), buf.readEnum(Act.class), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readOptional(SurveyPayloads::readRoute),
                buf.readOptional(net.minecraft.world.phys.Vec3.STREAM_CODEC)));

        boolean isSound() {
            return Float.isFinite(a) && Float.isFinite(b) && Float.isFinite(c) && eye.map(net.minecraft.world.phys.Vec3::isFinite).orElse(true);
        }

        @Override
        public Type<Order> type() {
            return TYPE;
        }
    }
}
