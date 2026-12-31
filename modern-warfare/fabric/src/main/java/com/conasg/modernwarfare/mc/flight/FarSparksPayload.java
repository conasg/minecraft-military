package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.sensing.FarSpark;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Gunfire, flares and hits in the air that are too far away for the game's own news of them. See {@link FarSparks}. */
public record FarSparksPayload(List<Spark> all) implements CustomPacketPayload {

    static final int MOST = 64;

    /**
     * @param velocity in blocks a second
     * @param ago      how many ticks ago it was
     */
    public record Spark(FarSpark kind, Vec3 at, Vec3 velocity, int ago) {
    }

    private static final FarSpark[] KINDS = FarSpark.values();

    public static final Type<FarSparksPayload> TYPE = new Type<>(ModernWarfare.id("far_sparks"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FarSparksPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeByte(payload.all.size());
                for (Spark one : payload.all) {
                    buf.writeByte(one.kind.ordinal());
                    buf.writeByte(one.ago);
                    buf.writeFloat((float) one.at.x);
                    buf.writeFloat((float) one.at.y);
                    buf.writeFloat((float) one.at.z);
                    buf.writeShort((int) one.velocity.x);
                    buf.writeShort((int) one.velocity.y);
                    buf.writeShort((int) one.velocity.z);
                }
            },
            buf -> {
                int count = Math.min(MOST, buf.readUnsignedByte());
                List<Spark> all = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    FarSpark kind = KINDS[Math.min(KINDS.length - 1, buf.readUnsignedByte())];
                    int ago = buf.readUnsignedByte();
                    all.add(new Spark(kind, new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()),
                            new Vec3(buf.readShort(), buf.readShort(), buf.readShort()), ago));
                }
                return new FarSparksPayload(all);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
