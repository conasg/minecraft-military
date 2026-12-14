package com.conasg.acoustics.mc.network;

import com.conasg.acoustics.mc.Acoustics;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client command payload toggling the client-side {@code /acoustics debug} HUD overlay,
 * 3D terrain reflector &amp; bounce ray visualization, or clearing telemetry state.
 */
public record AcousticDebugPayload(byte action) implements CustomPacketPayload {

    public static final byte ACTION_TOGGLE_HUD = 0;
    public static final byte ACTION_HUD_ON = 1;
    public static final byte ACTION_HUD_OFF = 2;
    public static final byte ACTION_TOGGLE_RAYS = 3;
    public static final byte ACTION_CLEAR = 4;

    public static final Type<AcousticDebugPayload> TYPE = new Type<>(Acoustics.id("debug"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AcousticDebugPayload> CODEC =
            StreamCodec.of(
                    (buf, p) -> buf.writeByte(p.action),
                    buf -> new AcousticDebugPayload(buf.readByte())
            );

    @Override
    public Type<AcousticDebugPayload> type() {
        return TYPE;
    }
}
