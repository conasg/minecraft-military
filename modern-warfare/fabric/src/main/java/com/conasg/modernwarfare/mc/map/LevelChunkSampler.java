package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.core.map.ChunkTile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

/**
 * Samples surface-only {@link ChunkTile} snapshots from already-loaded chunks via Minecraft's
 * O(1) {@link Heightmap.Types#WORLD_SURFACE}. Never force-loads chunks and never exposes caves.
 */
public final class LevelChunkSampler {

    private LevelChunkSampler() {
    }

    /**
     * Samples a 16&times;16 surface tile if chunk {@code (cx, cz)} is currently loaded, else {@code null}.
     */
    @Nullable
    public static ChunkTile sampleLoaded(ServerLevel level, int cx, int cz, long gameTick) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
            return null;
        }
        byte[] colors = new byte[ChunkTile.PIXELS];
        short[] heights = new short[ChunkTile.PIXELS];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int baseX = cx << 4;
        int baseZ = cz << 4;
        int minY = level.getMinY();

        for (int dz = 0; dz < 16; dz++) {
            int wz = baseZ + dz;
            for (int dx = 0; dx < 16; dx++) {
                int wx = baseX + dx;
                // ChunkAccess.getHeight already returns (getFirstAvailable - 1), i.e. the topmost non-air block Y!
                int topY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz);
                int y = Math.max(minY, topY);
                cursor.set(wx, y, wz);
                BlockState state = chunk.getBlockState(cursor);
                MapColor mc = state.getMapColor(level, cursor);
                // Step down through transparent/air cover (e.g. tall grass, flowers, fire, glass with NONE color)
                int steps = 0;
                while ((mc == null || mc == MapColor.NONE) && y > minY && steps < 16) {
                    y--;
                    steps++;
                    cursor.set(wx, y, wz);
                    state = chunk.getBlockState(cursor);
                    mc = state.getMapColor(level, cursor);
                }
                int idx = (dz << 4) | dx;
                colors[idx] = (byte) (mc != null ? (mc.id & 0x3F) : 0);
                heights[idx] = (short) y;
            }
        }
        return new ChunkTile(cx, cz, gameTick, colors, heights);
    }

    /**
     * True if a player at {@code pos} is outdoors or near the surface (prevents deep underground
     * tunneling from magically surveying enemy bases overhead).
     */
    public static boolean isSurfaceExposed(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        if (level.canSeeSky(pos.above())) {
            return true;
        }
        int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        return (surfaceY - pos.getY()) <= 12;
    }
}
