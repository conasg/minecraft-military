package com.conasg.modernwarfare.mc.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Tells a tree from a log cabin. A tree has leaves that grew there. */
final class Trees {

    private static final int MOST_LOGS = 200;
    private static final int MOST_LEAVES = 260;
    /** A tree does not reach further than this from its trunk. */
    private static final int SPREAD = 8;

    private Trees() {
    }

    /** Whether this log is part of a tree. */
    static boolean isTree(BlockGetter level, BlockPos log) {
        return !search(level, log, true).isEmpty();
    }

    /** Every log and leaf of the tree that this log belongs to, or nothing if it is not one. */
    static Map<BlockPos, BlockState> whole(BlockGetter level, BlockPos log) {
        return search(level, log, false);
    }

    private static Map<BlockPos, BlockState> search(BlockGetter level, BlockPos start, boolean onlyWhether) {
        Map<BlockPos, BlockState> found = new HashMap<>();
        Set<BlockPos> seen = new HashSet<>(Set.of(start.immutable()));
        Deque<BlockPos> logs = new ArrayDeque<>(seen);
        Deque<BlockPos> leaves = new ArrayDeque<>();
        while (!logs.isEmpty() && found.size() < MOST_LOGS) {
            BlockPos at = logs.poll();
            found.put(at, level.getBlockState(at));
            for (BlockPos near : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                if (Math.abs(near.getX() - start.getX()) > SPREAD || Math.abs(near.getZ() - start.getZ()) > SPREAD || seen.contains(near)) {
                    continue;
                }
                BlockState state = level.getBlockState(near);
                if (state.is(BlockTags.LOGS)) {
                    seen.add(near.immutable());
                    logs.add(near.immutable());
                } else if (near.distManhattan(at) == 1 && distance(state) == 1) {
                    if (onlyWhether) {
                        return Map.of(at, state);
                    }
                    seen.add(near.immutable());
                    leaves.add(near.immutable());
                }
            }
        }
        if (leaves.isEmpty()) {
            return Map.of();
        }
        // Leaves know how far they are from the nearest log, so going only outwards stops where the next tree begins
        for (int count = 0; !leaves.isEmpty() && count < MOST_LEAVES; count++) {
            BlockPos at = leaves.poll();
            BlockState state = level.getBlockState(at);
            found.put(at, state);
            for (net.minecraft.core.Direction way : net.minecraft.core.Direction.values()) {
                BlockPos near = at.relative(way);
                if (!seen.contains(near) && distance(level.getBlockState(near)) == distance(state) + 1) {
                    seen.add(near);
                    leaves.add(near);
                }
            }
        }
        return found;
    }

    /** How far a leaf is from the nearest log, or -1 for anything else, such as leaves a player put there. */
    private static int distance(BlockState state) {
        return state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT) ? state.getValue(LeavesBlock.DISTANCE) : -1;
    }
}
