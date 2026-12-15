package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S multi-channel tactical VHF radio tuning, power, volume, PTT, and SMS message packet. */
public record RadioControlPayload(int action, int value, String text) implements CustomPacketPayload {

    public static final int ACTION_NEXT_CHANNEL = 0;
    public static final int ACTION_PREV_CHANNEL = 1;
    public static final int ACTION_TOGGLE_GUARD = 2;
    public static final int ACTION_PTT_START = 3;
    public static final int ACTION_PTT_STOP = 4;
    public static final int ACTION_SET_CHANNEL = 5;
    public static final int ACTION_TOGGLE_POWER = 6;
    public static final int ACTION_ADJUST_VOLUME = 7;
    public static final int ACTION_SEND_TEXT = 8;

    public RadioControlPayload(int action) {
        this(action, 0, "");
    }

    public RadioControlPayload(int action, int value) {
        this(action, value, "");
    }

    public static final Type<RadioControlPayload> TYPE = new Type<>(ModernWarfare.id("radio_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadioControlPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public RadioControlPayload decode(RegistryFriendlyByteBuf buf) {
                    return new RadioControlPayload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(160));
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, RadioControlPayload p) {
                    buf.writeVarInt(p.action);
                    buf.writeVarInt(p.value);
                    buf.writeUtf(p.text == null ? "" : p.text, 160);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
