package com.conasg.modernwarfare.mc.strike;

import com.conasg.modernwarfare.core.strike.StrikePilot;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Between a Combat Drone Monitor and whoever works at it. */
public final class StrikePayloads {

    private StrikePayloads() {
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Shows.TYPE, Shows.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Order.TYPE, Order.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Order.TYPE, (p, ctx) -> StrikeSessions.handle(ctx.player(), p));
    }

    /**
     * How a drone is doing, or was when it was last heard.
     *
     * @param velocity blocks per second
     * @param pitch    how far its nose points down, in degrees
     * @param bank     how far it leans to the right, in degrees
     * @param above    how far it is above the land, or -1 if nobody knows
     * @param ago      seconds since it was heard
     * @param ready    whether its engine works
     * @param watched  what its camera is kept on
     * @param follows  the name of what the camera follows there
     * @param threat   the worst thing that is after it
     * @param seconds  until that gets there
     */
    public record Drone(int id, Vec3 at, Vec3 velocity, float heading, float pitch, float bank, StrikePilot.Phase phase, boolean flying, float above, float litres, boolean low,
                        int signal, int ago, int bombs, boolean inReach, boolean ready, String pilot, String gunner, Vec3 home, Optional<Vec3> watched, Optional<String> follows,
                        Optional<Threat.Kind> threat, float seconds) {

        Drone asOf(int nowSignal, int nowAgo) {
            return new Drone(id, at, velocity, heading, pitch, bank, phase, flying, above, litres, low, nowSignal, nowAgo, bombs, inReach, ready, pilot, gunner, home, watched, follows, threat, seconds);
        }

        public boolean isAway() {
            return phase != StrikePilot.Phase.PARKED;
        }

        private static void write(FriendlyByteBuf buf, Drone d) {
            buf.writeVarInt(d.id);
            Vec3.STREAM_CODEC.encode(buf, d.at);
            Vec3.STREAM_CODEC.encode(buf, d.velocity);
            buf.writeFloat(d.heading).writeFloat(d.pitch).writeFloat(d.bank);
            buf.writeEnum(d.phase);
            buf.writeBoolean(d.flying);
            buf.writeFloat(d.above).writeFloat(d.litres);
            buf.writeBoolean(d.low);
            buf.writeVarInt(d.signal);
            buf.writeVarInt(d.ago);
            buf.writeVarInt(d.bombs);
            buf.writeBoolean(d.inReach);
            buf.writeBoolean(d.ready);
            buf.writeUtf(d.pilot);
            buf.writeUtf(d.gunner);
            Vec3.STREAM_CODEC.encode(buf, d.home);
            buf.writeOptional(d.watched, Vec3.STREAM_CODEC);
            buf.writeOptional(d.follows, FriendlyByteBuf::writeUtf);
            buf.writeOptional(d.threat, FriendlyByteBuf::writeEnum);
            buf.writeFloat(d.seconds);
        }

        private static Drone read(FriendlyByteBuf buf) {
            return new Drone(buf.readVarInt(), Vec3.STREAM_CODEC.decode(buf), Vec3.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readEnum(StrikePilot.Phase.class),
                    buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(), buf.readUtf(),
                    Vec3.STREAM_CODEC.decode(buf), buf.readOptional(Vec3.STREAM_CODEC), buf.readOptional(FriendlyByteBuf::readUtf), buf.readOptional(b -> b.readEnum(Threat.Kind.class)), buf.readFloat());
        }
    }

    /**
     * Server to whoever works at the screen or stands in front of it: everything on it.
     *
     * @param opens  whether to put the screen up
     * @param answer what became of the last order, as the end of a key in the language file, or empty
     * @param shown  the drone on the wall, or -1
     * @param view   what the wall shows of it
     */
    public record Shows(BlockPos monitor, boolean opens, List<Drone> drones, String answer, int shown, View view) implements CustomPacketPayload {
        public static final Type<Shows> TYPE = new Type<>(ModernWarfare.id("combat_drones"));
        static final StreamCodec<RegistryFriendlyByteBuf, Shows> CODEC = StreamCodec.ofMember((p, buf) -> {
            buf.writeBlockPos(p.monitor);
            buf.writeBoolean(p.opens);
            buf.writeVarInt(p.drones.size());
            p.drones.forEach(one -> Drone.write(buf, one));
            buf.writeUtf(p.answer);
            buf.writeVarInt(p.shown);
            buf.writeEnum(p.view);
        }, buf -> new Shows(buf.readBlockPos(), buf.readBoolean(), read(buf), buf.readUtf(), buf.readVarInt(), buf.readEnum(View.class)));

        private static List<Drone> read(FriendlyByteBuf buf) {
            List<Drone> all = new ArrayList<>();
            for (int i = buf.readVarInt(); i > 0; i--) {
                all.add(Drone.read(buf));
            }
            return all;
        }

        @Override
        public Type<Shows> type() {
            return TYPE;
        }
    }

    public enum View { MAP, NOSE, CAMERA }

    public enum Act {
        /** Still at the screen. {@code a} is the number of the {@link View}. */
        STAY,
        /** Fly it, and let the autopilot have it. */
        TAKE, AUTOPILOT,
        /** Only work the camera and the bombs. */
        TAKE_CAMERA,
        /** Stop doing either. */
        LET_GO,
        /** {@code a} turns left, {@code b} climbs, and {@code c} above 0 is fast. */
        STEER,
        /** {@code a} and {@code b} are where the camera should point, in the game's degrees. {@code c} above 0 follows what is there. */
        LOOK, AHEAD, ZOOM, THERMAL,
        /** Puts what is in the middle of the camera's picture on the map, exactly. */
        MARK,
        /** Lets go of a bomb. */
        DROP,
        /** Back to where it took off, to circle there. */
        HOME, CLOSE
    }

    /**
     * To the server, for one drone.
     *
     * @param eye where the camera was in the picture that somebody clicked, as it has flown on since
     */
    public record Order(BlockPos monitor, int drone, Act act, float a, float b, float c, Optional<Vec3> eye) implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(ModernWarfare.id("combat_drone_order"));
        static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = StreamCodec.ofMember((p, buf) -> {
            buf.writeBlockPos(p.monitor);
            buf.writeVarInt(p.drone);
            buf.writeEnum(p.act);
            buf.writeFloat(p.a).writeFloat(p.b).writeFloat(p.c);
            buf.writeOptional(p.eye, Vec3.STREAM_CODEC);
        }, buf -> new Order(buf.readBlockPos(), buf.readVarInt(), buf.readEnum(Act.class), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readOptional(Vec3.STREAM_CODEC)));

        boolean isSound() {
            return Float.isFinite(a) && Float.isFinite(b) && Float.isFinite(c) && eye.map(Vec3::isFinite).orElse(true);
        }

        @Override
        public Type<Order> type() {
            return TYPE;
        }
    }
}
