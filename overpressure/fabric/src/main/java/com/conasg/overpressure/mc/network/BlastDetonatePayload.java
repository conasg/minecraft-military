package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client: compact single-packet detonation announcement broadcast to all players within
 * visual range (300–1,400 blocks). Clients deterministically simulate fireball, mushroom/dust plume,
 * shockwave shell, sky illumination, WP rain, and delayed acoustic boom locally.
 */
public record BlastDetonatePayload(
        int blastId,
        double x,
        double y,
        double z,
        double energyMJ,
        float worldScale,
        byte burstType,
        float burstHeightOrDepth,
        String profileId,
        int dustColorRgb,
        byte visualFlags,
        long seed) implements CustomPacketPayload {

    public static final byte BURST_SURFACE = 0;
    public static final byte BURST_AIRBURST = 1;
    public static final byte BURST_SUBSURFACE = 2;

    public static final byte FLAG_CONTAINED_UNDERGROUND = 1;
    public static final byte FLAG_MARITIME_STEAM = 2;
    public static final byte FLAG_HIGH_ALT_EMP = 4;

    public static final Type<BlastDetonatePayload> TYPE = new Type<>(Overpressure.id("blast_detonate"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlastDetonatePayload> CODEC =
            StreamCodec.of(BlastDetonatePayload::encode, BlastDetonatePayload::decode);

    public static BlastDetonatePayload fromSpec(int blastId, BlastSpec spec, int dustColorRgb, byte visualFlags) {
        byte bType;
        float bParam;
        switch (spec.burstGeometry()) {
            case BurstGeometry.Surface() -> {
                bType = BURST_SURFACE;
                bParam = 0.0f;
            }
            case BurstGeometry.Airburst(double h) -> {
                bType = BURST_AIRBURST;
                bParam = (float) h;
            }
            case BurstGeometry.Subsurface(double d) -> {
                bType = BURST_SUBSURFACE;
                bParam = (float) d;
            }
        }
        return new BlastDetonatePayload(
                blastId,
                spec.origin().x(), spec.origin().y(), spec.origin().z(),
                spec.energyMJ(),
                (float) spec.worldScale(),
                bType,
                bParam,
                spec.profile().id(),
                dustColorRgb,
                visualFlags,
                spec.seed()
        );
    }

    private static void encode(RegistryFriendlyByteBuf buf, BlastDetonatePayload p) {
        buf.writeVarInt(p.blastId);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeDouble(p.energyMJ);
        buf.writeFloat(p.worldScale);
        buf.writeByte(p.burstType);
        buf.writeFloat(p.burstHeightOrDepth);
        buf.writeUtf(p.profileId, 64);
        buf.writeInt(p.dustColorRgb);
        buf.writeByte(p.visualFlags);
        buf.writeLong(p.seed);
    }

    private static BlastDetonatePayload decode(RegistryFriendlyByteBuf buf) {
        return new BlastDetonatePayload(
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readByte(),
                buf.readFloat(),
                buf.readUtf(64),
                buf.readInt(),
                buf.readByte(),
                buf.readLong()
        );
    }

    @Override
    public Type<BlastDetonatePayload> type() {
        return TYPE;
    }
}
