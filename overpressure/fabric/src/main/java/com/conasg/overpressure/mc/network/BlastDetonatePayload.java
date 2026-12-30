package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client: compact single-packet detonation announcement broadcast to all players within
 * visual range (300–1,400 blocks). Clients deterministically simulate fireball, mushroom/dust plume,
 * shockwave shell, sky illumination, thermite rain, and delayed acoustic boom locally.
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
        BlastProfile profile,
        int dustColorRgb,
        byte visualFlags,
        long seed,
        float fuelMassKg) implements CustomPacketPayload {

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
                spec.profile(),
                dustColorRgb,
                visualFlags,
                spec.seed(),
                (float) spec.fuelMassKg()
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
        writeProfile(buf, p.profile);
        buf.writeInt(p.dustColorRgb);
        buf.writeByte(p.visualFlags);
        buf.writeLong(p.seed);
        buf.writeFloat(p.fuelMassKg);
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
                readProfile(buf),
                buf.readInt(),
                buf.readByte(),
                buf.readLong(),
                buf.readFloat()
        );
    }

    /**
     * Full parametric profile on the wire (not just a preset id), so custom profiles built by any mod
     * (e.g. fuel-laden cruise-missile HE) render with exactly the same fireball/cloud on every client.
     */
    private static void writeProfile(RegistryFriendlyByteBuf buf, BlastProfile pr) {
        buf.writeUtf(pr.id(), 64);
        buf.writeFloat((float) pr.craterCoupling());
        buf.writeFloat((float) pr.overpressureMultiplier());
        buf.writeFloat((float) pr.impulseMultiplier());
        buf.writeFloat((float) pr.fragDensity());
        buf.writeFloat((float) pr.thermalFraction());
        buf.writeFloat((float) pr.flashLuminosity());
        buf.writeBoolean(pr.doubleFlash());
        buf.writeVarInt(pr.fieldType().ordinal());
        buf.writeVarInt(pr.plumeStyle().ordinal());
    }

    private static BlastProfile readProfile(RegistryFriendlyByteBuf buf) {
        String id = buf.readUtf(64);
        double crater = buf.readFloat();
        double op = buf.readFloat();
        double impulse = buf.readFloat();
        double frag = buf.readFloat();
        double thermal = buf.readFloat();
        double flash = buf.readFloat();
        boolean doubleFlash = buf.readBoolean();
        BlastProfile.FieldType[] fts = BlastProfile.FieldType.values();
        BlastProfile.PlumeStyle[] pss = BlastProfile.PlumeStyle.values();
        BlastProfile.FieldType ft = fts[Math.floorMod(buf.readVarInt(), fts.length)];
        BlastProfile.PlumeStyle ps = pss[Math.floorMod(buf.readVarInt(), pss.length)];
        return new BlastProfile(id, crater, op, impulse, frag, thermal, flash, doubleFlash, ft, ps);
    }

    @Override
    public Type<BlastDetonatePayload> type() {
        return TYPE;
    }
}
