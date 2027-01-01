package com.conasg.modernwarfare.mc.ragdoll;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** What everybody nearby is told about somebody who fell over. */
public final class RagdollPayloads {

    /** Parts are sent as how far they are from the torso, in this fraction of a block. */
    private static final double FINE = 1.0 / 2048;

    /**
     * Server to player, every tick: how somebody lies there.
     *
     * @param root where the game thinks they are
     */
    public record Lies(int player, Vec3 root, BodyPose pose) implements CustomPacketPayload {
        public static final Type<Lies> TYPE = new Type<>(ModernWarfare.id("ragdoll"));
        static final StreamCodec<RegistryFriendlyByteBuf, Lies> CODEC = StreamCodec.of(Lies::write, Lies::read);

        private static void write(RegistryFriendlyByteBuf buf, Lies p) {
            buf.writeVarInt(p.player);
            Vec3.STREAM_CODEC.encode(buf, p.root);
            com.conasg.modernwarfare.core.math.Vec3 middle = p.pose.at(BodyPart.TORSO);
            Vec3.STREAM_CODEC.encode(buf, Conv.mc(middle));
            for (BodyPart part : BodyPart.values()) {
                com.conasg.modernwarfare.core.math.Vec3 off = p.pose.at(part).sub(middle);
                Quat q = p.pose.turn(part);
                for (double d : new double[] {off.x(), off.y(), off.z()}) {
                    buf.writeShort((int) Math.round(d / FINE));
                }
                for (double d : new double[] {q.x(), q.y(), q.z(), q.w()}) {
                    buf.writeShort((int) Math.round(Math.clamp(d, -1, 1) * Short.MAX_VALUE));
                }
            }
        }

        private static Lies read(RegistryFriendlyByteBuf buf) {
            int player = buf.readVarInt();
            Vec3 root = Vec3.STREAM_CODEC.decode(buf);
            com.conasg.modernwarfare.core.math.Vec3 middle = Conv.core(Vec3.STREAM_CODEC.decode(buf));
            List<com.conasg.modernwarfare.core.math.Vec3> at = new ArrayList<>();
            List<Quat> turn = new ArrayList<>();
            for (int i = 0; i < BodyPart.values().length; i++) {
                at.add(middle.add(buf.readShort() * FINE, buf.readShort() * FINE, buf.readShort() * FINE));
                double unit = 1.0 / Short.MAX_VALUE;
                turn.add(new Quat(buf.readShort() * unit, buf.readShort() * unit, buf.readShort() * unit, buf.readShort() * unit).normalize());
            }
            return new Lies(player, root, new BodyPose(at, turn));
        }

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
