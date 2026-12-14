package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client: debug overlay packet syncing nearby radioactive block positions to ops who
 * enabled {@code /blast radiation debug} (renders crisp green block outlines on client).
 */
public record RadiationDebugPayload(boolean enabled, long[] blockPositions) implements CustomPacketPayload {

    public static final Type<RadiationDebugPayload> TYPE = new Type<>(Overpressure.id("radiation_debug"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadiationDebugPayload> CODEC =
            StreamCodec.of(RadiationDebugPayload::encode, RadiationDebugPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, RadiationDebugPayload p) {
        buf.writeBoolean(p.enabled);
        int len = Math.min(2048, p.blockPositions.length);
        buf.writeVarInt(len);
        for (int i = 0; i < len; i++) {
            buf.writeLong(p.blockPositions[i]);
        }
    }

    private static RadiationDebugPayload decode(RegistryFriendlyByteBuf buf) {
        boolean en = buf.readBoolean();
        int len = Math.min(2048, buf.readVarInt());
        long[] arr = new long[len];
        for (int i = 0; i < len; i++) {
            arr[i] = buf.readLong();
        }
        return new RadiationDebugPayload(en, arr);
    }

    @Override
    public Type<RadiationDebugPayload> type() {
        return TYPE;
    }
}
