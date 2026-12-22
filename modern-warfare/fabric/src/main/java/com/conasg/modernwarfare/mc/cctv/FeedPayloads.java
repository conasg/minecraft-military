package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to viewer: which cameras to draw live pictures for. The land and everything in it arrive
 * through the game's own packets; see {@link FeedSessions}.
 */
public final class FeedPayloads {

    private FeedPayloads() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Close.TYPE, Close.CODEC);
    }

    /**
     * What a viewer needs to know besides the picture.
     *
     * @param operator name of the player steering the camera, or empty
     * @param signal   percent of its radio signal getting through, or {@link #NONE} on a cable
     * @param battery  percent left, or {@link #NONE} without a battery
     */
    public record Status(CameraRegistry.Optics optics, String operator, int signal, int battery) {
        public static final int NONE = -1;
        public static final Status IDLE = new Status(CameraRegistry.Optics.DAYLIGHT, "", NONE, NONE);
    }

    /** Opens a camera's feed, or updates where it points and how it sees. */
    public record View(int feedId, BlockPos camera, CameraView view, Status status) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(ModernWarfare.id("feed_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.ofMember(
                (p, buf) -> {
                    buf.writeVarInt(p.feedId);
                    buf.writeBlockPos(p.camera);
                    CameraView v = p.view;
                    buf.writeDouble(v.pos().x()).writeDouble(v.pos().y()).writeDouble(v.pos().z());
                    buf.writeFloat((float) v.yawDeg()).writeFloat((float) v.pitchDeg());
                    buf.writeFloat((float) v.fovDeg()).writeFloat((float) v.aspect()).writeFloat((float) v.range());
                    buf.writeEnum(p.status.optics);
                    buf.writeUtf(p.status.operator);
                    buf.writeByte(p.status.signal);
                    buf.writeByte(p.status.battery);
                },
                buf -> new View(buf.readVarInt(), buf.readBlockPos(), new CameraView(
                        new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()),
                        new Status(buf.readEnum(CameraRegistry.Optics.class), buf.readUtf(), buf.readByte(), buf.readByte())));

        @Override
        public Type<View> type() {
            return TYPE;
        }
    }

    public record Close(int feedId) implements CustomPacketPayload {
        public static final Type<Close> TYPE = new Type<>(ModernWarfare.id("feed_close"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Close> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeVarInt(p.feedId), buf -> new Close(buf.readVarInt()));

        @Override
        public Type<Close> type() {
            return TYPE;
        }
    }
}
