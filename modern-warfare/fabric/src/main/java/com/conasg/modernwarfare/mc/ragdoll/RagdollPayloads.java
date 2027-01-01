package com.conasg.modernwarfare.mc.ragdoll;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** What everybody nearby is told about somebody who fell over. */
public final class RagdollPayloads {

    /** Parts are sent as how far they are from the torso, in this fraction of a block. */
    private static final double FINE = 1.0 / 2048;

    /** How a body lies, as it is sent. */
    public static final StreamCodec<RegistryFriendlyByteBuf, BodyPose> POSE = StreamCodec.of(RagdollPayloads::write, RagdollPayloads::read);

    /** The same in a saved world: for each part where it is and how it is turned. */
    public static final Codec<BodyPose> SAVED_POSE = Codec.DOUBLE.listOf(7 * BodyPart.values().length, 7 * BodyPart.values().length).xmap(numbers -> {
        List<com.conasg.modernwarfare.core.math.Vec3> at = new ArrayList<>();
        List<Quat> turn = new ArrayList<>();
        for (int i = 0; i < numbers.size(); i += 7) {
            at.add(new com.conasg.modernwarfare.core.math.Vec3(numbers.get(i), numbers.get(i + 1), numbers.get(i + 2)));
            turn.add(new Quat(numbers.get(i + 3), numbers.get(i + 4), numbers.get(i + 5), numbers.get(i + 6)));
        }
        return new BodyPose(at, turn);
    }, pose -> {
        List<Double> numbers = new ArrayList<>();
        for (BodyPart part : BodyPart.values()) {
            com.conasg.modernwarfare.core.math.Vec3 at = pose.at(part);
            Quat q = pose.turn(part);
            numbers.addAll(List.of(at.x(), at.y(), at.z(), q.x(), q.y(), q.z(), q.w()));
        }
        return numbers;
    });

    private static void write(RegistryFriendlyByteBuf buf, BodyPose pose) {
        com.conasg.modernwarfare.core.math.Vec3 middle = pose.at(BodyPart.TORSO);
        Vec3.STREAM_CODEC.encode(buf, Conv.mc(middle));
        for (BodyPart part : BodyPart.values()) {
            com.conasg.modernwarfare.core.math.Vec3 off = pose.at(part).sub(middle);
            Quat q = pose.turn(part);
            for (double d : new double[] {off.x(), off.y(), off.z()}) {
                buf.writeShort((int) Math.round(d / FINE));
            }
            for (double d : new double[] {q.x(), q.y(), q.z(), q.w()}) {
                buf.writeShort((int) Math.round(Math.clamp(d, -1, 1) * Short.MAX_VALUE));
            }
        }
    }

    private static BodyPose read(RegistryFriendlyByteBuf buf) {
        com.conasg.modernwarfare.core.math.Vec3 middle = Conv.core(Vec3.STREAM_CODEC.decode(buf));
        List<com.conasg.modernwarfare.core.math.Vec3> at = new ArrayList<>();
        List<Quat> turn = new ArrayList<>();
        for (int i = 0; i < BodyPart.values().length; i++) {
            at.add(middle.add(buf.readShort() * FINE, buf.readShort() * FINE, buf.readShort() * FINE));
            double unit = 1.0 / Short.MAX_VALUE;
            turn.add(new Quat(buf.readShort() * unit, buf.readShort() * unit, buf.readShort() * unit, buf.readShort() * unit).normalize());
        }
        return new BodyPose(at, turn);
    }

    /**
     * Server to player, every tick: how somebody lies there.
     *
     * @param root where the game thinks they are
     */
    public record Lies(int player, Vec3 root, BodyPose pose) implements CustomPacketPayload {
        public static final Type<Lies> TYPE = new Type<>(ModernWarfare.id("ragdoll"));
        static final StreamCodec<RegistryFriendlyByteBuf, Lies> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Lies::player, Vec3.STREAM_CODEC, Lies::root, POSE, Lies::pose, Lies::new);

        @Override
        public Type<Lies> type() {
            return TYPE;
        }
    }

    /**
     * Server to player: they are back on their feet, or the body is gone.
     *
     * @param lie whether there was no room to stand up, so they go on lying there
     */
    public record Up(int player, Vec3 at, float yaw, boolean lie) implements CustomPacketPayload {
        public static final Type<Up> TYPE = new Type<>(ModernWarfare.id("ragdoll_up"));
        static final StreamCodec<RegistryFriendlyByteBuf, Up> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.player);
            Vec3.STREAM_CODEC.encode(buf, p.at);
            buf.writeFloat(p.yaw);
            buf.writeBoolean(p.lie);
        }, buf -> new Up(buf.readVarInt(), Vec3.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readBoolean()));

        @Override
        public Type<Up> type() {
            return TYPE;
        }
    }

    private RagdollPayloads() {
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Lies.TYPE, Lies.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Up.TYPE, Up.CODEC);
    }
}
