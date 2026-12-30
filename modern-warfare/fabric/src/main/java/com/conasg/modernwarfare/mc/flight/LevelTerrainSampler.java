package com.conasg.modernwarfare.mc.flight;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.TrapDoorBlock;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The terrain seam, realised against a Minecraft {@link Level}: the pure-Java guidance core
 * asks "how high is the ground at (x, z)?" and this answers with a cheap heightmap read
 * ({@code MOTION_BLOCKING_NO_LEAVES}) — not a raycast — exactly as the spec prescribes.
 */
public class LevelTerrainSampler implements TerrainSampler {

    private final Level level;

    public LevelTerrainSampler(Level level) {
        this.level = level;
    }

    @Override
    public double groundHeight(double x, double z) {
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        // The game counts land as there once somebody has asked for it, and reading it then makes the whole server wait for it
        if (level instanceof ServerLevel server && server.getChunkSource().getChunkNow(blockX >> 4, blockZ >> 4) == null) {
            return level.getMinY();
        }
        int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ);
        if (height <= level.getMinY()) {
            return height; // nothing here, or not loaded
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(blockX, height - 1, blockZ);
        if (!isOpenDoor(level.getBlockState(at))) {
            return height;
        }
        while (at.getY() >= level.getMinY() && !stops(level.getBlockState(at))) {
            at.move(0, -1, 0);
        }
        return at.getY() + 1;
    }

    /** An open trapdoor or hatch still counts as solid to the heightmap, but a missile passes through it. */
    private static boolean isOpenDoor(BlockState state) {
        return state.getBlock() instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN);
    }

    private static boolean stops(BlockState state) {
        return !isOpenDoor(state) && Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(state);
    }

    /** Convenience: the surface height at a block position. */
    public double groundHeight(BlockPos pos) {
        return groundHeight(pos.getX(), pos.getZ());
    }
}
