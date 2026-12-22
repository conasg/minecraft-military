package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> Client: a thermobaric warhead has burst open and is spreading its fuel mist. */
public record FuelMistPayload(double x, double y, double z, double energyMJ, long seed) implements CustomPacketPayload {

    public static final Type<FuelMistPayload> TYPE = new Type<>(Overpressure.id("fuel_mist"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FuelMistPayload> CODEC =
            StreamCodec.of(FuelMistPayload::encode, FuelMistPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, FuelMistPayload p) {
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeDouble(p.energyMJ);
        buf.writeLong(p.seed);
    }

    private static FuelMistPayload decode(RegistryFriendlyByteBuf buf) {
        return new FuelMistPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong());
    }

    @Override
    public Type<FuelMistPayload> type() {
        return TYPE;
    }
}
