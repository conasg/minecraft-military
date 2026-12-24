package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What a shockwave does to buildings. Walls are thin and stand in the open, so pressure pushes them over far
 * outside the crater. Working outwards, each block is hit by whatever got through the blocks in front of it:
 * nearly everything if they gave way, very little if they held. What is left with nothing holding it up then falls.
 */
public final class StructuralCollapse {

    /** The furthest a building can be brought down, however big the bomb. */
    private static final double FURTHEST = 128.0;
    /** The weakest wall there is; below this pressure nothing falls. */
    private static final double WEAKEST_KPA = 14.0;
    /** How far to look for something holding up what is left. */
    private static final int MARGIN = 6;
    /** A wall or roof no thicker than this is part of a building even if made of natural stone. */
    private static final int THIN = 2;
    private static final double THROUGH_BROKEN = 0.86;
    private static final double THROUGH_STANDING = 0.06;
    private static final double SEE_THROUGH = 0.80;
    /** Ticks before something left hanging comes down. */
    private static final int HANG = 3;

    private static final byte FALLEN = 1;
    private static final byte CHECKED = 2;

    private final VoxelWorldView world;
    private final BlastSpec spec;
    private final Set<BlockCoord> excluded;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final byte[] marks;

    private StructuralCollapse(VoxelWorldView world, BlastSpec spec, Set<BlockCoord> excluded, double reach) {
        this.world = world;
        this.spec = spec;
        this.excluded = excluded;
        int r = (int) Math.ceil(reach) + MARGIN;
        this.minX = (int) Math.floor(spec.origin().x()) - r;
        this.minY = Math.max(world.minY(), (int) Math.floor(spec.origin().y()) - r);
        this.minZ = (int) Math.floor(spec.origin().z()) - r;
        this.sizeX = 2 * r + 1;
        this.sizeY = Math.max(1, Math.min(world.maxY(), (int) Math.floor(spec.origin().y()) + r) - minY + 1);
        this.sizeZ = 2 * r + 1;
        this.marks = new byte[sizeX * sizeY * sizeZ];
    }

    public static List<WavefrontSolver.FragileHit> plan(VoxelWorldView world, BlastSpec spec, Set<BlockCoord> excluded) {
        return plan(world, spec, excluded, List.of());
    }

    /**
     * @param excluded blocks something else decides about, such as trees
     * @param crater   blocks the crater takes, which hold nothing up any more
     */
    public static List<WavefrontSolver.FragileHit> plan(VoxelWorldView world, BlastSpec spec, Set<BlockCoord> excluded,
                                                        List<CraterRaytracer.DestroyedBlock> crater) {
        if (!spec.destroysTerrain()) {
            return List.of();
        }
        double reach = Math.min(Math.min(FURTHEST, spec.maxEffectRadiusBlocks()),
                BlastPhysics.radiusForOverpressureKPa(spec, WEAKEST_KPA));
        return reach < 0.6 ? List.of() : new StructuralCollapse(world, spec, excluded, reach).solve(reach, crater);
    }

    /** Both lists as one, in the order the shockwave gets there. */
    public static List<WavefrontSolver.FragileHit> merge(
            List<WavefrontSolver.FragileHit> shattered, List<WavefrontSolver.FragileHit> collapsed) {
        if (collapsed.isEmpty()) {
            return shattered;
        }
        Set<BlockCoord> known = new HashSet<>(shattered.size() * 2);
        shattered.forEach(hit -> known.add(hit.pos()));
        List<WavefrontSolver.FragileHit> all = new ArrayList<>(shattered);
        collapsed.stream().filter(hit -> !known.contains(hit.pos())).forEach(all::add);
        all.sort(Comparator.comparingInt(WavefrontSolver.FragileHit::delayTicks));
        return all;
    }

    private List<WavefrontSolver.FragileHit> solve(double reach, List<CraterRaytracer.DestroyedBlock> crater) {
        List<BlockCoord> gone = new ArrayList<>();
        for (CraterRaytracer.DestroyedBlock block : crater) {
            BlockCoord at = block.pos();
            if (contains(at.x(), at.y(), at.z())) {
                marks[index(at.x(), at.y(), at.z())] = FALLEN;
                gone.add(at);
            }
        }
        List<WavefrontSolver.FragileHit> hits = new ArrayList<>();
        long[] order = candidates(reach);
        for (long packed : order) {
            int index = (int) packed;
            int x = x(index);
            int y = y(index);
            int z = z(index);
            if (marks[index] == FALLEN) {
                continue;
            }
            double distance = distance(x, y, z);
            double load = BlastPhysics.peakOverpressureKPa(spec, Math.max(0.5, distance));
            double strength = strength(x, y, z);
            if (load < strength || isExcluded(x, y, z)) {
                continue;
            }
            load *= getsThrough(x, y, z, strength / load);
            if (load >= strength) {
                marks[index] = FALLEN;
                hits.add(new WavefrontSolver.FragileHit(new BlockCoord(x, y, z),
                        BlastPhysics.shockwaveArrivalTicks(spec, distance), (float) load));
            }
        }
        for (BlockCoord at : gone) {
            dropBeside(at, 0, 0.0f, hits);
        }
        for (WavefrontSolver.FragileHit hit : List.copyOf(hits)) {
            dropBeside(hit.pos(), hit.delayTicks(), hit.pressureKPa(), hits);
        }
        return hits;
    }

    /** Every block that could fall, nearest first: distance in the high bits, index in the low ones. */
    private long[] candidates(double reach) {
        long[] found = new long[1024];
        int count = 0;
        double reachSq = reach * reach;
        int maxX = minX + sizeX - 1;
        int maxY = minY + sizeY - 1;
        int maxZ = minZ + sizeZ - 1;
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                for (int cy = minY >> 4; cy <= maxY >> 4; cy++) {
                    if (!world.sectionMaybeBreaks(cx, cy, cz)) {
                        continue;
                    }
                    for (int y = Math.max(minY, cy << 4); y <= Math.min(maxY, (cy << 4) + 15); y++) {
                        for (int z = Math.max(minZ, cz << 4); z <= Math.min(maxZ, (cz << 4) + 15); z++) {
                            for (int x = Math.max(minX, cx << 4); x <= Math.min(maxX, (cx << 4) + 15); x++) {
                                double dx = x + 0.5 - spec.origin().x();
                                double dy = y + 0.5 - spec.origin().y();
                                double dz = z + 0.5 - spec.origin().z();
                                double distSq = dx * dx + dy * dy + dz * dz;
                                if (distSq > reachSq || !isBuilding(x, y, z)) {
                                    continue;
                                }
                                if (count == found.length) {
                                    found = Arrays.copyOf(found, count * 2);
                                }
                                found[count++] = ((long) (distSq * 256.0) << 32) | index(x, y, z);
                            }
                        }
                    }
                }
            }
        }
        long[] order = Arrays.copyOf(found, count);
        Arrays.sort(order);
        return order;
    }

    private boolean isBuilding(int x, int y, int z) {
        VoxelMaterial material = world.get(x, y, z);
        return material.collapseKPa() > 0.0f && (!material.natural() || isThin(x, y, z));
    }

    /** Whether open air lies close by on two opposite sides, as with a wall, a floor or a roof. */
    private boolean isThin(int x, int y, int z) {
        return (isOpenWithin(x, y, z, 1, 0, 0) && isOpenWithin(x, y, z, -1, 0, 0))
                || (isOpenWithin(x, y, z, 0, 0, 1) && isOpenWithin(x, y, z, 0, 0, -1))
                || (isOpenWithin(x, y, z, 0, 1, 0) && isOpenWithin(x, y, z, 0, -1, 0));
    }

    private boolean isOpenWithin(int x, int y, int z, int dx, int dy, int dz) {
        for (int i = 1; i <= THIN; i++) {
            VoxelMaterial material = world.get(x + dx * i, y + dy * i, z + dz * i);
            if (!material.solid() && !material.isFluid()) {
                return true;
            }
        }
        return false;
    }

    /** Some of every wall is weaker than the rest, so the edge of the damage is ragged. */
    private double strength(int x, int y, int z) {
        double patch = CraterRaytracer.spatialNoise(x * 0.31, y * 0.31, z * 0.31, spec.seed() ^ 0x57A11L);
        double brick = CraterRaytracer.hash3(x, y, z, spec.seed() ^ 0xB41C4L);
        return world.get(x, y, z).collapseKPa() * (0.62 + 0.60 * patch + 0.16 * brick);
    }

    /** The share of the pressure that passes everything between the blast and this block. */
    private double getsThrough(int x, int y, int z, double least) {
        double ox = spec.origin().x();
        double oy = spec.origin().y();
        double oz = spec.origin().z();
        double dx = x + 0.5 - ox;
        double dy = y + 0.5 - oy;
        double dz = z + 0.5 - oz;
        int bx = (int) Math.floor(ox);
        int by = (int) Math.floor(oy);
        int bz = (int) Math.floor(oz);
        int stepX = dx > 0 ? 1 : -1;
        int stepY = dy > 0 ? 1 : -1;
        int stepZ = dz > 0 ? 1 : -1;
        double perX = Math.abs(dx) < 1e-9 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double perY = Math.abs(dy) < 1e-9 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double perZ = Math.abs(dz) < 1e-9 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
        double nextX = Double.isInfinite(perX) ? perX : (stepX > 0 ? bx + 1 - ox : ox - bx) * perX;
        double nextY = Double.isInfinite(perY) ? perY : (stepY > 0 ? by + 1 - oy : oy - by) * perY;
        double nextZ = Double.isInfinite(perZ) ? perZ : (stepZ > 0 ? bz + 1 - oz : oz - bz) * perZ;
        double share = 1.0;
        int most = sizeX + sizeY + sizeZ;
        for (int i = 0; i < most && share >= least; i++) {
            if (nextX <= nextY && nextX <= nextZ) {
                bx += stepX;
                nextX += perX;
            } else if (nextY <= nextZ) {
                by += stepY;
                nextY += perY;
            } else {
                bz += stepZ;
                nextZ += perZ;
            }
            if (bx == x && by == y && bz == z) {
                return share;
            }
            VoxelMaterial material = world.get(bx, by, bz);
            if (material.solid() && material.porosity() < SEE_THROUGH) {
                share *= contains(bx, by, bz) && marks[index(bx, by, bz)] == FALLEN ? THROUGH_BROKEN
                        : material.porosity() <= 0.0f ? 0.0 : THROUGH_STANDING;
            }
        }
        return share;
    }

    /** Brings down whatever stood on, or hung from, a block that has gone. */
    private void dropBeside(BlockCoord gone, int goneTicks, float pressureKPa, List<WavefrontSolver.FragileHit> hits) {
        for (int d = 0; d < 6; d++) {
            int x = gone.x() + sideX(d);
            int y = gone.y() + sideY(d);
            int z = gone.z() + sideZ(d);
            if (!contains(x, y, z) || marks[index(x, y, z)] != 0 || !isBuilding(x, y, z)) {
                continue;
            }
            for (BlockCoord block : loosePiece(x, y, z)) {
                marks[index(block.x(), block.y(), block.z())] = FALLEN;
                hits.add(new WavefrontSolver.FragileHit(block, goneTicks + HANG, pressureKPa));
            }
        }
    }

    /** Everything joined to this block, or nothing if any of it still rests on the ground or on something solid. */
    private List<BlockCoord> loosePiece(int startX, int startY, int startZ) {
        List<BlockCoord> piece = new ArrayList<>();
        ArrayDeque<BlockCoord> queue = new ArrayDeque<>();
        queue.add(new BlockCoord(startX, startY, startZ));
        marks[index(startX, startY, startZ)] = CHECKED;
        boolean held = false;
        while (!queue.isEmpty()) {
            BlockCoord at = queue.remove();
            piece.add(at);
            held |= isExcluded(at.x(), at.y(), at.z());
            for (int d = 0; d < 6; d++) {
                int x = at.x() + sideX(d);
                int y = at.y() + sideY(d);
                int z = at.z() + sideZ(d);
                if (!contains(x, y, z)) {
                    held = true;
                    continue;
                }
                if (marks[index(x, y, z)] != 0 || !world.get(x, y, z).solid()) {
                    continue;
                }
                if (isBuilding(x, y, z)) {
                    marks[index(x, y, z)] = CHECKED;
                    queue.add(new BlockCoord(x, y, z));
                } else {
                    held = true;
                }
            }
        }
        return held ? List.of() : piece;
    }

    private boolean isExcluded(int x, int y, int z) {
        return !excluded.isEmpty() && excluded.contains(new BlockCoord(x, y, z));
    }

    private double distance(int x, int y, int z) {
        double dx = x + 0.5 - spec.origin().x();
        double dy = y + 0.5 - spec.origin().y();
        double dz = z + 0.5 - spec.origin().z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private boolean contains(int x, int y, int z) {
        return x >= minX && y >= minY && z >= minZ && x < minX + sizeX && y < minY + sizeY && z < minZ + sizeZ;
    }

    private int index(int x, int y, int z) {
        return ((y - minY) * sizeX + (x - minX)) * sizeZ + (z - minZ);
    }

    private int x(int index) {
        return index / sizeZ % sizeX + minX;
    }

    private int y(int index) {
        return index / sizeZ / sizeX + minY;
    }

    private int z(int index) {
        return index % sizeZ + minZ;
    }

    private static int sideX(int d) {
        return d == 0 ? 1 : d == 1 ? -1 : 0;
    }

    private static int sideY(int d) {
        return d == 2 ? 1 : d == 3 ? -1 : 0;
    }

    private static int sideZ(int d) {
        return d == 4 ? 1 : d == 5 ? -1 : 0;
    }
}
