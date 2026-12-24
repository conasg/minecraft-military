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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dense 3D Amanatides-Woo DDA raytracer for:
 * <ol>
 *   <li>Smooth, solid, material-aware bowl cratering with true fortified blast shadows and
 *       morphological sponge/overhang cleanup (zero Swiss-cheese spikes, zero radial starburst trenches).</li>
 *   <li>Prompt radiative thermal ignition (speed of light, strictly LOS-gated to exposed faces facing the blast).</li>
 *   <li>Direct optical LOS visibility probes for entities (shrapnel, flash blindness, thermal burns).</li>
 * </ol>
 */
public final class CraterRaytracer {

    private static final double GOLDEN_ANGLE = Math.PI * (3.0 - Math.sqrt(5.0));
    /** The most any warhead couples into blocks made to resist bombs, however well it digs in soil. */
    private static final double BUNKER_COUPLING = 1.75;
    /** Blast resistance from which a block counts as one of those. */
    private static final float BUNKER_RESISTANCE = 30.0f;
    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};
    private static final int[] HORIZ_DX = {1, -1, 0, 0};
    private static final int[] HORIZ_DZ = {0, 0, 1, -1};

    /** A voxel scheduled for destruction at a blast-front-synced tick delay. */
    public record DestroyedBlock(BlockCoord pos, int delayTicks, float distance) {}

    /** A flammable block face struck directly by prompt radiative heat (t = 0). */
    public record ThermalIgnition(BlockCoord igniteAirPos, BlockCoord surfaceBlock, double fluenceJPerCm2) {}

    /** Complete result of crater + prompt thermal raytracing. */
    public record TraceResult(
            List<DestroyedBlock> destroyedBlocks,
            Set<BlockCoord> scorchedRimBlocks,
            List<ThermalIgnition> promptThermalIgnitions,
            boolean breachedSurface,
            int raysCast) {}

    private CraterRaytracer() {}

    /**
     * Traces crater destruction and prompt LOS thermal ignitions against {@code world}.
     * Pure Java, thread-safe on immutable/snapshot {@link VoxelWorldView} instances.
     */
    public static TraceResult trace(VoxelWorldView world, BlastSpec spec) {
        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        double coupling = BlastPhysics.effectiveCraterCoupling(spec);

        CraterGrid grid = CraterGrid.empty();
        int raysCast = 0;

        boolean isSubsurface = spec.burstGeometry() instanceof com.conasg.overpressure.core.spec.BurstGeometry.Subsurface;
        boolean breachedSurface = !isSubsurface;

        if (spec.destroysTerrain() && coupling > 0.0 && radii.craterRadiusSoil() >= 0.25) {
            double bowlRadius = radii.craterRadiusSoil();
            double maxCarveRadius = Math.min(spec.maxEffectRadiusBlocks(), Math.max(1.2, bowlRadius * 1.25));
            double maxBowlDepth = isSubsurface
                    ? maxCarveRadius // True 3D sphere (equal X, Y, Z radii) for subterranean cavities!
                    : Math.max(1.0, radii.craterDepthSoil() * 1.24);

            int rayCount = computeDenseRayCount(maxCarveRadius);
            double baseEnergy = Math.max(0.28, bowlRadius * 1.28 * Math.pow(coupling, 0.18));

            // Energy grows with coupling both here and through the bowl's radius; bunkers must not feel all of that
            double bunkerCost = Math.pow(
                    Math.max(1.0, spec.profile().craterCoupling() / BUNKER_COUPLING), 0.18 + 1.0 / 3.0);

            // Contact-fuzed SURFACE bursts often detonate a block or two above the ground (proximity hit on
            // a diving airframe). The bowl envelope is measured from the burst point, so seat it on the
            // actual ground beneath; otherwise a hovering origin carves nothing at all.
            Vec3 burstOrigin = isSubsurface || !(spec.burstGeometry() instanceof com.conasg.overpressure.core.spec.BurstGeometry.Surface)
                    ? spec.origin()
                    : seatOnGround(world, spec.origin(), Math.max(3.0, maxCarveRadius));

            // Keep ray origin centered in the detonation voxel for subterranean charges (avoiding exact
            // integer-boundary DDA asymmetry where downward rays skip block y while upward rays pay full cost);
            // slightly lift surface charges so craters open widest at top.
            Vec3 effectiveCenter = isSubsurface
                    ? new Vec3(
                            centerIfOnGridSeam(spec.origin().x()),
                            centerIfOnGridSeam(spec.origin().y()),
                            centerIfOnGridSeam(spec.origin().z()))
                    : burstOrigin;
            Vec3 rayOrigin = isSubsurface
                    ? effectiveCenter
                    : burstOrigin.add(0.0, Math.min(2.5, bowlRadius * 0.14), 0.0);

            grid = CraterGrid.create(world, effectiveCenter, maxCarveRadius, maxBowlDepth, isSubsurface);

            for (int i = 0; i < rayCount; i++) {
                double dirY = 1.0 - ((i + 0.5) / rayCount) * 2.0;
                double dirR = Math.sqrt(Math.max(0.0, 1.0 - dirY * dirY));
                double theta = GOLDEN_ANGLE * i;
                traceCraterRay(
                        world, rayOrigin, effectiveCenter,
                        Math.cos(theta) * dirR, dirY, Math.sin(theta) * dirR,
                        baseEnergy, bunkerCost, maxCarveRadius, maxBowlDepth, isSubsurface, spec.seed(),
                        grid
                );
                raysCast++;
            }

            if (grid.destroyedCount() >= 16) {
                consolidateCraterBowl(world, effectiveCenter, maxCarveRadius, grid);
            }

            // For buried/subsurface detonations, check whether the excavated cavern actually broke through
            // to open sky above (real containment vs. surface blowout!).
            if (isSubsurface && grid.destroyedCount() > 0) {
                breachedSurface = checkSurfaceBreach(world, grid);
            }
        }

        // Crater excavation happens instantaneously at detonation (delayTicks = 0), ordered inside-out
        List<DestroyedBlock> destroyedList = grid.toSortedDestroyedList();
        Set<BlockCoord> scorchedRim = grid.toScorchedRimSet();

        List<ThermalIgnition> ignitions = breachedSurface
                ? tracePromptThermalIgnitions(world, spec, radii, grid)
                : List.of();
        return new TraceResult(destroyedList, scorchedRim, ignitions, breachedSurface, raysCast);
    }

    /**
     * Drops a surface-burst origin onto the first non-air, non-fluid voxel within {@code maxDrop}
     * blocks below it (seated 0.1 above that block's top face). Leaves the origin untouched when it is
     * already at/inside the ground, over water, or genuinely high in the air.
     */
    static Vec3 seatOnGround(VoxelWorldView world, Vec3 origin, double maxDrop) {
        int bx = (int) Math.floor(origin.x());
        int bz = (int) Math.floor(origin.z());
        int startY = (int) Math.floor(origin.y());
        int minY = Math.max(world.minY(), (int) Math.floor(origin.y() - maxDrop));
        for (int y = startY; y >= minY; y--) {
            if (!world.isLoaded(bx, y, bz)) {
                return origin;
            }
            VoxelMaterial m = world.get(bx, y, bz);
            if (m.isFluid()) {
                return origin;
            }
            if (!m.isAir()) {
                double seatedY = y + 1.1;
                return seatedY < origin.y() ? new Vec3(origin.x(), seatedY, origin.z()) : origin;
            }
        }
        return origin;
    }

    /**
     * Exact optical line-of-sight check between two points (stopping on the first opaque voxel).
     * Used for flash blindness, prompt thermal burns, and direct shrapnel blocking.
     */
    public static boolean hasOpticalLineOfSight(VoxelWorldView world, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double totalDist = delta.length();
        if (totalDist < 1e-6) {
            return true;
        }
        Vec3 dir = delta.scale(1.0 / totalDist);

        int x = (int) Math.floor(from.x());
        int y = (int) Math.floor(from.y());
        int z = (int) Math.floor(from.z());
        int endX = (int) Math.floor(to.x());
        int endY = (int) Math.floor(to.y());
        int endZ = (int) Math.floor(to.z());

        int stepX = dir.x() > 1e-9 ? 1 : (dir.x() < -1e-9 ? -1 : 0);
        int stepY = dir.y() > 1e-9 ? 1 : (dir.y() < -1e-9 ? -1 : 0);
        int stepZ = dir.z() > 1e-9 ? 1 : (dir.z() < -1e-9 ? -1 : 0);

        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.x());
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.y());
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.z());

        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? (x + 1.0 - from.x()) : (from.x() - x)) * tDeltaX);
        double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY : ((stepY > 0 ? (y + 1.0 - from.y()) : (from.y() - y)) * tDeltaY);
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? (z + 1.0 - from.z()) : (from.z() - z)) * tDeltaZ);

        double t = 0.0;
        int maxSteps = (int) Math.ceil(totalDist * 3.0) + 4;
        for (int step = 0; step < maxSteps && t < totalDist; step++) {
            if (x == endX && y == endY && z == endZ) {
                return true;
            }
            if (y < world.minY() || y > world.maxY() || !world.isLoaded(x, y, z)) {
                return true;
            }
            if (step > 0 && world.get(x, y, z).opaqueToOptical()) {
                return false;
            }
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    t = tMaxX;
                    tMaxX += tDeltaX;
                    x += stepX;
                } else {
                    t = tMaxZ;
                    tMaxZ += tDeltaZ;
                    z += stepZ;
                }
            } else {
                if (tMaxY < tMaxZ) {
                    t = tMaxY;
                    tMaxY += tDeltaY;
                    y += stepY;
                } else {
                    t = tMaxZ;
                    tMaxZ += tDeltaZ;
                    z += stepZ;
                }
            }
        }
        return true;
    }

    private static void traceCraterRay(
            VoxelWorldView world,
            Vec3 rayOrigin,
            Vec3 blastCenter,
            double dirX, double dirY, double dirZ,
            double startEnergy,
            double bunkerCost,
            double maxRadius,
            double maxDepth,
            boolean sphericalSubsurface,
            long seed,
            CraterGrid grid) {

        double energy = startEnergy;
        double t = 0.0;

        double px = rayOrigin.x();
        double py = rayOrigin.y();
        double pz = rayOrigin.z();

        int x = (int) Math.floor(px);
        int y = (int) Math.floor(py);
        int z = (int) Math.floor(pz);

        int stepX = dirX > 1e-9 ? 1 : (dirX < -1e-9 ? -1 : 0);
        int stepY = dirY > 1e-9 ? 1 : (dirY < -1e-9 ? -1 : 0);
        int stepZ = dirZ > 1e-9 ? 1 : (dirZ < -1e-9 ? -1 : 0);

        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dirX);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dirY);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dirZ);

        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? (x + 1.0 - px) : (px - x)) * tDeltaX);
        double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY : ((stepY > 0 ? (y + 1.0 - py) : (py - y)) * tDeltaY);
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? (z + 1.0 - pz) : (pz - z)) * tDeltaZ);

        // Oblate bowl envelope: full radius near surface, smoothly narrowing with depth so craters
        // are ALWAYS widest at the top and gently bowl-shaped underneath (never wider underground!).
        double invMaxR = 1.0 / Math.max(1.0, maxRadius);
        double invMaxD = 1.0 / Math.max(1.0, maxDepth);
        // Deterministic low-frequency angular roughness breaks up sterile geometric perfection on medium+ craters,
        // growing progressively more irregular further out from ground zero (especially on large/nuclear craters)
        double roughnessAmp = maxRadius >= 12.0 ? 0.24 : (maxRadius >= 3.0 ? 0.16 : 0.0);
        double angNoise = roughnessAmp > 0.0
                ? (organicDirectionNoise(dirX, dirY, dirZ, seed) - 0.5) * 2.0 * roughnessAmp
                : 0.0;
        double maxT = maxRadius * (1.0 + roughnessAmp * 1.15);
        double bcx = blastCenter.x();
        double bcy = blastCenter.y();
        double bcz = blastCenter.z();

        while (energy > 0.0 && t < maxT) {
            if (y < world.minY() || y > world.maxY() || !world.isLoaded(x, y, z)) {
                break;
            }

            double dxB = (x + 0.5) - bcx;
            double dyB = (y + 0.5) - bcy;
            double dzB = (z + 0.5) - bcz;
            double horizNorm = Math.sqrt(dxB * dxB + dzB * dzB) * invMaxR;
            double depthNorm = sphericalSubsurface
                    ? Math.abs(dyB) * invMaxD
                    : (dyB < 0.0 ? (-dyB) * invMaxD : (dyB * invMaxR));
            double distNoiseScale = 0.08 + 0.18 * Math.min(1.2, horizNorm);
            double localRough = roughnessAmp > 0.0
                    ? (spatialNoise(x * 0.12, y * 0.20, z * 0.12, seed) - 0.5) * distNoiseScale
                    : 0.0;
            // Subsurface cavities stay spherical (x^2 + y^2 <= 1), while surface craters follow a
            // real parabolic dish profile (y <= 1 - x^2, i.e. horizNorm^2 + depthNorm <= 1) so
            // the inner wall slopes smoothly up to ground level instead of ending in a sheer vertical cliff!
            double bowlEnvelope = (sphericalSubsurface || dyB >= 0.0)
                    ? (horizNorm * horizNorm + depthNorm * depthNorm)
                    : (horizNorm * horizNorm + depthNorm);
            if (bowlEnvelope > 1.02 + angNoise * (0.55 + 0.65 * Math.min(1.2, horizNorm)) + localRough) {
                break;
            }

            double nextT = Math.min(tMaxX, Math.min(tMaxY, tMaxZ));
            double segLen = Math.max(1e-4, Math.min(nextT - t, maxRadius - t));

            VoxelMaterial mat = world.get(x, y, z);
            // Anti-ocean-crater rule: shock passes through fluid & frozen lake/sea ice without carving
            // ugly air holes in oceans/lakes/rivers! Water-level ice is melted flush into water by WaterEvaporationPlanner.
            if (mat.isFluid() || ("ice".equals(mat.id()) && WaterEvaporationPlanner.isWaterLevelIce(world, x, y, z))) {
                energy -= 0.65 * segLen;
            } else if (!mat.isAir()) {
                if (mat.isIndestructible()) {
                    break;
                }
                // Never undermine open/frozen water bodies or puncture a river/lake/ocean shoreline retaining wall
                // so water surfaces never sink into holes or pour messy cascading waterfalls into land craters.
                if (isUnderWater(world, x, y, z) || isRetainingWaterBody(world, x, y, z)) {
                    break;
                }
                double rimDrag = 0.72 + 1.55 * bowlEnvelope;
                double matCost = Math.pow(mat.blastResistance() + 0.45, 0.76) * rimDrag
                        * (mat.blastResistance() >= BUNKER_RESISTANCE ? bunkerCost : 1.0);
                double minBreakEnergy = matCost * 0.42;
                if (energy < minBreakEnergy) {
                    if (mat.solid()) {
                        grid.recordRim(x, y, z);
                    }
                    break;
                }

                energy -= matCost * segLen;
                if (energy > 0.0) {
                    grid.recordDestroyed(x, y, z, (float) t);
                } else {
                    if (mat.solid()) {
                        grid.recordRim(x, y, z);
                    }
                    break;
                }
            } else {
                energy -= (0.22 + 0.25 * (t * invMaxR)) * segLen;
            }

            t = nextT;
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    x += stepX;
                    tMaxX += tDeltaX;
                } else {
                    z += stepZ;
                    tMaxZ += tDeltaZ;
                }
            } else {
                if (tMaxY < tMaxZ) {
                    y += stepY;
                    tMaxY += tDeltaY;
                } else {
                    z += stepZ;
                    tMaxZ += tDeltaZ;
                }
            }
        }
    }

    /**
     * Two-pass morphological consolidation: collapses isolated single-block Swiss-cheese teeth
     * (blocks with >= 4 destroyed/air cardinal neighbors) and unsupported 1-block overhanging caps
     * directly over the excavated crater, while strictly preserving fortified walls (resistance >= 25).
     */
    private static void consolidateCraterBowl(
            VoxelWorldView world, Vec3 origin, double maxRadius, CraterGrid grid) {
        if (grid.useFlat) {
            consolidateCraterBowlFlat(world, origin, maxRadius, grid);
        } else {
            consolidateCraterBowlFallback(world, origin, maxRadius, grid);
        }
    }

    private static void consolidateCraterBowlFlat(
            VoxelWorldView world, Vec3 origin, double maxRadius, CraterGrid grid) {
        double maxRSq = (maxRadius * 1.05) * (maxRadius * 1.05);
        double ox = origin.x();
        double oy = origin.y();
        double oz = origin.z();

        int[] candidates = new int[Math.max(256, grid.destroyedCount)];
        int[] toCollapse = new int[Math.max(64, grid.destroyedCount / 4)];

        for (int pass = 0; pass < 2; pass++) {
            byte candBit = (byte) (CraterGrid.FLAG_CAND_PASS0 << pass);
            int candCount = 0;
            int currentDestroyed = grid.destroyedCount;

            for (int i = 0; i < currentDestroyed; i++) {
                int idx = grid.destroyedIndices[i];
                int cz = idx % grid.sz;
                int tmp = idx / grid.sz;
                int cx = tmp % grid.sx;
                int cy = tmp / grid.sx;

                for (int d = 0; d < 6; d++) {
                    int nx = cx + DX[d];
                    int ny = cy + DY[d];
                    int nz = cz + DZ[d];
                    if (nx < 0 || nx >= grid.sx || ny < 0 || ny >= grid.sy || nz < 0 || nz >= grid.sz) {
                        continue;
                    }
                    int nIdx = (ny * grid.sx + nx) * grid.sz + nz;
                    byte fl = grid.flags[nIdx];
                    if ((fl & (CraterGrid.FLAG_DESTROYED | candBit)) == 0) {
                        grid.flags[nIdx] = (byte) (fl | candBit);
                        if (candCount == candidates.length) {
                            candidates = Arrays.copyOf(candidates, candidates.length << 1);
                        }
                        candidates[candCount++] = nIdx;
                    }
                }
            }

            int collapseCount = 0;
            for (int i = 0; i < candCount; i++) {
                int idx = candidates[i];
                int cz = idx % grid.sz;
                int tmp = idx / grid.sz;
                int cx = tmp % grid.sx;
                int cy = tmp / grid.sx;
                int wx = grid.minX + cx;
                int wy = grid.minY + cy;
                int wz = grid.minZ + cz;

                if (wy < world.minY() || wy > world.maxY() || !world.isLoaded(wx, wy, wz)) {
                    continue;
                }
                VoxelMaterial mat = world.get(wx, wy, wz);
                if (mat.isAir() || mat.isFluid() || mat.isIndestructible() || mat.blastResistance() >= 25.0f) {
                    continue; // Never collapse water, reinforced concrete, obsidian, or bedrock!
                }
                if (("ice".equals(mat.id()) && WaterEvaporationPlanner.isWaterLevelIce(world, wx, wy, wz))
                        || isUnderWater(world, wx, wy, wz)
                        || isRetainingWaterBody(world, wx, wy, wz)) {
                    continue; // Never collapse lake ice, lakebeds, or river/ocean retaining banks!
                }
                double dx = (wx + 0.5) - ox;
                double dy = (wy + 0.5) - oy;
                double dz = (wz + 0.5) - oz;
                if (dx * dx + dy * dy + dz * dz > maxRSq) {
                    continue;
                }

                int openNeighbors = 0;
                int destroyedNeighbors = 0;
                for (int d = 0; d < 6; d++) {
                    int nwx = wx + DX[d];
                    int nwy = wy + DY[d];
                    int nwz = wz + DZ[d];
                    if (grid.isDestroyed(nwx, nwy, nwz)) {
                        destroyedNeighbors++;
                        openNeighbors++;
                    } else if (world.get(nwx, nwy, nwz).isAir()) {
                        openNeighbors++;
                    }
                }

                // Collapse protruding stone teeth (>= 4 open sides, >= 3 destroyed) OR unsupported overhanging caps
                // (both directly above and directly below are open/excavated)
                boolean isSpike = openNeighbors >= 4 && destroyedNeighbors >= 3;
                boolean isOverhang = grid.isDestroyed(wx, wy - 1, wz)
                        && (grid.isDestroyed(wx, wy + 1, wz)
                        || world.get(wx, wy + 1, wz).isAir())
                        && destroyedNeighbors >= 2;

                if (isSpike || isOverhang) {
                    if (collapseCount == toCollapse.length) {
                        toCollapse = Arrays.copyOf(toCollapse, toCollapse.length << 1);
                    }
                    toCollapse[collapseCount++] = idx;
                }
            }

            if (collapseCount == 0) {
                break;
            }
            for (int i = 0; i < collapseCount; i++) {
                int idx = toCollapse[i];
                int cz = idx % grid.sz;
                int tmp = idx / grid.sz;
                int cx = tmp % grid.sx;
                int cy = tmp / grid.sx;
                double dx = (grid.minX + cx + 0.5) - ox;
                double dy = (grid.minY + cy + 0.5) - oy;
                double dz = (grid.minZ + cz + 0.5) - oz;
                grid.recordDestroyedFlat(idx, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            }
        }
    }

    private static void consolidateCraterBowlFallback(
            VoxelWorldView world, Vec3 origin, double maxRadius, CraterGrid grid) {
        Map<BlockCoord, Float> destroyed = grid.overflowDestroyed;
        if (destroyed == null) {
            return;
        }
        for (int pass = 0; pass < 2; pass++) {
            Set<BlockCoord> candidates = new HashSet<>();
            for (BlockCoord c : destroyed.keySet()) {
                for (int d = 0; d < 6; d++) {
                    BlockCoord n = c.offset(DX[d], DY[d], DZ[d]);
                    if (!destroyed.containsKey(n)) {
                        candidates.add(n);
                    }
                }
            }

            List<BlockCoord> toCollapse = new ArrayList<>();
            for (BlockCoord c : candidates) {
                if (c.y() < world.minY() || c.y() > world.maxY() || !world.isLoaded(c.x(), c.y(), c.z())) {
                    continue;
                }
                VoxelMaterial mat = world.get(c.x(), c.y(), c.z());
                if (mat.isAir() || mat.isFluid() || mat.isIndestructible() || mat.blastResistance() >= 25.0f) {
                    continue;
                }
                if (("ice".equals(mat.id()) && WaterEvaporationPlanner.isWaterLevelIce(world, c.x(), c.y(), c.z()))
                        || isUnderWater(world, c.x(), c.y(), c.z())
                        || isRetainingWaterBody(world, c.x(), c.y(), c.z())) {
                    continue;
                }
                if (c.distanceTo(origin) > maxRadius * 1.05) {
                    continue;
                }

                int openNeighbors = 0;
                int destroyedNeighbors = 0;
                for (int d = 0; d < 6; d++) {
                    BlockCoord n = c.offset(DX[d], DY[d], DZ[d]);
                    if (destroyed.containsKey(n)) {
                        destroyedNeighbors++;
                        openNeighbors++;
                    } else if (world.get(n.x(), n.y(), n.z()).isAir()) {
                        openNeighbors++;
                    }
                }

                boolean isSpike = openNeighbors >= 4 && destroyedNeighbors >= 3;
                boolean isOverhang = destroyed.containsKey(c.offset(0, -1, 0))
                        && (destroyed.containsKey(c.offset(0, 1, 0))
                        || world.get(c.x(), c.y() + 1, c.z()).isAir())
                        && destroyedNeighbors >= 2;

                if (isSpike || isOverhang) {
                    toCollapse.add(c);
                }
            }

            if (toCollapse.isEmpty()) {
                break;
            }
            for (BlockCoord c : toCollapse) {
                destroyed.put(c, (float) c.distanceTo(origin));
            }
        }
    }

    /**
     * Computes the physical luminous fireball source point(s) for prompt thermal radiation LOS checks:
     * {@code [0]} is the elevated fireball core center; {@code [1]} (non-null for nuclear double-flash
     * bursts) is the upper glowing dome that shines over low foreground hills/roofs while steep ridges
     * and concrete blast walls still cast crisp thermal shadows.
     */
    public static Vec3[] fireballThermalSources(VoxelWorldView world, BlastSpec spec, BlastRadii radii) {
        boolean isNuclear = spec.profile().doubleFlash();
        boolean isAirburst = spec.burstGeometry() instanceof com.conasg.overpressure.core.spec.BurstGeometry.Airburst;
        double minValidY = world.minY() + 1.0;
        double maxValidY = Math.max(minValidY, world.maxY() - 1.0);
        double baseY = spec.origin().y();
        double fbR = Math.max(2.0, radii.fireballRadius());

        double coreOffsetY;
        if (isAirburst) {
            coreOffsetY = 0.0;
        } else if (isNuclear) {
            // Nuclear thermal pulse peaks as the blazing fireball lifts clear of ground zero
            coreOffsetY = Math.max(4.0, fbR * 0.65);
        } else {
            coreOffsetY = Math.max(2.0, Math.min(8.0, fbR * 0.50));
        }
        double coreY = Math.max(minValidY, Math.min(maxValidY, baseY + coreOffsetY));
        Vec3 core = new Vec3(spec.origin().x(), coreY, spec.origin().z());

        if (!isNuclear) {
            return new Vec3[]{core, null};
        }
        double crownOffsetY = isAirburst ? fbR * 0.55 : Math.max(6.0, fbR * 1.15);
        double crownY = Math.max(minValidY, Math.min(maxValidY, baseY + crownOffsetY));
        Vec3 crown = crownY > coreY + 1.0
                ? new Vec3(spec.origin().x(), crownY, spec.origin().z())
                : null;
        return new Vec3[]{core, crown};
    }

    /**
     * Evaluates optical visibility of the luminous fireball from {@code target}: returns {@code 1.0}
     * if the fireball core is directly visible, {@code 0.62} if only the upper fireball dome peeks
     * over a ridge or rooftop (partial penumbra illumination), or {@code 0.0} in full shadow.
     */
    public static double thermalVisibilityFactor(VoxelWorldView world, Vec3 core, Vec3 crown, Vec3 target) {
        if (hasOpticalLineOfSight(world, core, target)) {
            return 1.0;
        }
        if (crown != null && hasOpticalLineOfSight(world, crown, target)) {
            return 0.62;
        }
        return 0.0;
    }

    /**
     * Sweeps flammable structures (wooden village roofs, walls, logs, fences, hay, wool, trees)
     * radially inside-out via O(1) {@link VoxelWorldView#sectionMaybeHasFlammable} section skipping,
     * elevated fireball LOS checks, and organic wind/lobe outer feathering — igniting exposed
     * fireball-facing surfaces evenly 360° without chunk-line cutoffs or sterile circular rings
     * while strictly respecting thermal shadows behind concrete/stone walls and hills.
     */
    private static List<ThermalIgnition> tracePromptThermalIgnitions(
            VoxelWorldView world, BlastSpec spec, BlastRadii radii, CraterGrid destroyedGrid) {

        double maxThermalR = Math.min(spec.maxEffectRadiusBlocks() * 0.72, radii.thermalIgnitionRadius());
        if (maxThermalR < 1.5 || spec.profile().thermalFraction() <= 0.0) {
            return List.of();
        }

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());
        double scanOuterR = maxThermalR * 1.24;
        int rInt = (int) Math.ceil(scanOuterR);

        int minX = ox - rInt, maxX = ox + rInt;
        int airburstDrop = spec.burstGeometry() instanceof com.conasg.overpressure.core.spec.BurstGeometry.Airburst(double h)
                ? (int) Math.ceil(h) + 18 : 40;
        int minY = Math.max(world.minY(), oy - Math.max(40, Math.min(rInt + 16, airburstDrop)));
        int maxY = Math.min(world.maxY(), oy + Math.min(rInt, 72));
        int minZ = oz - rInt, maxZ = oz + rInt;

        int minCX = minX >> 4, maxCX = maxX >> 4;
        int minSY = minY >> 4, maxSY = maxY >> 4;
        int minCZ = minZ >> 4, maxCZ = maxZ >> 4;

        Vec3[] thermalSources = fireballThermalSources(world, spec, radii);
        Vec3 losCore = thermalSources[0];
        Vec3 losCrown = thermalSources[1];

        double maxScanRSq = scanOuterR * scanOuterR;
        long seed = spec.seed() ^ 0x7468_6572L;
        // Deterministic prevailing wind matching fallout/scorch elongation so fire zones aren't sterile circles
        double windAngle = (((spec.seed() >>> 16) & 0xFFFFL) / 65535.0) * Math.PI * 2.0;
        double windX = Math.cos(windAngle);
        double windZ = Math.sin(windAngle);
        boolean applyFeather = maxThermalR >= 14.0;

        // Sort candidate chunk columns radially inside-out from ground zero so hitting maxIgnitions
        // never slices the thermal fire zone along a straight chunk boundary!
        int originCX = ox >> 4;
        int originCZ = oz >> 4;
        int colCount = (maxCX - minCX + 1) * (maxCZ - minCZ + 1);
        List<long[]> chunkCols = new ArrayList<>(colCount);
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                long dcx = (long) cx - originCX;
                long dcz = (long) cz - originCZ;
                chunkCols.add(new long[]{cx, cz, dcx * dcx + dcz * dcz});
            }
        }
        chunkCols.sort(Comparator.comparingLong(a -> a[2]));

        Map<BlockCoord, ThermalIgnition> ignited = new HashMap<>();
        int maxIgnitions = spec.profile().doubleFlash() ? 4_500 : 1_000;

        outer:
        for (long[] col : chunkCols) {
            int cx = (int) col[0];
            int cz = (int) col[1];
            for (int sy = minSY; sy <= maxSY; sy++) {
                if (!world.sectionMaybeHasFlammable(cx, sy, cz)) {
                    continue; // O(1) skip for stone/dirt/air-only sections
                }
                int x0 = Math.max(minX, cx << 4), x1 = Math.min(maxX, (cx << 4) + 15);
                int y0 = Math.max(minY, sy << 4), y1 = Math.min(maxY, (sy << 4) + 15);
                int z0 = Math.max(minZ, cz << 4), z1 = Math.min(maxZ, (cz << 4) + 15);

                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        for (int x = x0; x <= x1; x++) {
                            double dx = (x + 0.5) - spec.origin().x();
                            double dy = (y + 0.5) - spec.origin().y();
                            double dz = (z + 0.5) - spec.origin().z();
                            double dSq = dx * dx + dy * dy + dz * dz;
                            if (dSq > maxScanRSq || dSq < 1.0) {
                                continue;
                            }
                            VoxelMaterial mat = world.get(x, y, z);
                            if (!mat.flammable()) {
                                continue;
                            }
                            // Don't directly ignite natural tree trunks/leaves with persistent Minecraft fire:
                            // the blast wind blows out bark flames leaving authentic bare stripped trunks & felled logs
                            // (wooden buildings/planks/fences/wool/hay and scorched ground still ignite normally!).
                            if ("wood_log".equals(mat.id()) || "leaves".equals(mat.id())) {
                                continue;
                            }
                            if (destroyedGrid.isDestroyed(x, y, z)) {
                                continue;
                            }

                            double dist = Math.sqrt(dSq);
                            double localEdge = maxThermalR;
                            double outerFeather = 1.0;
                            if (applyFeather) {
                                double horiz = Math.hypot(dx, dz);
                                double invH = 1.0 / Math.max(1.0, horiz);
                                double windDot = (dx * windX + dz * windZ) * invH;
                                double dirLobe = spatialNoise(dx * invH * 2.3, 0.7, dz * invH * 2.3, seed ^ 0x41F1L);
                                double patchNoise = spatialNoise(x * 0.055, y * 0.08, z * 0.055, seed ^ 0x9C2BL);
                                double windStretch = 1.0 + 0.16 * windDot;
                                localEdge = maxThermalR * windStretch * (0.76 + 0.44 * dirLobe + 0.16 * (patchNoise - 0.5));
                                if (dist > localEdge) {
                                    continue;
                                }
                                double edgeFrac = dist / Math.max(1.0, localEdge);
                                if (edgeFrac > 0.52) {
                                    double tail = Math.max(0.0, 1.0 - (edgeFrac - 0.52) / 0.48);
                                    outerFeather = Math.pow(tail, 1.45) * (0.35 + 1.15 * patchNoise);
                                }
                            } else if (dist > maxThermalR) {
                                continue;
                            }

                            double chunkFeather = world.loadedBoundaryFeather(x, z);
                            if (chunkFeather <= 0.01) {
                                continue;
                            }

                            double baseFluence = BlastPhysics.thermalFluenceJPerCm2(spec, dist);
                            if (baseFluence < mat.ignitionFluenceJCm2()) {
                                continue;
                            }

                            // Pick an exposed air face facing toward the elevated fireball (or top roof face y+1)
                            BlockCoord airPos = findBlastFacingAir(world, x, y, z, losCore);
                            if (airPos == null || ignited.containsKey(airPos)) {
                                continue;
                            }

                            double vis = thermalVisibilityFactor(world, losCore, losCrown, airPos.center());
                            if (vis <= 0.0) {
                                continue; // Strict optical thermal shadow — shielded backs stay unburned!
                            }

                            double effectiveFluence = baseFluence * vis;
                            if (effectiveFluence < mat.ignitionFluenceJCm2()) {
                                continue;
                            }

                            // Natural dense-to-feathered ignition probability so facing roofs/walls catch cleanly
                            // while outer fringes transition organically into isolated pockets and surviving timber.
                            double ratio = Math.min(4.0, effectiveFluence / Math.max(1.0, mat.ignitionFluenceJCm2()));
                            double prob = Math.min(0.86, (0.28 + 0.20 * ratio) * outerFeather * chunkFeather);
                            if (hash3(x, y, z, seed) > prob) {
                                continue;
                            }

                            ignited.put(airPos, new ThermalIgnition(airPos, new BlockCoord(x, y, z), effectiveFluence));
                            if (ignited.size() >= maxIgnitions) {
                                break outer;
                            }
                        }
                    }
                }
            }
        }
        return new ArrayList<>(ignited.values());
    }

    /** Finds an adjacent air block on the side of {@code (x,y,z)} facing {@code blastPos} (or directly above). */
    private static BlockCoord findBlastFacingAir(VoxelWorldView world, int x, int y, int z, Vec3 blastPos) {
        double toX = blastPos.x() - (x + 0.5);
        double toY = blastPos.y() - (y + 0.5);
        double toZ = blastPos.z() - (z + 0.5);

        // Prefer cardinal air neighbors aligned with the vector toward the blast fireball, plus roof top (+Y)
        int stepX = toX >= 0 ? 1 : -1;
        int stepZ = toZ >= 0 ? 1 : -1;
        boolean xPrimary = Math.abs(toX) >= Math.abs(toZ);

        int c0x = xPrimary ? x + stepX : x;
        int c0y = y;
        int c0z = xPrimary ? z : z + stepZ;
        if (isEligibleBlastFacingAir(world, x, y, z, c0x, c0y, c0z, toX, toY, toZ)) {
            return new BlockCoord(c0x, c0y, c0z);
        }
        if (isEligibleBlastFacingAir(world, x, y, z, x, y + 1, z, toX, toY, toZ)) {
            return new BlockCoord(x, y + 1, z);
        }
        int c2x = xPrimary ? x : x + stepX;
        int c2y = y;
        int c2z = xPrimary ? z + stepZ : z;
        if (isEligibleBlastFacingAir(world, x, y, z, c2x, c2y, c2z, toX, toY, toZ)) {
            return new BlockCoord(c2x, c2y, c2z);
        }
        return null;
    }

    private static boolean isEligibleBlastFacingAir(
            VoxelWorldView world, int x, int y, int z,
            int cx, int cy, int cz,
            double toX, double toY, double toZ) {
        if (cy < world.minY() || cy > world.maxY() || !world.isLoaded(cx, cy, cz)) {
            return false;
        }
        if (!world.get(cx, cy, cz).isAir()) {
            return false;
        }
        double dot = (cx - x) * toX + (cy - y) * toY + (cz - z) * toZ;
        return dot >= -0.05 || (cy == y + 1 && toY > -2.0);
    }

    /** Checks whether any excavated block of a subsurface blast reaches open sky above. */
    private static boolean checkSurfaceBreach(VoxelWorldView world, CraterGrid grid) {
        if (grid.useFlat) {
            int topY = world.minY();
            for (int i = 0; i < grid.destroyedCount; i++) {
                int wy = grid.minY + (grid.destroyedIndices[i] / grid.sz) / grid.sx;
                if (wy > topY) {
                    topY = wy;
                }
            }
            for (int i = 0; i < grid.destroyedCount; i++) {
                int idx = grid.destroyedIndices[i];
                int cz = idx % grid.sz;
                int tmp = idx / grid.sz;
                int cx = tmp % grid.sx;
                int cy = tmp / grid.sx;
                int wy = grid.minY + cy;
                if (wy < topY - 2) {
                    continue;
                }
                int wx = grid.minX + cx;
                int wz = grid.minZ + cz;
                boolean hasRoof = false;
                int scanMax = Math.min(world.maxY(), wy + 24);
                for (int y = wy + 1; y <= scanMax; y++) {
                    if (!world.isLoaded(wx, y, wz)) {
                        break;
                    }
                    if (!grid.isDestroyed(wx, y, wz) && world.get(wx, y, wz).solid()) {
                        hasRoof = true;
                        break;
                    }
                }
                if (!hasRoof) {
                    return true;
                }
            }
            return false;
        }

        if (grid.overflowDestroyed == null || grid.overflowDestroyed.isEmpty()) {
            return false;
        }
        Set<BlockCoord> destroyed = grid.overflowDestroyed.keySet();
        int topY = destroyed.stream().mapToInt(BlockCoord::y).max().orElse(world.minY());
        for (BlockCoord c : destroyed) {
            if (c.y() < topY - 2) {
                continue;
            }
            boolean hasRoof = false;
            int scanMax = Math.min(world.maxY(), c.y() + 24);
            for (int y = c.y() + 1; y <= scanMax; y++) {
                if (!world.isLoaded(c.x(), y, c.z())) {
                    break;
                }
                if (!destroyed.contains(new BlockCoord(c.x(), y, c.z())) && world.get(c.x(), y, c.z()).solid()) {
                    hasRoof = true;
                    break;
                }
            }
            if (!hasRoof) {
                return true;
            }
        }
        return false;
    }

    private static double centerIfOnGridSeam(double v) {
        double frac = v - Math.floor(v);
        return (frac < 0.05 || frac > 0.95) ? Math.floor(v) + 0.5 : v;
    }

    private static int computeDenseRayCount(double maxRadius) {
        // ~1.8 rays per square block at the crater boundary so large craters (up to 36+ blocks) stay 100% solid!
        int est = (int) Math.round(1.8 * 4.0 * Math.PI * maxRadius * maxRadius);
        return Math.max(180, Math.min(18_000, est));
    }

    /**
     * Returns {@code true} if {@code (x, y, z)} lies beneath open water or frozen lake/sea surface
     * ice (scanning up to 16 blocks upward while passing through water/ice), preventing craters
     * from carving underwater air pockets or undermining frozen lakes, rivers, and ocean floors.
     */
    private static boolean isUnderWater(VoxelWorldView world, int x, int y, int z) {
        for (int dy = 1; dy <= 16; dy++) {
            int cy = y + dy;
            if (cy > world.maxY() || !world.isLoaded(x, cy, z)) {
                break;
            }
            VoxelMaterial m = world.get(x, cy, z);
            if ("water".equals(m.id()) || ("ice".equals(m.id()) && WaterEvaporationPlanner.isWaterLevelIce(world, x, cy, z))) {
                return true;
            }
            if (m.solid() && !"ice".equals(m.id())) {
                // Solid non-ice cap (e.g. a real dry cave ceiling) — not directly under open water
                if (dy > 2) {
                    return false;
                }
            }
        }
        return false;
    }

    /**
     * Returns {@code true} if {@code (x, y, z)} acts as a horizontal retaining bank directly holding
     * back a connected water body (river, lake, or ocean — not a tiny 1-block puddle), preventing
     * craters near shorelines from punching ragged holes that flood with messy flowing waterfalls.
     */
    private static boolean isRetainingWaterBody(VoxelWorldView world, int x, int y, int z) {
        for (int i = 0; i < 4; i++) {
            int nx = x + HORIZ_DX[i];
            int nz = z + HORIZ_DZ[i];
            if (!world.isLoaded(nx, y, nz)) {
                continue;
            }
            String nid = world.get(nx, y, nz).id();
            if (!"water".equals(nid) && !("ice".equals(nid) && WaterEvaporationPlanner.isWaterLevelIce(world, nx, y, nz))) {
                continue;
            }
            // Confirm this neighbor belongs to a real water body (depth >= 2 or >= 2 adjacent water/lake-ice blocks)
            if (y - 1 >= world.minY() && world.isLoaded(nx, y - 1, nz)
                    && "water".equals(world.get(nx, y - 1, nz).id())) {
                return true;
            }
            int adjacentWater = 0;
            for (int j = 0; j < 4; j++) {
                int wx = nx + HORIZ_DX[j];
                int wz = nz + HORIZ_DZ[j];
                if (world.isLoaded(wx, y, wz)) {
                    String wid = world.get(wx, y, wz).id();
                    if ("water".equals(wid) || ("ice".equals(wid) && WaterEvaporationPlanner.isWaterLevelIce(world, wx, y, wz))) {
                        adjacentWater++;
                    }
                }
            }
            if (adjacentWater >= 2) {
                return true;
            }
        }
        return false;
    }

    private static double organicDirectionNoise(double dx, double dy, double dz, long seed) {
        double n1 = spatialNoise(dx * 3.1, dy * 3.1, dz * 3.1, seed);
        double n2 = spatialNoise(dx * 6.7 + 11.3, dy * 6.7, dz * 6.7 - 5.1, seed ^ 0x9E3779B9L);
        return n1 * 0.65 + n2 * 0.35;
    }

    public static double spatialNoise(double x, double y, double z, long seed) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        double fx = x - ix;
        double fy = y - iy;
        double fz = z - iz;
        double ux = fx * fx * (3.0 - 2.0 * fx);
        double uy = fy * fy * (3.0 - 2.0 * fy);
        double uz = fz * fz * (3.0 - 2.0 * fz);

        double c000 = hash3(ix, iy, iz, seed);
        double c100 = hash3(ix + 1, iy, iz, seed);
        double c010 = hash3(ix, iy + 1, iz, seed);
        double c110 = hash3(ix + 1, iy + 1, iz, seed);
        double c001 = hash3(ix, iy, iz + 1, seed);
        double c101 = hash3(ix + 1, iy, iz + 1, seed);
        double c011 = hash3(ix, iy + 1, iz + 1, seed);
        double c111 = hash3(ix + 1, iy + 1, iz + 1, seed);

        double x00 = c000 + (c100 - c000) * ux;
        double x10 = c010 + (c110 - c010) * ux;
        double x01 = c001 + (c101 - c001) * ux;
        double x11 = c011 + (c111 - c011) * ux;
        double y0 = x00 + (x10 - x00) * uy;
        double y1 = x01 + (x11 - x01) * uy;
        return y0 + (y1 - y0) * uz;
    }

    public static double hash3(int x, int y, int z, long seed) {
        long h = seed ^ (x * 374761393L) ^ (y * 668265263L) ^ (z * 2147483647L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        h = h ^ (h >>> 31);
        return (h & 0xFFFFL) / 65535.0;
    }

    /**
     * Zero-allocation flat 3D primitive grid for crater raytracing &amp; morphological consolidation,
     * with an automatic HashMap fallback for synthetic extreme-radius blasts (&gt; 6M voxels).
     */
    private static final class CraterGrid {
        private static final long MAX_FLAT_VOXELS = 6_000_000L;
        static final byte FLAG_DESTROYED = 1;
        static final byte FLAG_RIM = 2;
        static final byte FLAG_CAND_PASS0 = 4;

        final boolean useFlat;
        final int minX, minY, minZ;
        final int sx, sy, sz;
        final float[] minT;
        final byte[] flags;
        int[] destroyedIndices;
        int destroyedCount;
        int[] rimIndices;
        int rimCount;
        Map<BlockCoord, Float> overflowDestroyed;
        Set<BlockCoord> overflowRim;

        private CraterGrid(boolean useFlat, int minX, int minY, int minZ, int sx, int sy, int sz) {
            this.useFlat = useFlat;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            if (useFlat) {
                int vol = sx * sy * sz;
                this.minT = new float[vol];
                this.flags = new byte[vol];
                this.destroyedIndices = new int[Math.min(4096, Math.max(64, vol / 8))];
                this.rimIndices = new int[Math.min(1024, Math.max(32, vol / 32))];
            } else {
                this.minT = null;
                this.flags = null;
                this.destroyedIndices = null;
                this.rimIndices = null;
            }
        }

        static CraterGrid empty() {
            return new CraterGrid(false, 0, 0, 0, 0, 0, 0);
        }

        static CraterGrid create(
                VoxelWorldView world,
                Vec3 center,
                double maxCarveRadius,
                double maxBowlDepth,
                boolean isSubsurface) {
            int cx = (int) Math.floor(center.x());
            int cy = (int) Math.floor(center.y());
            int cz = (int) Math.floor(center.z());
            int padXZ = (int) Math.ceil(maxCarveRadius * 1.35) + 4;
            int padDown = (int) Math.ceil((isSubsurface ? maxCarveRadius : maxBowlDepth) * 1.55) + 4;
            int padUp = (int) Math.ceil(maxCarveRadius * 1.35) + 6;
            int minX = cx - padXZ;
            int maxX = cx + padXZ;
            int minY = Math.max(world.minY(), cy - padDown);
            int maxY = Math.min(world.maxY(), cy + padUp);
            int minZ = cz - padXZ;
            int maxZ = cz + padXZ;
            int sx = maxX - minX + 1;
            int sy = Math.max(1, maxY - minY + 1);
            int sz = maxZ - minZ + 1;
            long vol = (long) sx * sy * sz;
            if (vol > 0 && vol <= MAX_FLAT_VOXELS) {
                return new CraterGrid(true, minX, minY, minZ, sx, sy, sz);
            }
            CraterGrid fallback = new CraterGrid(false, minX, minY, minZ, sx, sy, sz);
            fallback.overflowDestroyed = new HashMap<>();
            fallback.overflowRim = new HashSet<>();
            return fallback;
        }

        int destroyedCount() {
            return destroyedCount + (overflowDestroyed != null ? overflowDestroyed.size() : 0);
        }

        void recordDestroyed(int x, int y, int z, float dist) {
            if (useFlat) {
                int rx = x - minX;
                int ry = y - minY;
                int rz = z - minZ;
                if (rx >= 0 && rx < sx && ry >= 0 && ry < sy && rz >= 0 && rz < sz) {
                    recordDestroyedFlat((ry * sx + rx) * sz + rz, dist);
                    return;
                }
            }
            if (overflowDestroyed == null) {
                overflowDestroyed = new HashMap<>();
            }
            overflowDestroyed.merge(new BlockCoord(x, y, z), dist, Math::min);
        }

        void recordDestroyedFlat(int idx, float dist) {
            byte fl = flags[idx];
            if ((fl & FLAG_DESTROYED) == 0) {
                flags[idx] = (byte) (fl | FLAG_DESTROYED);
                minT[idx] = dist;
                if (destroyedCount == destroyedIndices.length) {
                    destroyedIndices = Arrays.copyOf(destroyedIndices, destroyedIndices.length << 1);
                }
                destroyedIndices[destroyedCount++] = idx;
            } else if (dist < minT[idx]) {
                minT[idx] = dist;
            }
        }

        void recordRim(int x, int y, int z) {
            if (useFlat) {
                int rx = x - minX;
                int ry = y - minY;
                int rz = z - minZ;
                if (rx >= 0 && rx < sx && ry >= 0 && ry < sy && rz >= 0 && rz < sz) {
                    int idx = (ry * sx + rx) * sz + rz;
                    byte fl = flags[idx];
                    if ((fl & FLAG_RIM) == 0) {
                        flags[idx] = (byte) (fl | FLAG_RIM);
                        if (rimCount == rimIndices.length) {
                            rimIndices = Arrays.copyOf(rimIndices, rimIndices.length << 1);
                        }
                        rimIndices[rimCount++] = idx;
                    }
                    return;
                }
            }
            if (overflowRim == null) {
                overflowRim = new HashSet<>();
            }
            overflowRim.add(new BlockCoord(x, y, z));
        }

        boolean isDestroyed(int x, int y, int z) {
            if (useFlat) {
                int rx = x - minX;
                int ry = y - minY;
                int rz = z - minZ;
                if (rx >= 0 && rx < sx && ry >= 0 && ry < sy && rz >= 0 && rz < sz) {
                    return (flags[(ry * sx + rx) * sz + rz] & FLAG_DESTROYED) != 0;
                }
            }
            return overflowDestroyed != null && overflowDestroyed.containsKey(new BlockCoord(x, y, z));
        }

        List<DestroyedBlock> toSortedDestroyedList() {
            int total = destroyedCount();
            if (total == 0) {
                return List.of();
            }
            List<DestroyedBlock> list = new ArrayList<>(total);
            if (useFlat) {
                for (int i = 0; i < destroyedCount; i++) {
                    int idx = destroyedIndices[i];
                    int cz = idx % sz;
                    int tmp = idx / sz;
                    int cx = tmp % sx;
                    int cy = tmp / sx;
                    list.add(new DestroyedBlock(new BlockCoord(minX + cx, minY + cy, minZ + cz), 0, minT[idx]));
                }
            }
            if (overflowDestroyed != null) {
                for (Map.Entry<BlockCoord, Float> entry : overflowDestroyed.entrySet()) {
                    list.add(new DestroyedBlock(entry.getKey(), 0, entry.getValue()));
                }
            }
            list.sort(Comparator.comparingDouble(DestroyedBlock::distance));
            return list;
        }

        Set<BlockCoord> toScorchedRimSet() {
            int total = rimCount + (overflowRim != null ? overflowRim.size() : 0);
            if (total == 0) {
                return Set.of();
            }
            Set<BlockCoord> set = new HashSet<>(Math.max(16, (int) (total / 0.75f) + 1));
            if (useFlat) {
                for (int i = 0; i < rimCount; i++) {
                    int idx = rimIndices[i];
                    int cz = idx % sz;
                    int tmp = idx / sz;
                    int cx = tmp % sx;
                    int cy = tmp / sx;
                    set.add(new BlockCoord(minX + cx, minY + cy, minZ + cz));
                }
            }
            if (overflowRim != null) {
                set.addAll(overflowRim);
            }
            return set;
        }
    }
}
