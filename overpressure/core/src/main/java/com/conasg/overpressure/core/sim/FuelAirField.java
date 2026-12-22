package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.Arrays;

/**
 * Where the fuel mist of a thermobaric warhead gets to before it ignites.
 *
 * <p>The mist floods outward from the burst block by block, round corners and through open doors,
 * shafts and gaps, but never through walls or closed hatches. The distance it had to travel decides
 * how hard the ignition hits somebody under cover: the fuel burns in the room with them, and the walls
 * hold the pressure in. A sealed room is never reached and stays completely safe.
 */
public final class FuelAirField {

    /** Time the mist spreads before it ignites. */
    public static final double IGNITION_DELAY_SEC = 0.75;

    /** Pressure from the burning mist carries this much further than the mist itself. */
    private static final double PRESSURE_REACH = 1.7;
    private static final double REACH_M_PER_CBRT_KG = 7.5;
    private static final double PEAK_CONFINED_KPA = 180.0;
    private static final double EDGE_CONFINED_KPA = 60.0;
    /** Materials letting less air than this through count as sealed. */
    private static final float MIN_POROSITY = 0.35f;

    // 5:7 chamfer weights approximate straight-line distance through faces and edges
    private static final int FACE_COST = 5;
    private static final int EDGE_COST = 7;
    private static final int BUCKETS = EDGE_COST + 1;
    private static final int[][] STEPS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private final double mistReach;
    private final int half;
    private final int size;
    private final int minX;
    private final int minY;
    private final int minZ;
    /** Travel cost from the burst; {@link Integer#MAX_VALUE} where the mist cannot get to. */
    private final int[] cost;

    private FuelAirField(double mistReach, Vec3 origin) {
        this.mistReach = mistReach;
        this.half = (int) Math.ceil(mistReach * PRESSURE_REACH);
        this.size = half * 2 + 1;
        this.minX = (int) Math.floor(origin.x()) - half;
        this.minY = (int) Math.floor(origin.y()) - half;
        this.minZ = (int) Math.floor(origin.z()) - half;
        this.cost = new int[size * size * size];
        Arrays.fill(cost, Integer.MAX_VALUE);
    }

    /** How far (blocks of travel) the mist of this warhead spreads before ignition. */
    public static double mistReachBlocks(BlastSpec spec) {
        return Math.max(3.0, BlastPhysics.metersToBlocks(spec, REACH_M_PER_CBRT_KG * spec.cubeRootMass()));
    }

    /** Blocks of terrain needed around the burst to solve the field. */
    public static int solveRadiusBlocks(BlastSpec spec) {
        return (int) Math.ceil(mistReachBlocks(spec) * PRESSURE_REACH) + 1;
    }

    public static FuelAirField spread(VoxelWorldView world, BlastSpec spec) {
        FuelAirField field = new FuelAirField(mistReachBlocks(spec), spec.origin());
        field.flood(world);
        return field;
    }

    /** Blocks the mist (or its pressure) travels to reach a position; infinite if it cannot. */
    public double travelBlocks(double x, double y, double z) {
        int lx = (int) Math.floor(x) - minX;
        int ly = (int) Math.floor(y) - minY;
        int lz = (int) Math.floor(z) - minZ;
        if (!inside(lx, ly, lz)) {
            return Double.POSITIVE_INFINITY;
        }
        int c = cost[index(lx, ly, lz)];
        return c == Integer.MAX_VALUE ? Double.POSITIVE_INFINITY : (double) c / FACE_COST;
    }

    /** Whether the mist itself, and so the fire, reaches a position. */
    public boolean mistReaches(double x, double y, double z) {
        return travelBlocks(x, y, z) <= mistReach;
    }

    /** Peak pressure (kPa) on somebody under a roof at this position; 0 if sealed off or too far in. */
    public double confinedPressureKPa(double x, double y, double z) {
        double t = travelBlocks(x, y, z) / mistReach;
        if (t >= PRESSURE_REACH) {
            return 0.0;
        }
        if (t <= 1.0) {
            return PEAK_CONFINED_KPA + (EDGE_CONFINED_KPA - PEAK_CONFINED_KPA) * t;
        }
        return EDGE_CONFINED_KPA * Math.pow(1.0 - (t - 1.0) / (PRESSURE_REACH - 1.0), 1.5);
    }

    /**
     * Mist density {@code [0..1]} while it is still spreading.
     *
     * @param progress 0 at release, 1 at ignition
     */
    public float mistDensity(double x, double y, double z, double progress) {
        double front = mistReach * Math.pow(Math.max(0.0, Math.min(1.0, progress)), 0.6);
        double t = travelBlocks(x, y, z);
        if (t >= front) {
            return 0.0f;
        }
        return (float) Math.min(1.0, (front - t) / Math.max(1.5, front * 0.45));
    }

    public double mistReach() { return mistReach; }
    public int minX() { return minX; }
    public int minY() { return minY; }
    public int minZ() { return minZ; }
    public int size() { return size; }

    private void flood(VoxelWorldView world) {
        int sy = half;
        // A ground burst can sit inside the top block; the mist starts from the first open block above
        while (sy < size && !open(world, half, sy, half)) {
            if (++sy > half + 3) {
                return;
            }
        }
        int maxCost = (int) Math.ceil(mistReach * PRESSURE_REACH * FACE_COST);
        int[][] buckets = new int[BUCKETS][256];
        int[] count = new int[BUCKETS];
        int start = index(half, sy, half);
        cost[start] = 0;
        buckets[0][0] = start;
        count[0] = 1;
        boolean[] faceOpen = new boolean[6];
        for (int c = 0; c <= maxCost; c++) {
            int b = c % BUCKETS;
            for (int k = 0; k < count[b]; k++) {
                int i = buckets[b][k];
                if (cost[i] != c) {
                    continue;
                }
                int y = i / (size * size);
                int z = i / size % size;
                int x = i % size;
                for (int a = 0; a < 6; a++) {
                    int[] d = STEPS[a];
                    faceOpen[a] = relax(world, x + d[0], y + d[1], z + d[2], c + FACE_COST, buckets, count);
                }
                // Diagonals need both shared faces open, so nothing slips between two touching wall corners
                for (int a = 0; a < 4; a++) {
                    for (int e = (a / 2 + 1) * 2; e < 6; e++) {
                        if (faceOpen[a] && faceOpen[e]) {
                            relax(world, x + STEPS[a][0] + STEPS[e][0], y + STEPS[a][1] + STEPS[e][1],
                                    z + STEPS[a][2] + STEPS[e][2], c + EDGE_COST, buckets, count);
                        }
                    }
                }
            }
            count[b] = 0;
        }
    }

    /** Offers a cell a shorter route. Returns whether air can enter it at all. */
    private boolean relax(VoxelWorldView world, int x, int y, int z, int c, int[][] buckets, int[] count) {
        if (!inside(x, y, z)) {
            return false;
        }
        int i = index(x, y, z);
        if (cost[i] <= c) {
            return true;
        }
        if (cost[i] == Integer.MAX_VALUE && !open(world, x, y, z)) {
            return false;
        }
        cost[i] = c;
        int b = c % BUCKETS;
        if (count[b] == buckets[b].length) {
            buckets[b] = Arrays.copyOf(buckets[b], count[b] * 2);
        }
        buckets[b][count[b]++] = i;
        return true;
    }

    private boolean open(VoxelWorldView world, int lx, int ly, int lz) {
        int y = minY + ly;
        return y >= world.minY() && y <= world.maxY() && world.isLoaded(minX + lx, y, minZ + lz)
                && world.get(minX + lx, y, minZ + lz).porosity() >= MIN_POROSITY;
    }

    private boolean inside(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < size && y < size && z < size;
    }

    private int index(int x, int y, int z) {
        return (y * size + z) * size + x;
    }
}
