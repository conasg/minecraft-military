package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.core.drone.DroneInputs;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client → server, every tick while flying FPV: the operator's stick state, the view yaw
 * (absolute, degrees — the mouse drives it client-side for latency-free view), the exit flag,
 * the trigger (drops a bomber's payload, fires a strike drone's charge), and the land and motor button.
 */
public record DroneInputPayload(int droneId, float pitch, float roll, float climb, float yawDeg,
                                boolean exit, boolean trigger, boolean land) implements CustomPacketPayload {

    public static final Type<DroneInputPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "drone_input"));

    // composite() tops out at six components in 1.21.1 — hand-rolled codec instead.
    public static final StreamCodec<RegistryFriendlyByteBuf, DroneInputPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.droneId);
                buf.writeFloat(p.pitch);
                buf.writeFloat(p.roll);
                buf.writeFloat(p.climb);
                buf.writeFloat(p.yawDeg);
                buf.writeBoolean(p.exit);
                buf.writeBoolean(p.trigger);
                buf.writeBoolean(p.land);
            },
            buf -> new DroneInputPayload(buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));

    public DroneInputs sticks() {
        return new DroneInputs(pitch, roll, climb, 0);
    }

    @Override
    public Type<DroneInputPayload> type() {
        return TYPE;
    }
}
