package com.conasg.modernengineering.api;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Immutable snapshot of a discovered {@link NetworkDevice}, used by {@link EngineeringNetworkApi}
 * and synchronized to the Network Monitor Screen.
 */
public record NetworkDeviceSnapshot(
        BlockPos pos,
        String deviceType,
        String displayName,
        String vlan,
        DeviceStatus status,
        String detail,
        boolean viaWireless
) {

    public static final StreamCodec<ByteBuf, NetworkDeviceSnapshot> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public NetworkDeviceSnapshot decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            String type = ByteBufCodecs.STRING_UTF8.decode(buf);
            String name = ByteBufCodecs.STRING_UTF8.decode(buf);
            String vlan = ByteBufCodecs.STRING_UTF8.decode(buf);
            int ord = ByteBufCodecs.VAR_INT.decode(buf);
            DeviceStatus[] vals = DeviceStatus.values();
            DeviceStatus status = vals[Math.max(0, Math.min(vals.length - 1, ord))];
            String detail = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean wireless = buf.readBoolean();
            return new NetworkDeviceSnapshot(pos, type, name, vlan, status, detail, wireless);
        }

        @Override
        public void encode(ByteBuf buf, NetworkDeviceSnapshot s) {
            BlockPos.STREAM_CODEC.encode(buf, s.pos());
            ByteBufCodecs.STRING_UTF8.encode(buf, s.deviceType());
            ByteBufCodecs.STRING_UTF8.encode(buf, s.displayName());
            ByteBufCodecs.STRING_UTF8.encode(buf, s.vlan());
            ByteBufCodecs.VAR_INT.encode(buf, s.status().ordinal());
            ByteBufCodecs.STRING_UTF8.encode(buf, s.detail());
            buf.writeBoolean(s.viaWireless());
        }
    };
}
