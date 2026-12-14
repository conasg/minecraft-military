package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: Opens the Radio Base Unit CRT screen (never transmits plaintext encryption keys!). */
public record OpenTransceiverPayload(
        BlockPos pos,
        String label,
        boolean hasKey,
        boolean powered,
        boolean jammed,
        String antennaName,
        int signalPercent,
        String signalReason,
        int peerCount,
        long energy,
        long capacity,
        long drawPerTick
) implements CustomPacketPayload {

    public static final Type<OpenTransceiverPayload> TYPE = new Type<>(ModernEngineering.id("open_transceiver"));

    public static final StreamCodec<ByteBuf, OpenTransceiverPayload> CODEC = new StreamCodec<>() {
        @Override
        public OpenTransceiverPayload decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            String label = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean hasKey = buf.readBoolean();
            boolean powered = buf.readBoolean();
            boolean jammed = buf.readBoolean();
            String antName = ByteBufCodecs.STRING_UTF8.decode(buf);
            int sigPct = ByteBufCodecs.VAR_INT.decode(buf);
            String sigReason = ByteBufCodecs.STRING_UTF8.decode(buf);
            int peers = ByteBufCodecs.VAR_INT.decode(buf);
            long energy = buf.readLong();
            long capacity = buf.readLong();
            long draw = buf.readLong();
            return new OpenTransceiverPayload(pos, label, hasKey, powered, jammed,
                    antName, sigPct, sigReason, peers, energy, capacity, draw);
        }

        @Override
        public void encode(ByteBuf buf, OpenTransceiverPayload p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            ByteBufCodecs.STRING_UTF8.encode(buf, p.label());
            buf.writeBoolean(p.hasKey());
            buf.writeBoolean(p.powered());
            buf.writeBoolean(p.jammed());
            ByteBufCodecs.STRING_UTF8.encode(buf, p.antennaName());
            ByteBufCodecs.VAR_INT.encode(buf, p.signalPercent());
            ByteBufCodecs.STRING_UTF8.encode(buf, p.signalReason());
            ByteBufCodecs.VAR_INT.encode(buf, p.peerCount());
            buf.writeLong(p.energy());
            buf.writeLong(p.capacity());
            buf.writeLong(p.drawPerTick());
        }
    };

    @Override
    public Type<OpenTransceiverPayload> type() {
        return TYPE;
    }
}
