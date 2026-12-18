package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * C2S create / edit / delete action for a team's shared NATO POIs.
 */
public record PoiActionPayload(
        int action,
        String teamId,
        UUID poiId,
        String title,
        int x,
        int z,
        String priorityId,
        String categoryId,
        String notes
) implements CustomPacketPayload {

    public static final int ACTION_UPSERT = 0;
    public static final int ACTION_DELETE = 1;

    public static final Type<PoiActionPayload> TYPE = new Type<>(ModernWarfare.id("poi_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PoiActionPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public PoiActionPayload decode(RegistryFriendlyByteBuf buf) {
                    return new PoiActionPayload(
                            buf.readVarInt(),
                            buf.readUtf(64),
                            buf.readUUID(),
                            buf.readUtf(48),
                            buf.readVarInt(),
                            buf.readVarInt(),
                            buf.readUtf(24),
                            buf.readUtf(24),
                            buf.readUtf(160));
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, PoiActionPayload p) {
                    buf.writeVarInt(p.action);
                    buf.writeUtf(p.teamId == null ? "" : p.teamId, 64);
                    buf.writeUUID(p.poiId);
                    buf.writeUtf(p.title == null ? "" : p.title, 48);
                    buf.writeVarInt(p.x);
                    buf.writeVarInt(p.z);
                    buf.writeUtf(p.priorityId == null ? "" : p.priorityId, 24);
                    buf.writeUtf(p.categoryId == null ? "" : p.categoryId, 24);
                    buf.writeUtf(p.notes == null ? "" : p.notes, 160);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
