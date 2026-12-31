package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.sensing.GroundLight;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Every lamp on the ground that the player could see from where they are. Only sent when that changes. See {@link FarLights}. */
public record FarLightsPayload(List<Light> all) implements CustomPacketPayload {

    public static final int MOST = 1024;

    public record Light(BlockPos pos, GroundLight kind) {
    }

    private static final GroundLight[] KINDS = GroundLight.values();

    public static final Type<FarLightsPayload> TYPE = new Type<>(ModernWarfare.id("far_lights"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FarLightsPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.all.size());
                for (Light one : payload.all) {
                    buf.writeBlockPos(one.pos);
                    buf.writeByte(one.kind.ordinal());
                }
            },
            buf -> {
                int count = Math.min(MOST, buf.readVarInt());
                List<Light> all = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    all.add(new Light(buf.readBlockPos(), KINDS[Math.min(KINDS.length - 1, buf.readUnsignedByte())]));
                }
                return new FarLightsPayload(all);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
