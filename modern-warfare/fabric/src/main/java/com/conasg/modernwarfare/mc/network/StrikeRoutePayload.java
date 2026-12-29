package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.core.flight.FlightRoute;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** Client to server: the way missiles and drones take from this Strike Monitor, as somebody has drawn it on the map. */
public record StrikeRoutePayload(BlockPos pos, List<BlockPos> corners) implements CustomPacketPayload {

    public static final Type<StrikeRoutePayload> TYPE = new Type<>(ModernWarfare.id("strike_route"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StrikeRoutePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, StrikeRoutePayload::pos,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(FlightRoute.MOST_CORNERS)), StrikeRoutePayload::corners,
            StrikeRoutePayload::new);

    @Override
    public Type<StrikeRoutePayload> type() {
        return TYPE;
    }
}
