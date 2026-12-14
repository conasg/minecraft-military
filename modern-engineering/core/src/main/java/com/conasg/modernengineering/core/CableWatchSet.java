package com.conasg.modernengineering.core;

import java.util.HashSet;
import java.util.Set;

/**
 * Computes the set of integer block coordinates that should trigger a cable to wake and
 * re-solve if modified (broken, placed, piston-moved, etc.).
 */
public final class CableWatchSet {

    private CableWatchSet() {
    }

    /**
     * Collects every block touched by the cable plus its immediate supporting / adjacent shell
     * and both anchor blocks.
     */
    public static Set<BlockCoord> compute(CableState state) {
        Set<BlockCoord> watched = new HashSet<>();
        if (state.start().pinned() && state.start().anchorBlock() != null) {
            watched.add(state.start().anchorBlock());
        }
        if (state.end().pinned() && state.end().anchorBlock() != null) {
            watched.add(state.end().anchorBlock());
        }

        double margin = state.spec().radius() + 0.12;
        Vec3d[] nodes = state.nodes();
        for (int i = 0; i < nodes.length; i++) {
            Vec3d p = nodes[i];
            int minX = (int) Math.floor(p.x() - margin);
            int maxX = (int) Math.floor(p.x() + margin);
            int minY = (int) Math.floor(p.y() - margin - 0.15); // include supporting block directly underneath
            int maxY = (int) Math.floor(p.y() + margin);
            int minZ = (int) Math.floor(p.z() - margin);
            int maxZ = (int) Math.floor(p.z() + margin);

            for (int bx = minX; bx <= maxX; bx++) {
                for (int by = minY; by <= maxY; by++) {
                    for (int bz = minZ; bz <= maxZ; bz++) {
                        watched.add(new BlockCoord(bx, by, bz));
                    }
                }
            }
        }
        return watched;
    }
}
