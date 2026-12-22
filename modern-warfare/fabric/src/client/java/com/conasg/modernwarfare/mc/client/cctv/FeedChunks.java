package com.conasg.modernwarfare.mc.client.cctv;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chunks of the player's own world that they have only because a camera feed shows them. Kept beside the
 * game's own store, which holds just the square around the player. Read by mesh threads.
 */
public final class FeedChunks {

    private static final Map<Long, LevelChunk> CHUNKS = new ConcurrentHashMap<>();

    private FeedChunks() {
    }

    public static boolean isEmpty() {
        return CHUNKS.isEmpty();
    }

    @Nullable
    public static LevelChunk get(int x, int z) {
        return CHUNKS.get(ChunkPos.pack(x, z));
    }

    public static LevelChunk put(ClientLevel level, int x, int z, ClientboundLevelChunkPacketData data) {
        ChunkPos pos = new ChunkPos(x, z);
        LevelChunk chunk = CHUNKS.computeIfAbsent(pos.pack(), k -> new LevelChunk(level, pos));
        chunk.replaceWithPacketData(x, z, data);
        level.onChunkLoaded(pos);
        return chunk;
    }

    /** The game now holds this chunk itself, because the player came near it. */
    public static void supersede(int x, int z, @Nullable LevelChunk own) {
        if (own != null && !CHUNKS.isEmpty()) {
            CHUNKS.computeIfPresent(ChunkPos.pack(x, z), (k, ours) -> ours == own ? ours : null);
        }
    }

    public static void drop(ClientLevel level, ChunkPos pos) {
        LevelChunk chunk = CHUNKS.remove(pos.pack());
        if (chunk != null) {
            level.unload(chunk);
        }
    }

    /**
     * Whether an old copy of a chunk is being cleared out of the game's store while a feed still uses the
     * place, in which case its creatures and light must stay.
     */
    public static boolean replaces(LevelChunk old) {
        LevelChunk ours = CHUNKS.get(old.getPos().pack());
        return ours != null && ours != old;
    }

    public static void clear() {
        CHUNKS.clear();
    }
}
