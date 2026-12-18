package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client-to-server request to toggle thermal vision:
 * <ul>
 *   <li>While piloting an FPV drone: toggles its FLIR monochrome camera (if the Thermal Optics module is installed).</li>
 *   <li>On foot: flips the worn {@code ThermalHelmetItem} goggles down over the eyes or stowed up on the brow.</li>
 * </ul>
 */
public record ThermalTogglePayload() implements CustomPacketPayload {

    public static final ThermalTogglePayload INSTANCE = new ThermalTogglePayload();
    public static final Type<ThermalTogglePayload> TYPE = new Type<>(ModernWarfare.id("thermal_toggle"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ThermalTogglePayload> CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
