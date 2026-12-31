package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** S2C sync of the local player's dedicated Comms, Tablet and Parachute equipment slots. */
public record CommsSlotSyncPayload(ItemStack commsStack, ItemStack tabletStack, ItemStack parachute) implements CustomPacketPayload {

    public static final Type<CommsSlotSyncPayload> TYPE = new Type<>(ModernWarfare.id("comms_slot_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CommsSlotSyncPayload> CODEC =
            StreamCodec.composite(
                    ItemStack.OPTIONAL_STREAM_CODEC, CommsSlotSyncPayload::commsStack,
                    ItemStack.OPTIONAL_STREAM_CODEC, CommsSlotSyncPayload::tabletStack,
                    ItemStack.OPTIONAL_STREAM_CODEC, CommsSlotSyncPayload::parachute,
                    CommsSlotSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
