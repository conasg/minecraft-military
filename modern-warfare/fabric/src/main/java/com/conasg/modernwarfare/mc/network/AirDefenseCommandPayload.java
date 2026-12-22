package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client → server air-defence battle-management command: change global/layer doctrine,
 * manually engage one track (optionally from a specific battery), run ENGAGE ALL saturation WTA,
 * rename a site callsign, or cycle a specific site's mode override.
 */
public record AirDefenseCommandPayload(
        BlockPos monitorPos,
        int action,
        BlockPos targetPos,
        int a,
        int b,
        int c,
        String text
) implements CustomPacketPayload {

    public static final int ACTION_SET_DOCTRINE = 0;
    public static final int ACTION_ENGAGE_TRACK = 1;
    public static final int ACTION_ENGAGE_ALL = 2;
    public static final int ACTION_RENAME_ASSET = 3;
    public static final int ACTION_CYCLE_SITE_MODE = 4;
    public static final int ACTION_SET_PRIORITY = 5;

    public static final Type<AirDefenseCommandPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "air_defense_cmd"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AirDefenseCommandPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public AirDefenseCommandPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos monitor = BlockPos.STREAM_CODEC.decode(buf);
                    int action = ByteBufCodecs.VAR_INT.decode(buf);
                    BlockPos target = BlockPos.STREAM_CODEC.decode(buf);
                    int a = ByteBufCodecs.VAR_INT.decode(buf);
                    int b = ByteBufCodecs.VAR_INT.decode(buf);
                    int c = ByteBufCodecs.VAR_INT.decode(buf);
                    String text = ByteBufCodecs.stringUtf8(64).decode(buf);
                    return new AirDefenseCommandPayload(monitor, action, target, a, b, c, text);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, AirDefenseCommandPayload val) {
                    BlockPos.STREAM_CODEC.encode(buf, val.monitorPos);
                    ByteBufCodecs.VAR_INT.encode(buf, val.action);
                    BlockPos.STREAM_CODEC.encode(buf, val.targetPos);
                    ByteBufCodecs.VAR_INT.encode(buf, val.a);
                    ByteBufCodecs.VAR_INT.encode(buf, val.b);
                    ByteBufCodecs.VAR_INT.encode(buf, val.c);
                    ByteBufCodecs.stringUtf8(64).encode(buf, val.text == null ? "" : val.text);
                }
            };

    public static AirDefenseCommandPayload setDoctrine(BlockPos monitor, FireDoctrine doctrine,
                                                       LayerMode samMode, LayerMode abmMode,
                                                       LayerMode laserMode, LayerMode ciwsMode,
                                                       boolean jammerEnabled) {
        return new AirDefenseCommandPayload(monitor, ACTION_SET_DOCTRINE, BlockPos.ZERO,
                doctrine.ordinal(), samMode.ordinal(), abmMode.ordinal(),
                laserMode.id() + "," + ciwsMode.id() + "," + (jammerEnabled ? "1" : "0"));
    }

    public static AirDefenseCommandPayload setPriority(BlockPos monitor, WeaponPriority priority) {
        return new AirDefenseCommandPayload(monitor, ACTION_SET_PRIORITY, BlockPos.ZERO,
                priority.ordinal(), 0, 0, "");
    }

    public static AirDefenseCommandPayload engageTrack(BlockPos monitor, int trackId, BlockPos preferredBattery) {
        boolean hasSite = preferredBattery != null;
        return new AirDefenseCommandPayload(monitor, ACTION_ENGAGE_TRACK,
                hasSite ? preferredBattery : BlockPos.ZERO, trackId, hasSite ? 1 : 0, 0, "");
    }

    public static AirDefenseCommandPayload engageAll(BlockPos monitor) {
        return new AirDefenseCommandPayload(monitor, ACTION_ENGAGE_ALL, BlockPos.ZERO, 0, 0, 0, "");
    }

    public static AirDefenseCommandPayload renameAsset(BlockPos monitor, BlockPos assetPos, String callsign) {
        return new AirDefenseCommandPayload(monitor, ACTION_RENAME_ASSET, assetPos, 0, 0, 0,
                callsign == null ? "" : callsign);
    }

    public static AirDefenseCommandPayload cycleSiteMode(BlockPos monitor, BlockPos assetPos) {
        return new AirDefenseCommandPayload(monitor, ACTION_CYCLE_SITE_MODE, assetPos, 0, 0, 0, "");
    }

    @Override
    public Type<AirDefenseCommandPayload> type() {
        return TYPE;
    }
}
