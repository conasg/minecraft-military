package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.mc.Overpressure;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * What a piece of land looks like after an explosion, for players too far away to see it themselves. Only sent to a game
 * that has another mod drawing distant land.
 *
 * @param lowest the lowest of the sections, one above the other
 * @param land   those, written as the game does it, each with its light
 */
public record ChangedLandPayload(ResourceKey<Level> dimension, int chunkX, int chunkZ, int lowest, int count, byte[] land) implements CustomPacketPayload {

    private static final int LARGEST = 900_000;
    private static final int EVEN = 16;

    public static final Type<ChangedLandPayload> TYPE = new Type<>(Overpressure.id("changed_land"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChangedLandPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceKey(p.dimension);
                buf.writeInt(p.chunkX).writeInt(p.chunkZ);
                buf.writeVarInt(p.lowest);
                buf.writeVarInt(p.count);
                buf.writeByteArray(p.land);
            },
            buf -> new ChangedLandPayload(buf.readResourceKey(Registries.DIMENSION), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(LARGEST)));

    public record Section(int y, LevelChunkSection blocks, DataLayer blockLight, DataLayer skyLight) {
    }

    /** @param lowest as {@code highest}, the numbers of sections; those outside the world are left out */
    public static ChangedLandPayload of(ServerLevel level, LevelChunk chunk, int lowest, int highest) {
        int from = Math.max(lowest, level.getMinSectionY());
        int to = Math.min(highest, level.getMaxSectionY());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        for (int y = from; y <= to; y++) {
            chunk.getSection(level.getSectionIndexFromSectionY(y)).write(buf);
            SectionPos at = SectionPos.of(chunk.getPos(), y);
            writeLight(buf, level, LightLayer.BLOCK, at);
            writeLight(buf, level, LightLayer.SKY, at);
        }
        byte[] land = new byte[buf.readableBytes()];
        buf.readBytes(land);
        buf.release();
        return new ChangedLandPayload(level.dimension(), chunk.getPos().x(), chunk.getPos().z(), from, Math.max(0, to - from + 1), land);
    }

    /** Where it is the same all through, one number will do. */
    private static void writeLight(FriendlyByteBuf buf, ServerLevel level, LightLayer kind, SectionPos at) {
        DataLayer light = level.getLightEngine().getLayerListener(kind).getDataLayerData(at);
        if (light == null || light.isDefinitelyHomogenous()) {
            BlockPos corner = at.origin();
            buf.writeByte(light == null ? level.getLightEngine().getLayerListener(kind).getLightValue(corner) : light.get(0, 0, 0));
        } else {
            buf.writeByte(EVEN);
            buf.writeBytes(light.getData());
        }
    }

    public List<Section> read(PalettedContainerFactory factory) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(land));
        List<Section> all = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            LevelChunkSection blocks = new LevelChunkSection(factory);
            blocks.read(buf);
            all.add(new Section(lowest + i, blocks, readLight(buf), readLight(buf)));
        }
        return all;
    }

    private static DataLayer readLight(FriendlyByteBuf buf) {
        int even = buf.readByte();
        if (even != EVEN) {
            DataLayer light = new DataLayer();
            light.fill(even);
            return light;
        }
        byte[] data = new byte[DataLayer.SIZE];
        buf.readBytes(data);
        return new DataLayer(data);
    }

    @Override
    public Type<ChangedLandPayload> type() {
        return TYPE;
    }
}
