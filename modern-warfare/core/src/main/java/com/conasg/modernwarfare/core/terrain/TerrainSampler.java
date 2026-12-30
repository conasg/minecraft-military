package com.conasg.modernwarfare.core.terrain;

/**
 * Ground-height lookup. The single seam between terrain-following guidance and the
 * world: guidance asks "how high is the ground at (x, z)?" and never touches Minecraft.
 *
 * <p>In-game this wraps {@code Level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)}
 * (a cheap heightmap read, not a raycast). In tests it's a synthetic function so we can
 * fly over hills and gullies deterministically without a world.
 */
@FunctionalInterface
public interface TerrainSampler {

    /** Surface height (y) of the ground at world column {@code (x, z)}. */
    double groundHeight(double x, double z);

    /** The same for planning ahead: where nobody knows yet, it is a careful guess, which nothing can crash into. */
    default double groundAhead(double x, double z) {
        return groundHeight(x, z);
    }
}
