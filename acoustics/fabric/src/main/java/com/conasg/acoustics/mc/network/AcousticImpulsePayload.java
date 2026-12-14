package com.conasg.acoustics.mc.network;

import com.conasg.acoustics.core.AcousticEventSpec;
import com.conasg.acoustics.core.AcousticLod;
import com.conasg.acoustics.mc.Acoustics;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client compact packet announcing an energetic acoustic impulse to an audible player.
 * Sent only after server-side O(1) distance/SPL/LOD filtering (works at 1,000–3,500+ blocks with
 * zero chunk loading).
 */
public record AcousticImpulsePayload(
        int eventId,
        double x,
        double y,
        double z,
        double energyMJ,
        double customSourceSplDb,
        boolean supersonicNearField,
        String soundEventId,
        byte lodOrdinal,
        long seed) implements CustomPacketPayload {

    public static final Type<AcousticImpulsePayload> TYPE = new Type<>(Acoustics.id("impulse"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AcousticImpulsePayload> CODEC =
            StreamCodec.of(AcousticImpulsePayload::encode, AcousticImpulsePayload::decode);

    public static AcousticImpulsePayload fromSpec(int eventId, AcousticEventSpec spec, AcousticLod lod) {
        return new AcousticImpulsePayload(
                eventId,
                spec.x(),
                spec.y(),
                spec.z(),
                spec.energyMJ(),
                spec.customSourceSplDb(),
                spec.supersonicNearField(),
                spec.soundEventId(),
                (byte) lod.ordinal(),
                spec.seed()
        );
    }

    public AcousticEventSpec toSpec() {
        return new AcousticEventSpec(
                x, y, z, energyMJ, customSourceSplDb, supersonicNearField, soundEventId, seed);
    }

    public AcousticLod lod() {
        return AcousticLod.fromOrdinal(lodOrdinal);
    }

    private static void encode(RegistryFriendlyByteBuf buf, AcousticImpulsePayload p) {
        buf.writeVarInt(p.eventId);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeDouble(p.energyMJ);
        buf.writeDouble(p.customSourceSplDb);
        buf.writeBoolean(p.supersonicNearField);
        buf.writeUtf(p.soundEventId, 128);
        buf.writeByte(p.lodOrdinal);
        buf.writeLong(p.seed);
    }

    private static AcousticImpulsePayload decode(RegistryFriendlyByteBuf buf) {
        return new AcousticImpulsePayload(
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readBoolean(),
                buf.readUtf(128),
                buf.readByte(),
                buf.readLong()
        );
    }

    @Override
    public Type<AcousticImpulsePayload> type() {
        return TYPE;
    }
}
