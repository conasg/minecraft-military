package com.conasg.overpressure.mc.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Which land is really there. {@code hasChunk} also says yes to land that is still being made, and the next look at a block
 * there stops the whole server until it is done: a nuclear explosion at the edge of the known world froze it for seconds.
 */
public final class LoadedLand {

    private static final int MARGIN = 2;

    private LoadedLand() {}

    public static boolean has(Level level, int chunkX, int chunkZ) {
        if (level instanceof ServerLevel server && server.getServer().isSameThread()) {
            return server.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
        }
        return level.hasChunk(chunkX, chunkZ);
    }

    /**
     * Whether the land round this block is there too, as far as a change to it can be felt: a vine beside it looks at the block
     * behind itself to see if it still holds on.
     */
    public static boolean hasAround(Level level, BlockPos pos) {
        int x0 = (pos.getX() - MARGIN) >> 4;
        int x1 = (pos.getX() + MARGIN) >> 4;
        int z0 = (pos.getZ() - MARGIN) >> 4;
        int z1 = (pos.getZ() + MARGIN) >> 4;
        return has(level, x0, z0) && ((x0 == x1 && z0 == z1) || (has(level, x1, z0) && has(level, x0, z1) && has(level, x1, z1)));
    }

    /** How to change a block: its neighbours are only told where they are there, as telling them means looking at them. */
    public static int updateFlags(Level level, BlockPos pos) {
        return hasAround(level, pos) ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    }

    /** Takes a block away as {@code removeBlock} does, but without looking at land that is not there. */
    public static void clear(Level level, BlockPos pos) {
        level.setBlock(pos, level.getFluidState(pos).createLegacyBlock(), updateFlags(level, pos));
    }

    public static boolean hasBlock(Level level, BlockPos pos) {
        return has(level, pos.getX() >> 4, pos.getZ() >> 4);
    }
}
