package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayList;
import java.util.List;

/**
 * Coarse 3D advection-diffusion solver for heavy-than-air toxic gas clouds (chlorine, mustard,
 * nerve agents) and lingering smoke/fallout plumes.
 *
 * <p>Simulates negative buoyancy ({@code gravityBias}) so dense chemical clouds naturally pour
 * over low walls, sink into trenches, craters, and open basements, drift with wind, and stay
 * blocked by even 1-block-thick airtight bunker walls (using boundary fiber sealing).
 */
public final class GasPlumeSolver {

    public record ActiveCell(BlockCoord worldCenter, float concentration) {}

    private static final int DIR_POS_X = 0;
    private static final int DIR_NEG_X = 1;
    private static final int DIR_POS_Y = 2;
    private static final int DIR_NEG_Y = 3;
    private static final int DIR_POS_Z = 4;
    private static final int DIR_NEG_Z = 5;
    /** Too thin to see. */
    private static final float FAINT = 0.002f;

    private final int cellSize;
    private final int minCX, minCY, minCZ;
    private final int sx, sy, sz;
    private final int originCX, originCY, originCZ;
    /** 6-bit mask per cell indicating open passage along (+X, -X, +Y, -Y, +Z, -Z). */
    private final byte[] openMask;
    /** For each column, whether there is open air above the top cell, where a cloud can go on rising out of sight. */
    private final boolean[] openAbove;
    private float[] conc;
    private float[] next;

    public GasPlumeSolver(
            VoxelWorldView world,
            int centerX, int centerY, int centerZ,
            int radiusBlocks,
            int cellSize,
            float initialConcentration) {

        this.cellSize = Math.max(1, cellSize);
        int cellR = Math.max(2, (int) Math.ceil((double) radiusBlocks / this.cellSize));
        this.minCX = Math.floorDiv(centerX, this.cellSize) - cellR;
        this.minCY = Math.floorDiv(Math.max(world.minY(), centerY - radiusBlocks), this.cellSize);
        int maxCY = Math.floorDiv(Math.min(world.maxY(), centerY + radiusBlocks / 2 + 4), this.cellSize);
        this.minCZ = Math.floorDiv(centerZ, this.cellSize) - cellR;

        this.sx = cellR * 2 + 1;
        this.sy = Math.max(2, maxCY - this.minCY + 1);
        this.sz = cellR * 2 + 1;

        int total = sx * sy * sz;
        this.openMask = new byte[total];
        this.openAbove = new boolean[sx * sz];
        this.conc = new float[total];
        this.next = new float[total];

        // Precompute airtight directional neighbor openings via center-to-center fiber checks
        int[] dxs = {1, -1, 0, 0, 0, 0};
        int[] dys = {0, 0, 1, -1, 0, 0};
        int[] dzs = {0, 0, 0, 0, 1, -1};
        for (int cy = 0; cy < sy; cy++) {
            for (int cx = 0; cx < sx; cx++) {
                for (int cz = 0; cz < sz; cz++) {
                    byte mask = 0;
                    for (int d = 0; d < 6; d++) {
                        int nx = cx + dxs[d], ny = cy + dys[d], nz = cz + dzs[d];
                        if (inBounds(nx, ny, nz) && isBoundaryOpen(
                                world, this.cellSize, minCX + cx, minCY + cy, minCZ + cz,
                                dxs[d], dys[d], dzs[d])) {
                            mask |= (byte) (1 << d);
                        }
                    }
                    openMask[idx(cx, cy, cz)] = mask;
                }
            }
        }

        for (int cx = 0; cx < sx; cx++) {
            for (int cz = 0; cz < sz; cz++) {
                openAbove[cx * sz + cz] = isBoundaryOpen(world, this.cellSize, minCX + cx, minCY + sy - 1, minCZ + cz, 0, 1, 0);
            }
        }

        // Seed initial cloud strictly at the origin cell and directly connected open neighbors (never across sealed walls!)
        int scx = Math.floorDiv(centerX, this.cellSize) - minCX;
        int scy = Math.max(0, Math.min(sy - 1, Math.floorDiv(centerY, this.cellSize) - minCY));
        int scz = Math.floorDiv(centerZ, this.cellSize) - minCZ;
        this.originCX = scx;
        this.originCY = scy;
        this.originCZ = scz;
        if (inBounds(scx, scy, scz)) {
            int sIdx = idx(scx, scy, scz);
            conc[sIdx] = initialConcentration;
            byte mask = openMask[sIdx];
            for (int d = 0; d < 6; d++) {
                if ((mask & (1 << d)) != 0) {
                    int ni = idx(scx + dxs[d], scy + dys[d], scz + dzs[d]);
                    conc[ni] = initialConcentration * 0.45f;
                }
            }
        }
    }

    /** Continuously vents additional gas/smoke from the canister origin cell (for hissing shells/canisters). */
    public void injectAtOrigin(float amount) {
        inject(originCX, originCY, originCZ, amount);
    }

    /** Lets more gas or smoke out at some other place, such as where one of several canisters lies. */
    public void injectAt(Vec3 at, float amount) {
        inject(Math.floorDiv((int) Math.floor(at.x()), cellSize) - minCX,
                Math.floorDiv((int) Math.floor(at.y()), cellSize) - minCY,
                Math.floorDiv((int) Math.floor(at.z()), cellSize) - minCZ, amount);
    }

    private void inject(int cx, int cy, int cz, float amount) {
        if (amount <= 0.0f || !inBounds(cx, cy, cz)) {
            return;
        }
        int i = idx(cx, cy, cz);
        conc[i] = Math.min(2.5f, conc[i] + amount);
    }

    /**
     * Integrates optical smoke/gas density along segment {@code from -> to}.
     * Used by downstream mods (Ordnance lasers, optical pods, drones) to test smoke-screen occlusion.
     */
    public boolean isLineOccluded(Vec3 from, Vec3 to, float opticalThreshold) {
        double dist = from.distanceTo(to);
        if (dist < 0.25) {
            return false;
        }
        int steps = Math.max(4, Math.min(96, (int) Math.ceil(dist * 1.5)));
        double stepLen = dist / steps;
        float accum = 0.0f;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double x = from.x() + (to.x() - from.x()) * t;
            double y = from.y() + (to.y() - from.y()) * t;
            double z = from.z() + (to.z() - from.z()) * t;
            float c = sample(x, y, z);
            if (c > 0.02f) {
                accum += (float) (c * stepLen);
                if (accum >= opticalThreshold) {
                    return true;
                }
            }
        }
        return false;
    }

    public int minWorldX() { return minCX * cellSize; }
    public int minWorldY() { return minCY * cellSize; }
    public int minWorldZ() { return minCZ * cellSize; }
    public int worldSizeX() { return sx * cellSize; }
    public int worldSizeY() { return sy * cellSize; }
    public int worldSizeZ() { return sz * cellSize; }

    /**
     * Resamples this 3D voxel gas/smoke field into a fixed {@code vx * vy * vz} byte volume [0..255]
     * for client-side GPU volumetric raymarching through doors and indoor hallways.
     */
    public byte[] packToVolumeBytes(int vx, int vy, int vz) {
        return packToVolumeBytes(vx, vy, vz, new Heights(minWorldY(), worldSizeY()));
    }

    /** A slice of the world, from its lowest block up. */
    public record Heights(int minY, int size) {
    }

    /** The heights the cloud reaches, with a little empty room, so that a picture of it need not hold bare rock and sky. */
    public Heights cloudHeights() {
        int lowest = sy;
        int highest = -1;
        for (int cy = 0; cy < sy; cy++) {
            for (int i = idx(0, cy, 0); i < idx(0, cy, 0) + sx * sz; i++) {
                if (conc[i] > FAINT) {
                    lowest = Math.min(lowest, cy);
                    highest = cy;
                    break;
                }
            }
        }
        if (highest < 0) {
            return new Heights(minWorldY(), worldSizeY());
        }
        lowest = Math.max(0, lowest - 1);
        highest = Math.min(sy - 1, highest + 1);
        return new Heights((minCY + lowest) * cellSize, (highest - lowest + 1) * cellSize);
    }

    /** The same for only some heights. */
    public byte[] packToVolumeBytes(int vx, int vy, int vz, Heights heights) {
        byte[] out = new byte[vx * vy * vz];
        for (int y = 0; y < vy; y++) {
            double wy = heights.minY + (y + 0.5) / vy * heights.size;
            for (int z = 0; z < vz; z++) {
                double wz = minWorldZ() + (z + 0.5) / vz * worldSizeZ();
                for (int x = 0; x < vx; x++) {
                    double wx = minWorldX() + (x + 0.5) / vx * worldSizeX();
                    // Big cells are blended, or the cloud would look stepped. Small ones are kept apart, as thin walls are
                    float c = cellSize > 1 ? blend(wx, wy, wz) : sample(wx, wy, wz);
                    // Rich density ramp so tactical smoke forms thick opaque cover & doorway seepage stays clearly visible
                    float mapped = c <= FAINT ? 0.0f : (float) Math.min(1.0, Math.sqrt(c * 7.0));
                    out[(y * vz + z) * vx + x] = (byte) Math.round(mapped * 255.0f);
                }
            }
        }
        return out;
    }

    /** The concentration at a point, worked out from the middles of the eight cells around it. */
    private float blend(double x, double y, double z) {
        double half = cellSize * 0.5;
        double tx = (x - half) / cellSize - Math.floor((x - half) / cellSize);
        double ty = (y - half) / cellSize - Math.floor((y - half) / cellSize);
        double tz = (z - half) / cellSize - Math.floor((z - half) / cellSize);
        double sum = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1;
            int dy = i >> 1 & 1;
            int dz = i >> 2;
            double weight = (dx == 0 ? 1 - tx : tx) * (dy == 0 ? 1 - ty : ty) * (dz == 0 ? 1 - tz : tz);
            sum += weight * sample(x - half + dx * cellSize, y - half + dy * cellSize, z - half + dz * cellSize);
        }
        return (float) sum;
    }

    /**
     * Advances the gas plume by one simulation step.
     *
     * @param gravityBias  sinking strength [0..0.45] (0 = neutral smoke, 0.35 = dense chlorine/mustard)
     * @param spreadRate   lateral diffusion rate [0..0.35]
     * @param windX        horizontal wind bias [-0.2..0.2]
     * @param windZ        horizontal wind bias [-0.2..0.2]
     * @param decayFactor  multiplicative retention per step (e.g. 0.985)
     */
    public void step(float gravityBias, float spreadRate, float windX, float windZ, float decayFactor) {
        java.util.Arrays.fill(next, 0.0f);

        int[] latDirs = {DIR_POS_X, DIR_NEG_X, DIR_POS_Z, DIR_NEG_Z};
        int[] dxs = {1, -1, 0, 0};
        int[] dzs = {0, 0, 1, -1};

        for (int cy = 0; cy < sy; cy++) {
            for (int cx = 0; cx < sx; cx++) {
                for (int cz = 0; cz < sz; cz++) {
                    int i = idx(cx, cy, cz);
                    float c = conc[i];
                    if (c < 1e-4f) {
                        continue;
                    }

                    byte mask = openMask[i];
                    float remaining = c;

                    // 1. Negative buoyancy: dense gas pours downward into craters, trenches, and basements!
                    if (gravityBias > 0.0f && (mask & (1 << DIR_NEG_Y)) != 0) {
                        int down = idx(cx, cy - 1, cz);
                        float flow = c * gravityBias;
                        next[down] += flow;
                        remaining -= flow;
                    }

                    // 2. Lateral spread + wind drift across open boundaries only
                    float latPool = remaining * spreadRate;
                    int openLat = 0;
                    float[] weights = new float[4];
                    int[] nIdx = new int[4];
                    float weightSum = 0.0f;

                    for (int k = 0; k < 4; k++) {
                        if ((mask & (1 << latDirs[k])) != 0) {
                            int ni = idx(cx + dxs[k], cy, cz + dzs[k]);
                            float w = Math.max(0.1f, 1.0f + Math.max(-0.5f, dxs[k] * windX + dzs[k] * windZ));
                            weights[openLat] = w;
                            nIdx[openLat] = ni;
                            weightSum += w;
                            openLat++;
                        }
                    }
                    if (openLat > 0 && weightSum > 0.0f) {
                        for (int k = 0; k < openLat; k++) {
                            next[nIdx[k]] += latPool * (weights[k] / weightSum);
                        }
                        remaining -= latPool;
                    }

                    // 3. Slight upward turbulent lift only for light/neutral plumes
                    float upRate = Math.max(0.0f, 0.06f - gravityBias * 0.14f);
                    if (upRate > 0.0f && (mask & (1 << DIR_POS_Y)) != 0) {
                        int up = idx(cx, cy + 1, cz);
                        float flow = remaining * upRate;
                        next[up] += flow;
                        remaining -= flow;
                    } else if (upRate > 0.0f && cy == sy - 1 && openAbove[cx * sz + cz]) {
                        remaining -= remaining * upRate;
                    }

                    next[i] += remaining;
                }
            }
        }

        for (int i = 0; i < next.length; i++) {
            next[i] *= decayFactor;
        }
        float[] swap = conc;
        conc = next;
        next = swap;
    }

    /** Samples gas concentration [0..1+] at world coordinates. */
    public float sample(double x, double y, double z) {
        int cx = Math.floorDiv((int) Math.floor(x), cellSize) - minCX;
        int cy = Math.floorDiv((int) Math.floor(y), cellSize) - minCY;
        int cz = Math.floorDiv((int) Math.floor(z), cellSize) - minCZ;
        if (!inBounds(cx, cy, cz)) {
            return 0.0f;
        }
        return conc[idx(cx, cy, cz)];
    }

    /** Lists active visible/hazardous gas cells above {@code threshold}. */
    public List<ActiveCell> activeCells(float threshold) {
        List<ActiveCell> out = new ArrayList<>();
        for (int cy = 0; cy < sy; cy++) {
            int by = (minCY + cy) * cellSize + cellSize / 2;
            for (int cx = 0; cx < sx; cx++) {
                int bx = (minCX + cx) * cellSize + cellSize / 2;
                for (int cz = 0; cz < sz; cz++) {
                    float c = conc[idx(cx, cy, cz)];
                    if (c >= threshold) {
                        int bz = (minCZ + cz) * cellSize + cellSize / 2;
                        out.add(new ActiveCell(new BlockCoord(bx, by, bz), c));
                    }
                }
            }
        }
        return out;
    }

    private static boolean isBoundaryOpen(
            VoxelWorldView world, int cellSize,
            int cx, int cy, int cz,
            int dx, int dy, int dz) {
        int bx0 = cx * cellSize;
        int by0 = cy * cellSize;
        int bz0 = cz * cellSize;
        int half = cellSize / 2;
        int startStep = half;
        int endStep = half + cellSize;

        for (int u = 0; u < cellSize; u++) {
            for (int v = 0; v < cellSize; v++) {
                boolean fiberClear = true;
                for (int s = startStep; s <= endStep; s++) {
                    int x, y, z;
                    if (dx != 0) {
                        x = dx > 0 ? bx0 + s : bx0 + (cellSize - 1 - s);
                        y = by0 + u;
                        z = bz0 + v;
                    } else if (dy != 0) {
                        x = bx0 + u;
                        y = dy > 0 ? by0 + s : by0 + (cellSize - 1 - s);
                        z = bz0 + v;
                    } else {
                        x = bx0 + u;
                        y = by0 + v;
                        z = dz > 0 ? bz0 + s : bz0 + (cellSize - 1 - s);
                    }
                    if (y >= world.minY() && y <= world.maxY() && world.isLoaded(x, y, z)
                            && world.get(x, y, z).porosity() < 0.35f) {
                        fiberClear = false;
                        break;
                    }
                }
                if (fiberClear) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean inBounds(int cx, int cy, int cz) {
        return cx >= 0 && cx < sx && cy >= 0 && cy < sy && cz >= 0 && cz < sz;
    }

    private int idx(int cx, int cy, int cz) {
        return (cy * sx + cx) * sz + cz;
    }
}
