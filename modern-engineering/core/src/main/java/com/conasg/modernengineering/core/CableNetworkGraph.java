package com.conasg.modernengineering.core;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pure-Java electrical/signal connectivity graph built from intact (both-ends-pinned) cables.
 * Ready for external mods (like Ordnance generators, radars, and computers) to query live links
 * that immediately sever when a cable is cut mid-span or its anchor block is destroyed.
 */
public final class CableNetworkGraph {

    private CableNetworkGraph() {
    }

    /**
     * Returns all anchor blocks reachable from {@code origin} via intact cables matching {@code filter}.
     * Includes {@code origin} itself.
     */
    public static Set<BlockCoord> connectedBlocks(
            BlockCoord origin,
            Collection<CableState> cables,
            Predicate<CableState> filter
    ) {
        Map<BlockCoord, Set<BlockCoord>> adjacency = new HashMap<>();
        for (CableState cable : cables) {
            if (!cable.isIntactLink() || !filter.test(cable)) {
                continue;
            }
            BlockCoord a = cable.start().anchorBlock();
            BlockCoord b = cable.end().anchorBlock();
            if (a != null && b != null) {
                adjacency.computeIfAbsent(a, k -> new HashSet<>()).add(b);
                adjacency.computeIfAbsent(b, k -> new HashSet<>()).add(a);
            }
        }

        Set<BlockCoord> visited = new HashSet<>();
        Queue<BlockCoord> queue = new ArrayDeque<>();
        visited.add(origin);
        queue.add(origin);
        while (!queue.isEmpty()) {
            BlockCoord cur = queue.poll();
            Set<BlockCoord> neighbors = adjacency.get(cur);
            if (neighbors == null) {
                continue;
            }
            for (BlockCoord next : neighbors) {
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return visited;
    }

    public static Set<BlockCoord> connectedBlocksOfType(
            BlockCoord origin,
            CableType type,
            Collection<CableState> cables
    ) {
        return connectedBlocks(origin, cables, c -> c.type() == type);
    }
}
