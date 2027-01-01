package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Server to everybody who can see it: a tungsten warhead has burst there. */
public record TungstenPayload(Vec3 at) implements CustomPacketPayload {

    public static final Type<TungstenPayload> TYPE = new Type<>(ModernWarfare.id("tungsten"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TungstenPayload> CODEC = StreamCodec.of(
            (buf, one) -> {
                buf.writeDouble(one.at.x);
                buf.writeDouble(one.at.y);
                buf.writeDouble(one.at.z);
            },
            buf -> new TungstenPayload(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble())));

    @Override
    public Type<TungstenPayload> type() {
        return TYPE;
    }
}
