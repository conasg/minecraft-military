package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: arms a user-saved preset profile onto the player's held Network Configurator tool. */
public record SetConfiguratorProfilePayload(
        String presetName,
        String vlan,
        String key
) implements CustomPacketPayload {

    public static final Type<SetConfiguratorProfilePayload> TYPE = new Type<>(ModernEngineering.id("set_configurator_profile"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetConfiguratorProfilePayload> CODEC =
            StreamCodec.of(SetConfiguratorProfilePayload::write, SetConfiguratorProfilePayload::read);

    private static void write(RegistryFriendlyByteBuf buf, SetConfiguratorProfilePayload p) {
        buf.writeUtf(p.presetName, 32);
        buf.writeUtf(p.vlan, 32);
        buf.writeUtf(p.key, 48);
    }

    private static SetConfiguratorProfilePayload read(RegistryFriendlyByteBuf buf) {
        return new SetConfiguratorProfilePayload(
                buf.readUtf(32),
                buf.readUtf(32),
                buf.readUtf(48)
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
