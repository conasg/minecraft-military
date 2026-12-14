package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: opens the retro CRT Network Configurator screen for a device or standalone preset manager. */
public record OpenConfiguratorPayload(
        boolean hasTarget,
        BlockPos pos,
        String deviceType,
        String displayName,
        String currentVlan,
        boolean currentHasKey,
        String armedPresetName,
        String armedVlan,
        boolean armedHasKey
) implements CustomPacketPayload {

    public static final Type<OpenConfiguratorPayload> TYPE = new Type<>(ModernEngineering.id("open_configurator"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenConfiguratorPayload> CODEC =
            StreamCodec.of(OpenConfiguratorPayload::write, OpenConfiguratorPayload::read);

    private static void write(RegistryFriendlyByteBuf buf, OpenConfiguratorPayload p) {
        buf.writeBoolean(p.hasTarget);
        buf.writeBlockPos(p.pos);
        buf.writeUtf(p.deviceType, 48);
        buf.writeUtf(p.displayName, 48);
        buf.writeUtf(p.currentVlan, 32);
        buf.writeBoolean(p.currentHasKey);
        buf.writeUtf(p.armedPresetName, 32);
        buf.writeUtf(p.armedVlan, 32);
        buf.writeBoolean(p.armedHasKey);
    }

    private static OpenConfiguratorPayload read(RegistryFriendlyByteBuf buf) {
        return new OpenConfiguratorPayload(
                buf.readBoolean(),
                buf.readBlockPos(),
                buf.readUtf(48),
                buf.readUtf(48),
                buf.readUtf(32),
                buf.readBoolean(),
                buf.readUtf(32),
                buf.readUtf(32),
                buf.readBoolean()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
