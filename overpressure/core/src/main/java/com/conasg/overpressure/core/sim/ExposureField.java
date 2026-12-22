package com.conasg.overpressure.core.sim;

import java.util.Arrays;

/**
 * Measures how connected each block of a small world-aligned box is to the open outdoors.
 *
 * <p>Two shortest-path floods start at outdoor air and spread through open blocks: one for light
 * (stopped by opaque blocks and closed hatches) and one for airborne dust (also stopped by glass and
 * water). Exposure falls linearly from {@code 255} outdoors to {@code 0} after {@link #MAX_REACH}
 * blocks of travel, so a cave gets gradually dimmer and cleaner with depth, while a sealed room next
 * to the surface stays at exactly {@code 0}.
 *
 * <p>Light also loses {@link #LIGHT_BEND_BLOCKS} of reach at every corner, because past a corner only
 * light bounced off the walls is left. Dust is carried by moving air and turns corners freely.
 *
 * <p>Sky directly overhead is not enough to count as outdoors: the bottom of a narrow shaft is
 * measured from the shaft's rim.
 */
public final class ExposureField {

    /** Travel distance in blocks at which exposure reaches zero. */
    public static final int MAX_REACH = 32;

    /** Extra travel, in blocks, charged to light for turning a corner. */
    public static final int LIGHT_BEND_BLOCKS = 5;

    /** Cell stops light. */
    public static final int BLOCKS_LIGHT = 1;
    /** Cell stops airborne dust. */
    public static final int BLOCKS_AIR = 2;

    private static final int RIM_SEARCH_BLOCKS = 4;
    // 5:7 chamfer weights approximate straight-line distance through faces and edges
    private static final int FACE_COST = 5;
    private static final int EDGE_COST = 7;
    private static final int MAX_COST = MAX_REACH * FACE_COST;
    private static final int BUCKETS = EDGE_COST + LIGHT_BEND_BLOCKS * FACE_COST + 1;

    private static final int[][] STEPS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private final int sx;
    private final int sy;
    private final int sz;
    private final int[] cost;
    /** Where the current straight run towards each cell began. */
    private final int[] runStart;
    private final int[] floor;
    private final int[] outdoorFrom;
    private final int[][] buckets = new int[BUCKETS][256];
    private final int[] bucketSize = new int[BUCKETS];
    private final boolean[] faceOpen = new boolean[6];

    public ExposureField(int sx, int sy, int sz) {
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.cost = new int[sx * sy * sz];
        this.runStart = new int[cost.length];
        this.floor = new int[sx * sz];
        this.outdoorFrom = new int[sx * sz];
    }

    public int cellCount() {
        return cost.length;
    }

    public int index(int x, int y, int z) {
        return x + sx * (z + sz * y);
    }

    /**
     * Fills {@code out} with exposure {@code [0..255]}.
     *
     * @param flags       per-cell {@link #BLOCKS_LIGHT} / {@link #BLOCKS_AIR} bits
     * @param coveredAbove per-column ({@code x + sx * z}) flag: something above the box hides the sky
     * @param blockMask   which bit stops this flood
     */
    public void solve(byte[] flags, boolean[] coveredAbove, int blockMask, byte[] out) {
        measureColumnFloors(flags, coveredAbove, blockMask);
        Arrays.fill(cost, Integer.MAX_VALUE);
        Arrays.fill(bucketSize, 0);
        seedOutdoorCells();
        flood(flags, blockMask, blockMask == BLOCKS_LIGHT ? LIGHT_BEND_BLOCKS * FACE_COST : 0);
        for (int i = 0; i < cost.length; i++) {
            int c = cost[i];
            out[i] = c >= MAX_COST ? 0 : (byte) Math.round(255.0f * (MAX_COST - c) / MAX_COST);
        }
    }

    /** Fraction of outdoor light reaching a cell of the given exposure (mirrored in {@code blast.fsh}). */
    public static float lightFraction(float exposure01) {
        return (float) Math.pow(Math.max(0.0f, Math.min(1.0f, exposure01)), 1.7);
    }

    /** Lowest cell with an unobstructed vertical view of the sky in each column. */
    private void measureColumnFloors(byte[] flags, boolean[] coveredAbove, int blockMask) {
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int col = x + sx * z;
                int y = sy;
                if (!coveredAbove[col]) {
                    while (y > 0 && (flags[index(x, y - 1, z)] & blockMask) == 0) {
                        y--;
                    }
                }
                floor[col] = y;
            }
        }
    }

    private void seedOutdoorCells() {
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int col = x + sx * z;
                int open = floor[col];
                // A shaft whose rim is above the box still lets daylight in through the box's top layer
                outdoorFrom[col] = open >= sy ? sy : Math.max(open, Math.min(rimHeight(x, z), sy - 1));
            }
        }
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int from = outdoorFrom[x + sx * z];
                int highestNeighbour = Math.max(
                        Math.max(outdoorFromOr0(x + 1, z), outdoorFromOr0(x - 1, z)),
                        Math.max(outdoorFromOr0(x, z + 1), outdoorFromOr0(x, z - 1)));
                for (int y = from; y < sy; y++) {
                    int i = index(x, y, z);
                    cost[i] = 0;
                    runStart[i] = i;
                    // Only the outdoor boundary can spread anywhere new
                    if (y == from || y < highestNeighbour) {
                        push(0, i);
                    }
                }
            }
        }
    }

    private int outdoorFromOr0(int x, int z) {
        return x < 0 || z < 0 || x >= sx || z >= sz ? 0 : outdoorFrom[x + sx * z];
    }

    /** Height at which a pit at this column opens out; a cliff foot or valley keeps its own floor. */
    private int rimHeight(int x, int z) {
        int rim = Math.min(wallHeight(x, z, 1, 0), wallHeight(x, z, -1, 0));
        rim = Math.min(rim, Math.min(wallHeight(x, z, 0, 1), wallHeight(x, z, 0, -1)));
        return rim == Integer.MAX_VALUE ? 0 : rim;
    }

    private int wallHeight(int x, int z, int dx, int dz) {
        int highest = -1;
        for (int r = 1; r <= RIM_SEARCH_BLOCKS; r++) {
            int nx = x + dx * r;
            int nz = z + dz * r;
            if (nx < 0 || nz < 0 || nx >= sx || nz >= sz) {
                break;
            }
            highest = Math.max(highest, floor[nx + sx * nz]);
        }
        return highest < 0 ? Integer.MAX_VALUE : highest;
    }

    private void flood(byte[] flags, int blockMask, int bendCost) {
        for (int c = 0; c < MAX_COST; c++) {
            int b = c % BUCKETS;
            for (int k = 0; k < bucketSize[b]; k++) {
                int i = buckets[b][k];
                if (cost[i] == c) {
                    expand(i, c, flags, blockMask, bendCost);
                }
            }
            bucketSize[b] = 0;
        }
    }

    private void expand(int i, int c, byte[] flags, int blockMask, int bendCost) {
        int layer = sx * sz;
        int y = i / layer;
        int z = (i % layer) / sx;
        int x = i % sx;
        int start = runStart[i];
        int rx = x - start % sx;
        int ry = y - start / layer;
        int rz = z - (start % layer) / sx;
        boolean[] open = faceOpen;
        for (int a = 0; a < 6; a++) {
            int[] d = STEPS[a];
            boolean bend = bendCost > 0 && turnsCorner(rx, ry, rz, d[0], d[1], d[2]);
            open[a] = relax(x + d[0], y + d[1], z + d[2],
                    c + FACE_COST + (bend ? bendCost : 0), bend ? i : start, flags, blockMask);
        }
        // Diagonals need both shared faces open, so nothing slips between two touching wall corners
        for (int a = 0; a < 4; a++) {
            for (int b = (a / 2 + 1) * 2; b < 6; b++) {
                if (open[a] && open[b]) {
                    int[] da = STEPS[a];
                    int[] db = STEPS[b];
                    int dx = da[0] + db[0];
                    int dy = da[1] + db[1];
                    int dz = da[2] + db[2];
                    boolean bend = bendCost > 0 && turnsCorner(rx, ry, rz, dx, dy, dz);
                    relax(x + dx, y + dy, z + dz,
                            c + EDGE_COST + (bend ? bendCost : 0), bend ? i : start, flags, blockMask);
                }
            }
        }
    }

    /**
     * Whether a step veers more than 60 degrees from the run so far. Any straight line can be walked
     * without tripping this, so only real corners do. The first block of a run may go anywhere.
     */
    private static boolean turnsCorner(int rx, int ry, int rz, int dx, int dy, int dz) {
        int run2 = rx * rx + ry * ry + rz * rz;
        if (run2 <= 2) {
            return false;
        }
        int dot = rx * dx + ry * dy + rz * dz;
        return dot <= 0 || 4 * dot * dot < run2 * (dx * dx + dy * dy + dz * dz);
    }

    /** Lowers the neighbour's cost if this route is shorter. Returns whether the neighbour is open. */
    private boolean relax(int x, int y, int z, int newCost, int start, byte[] flags, int blockMask) {
        if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
            return false;
        }
        int i = index(x, y, z);
        if ((flags[i] & blockMask) != 0) {
            return false;
        }
        if (newCost < cost[i]) {
            cost[i] = newCost;
            runStart[i] = start;
            push(newCost % BUCKETS, i);
        }
        return true;
    }

    private void push(int bucket, int cell) {
        int n = bucketSize[bucket];
        if (n == buckets[bucket].length) {
            buckets[bucket] = Arrays.copyOf(buckets[bucket], n * 2);
        }
        buckets[bucket][n] = cell;
        bucketSize[bucket] = n + 1;
    }
}
