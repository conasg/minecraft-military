package com.conasg.modernwarfare.mc.flare;

import com.conasg.modernwarfare.core.flare.Flare;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * Server to everybody who could see it: a flare is burning. Where it is from now on follows from this alone.
 *
 * @param age ticks since it was let out
 */
public record FlarePayload(int id, Flare.Kind kind, Vec3 from, long seed, int age) implements CustomPacketPayload {

    public static final Type<FlarePayload> TYPE = new Type<>(ModernWarfare.id("flare"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlarePayload> CODEC = StreamCodec.of(
            (buf, one) -> {
                buf.writeVarInt(one.id);
                buf.writeEnum(one.kind);
                buf.writeDouble(one.from.x);
                buf.writeDouble(one.from.y);
                buf.writeDouble(one.from.z);
                buf.writeLong(one.seed);
                buf.writeVarInt(one.age);
            },
            buf -> new FlarePayload(buf.readVarInt(), buf.readEnum(Flare.Kind.class), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    buf.readLong(), buf.readVarInt()));

    @Override
    public Type<FlarePayload> type() {
        return TYPE;
    }
}
