package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S team management action triggered from the Team GUI.
 */
public record TeamActionPayload(
        int action,
        String textA,
        String textB,
        String textC,
        boolean flag,
        boolean flagB
) implements CustomPacketPayload {

    public TeamActionPayload(int action, String textA, String textB, String textC, boolean flag) {
        this(action, textA, textB, textC, flag, false);
    }

    public static final int ACTION_REQUEST_SYNC = 0;
    public static final int ACTION_CREATE = 1;       // textA=name, textB=callsign, textC=colorId
    public static final int ACTION_INVITE = 2;       // textA=targetUuidOrName
    public static final int ACTION_ACCEPT = 3;       // textA=teamId
    public static final int ACTION_DECLINE = 4;      // textA=teamId
    public static final int ACTION_LEAVE = 5;
    public static final int ACTION_KICK = 6;         // textA=targetUuid
    public static final int ACTION_SET_RANK = 7;     // textA=targetUuid, textB=rank
    public static final int ACTION_UPDATE_SETTINGS = 8; // textA=name, textB=callsign, textC=colorId, flag=friendlyFire, flagB=nameTags

    public static final Type<TeamActionPayload> TYPE = new Type<>(ModernWarfare.id("team_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TeamActionPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public TeamActionPayload decode(RegistryFriendlyByteBuf buf) {
                    return new TeamActionPayload(
                            buf.readVarInt(),
                            buf.readUtf(64),
                            buf.readUtf(64),
                            buf.readUtf(32),
                            buf.readBoolean(),
                            buf.readBoolean());
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, TeamActionPayload p) {
                    buf.writeVarInt(p.action);
                    buf.writeUtf(p.textA == null ? "" : p.textA, 64);
                    buf.writeUtf(p.textB == null ? "" : p.textB, 64);
                    buf.writeUtf(p.textC == null ? "" : p.textC, 32);
                    buf.writeBoolean(p.flag);
                    buf.writeBoolean(p.flagB);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
