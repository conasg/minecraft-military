package com.conasg.modernengineering.api.display;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Shared auto-merging rectangular wall-display geometry ({@code 1×1} up to {@code 6×4}) used by
 * all Modern Engineering and Modern Warfare tactical wall monitors.
 *
 * <p>Facing denotes the outward normal of the screen toward the viewer. Looking at the screen,
 * {@code +col} runs along {@link #rightDirection(Direction)} and {@code +row} runs {@link Direction#UP}.
 * The bottom-left tile {@code (col=0, row=0)} is the master that owns display state and rendering.
 * Only identical monitor block types merge, so different stations sit flush side-by-side cleanly.
 */
public final class WallDisplayMultiblock {

    public static final int MAX_WIDTH = 6;
    public static final int MAX_HEIGHT = 4;
    private static final int MAX_COMPONENT_SCAN = 96;

    private WallDisplayMultiblock() {
    }

    /** Rightward horizontal axis along the screen face when standing in front of it. */
    public static Direction rightDirection(Direction facing) {
        return facing.getCounterClockWise();
    }

    /** Every block position belonging to the monitor anchored at {@code masterPos}. */
    public static List<BlockPos> tilePositions(BlockPos masterPos, Direction facing, int width, int height) {
        Direction right = rightDirection(facing);
        List<BlockPos> tiles = new ArrayList<>(width * height);
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                tiles.add(masterPos.relative(right, col).above(row));
            }
        }
        return tiles;
    }

    /**
     * Re-partitions the connected wall component around {@code anchor} into maximal solid
     * rectangles (up to {@value #MAX_WIDTH}×{@value #MAX_HEIGHT}). Isolated (sneak-placed) tiles
     * are never absorbed into neighbouring monitors.
     */
    public static void reconfigureAround(Level level, BlockPos anchor, Direction facing,
                                         @Nullable BlockPos removedPos) {
        if (level.isClientSide()) {
            return;
        }
        Block anchorBlock = null;
        if (removedPos == null || !anchor.equals(removedPos)) {
            BlockState s = level.getBlockState(anchor);
            if (isWallDisplayBlock(level, anchor, s)) {
                anchorBlock = s.getBlock();
            }
        }
        Direction right = rightDirection(facing);
        Direction left = right.getOpposite();

        if (anchorBlock == null) {
            for (BlockPos n : new BlockPos[]{
                    anchor.relative(right), anchor.relative(left), anchor.above(), anchor.below()}) {
                BlockState ns = level.getBlockState(n);
                if (isWallDisplayBlock(level, n, ns)
                        && ns.getValue(HorizontalDirectionalBlock.FACING) == facing) {
                    reconfigureTypeGroup(level, n, facing, ns.getBlock(), removedPos);
                }
            }
            return;
        }
        reconfigureTypeGroup(level, anchor, facing, anchorBlock, removedPos);
    }

    private static boolean isWallDisplayBlock(Level level, BlockPos pos, BlockState state) {
        return state.hasProperty(HorizontalDirectionalBlock.FACING)
                && level.getBlockEntity(pos) instanceof WallDisplayTile;
    }

    private static void reconfigureTypeGroup(Level level, BlockPos anchor, Direction facing,
                                             Block requiredBlock, @Nullable BlockPos removedPos) {
        Direction right = rightDirection(facing);
        Direction left = right.getOpposite();

        Set<BlockPos> component = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        List<BlockPos> seeds = new ArrayList<>(5);
        if (removedPos == null || !anchor.equals(removedPos)) {
            seeds.add(anchor);
        }
        seeds.add(anchor.relative(right));
        seeds.add(anchor.relative(left));
        seeds.add(anchor.above());
        seeds.add(anchor.below());

        for (BlockPos seed : seeds) {
            if (isMergeable(level, seed, facing, requiredBlock, removedPos) && component.add(seed.immutable())) {
                queue.add(seed.immutable());
            }
        }
        while (!queue.isEmpty() && component.size() < MAX_COMPONENT_SCAN) {
            BlockPos cur = queue.poll();
            for (BlockPos next : new BlockPos[]{
                    cur.relative(right), cur.relative(left), cur.above(), cur.below()}) {
                if (isMergeable(level, next, facing, requiredBlock, removedPos) && component.add(next.immutable())) {
                    queue.add(next.immutable());
                }
            }
        }
        if (component.isEmpty()) {
            return;
        }

        // Preserve user configuration from the largest existing master in this component
        WallDisplayTile donor = null;
        int donorArea = -1;
        for (BlockPos p : component) {
            if (level.getBlockEntity(p) instanceof WallDisplayTile tile && tile.isMaster()) {
                int area = tile.displayWidth() * tile.displayHeight();
                if (area > donorArea) {
                    donorArea = area;
                    donor = tile;
                }
            }
        }

        Map<Long, BlockPos> grid = new HashMap<>(component.size() * 2);
        int minCol = Integer.MAX_VALUE, maxCol = Integer.MIN_VALUE;
        int minRow = Integer.MAX_VALUE, maxRow = Integer.MIN_VALUE;
        for (BlockPos p : component) {
            int col = (p.getX() - anchor.getX()) * right.getStepX() + (p.getZ() - anchor.getZ()) * right.getStepZ();
            int row = p.getY() - anchor.getY();
            grid.put(pack(col, row), p);
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);
            minRow = Math.min(minRow, row);
            maxRow = Math.max(maxRow, row);
        }

        Set<Long> remaining = new HashSet<>(grid.keySet());
        boolean donorApplied = false;
        while (!remaining.isEmpty()) {
            Rect best = findLargestRect(remaining, minCol, maxCol, minRow, maxRow);
            if (best == null) {
                break;
            }
            BlockPos masterPos = grid.get(pack(best.col, best.row));
            for (int r = best.row; r < best.row + best.h; r++) {
                for (int c = best.col; c < best.col + best.w; c++) {
                    long key = pack(c, r);
                    remaining.remove(key);
                    BlockPos tilePos = grid.get(key);
                    if (level.getBlockEntity(tilePos) instanceof WallDisplayTile tile) {
                        tile.assignMultiblock(masterPos, best.w, best.h);
                    }
                }
            }
            if (!donorApplied && level.getBlockEntity(masterPos) instanceof WallDisplayTile masterTile) {
                donorApplied = true;
                if (donor != null && masterTile != donor) {
                    masterTile.inheritDisplayState(donor);
                }
            }
        }
    }

    private static boolean isMergeable(Level level, BlockPos pos, Direction facing,
                                       Block requiredBlock, @Nullable BlockPos removedPos) {
        if (pos.equals(removedPos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() != requiredBlock) {
            return false;
        }
        if (state.getValue(HorizontalDirectionalBlock.FACING) != facing) {
            return false;
        }
        return level.getBlockEntity(pos) instanceof WallDisplayTile tile && !tile.isIsolated();
    }

    @Nullable
    private static Rect findLargestRect(Set<Long> remaining, int minCol, int maxCol, int minRow, int maxRow) {
        Rect best = null;
        int bestArea = 0;
        for (int row = minRow; row <= maxRow; row++) {
            for (int col = minCol; col <= maxCol; col++) {
                if (!remaining.contains(pack(col, row))) {
                    continue;
                }
                int maxW = 0;
                while (maxW < MAX_WIDTH && remaining.contains(pack(col + maxW, row))) {
                    maxW++;
                }
                int narrowW = maxW;
                for (int h = 1; h <= MAX_HEIGHT; h++) {
                    int curW = 0;
                    while (curW < narrowW && remaining.contains(pack(col + curW, row + h - 1))) {
                        curW++;
                    }
                    narrowW = curW;
                    if (narrowW == 0) {
                        break;
                    }
                    int area = narrowW * h;
                    if (area > bestArea || (area == bestArea && best != null && narrowW > best.w)) {
                        bestArea = area;
                        best = new Rect(col, row, narrowW, h);
                    }
                }
            }
        }
        return best;
    }

    private static long pack(int col, int row) {
        return (((long) col) << 32) ^ (row & 0xFFFFFFFFL);
    }

    private record Rect(int col, int row, int w, int h) {
    }
}
