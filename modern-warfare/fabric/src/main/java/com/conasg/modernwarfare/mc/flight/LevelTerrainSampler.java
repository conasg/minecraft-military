package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The terrain seam, realised against a Minecraft {@link Level}: the pure-Java guidance core
 * asks "how high is the ground at (x, z)?" and this answers with a cheap heightmap read
 * ({@code MOTION_BLOCKING_NO_LEAVES}) — not a raycast — exactly as the spec prescribes.
 */
public final class LevelTerrainSampler implements TerrainSampler {

    private final Level level;

    public LevelTerrainSampler(Level level) {
        this.level = level;
    }

    @Override
    public double groundHeight(double x, double z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }

    /** Convenience: the surface height at a block position. */
    public double groundHeight(BlockPos pos) {
        return groundHeight(pos.getX(), pos.getZ());
    }
}
