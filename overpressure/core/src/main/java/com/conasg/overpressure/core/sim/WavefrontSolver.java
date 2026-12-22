package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Coarse 3D Dijkstra/wavefront overpressure diffraction solver.
 *
 * <p>Solves two problems simultaneously that straight-line raycasts fail at:
 * <ol>
 *   <li><b>Blast diffraction:</b> Low-to-moderate pressure waves curve naturally over crater rims,
 *       fences, and street corners, making glass/pottery shattering reliable without false misses.</li>
 *   <li><b>Airtight cover &amp; safe hiding spots:</b> Evaluates center-to-center 1D parallel fibers
 *       across each cell boundary so even a 1-block-thick sealed concrete bunker wall blocks
 *       overpressure completely at coarse cell sizes (2–4 blocks), while open air skimming above
 *       flat ground propagates with zero artificial drag.</li>
 * </ol>
 *
 * <p>Travel distance is measured straight from the blast (or from the last corner the wave turned), not
 * summed over grid steps, so damage in the open is round rather than diamond-shaped.
 */
public final class WavefrontSolver {

    /** A fragile block scheduled to shatter/strip when the shockwave arrives. */
    public record FragileHit(BlockCoord pos, int delayTicks, float pressureKPa) {}

    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};

    /** Step transmission that counts as open air. */
    private static final float CLEAR = 0.99f;
    /** Pressure left after wrapping round a corner, so a wall shelters what is right behind it. */
    private static final float BEND_TRANSMISSION = 0.70f;
    private static final float BEND_COST = 1.06f;

    private final BlastSpec spec;
    private final int cellSize;
    private final int originBlockX, originBlockY, originBlockZ;
    private final int minCellX, minCellY, minCellZ;
    private final int sizeX, sizeY, sizeZ;
    /** Effective acoustic path length (blocks) from blast origin to each cell; INF if sealed/unreachable. */
    private final float[] effPathBlocks;
    /** Attenuation factor [0..1] accumulated through porous walls and diffraction bends. */
    private final float[] transmission;

    private WavefrontSolver(
            BlastSpec spec,
            int cellSize,
            int originBlockX, int originBlockY, int originBlockZ,
            int minCellX, int minCellY, int minCellZ,
            int sizeX, int sizeY, int sizeZ,
            float[] effPathBlocks,
            float[] transmission) {
        this.spec = spec;
        this.cellSize = cellSize;
        this.originBlockX = originBlockX;
        this.originBlockY = originBlockY;
        this.originBlockZ = originBlockZ;
        this.minCellX = minCellX;
        this.minCellY = minCellY;
        this.minCellZ = minCellZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.effPathBlocks = effPathBlocks;
        this.transmission = transmission;
    }

    /**
     * Solves the 3D overpressure wavefront field out to the fragile-breakage radius (capped by spec).
     */
    public static WavefrontSolver solve(VoxelWorldView world, BlastSpec spec) {
        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        double maxR = Math.min(spec.maxEffectRadiusBlocks(), Math.max(12.0, radii.fragileGlassRadius() * 1.15));
        int cellSize = chooseCellSize(maxR);

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());

        int cellRadius = (int) Math.ceil(maxR / cellSize) + 1;
        int minCX = floorDiv(ox, cellSize) - cellRadius;
        int maxCX = floorDiv(ox, cellSize) + cellRadius;
        int minCZ = floorDiv(oz, cellSize) - cellRadius;
        int maxCZ = floorDiv(oz, cellSize) + cellRadius;

        int worldMinCY = floorDiv(Math.max(world.minY(), oy - (int) Math.ceil(maxR)), cellSize);
        int worldMaxCY = floorDiv(Math.min(world.maxY(), oy + (int) Math.ceil(maxR)), cellSize);

        int sx = maxCX - minCX + 1;
        int sy = Math.max(1, worldMaxCY - worldMinCY + 1);
        int sz = maxCZ - minCZ + 1;
        int totalCells = sx * sy * sz;

        float[] effPath = new float[totalCells];
        float[] trans = new float[totalCells];
        Arrays.fill(effPath, Float.POSITIVE_INFINITY);

        int startCX = floorDiv(ox, cellSize) - minCX;
        int startCY = Math.max(0, Math.min(sy - 1, floorDiv(oy, cellSize) - worldMinCY));
        int startCZ = floorDiv(oz, cellSize) - minCZ;
        int startIdx = flatIndex(startCX, startCY, startCZ, sx, sz);

        effPath[startIdx] = 0.0f;
        trans[startIdx] = 1.0f;

        Links links = new Links(world, cellSize, minCX, worldMinCY, minCZ, sx, sy, sz);
        // Where the straight run towards each cell began: the blast itself, or the last corner or gap
        int[] runStart = new int[totalCells];
        runStart[startIdx] = startIdx;

        IntFloatMinHeap pq = new IntFloatMinHeap(Math.min(Math.max(256, totalCells / 8), 65_536));
        pq.push(startIdx, 0.0f);

        float maxEffectiveCost = (float) (maxR * 1.45);

        while (!pq.isEmpty()) {
            int idx = pq.popIdx();
            float curCost = pq.lastPoppedCost();
            if (curCost > effPath[idx] + 1e-4f) {
                continue;
            }
            if (curCost > maxEffectiveCost) {
                break;
            }
            if (!links.clearLine(runStart[idx], idx)) {
                // No straight view after all, so the wave bent round the best neighbour it already reached
                int corner = -1;
                float best = Float.POSITIVE_INFINITY;
                for (int d = 0; d < 6; d++) {
                    int nb = links.neighbour(idx, d);
                    if (nb < 0 || effPath[nb] >= curCost || effPath[nb] >= best || links.transmission(nb, d ^ 1) < CLEAR) {
                        continue;
                    }
                    corner = nb;
                    best = effPath[nb];
                }
                if (corner < 0) {
                    effPath[idx] = Float.POSITIVE_INFINITY;
                    trans[idx] = 0.0f;
                    continue;
                }
                runStart[idx] = corner;
                trans[idx] = trans[corner] * BEND_TRANSMISSION;
                effPath[idx] = best + cellSize * BEND_COST;
                pq.push(idx, effPath[idx]);
                continue;
            }

            float curTrans = trans[idx];
            for (int d = 0; d < 6; d++) {
                int nIdx = links.neighbour(idx, d);
                if (nIdx < 0) {
                    continue;
                }
                float stepPerm = links.transmission(idx, d);
                if (stepPerm <= 0.005f) {
                    continue;
                }
                float nextTrans = curTrans * stepPerm;
                if (nextTrans < 0.015f) {
                    continue;
                }
                // A doorway, slit or porous wall re-radiates from its far side
                boolean clear = stepPerm >= CLEAR;
                float nextCost = clear
                        ? effPath[runStart[idx]] + links.distance(runStart[idx], nIdx)
                        : curCost + cellSize / Math.max(0.20f, stepPerm);
                if (nextCost < effPath[nIdx]) {
                    effPath[nIdx] = nextCost;
                    trans[nIdx] = nextTrans;
                    runStart[nIdx] = clear ? runStart[idx] : nIdx;
                    pq.push(nIdx, nextCost);
                }
            }
        }

        return new WavefrontSolver(spec, cellSize, ox, oy, oz, minCX, worldMinCY, minCZ, sx, sy, sz, effPath, trans);
    }

    /** Grid geometry plus a cache of how much pressure passes between neighbouring cells. */
    private static final class Links {
        private final VoxelWorldView world;
        private final int cellSize;
        private final int minCX, minCY, minCZ;
        private final int sx, sy, sz;
        /** Transmission through each cell's +X, +Y and +Z faces; NaN until measured. */
        private final float[] faces;

        Links(VoxelWorldView world, int cellSize, int minCX, int minCY, int minCZ, int sx, int sy, int sz) {
            this.world = world;
            this.cellSize = cellSize;
            this.minCX = minCX;
            this.minCY = minCY;
            this.minCZ = minCZ;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            this.faces = new float[sx * sy * sz * 3];
            Arrays.fill(faces, Float.NaN);
        }

        int neighbour(int idx, int d) {
            int x = (idx / sz) % sx + DX[d];
            int y = idx / sz / sx + DY[d];
            int z = idx % sz + DZ[d];
            return x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz ? -1 : flatIndex(x, y, z, sx, sz);
        }

        float transmission(int idx, int d) {
            int axis = d >> 1;
            int owner = (d & 1) == 0 ? idx : neighbour(idx, d);
            float t = faces[owner * 3 + axis];
            if (Float.isNaN(t)) {
                int up = axis << 1;
                t = boundaryTransmission(world, cellSize,
                        minCX + (owner / sz) % sx, minCY + owner / sz / sx, minCZ + owner % sz,
                        DX[up], DY[up], DZ[up]);
                faces[owner * 3 + axis] = t;
            }
            return t;
        }

        float distance(int a, int b) {
            int dx = (a / sz) % sx - (b / sz) % sx;
            int dy = a / sz / sx - b / sz / sx;
            int dz = a % sz - b % sz;
            return cellSize * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Whether only open air lies between two cell centres. */
        boolean clearLine(int from, int to) {
            int dx = (to / sz) % sx - (from / sz) % sx;
            int dy = to / sz / sx - from / sz / sx;
            int dz = to % sz - from % sz;
            int nx = Math.abs(dx);
            int ny = Math.abs(dy);
            int nz = Math.abs(dz);
            int cur = from;
            int ix = 0;
            int iy = 0;
            int iz = 0;
            while (ix < nx || iy < ny || iz < nz) {
                double tx = ix < nx ? (ix + 0.5) / nx : 2.0;
                double ty = iy < ny ? (iy + 0.5) / ny : 2.0;
                double tz = iz < nz ? (iz + 0.5) / nz : 2.0;
                int d;
                if (ty <= tx && ty <= tz) {
                    d = dy > 0 ? 2 : 3;
                    iy++;
                } else if (tx <= tz) {
                    d = dx > 0 ? 0 : 1;
                    ix++;
                } else {
                    d = dz > 0 ? 4 : 5;
                    iz++;
                }
                if (transmission(cur, d) < CLEAR) {
                    return false;
                }
                cur = neighbour(cur, d);
            }
            return true;
        }
    }

    /**
     * Evaluates blast-wave transmission from cell {@code (cx, cy, cz)} to its neighbor along {@code (dx, dy, dz)}
     * by tracing {@code cellSize * cellSize} parallel 1-voxel fibers between the two cell centers.
     */
    private static float boundaryTransmission(
            VoxelWorldView world, int cellSize,
            int cx, int cy, int cz,
            int dx, int dy, int dz) {

        int bx0 = cx * cellSize;
        int by0 = cy * cellSize;
        int bz0 = cz * cellSize;
        int half = cellSize / 2;

        if (cellSize == 1) {
            return Math.min(
                    samplePorosity(world, bx0, by0, bz0),
                    samplePorosity(world, bx0 + dx, by0 + dy, bz0 + dz)
            );
        }

        float totalFiberTrans = 0.0f;
        int fiberCount = cellSize * cellSize;

        // Along the step axis, march from cell A's center index to cell B's center index (length = cellSize + 1 voxels)
        int startStep = half;
        int endStep = half + cellSize;

        for (int u = 0; u < cellSize; u++) {
            for (int v = 0; v < cellSize; v++) {
                float fiberMin = 1.0f;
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
                    float p = samplePorosity(world, x, y, z);
                    if (p < fiberMin) {
                        fiberMin = p;
                        if (fiberMin <= 0.001f) {
                            break;
                        }
                    }
                }
                totalFiberTrans += fiberMin;
            }
        }

        float openFraction = totalFiberTrans / fiberCount;
        // If at least 45% of cross-section fibers are clear open air (e.g., ground occupies bottom 1 layer of a 3x3 cell),
        // the air corridor propagates freely at 1.0. Smaller apertures (doorways/slits) transmit proportionally;
        // 0 open fibers (sealed 1-block concrete wall or roof) returns 0.0!
        if (openFraction >= 0.45f) {
            return 1.0f;
        }
        return openFraction / 0.45f;
    }

    /** Samples the diffracted peak overpressure (kPa) at a world position (e.g., entity eye/body center). */
    public double sampleOverpressureKPa(double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        return sampleCellOverpressure(bx, by, bz, false);
    }

    /**
     * Samples peak overpressure (kPa) hitting a block's exposed exterior face (checks the block's cell
     * plus its 6 adjacent porous/air block positions so recessed window panes inside walls shatter reliably
     * without leaking pressure through solid concrete/obsidian bunker walls).
     */
    public double sampleSurfaceOverpressureKPa(VoxelWorldView world, int bx, int by, int bz) {
        boolean hasExposedFace = false;
        double best = 0.0;
        for (int d = 0; d < 6; d++) {
            int ax = bx + DX[d];
            int ay = by + DY[d];
            int az = bz + DZ[d];
            if (samplePorosity(world, ax, ay, az) > 0.10f) {
                hasExposedFace = true;
                double adj = evalCellAtBlock(ax, ay, az);
                if (adj > best) {
                    best = adj;
                }
            }
        }
        if (!hasExposedFace) {
            return 0.0;
        }
        return Math.max(best, evalCellAtBlock(bx, by, bz));
    }

    /** Legacy 3-arg surface overpressure sampler (samples block cell plus all 6 neighbors). */
    public double sampleSurfaceOverpressureKPa(int bx, int by, int bz) {
        return sampleCellOverpressure(bx, by, bz, true);
    }

    /** Samples the attenuated positive-phase impulse (kPa * ms) at a world position. */
    public double sampleImpulseKPaMs(double x, double y, double z) {
        double dist = spec.origin().distanceTo(new Vec3(x, y, z));
        double openP = BlastPhysics.peakOverpressureKPa(spec, dist);
        if (openP <= 1e-6) {
            return 0.0;
        }
        double localP = sampleOverpressureKPa(x, y, z);
        double ratio = Math.min(1.0, localP / openP);
        return BlastPhysics.specificImpulseKPaMs(spec, dist) * ratio;
    }

    /**
     * Sweeps fragile blocks (glass panes, glass blocks, pottery, lanterns, leaves, etc.) using
     * {@link VoxelWorldView#sectionMaybeHasFragile(int, int, int)} to skip non-fragile chunk sections in O(1).
     */
    public List<FragileHit> findFragileBlocks(VoxelWorldView world) {
        return findFragileBlocks(world, Set.of());
    }

    /**
     * Sweeps fragile blocks while skipping {@code excludedBlocks} (such as whole trees managed
     * coherently by {@link TreeBlastPlanner}) and adding distance-increasing organic edge noise
     * on large blasts so outer destruction feathers naturally instead of forming a perfect circle.
     */
    public List<FragileHit> findFragileBlocks(VoxelWorldView world, Set<BlockCoord> excludedBlocks) {
        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        double maxR = Math.min(spec.maxEffectRadiusBlocks(), radii.fragileGlassRadius() * 1.15);
        if (maxR < 1.0) {
            return List.of();
        }
        int rInt = (int) Math.ceil(maxR);
        int minX = originBlockX - rInt;
        int maxX = originBlockX + rInt;
        int minY = Math.max(world.minY(), originBlockY - rInt);
        int maxY = Math.min(world.maxY(), originBlockY + rInt);
        int minZ = originBlockZ - rInt;
        int maxZ = originBlockZ + rInt;

        int minChunkX = minX >> 4, maxChunkX = maxX >> 4;
        int minSecY = minY >> 4, maxSecY = maxY >> 4;
        int minChunkZ = minZ >> 4, maxChunkZ = maxZ >> 4;

        List<FragileHit> hits = new ArrayList<>();
        double maxRSq = maxR * maxR;
        boolean applyOuterNoise = maxR >= 18.0;
        long noiseSeed = spec.seed() ^ 0xF1A6_E17EL;
        double innerGrassR = Math.max(4.0, Math.max(radii.craterRadiusSoil() * 1.15, radii.fireballRadius() * 1.35));
        double outerGrassR = Math.min(maxR * 0.62, Math.max(innerGrassR * 2.8, radii.fragileGlassRadius() * 0.52));

        boolean hasExclusions = excludedBlocks != null && !excludedBlocks.isEmpty();

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                for (int sy = minSecY; sy <= maxSecY; sy++) {
                    if (!world.sectionMaybeHasFragile(cx, sy, cz)) {
                        continue; // O(1) palette skip for ~98% of chunk sections!
                    }
                    int x0 = Math.max(minX, cx << 4);
                    int x1 = Math.min(maxX, (cx << 4) + 15);
                    int y0 = Math.max(minY, sy << 4);
                    int y1 = Math.min(maxY, (sy << 4) + 15);
                    int z0 = Math.max(minZ, cz << 4);
                    int z1 = Math.min(maxZ, (cz << 4) + 15);

                    for (int y = y0; y <= y1; y++) {
                        for (int z = z0; z <= z1; z++) {
                            for (int x = x0; x <= x1; x++) {
                                double dx = (x + 0.5) - spec.origin().x();
                                double dy = (y + 0.5) - spec.origin().y();
                                double dz = (z + 0.5) - spec.origin().z();
                                double dSq = dx * dx + dy * dy + dz * dz;
                                if (dSq > maxRSq) {
                                    continue;
                                }
                                VoxelMaterial mat = world.get(x, y, z);
                                if (!mat.isFragile()) {
                                    continue;
                                }
                                BlockCoord coord = null;
                                if (hasExclusions) {
                                    coord = new BlockCoord(x, y, z);
                                    if (excludedBlocks.contains(coord)) {
                                        continue;
                                    }
                                }
                                double pressure = sampleSurfaceOverpressureKPa(world, x, y, z);
                                double threshold = mat.fragileThresholdKPa();
                                double dist = Math.sqrt(dSq);
                                // Keep immediate ground-zero (<= 20 blocks) deterministic even in tiny test arenas;
                                // taper outer unloaded-chunk edges smoothly beyond 20 blocks.
                                double chunkFeather = dist <= 20.0 ? 1.0 : world.loadedBoundaryFeather(x, z);
                                if (chunkFeather <= 0.01) {
                                    continue;
                                }

                                // Progressive noise gradient for ground vegetation (short grass, tall grass, flowers)
                                // on medium-to-nuclear blasts so grass thins gradually with distance instead of
                                // creating a vast bald circle out to the glass-breakage radius.
                                if (applyOuterNoise && "tall_grass".equals(mat.id())) {
                                    if (pressure < threshold || dist > outerGrassR * 1.28) {
                                        continue;
                                    }
                                    double invH = 1.0 / Math.max(1.0, Math.hypot(dx, dz));
                                    double lobe = CraterRaytracer.spatialNoise(
                                            dx * invH * 2.2, 0.5, dz * invH * 2.2, noiseSeed);
                                    double patchCoarse = CraterRaytracer.spatialNoise(
                                            x * 0.08, y * 0.10, z * 0.08, noiseSeed ^ 0x55AA55L);
                                    double patchFine = CraterRaytracer.spatialNoise(
                                            x * 0.21, y * 0.15, z * 0.21, noiseSeed ^ 0x33CC33L);
                                    double patch = 0.65 * patchCoarse + 0.35 * patchFine;
                                    double localEdge = outerGrassR * (0.72 + 0.52 * lobe + 0.18 * (patchCoarse - 0.5));
                                    if (dist > localEdge) {
                                        continue;
                                    }
                                    double killProb;
                                    if (dist <= innerGrassR) {
                                        killProb = 0.88 + 0.12 * patch;
                                    } else {
                                        double frac = (dist - innerGrassR) / Math.max(1.0, localEdge - innerGrassR);
                                        killProb = Math.pow(Math.max(0.0, 1.0 - frac), 1.85) * (0.18 + 1.22 * patch);
                                    }
                                    if (CraterRaytracer.hash3(x, y, z, noiseSeed ^ 0x67A55L) > killProb * chunkFeather) {
                                        continue;
                                    }
                                    int delay = BlastPhysics.shockwaveArrivalTicks(spec, dist);
                                    hits.add(new FragileHit(coord != null ? coord : new BlockCoord(x, y, z), delay, (float) pressure));
                                    continue;
                                }

                                if (applyOuterNoise && pressure > 0.0) {
                                    double distFrac = Math.min(1.0, dist / maxR);
                                    double invH = 1.0 / Math.max(1.0, Math.hypot(dx, dz));
                                    double lobe = CraterRaytracer.spatialNoise(
                                            dx * invH * 2.1, 0.5, dz * invH * 2.1, noiseSeed) - 0.5;
                                    double patch = CraterRaytracer.spatialNoise(
                                            x * 0.08, y * 0.12, z * 0.08, noiseSeed ^ 0x55AA55L) - 0.5;
                                    // Stronger noise further out: near ground zero damage is solid, outer fringes are ragged
                                    double mod = 1.0 + distFrac * (lobe * 0.55 + patch * 0.45);
                                    threshold *= Math.max(0.55, Math.min(1.65, mod));
                                    if ("snow".equals(mat.id())) {
                                        // Snow scours away in patches, so its edge breaks up instead of ending in a clean line
                                        threshold *= 0.70 + 0.95 * CraterRaytracer.hash3(x, y, z, noiseSeed ^ 0x5709L)
                                                * (0.55 + patch + 0.5);
                                    }
                                }
                                if (pressure >= threshold
                                        && (chunkFeather >= 0.999 || CraterRaytracer.hash3(x, y, z, noiseSeed ^ 0xC4A1L) <= chunkFeather)) {
                                    int delay = BlastPhysics.shockwaveArrivalTicks(spec, dist);
                                    hits.add(new FragileHit(coord != null ? coord : new BlockCoord(x, y, z), delay, (float) pressure));
                                }
                            }
                        }
                    }
                }
            }
        }
        hits.sort(Comparator.comparingInt(FragileHit::delayTicks));
        return hits;
    }

    public int cellSize() {
        return cellSize;
    }

    private double sampleCellOverpressure(int bx, int by, int bz, boolean includeAdjacentForSurface) {
        double best = evalCellAtBlock(bx, by, bz);
        if (includeAdjacentForSurface) {
            for (int d = 0; d < 6; d++) {
                double adj = evalCellAtBlock(bx + DX[d], by + DY[d], bz + DZ[d]);
                if (adj > best) {
                    best = adj;
                }
            }
        }
        return best;
    }

    private double evalCellAtBlock(int bx, int by, int bz) {
        int cx = floorDiv(bx, cellSize) - minCellX;
        int cy = floorDiv(by, cellSize) - minCellY;
        int cz = floorDiv(bz, cellSize) - minCellZ;
        if (cx < 0 || cx >= sizeX || cy < 0 || cy >= sizeY || cz < 0 || cz >= sizeZ) {
            return 0.0;
        }
        int idx = flatIndex(cx, cy, cz, sizeX, sizeZ);
        float path = effPathBlocks[idx];
        if (!Float.isFinite(path)) {
            return 0.0;
        }
        double dx = (bx + 0.5) - spec.origin().x();
        double dy = (by + 0.5) - spec.origin().y();
        double dz = (bz + 0.5) - spec.origin().z();
        double directDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double effectiveDist = Math.max(directDist, Math.max(0.5, path - cellSize * 0.5));
        double baseP = BlastPhysics.peakOverpressureKPa(spec, effectiveDist);
        return baseP * transmission[idx];
    }

    private static float samplePorosity(VoxelWorldView world, int x, int y, int z) {
        if (y < world.minY() || y > world.maxY() || !world.isLoaded(x, y, z)) {
            return 1.0f;
        }
        return world.get(x, y, z).porosity();
    }

    private static int chooseCellSize(double maxR) {
        if (maxR <= 24.0) return 1;
        if (maxR <= 80.0) return 2;
        if (maxR <= 160.0) return 3;
        return 4;
    }

    private static int flatIndex(int x, int y, int z, int sx, int sz) {
        return (y * sx + x) * sz + z;
    }

    private static int floorDiv(int a, int b) {
        return Math.floorDiv(a, b);
    }

    /** Zero-allocation primitive binary min-heap keyed by float cost. */
    private static final class IntFloatMinHeap {
        private int[] idxs;
        private float[] costs;
        private int size;
        private float lastPoppedCost;

        IntFloatMinHeap(int initialCapacity) {
            int cap = Math.max(16, initialCapacity);
            this.idxs = new int[cap];
            this.costs = new float[cap];
        }

        boolean isEmpty() {
            return size == 0;
        }

        float lastPoppedCost() {
            return lastPoppedCost;
        }

        void push(int idx, float cost) {
            if (size == idxs.length) {
                int newCap = idxs.length << 1;
                idxs = Arrays.copyOf(idxs, newCap);
                costs = Arrays.copyOf(costs, newCap);
            }
            int pos = size++;
            while (pos > 0) {
                int parent = (pos - 1) >>> 1;
                if (costs[parent] <= cost) {
                    break;
                }
                idxs[pos] = idxs[parent];
                costs[pos] = costs[parent];
                pos = parent;
            }
            idxs[pos] = idx;
            costs[pos] = cost;
        }

        int popIdx() {
            int rootIdx = idxs[0];
            lastPoppedCost = costs[0];
            int last = --size;
            if (last > 0) {
                int moveIdx = idxs[last];
                float moveCost = costs[last];
                int pos = 0;
                int half = last >>> 1;
                while (pos < half) {
                    int child = (pos << 1) + 1;
                    int right = child + 1;
                    if (right < last && costs[right] < costs[child]) {
                        child = right;
                    }
                    if (moveCost <= costs[child]) {
                        break;
                    }
                    idxs[pos] = idxs[child];
                    costs[pos] = costs[child];
                    pos = child;
                }
                idxs[pos] = moveIdx;
                costs[pos] = moveCost;
            }
            return rootIdx;
        }
    }
}
