package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client: live personal radiation exposure &amp; Geiger counter directional telemetry.
 *
 * @param exposedUSvPerHour  actual unshielded biological exposure (µSv/h) driving screen ionizing speckles &amp; clicks
 * @param geigerUSvPerHour   Geiger Counter readout (µSv/h, includes mild/prospectable sources like Uranium Ore)
 * @param hasHotspot         true if a directional hotspot ping is available for Geiger Counter cleanup/prospecting
 * @param hotX               world X of strongest detected radioactive source
 * @param hotY               world Y of strongest detected radioactive source
 * @param hotZ               world Z of strongest detected radioactive source
 */
public record RadiationStatePayload(
        float exposedUSvPerHour,
        float geigerUSvPerHour,
        boolean hasHotspot,
        int hotX,
        int hotY,
        int hotZ) implements CustomPacketPayload {

    public static final Type<RadiationStatePayload> TYPE = new Type<>(Overpressure.id("radiation_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadiationStatePayload> CODEC =
            StreamCodec.of(RadiationStatePayload::encode, RadiationStatePayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, RadiationStatePayload p) {
        buf.writeFloat(p.exposedUSvPerHour);
        buf.writeFloat(p.geigerUSvPerHour);
        buf.writeBoolean(p.hasHotspot);
        if (p.hasHotspot) {
            buf.writeVarInt(p.hotX);
            buf.writeVarInt(p.hotY);
            buf.writeVarInt(p.hotZ);
        }
    }

    private static RadiationStatePayload decode(RegistryFriendlyByteBuf buf) {
        float exp = buf.readFloat();
        float geig = buf.readFloat();
        boolean has = buf.readBoolean();
        int hx = has ? buf.readVarInt() : 0;
        int hy = has ? buf.readVarInt() : 0;
        int hz = has ? buf.readVarInt() : 0;
        return new RadiationStatePayload(exp, geig, has, hx, hy, hz);
    }

    @Override
    public Type<RadiationStatePayload> type() {
        return TYPE;
    }
}
