package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client: sensory trauma impulse for an individual player, sent either at Stage 1
 * ({@link #STAGE_PROMPT_FLASH}, speed of light: retinal flash blindness & sky glare) or Stage 2
 * ({@link #STAGE_SHOCKWAVE}, speed of sound: concussion blur, deafness, ear-ringing, camera punch).
 */
public record BlastTraumaPayload(
        byte stage,
        float flashIntensity,
        int flashBlindnessTicks,
        boolean doubleFlash,
        int concussionTicks,
        float blurIntensity,
        int deafnessTicks,
        float tinnitusIntensity,
        float cameraShake,
        double originX,
        double originY,
        double originZ) implements CustomPacketPayload {

    public static final byte STAGE_PROMPT_FLASH = 0;
    public static final byte STAGE_SHOCKWAVE = 1;

    public static final Type<BlastTraumaPayload> TYPE = new Type<>(Overpressure.id("blast_trauma"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlastTraumaPayload> CODEC =
            StreamCodec.of(BlastTraumaPayload::encode, BlastTraumaPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, BlastTraumaPayload p) {
        buf.writeByte(p.stage);
        buf.writeFloat(p.flashIntensity);
        buf.writeVarInt(p.flashBlindnessTicks);
        buf.writeBoolean(p.doubleFlash);
        buf.writeVarInt(p.concussionTicks);
        buf.writeFloat(p.blurIntensity);
        buf.writeVarInt(p.deafnessTicks);
        buf.writeFloat(p.tinnitusIntensity);
        buf.writeFloat(p.cameraShake);
        buf.writeDouble(p.originX);
        buf.writeDouble(p.originY);
        buf.writeDouble(p.originZ);
    }

    private static BlastTraumaPayload decode(RegistryFriendlyByteBuf buf) {
        return new BlastTraumaPayload(
                buf.readByte(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble()
        );
    }

    @Override
    public Type<BlastTraumaPayload> type() {
        return TYPE;
    }
}
