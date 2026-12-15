package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C digital radio SMS message displayed on the handheld VHF radio LCD inbox. */
public record RadioMessagePayload(
        int channel,
        String senderName,
        String text,
        int signalPercent,
        boolean jammed,
        boolean outgoing
) implements CustomPacketPayload {

    public static final Type<RadioMessagePayload> TYPE = new Type<>(ModernWarfare.id("radio_message"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioMessagePayload> CODEC =
            new StreamCodec<>() {
                @Override
                public RadioMessagePayload decode(RegistryFriendlyByteBuf buf) {
                    return new RadioMessagePayload(
                            buf.readVarInt(),
                            buf.readUtf(32),
                            buf.readUtf(160),
                            buf.readVarInt(),
                            buf.readBoolean(),
                            buf.readBoolean());
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, RadioMessagePayload p) {
                    buf.writeVarInt(p.channel);
                    buf.writeUtf(p.senderName == null ? "" : p.senderName, 32);
                    buf.writeUtf(p.text == null ? "" : p.text, 160);
                    buf.writeVarInt(p.signalPercent);
                    buf.writeBoolean(p.jammed);
                    buf.writeBoolean(p.outgoing);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
