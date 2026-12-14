package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: applies callsign, VLAN, and optional encryption key to a target NetworkDevice. */
public record ConfigureDevicePayload(
        BlockPos pos,
        String label,
        String vlan,
        String rawKey,
        boolean updateKey
) implements CustomPacketPayload {

    public static final Type<ConfigureDevicePayload> TYPE = new Type<>(ModernEngineering.id("configure_device"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfigureDevicePayload> CODEC =
            StreamCodec.of(ConfigureDevicePayload::write, ConfigureDevicePayload::read);

    private static void write(RegistryFriendlyByteBuf buf, ConfigureDevicePayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeUtf(p.label, 32);
        buf.writeUtf(p.vlan, 32);
        buf.writeUtf(p.rawKey, 48);
        buf.writeBoolean(p.updateKey);
    }

    private static ConfigureDevicePayload read(RegistryFriendlyByteBuf buf) {
        return new ConfigureDevicePayload(
                buf.readBlockPos(),
                buf.readUtf(32),
                buf.readUtf(32),
                buf.readUtf(48),
                buf.readBoolean()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
