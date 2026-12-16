package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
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
    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};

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

        Map<BlockCoord, Float> destroyedMap = new HashMap<>();
        Set<BlockCoord> scorchedRim = new HashSet<>();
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

            for (int i = 0; i < rayCount; i++) {
                Vec3 dir = fibonacciDirection(i, rayCount);
                traceCraterRay(
                        world, rayOrigin, effectiveCenter, dir,
                        baseEnergy, maxCarveRadius, maxBowlDepth, isSubsurface, spec.seed(),
                        destroyedMap, scorchedRim
                );
                raysCast++;
            }

            if (destroyedMap.size() >= 16) {
                consolidateCraterBowl(world, effectiveCenter, maxCarveRadius, destroyedMap);
            }

            // For buried/subsurface detonations, check whether the excavated cavern actually broke through
            // to open sky above (real containment vs. surface blowout!).
            if (isSubsurface && !destroyedMap.isEmpty()) {
                breachedSurface = checkSurfaceBreach(world, destroyedMap.keySet());
            }
        }

        // Crater excavation happens instantaneously at detonation (delayTicks = 0), ordered inside-out
        List<DestroyedBlock> destroyedList = new ArrayList<>(destroyedMap.size());
        for (Map.Entry<BlockCoord, Float> entry : destroyedMap.entrySet()) {
            float dist = entry.getValue();
            destroyedList.add(new DestroyedBlock(entry.getKey(), 0, dist));
        }
        destroyedList.sort(Comparator.comparingDouble(DestroyedBlock::distance));

        List<ThermalIgnition> ignitions = breachedSurface
                ? tracePromptThermalIgnitions(world, spec, radii, destroyedMap.keySet())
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
            Vec3 dir,
            double startEnergy,
            double maxRadius,
            double maxDepth,
            boolean sphericalSubsurface,
            long seed,
            Map<BlockCoord, Float> destroyed,
            Set<BlockCoord> scorchedRim) {

        double energy = startEnergy;
        double t = 0.0;

        double px = rayOrigin.x();
        double py = rayOrigin.y();
        double pz = rayOrigin.z();

        int x = (int) Math.floor(px);
        int y = (int) Math.floor(py);
        int z = (int) Math.floor(pz);

        int stepX = dir.x() > 1e-9 ? 1 : (dir.x() < -1e-9 ? -1 : 0);
        int stepY = dir.y() > 1e-9 ? 1 : (dir.y() < -1e-9 ? -1 : 0);
        int stepZ = dir.z() > 1e-9 ? 1 : (dir.z() < -1e-9 ? -1 : 0);

        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.x());
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.y());
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dir.z());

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
                ? (organicDirectionNoise(dir.x(), dir.y(), dir.z(), seed) - 0.5) * 2.0 * roughnessAmp
                : 0.0;

        while (energy > 0.0 && t < maxRadius * (1.0 + roughnessAmp * 1.15)) {
            if (y < world.minY() || y > world.maxY() || !world.isLoaded(x, y, z)) {
                break;
            }

            double dxB = (x + 0.5) - blastCenter.x();
            double dyB = (y + 0.5) - blastCenter.y();
            double dzB = (z + 0.5) - blastCenter.z();
            double horizNorm = Math.hypot(dxB, dzB) * invMaxR;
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
                double matCost = Math.pow(mat.blastResistance() + 0.45, 0.76) * rimDrag;
                double minBreakEnergy = matCost * 0.42;
                if (energy < minBreakEnergy) {
                    if (mat.solid()) {
                        scorchedRim.add(new BlockCoord(x, y, z));
                    }
                    break;
                }

                energy -= matCost * segLen;
                BlockCoord coord = new BlockCoord(x, y, z);
                if (energy > 0.0) {
                    destroyed.merge(coord, (float) t, Math::min);
                } else {
                    if (mat.solid()) {
                        scorchedRim.add(coord);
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
            VoxelWorldView world, Vec3 origin, double maxRadius, Map<BlockCoord, Float> destroyed) {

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
                    continue; // Never collapse water, reinforced concrete, obsidian, or bedrock!
                }
                if (("ice".equals(mat.id()) && WaterEvaporationPlanner.isWaterLevelIce(world, c.x(), c.y(), c.z()))
                        || isUnderWater(world, c.x(), c.y(), c.z())
                        || isRetainingWaterBody(world, c.x(), c.y(), c.z())) {
                    continue; // Never collapse lake ice, lakebeds, or river/ocean retaining banks!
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

                // Collapse protruding stone teeth (>= 4 open sides, >= 3 destroyed) OR unsupported overhanging caps
                // (both directly above and directly below are open/excavated)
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
     * Sweeps flammable structures (wooden village roofs, walls, logs, fences, hay, wool, trees)
     * via O(1) {@link VoxelWorldView#sectionMaybeHasFlammable} section skipping and direct optical
     * line-of-sight checks — igniting exposed blast-facing surfaces cleanly without sparse ray lines
     * while strictly respecting optical shadows behind stone/concrete walls.
     */
    private static List<ThermalIgnition> tracePromptThermalIgnitions(
            VoxelWorldView world, BlastSpec spec, BlastRadii radii, Set<BlockCoord> destroyedSet) {

        double maxThermalR = Math.min(spec.maxEffectRadiusBlocks() * 0.72, radii.thermalIgnitionRadius());
        if (maxThermalR < 1.5 || spec.profile().thermalFraction() <= 0.0) {
            return List.of();
        }

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());
        int rInt = (int) Math.ceil(maxThermalR);

        int minX = ox - rInt, maxX = ox + rInt;
        int airburstDrop = spec.burstGeometry() instanceof com.conasg.overpressure.core.spec.BurstGeometry.Airburst(double h)
                ? (int) Math.ceil(h) + 18 : 40;
        int minY = Math.max(world.minY(), oy - Math.max(40, Math.min(rInt + 16, airburstDrop)));
        int maxY = Math.min(world.maxY(), oy + Math.min(rInt, 64));
        int minZ = oz - rInt, maxZ = oz + rInt;

        int minCX = minX >> 4, maxCX = maxX >> 4;
        int minSY = minY >> 4, maxSY = maxY >> 4;
        int minCZ = minZ >> 4, maxCZ = maxZ >> 4;

        // Modestly elevated fireball center (2..5 blocks) so village roofs catch cleanly while walls/hills cast crisp shadows
        Vec3 losOrigin = spec.origin().add(0.0,
                spec.profile().doubleFlash() ? Math.min(5.0, Math.max(2.5, radii.fireballRadius() * 0.25)) : 2.0, 0.0);
        double maxRSq = maxThermalR * maxThermalR;
        long seed = spec.seed() ^ 0x7468_6572L;

        Map<BlockCoord, ThermalIgnition> ignited = new HashMap<>();
        int maxIgnitions = spec.profile().doubleFlash() ? 3_500 : 800;

        outer:
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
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
                                if (dSq > maxRSq || dSq < 1.0) {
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
                                BlockCoord surf = new BlockCoord(x, y, z);
                                if (destroyedSet.contains(surf)) {
                                    continue;
                                }

                                double dist = Math.sqrt(dSq);
                                double fluence = BlastPhysics.thermalFluenceJPerCm2(spec, dist);
                                if (fluence < mat.ignitionFluenceJCm2()) {
                                    continue;
                                }

                                // Natural dense-to-patchy ignition probability so every facing house catches well
                                double ratio = Math.min(4.0, fluence / Math.max(1.0, mat.ignitionFluenceJCm2()));
                                double prob = Math.min(0.82, 0.28 + 0.20 * ratio);
                                if (hash3(x, y, z, seed) > prob) {
                                    continue;
                                }

                                // Pick an exposed air face facing toward the blast (or top roof face y+1)
                                BlockCoord airPos = findBlastFacingAir(world, x, y, z, losOrigin);
                                if (airPos == null || ignited.containsKey(airPos)) {
                                    continue;
                                }

                                if (!hasOpticalLineOfSight(world, losOrigin, airPos.center())) {
                                    continue; // Strict optical blast shadow — shielded backs stay unburned!
                                }

                                ignited.put(airPos, new ThermalIgnition(airPos, surf, fluence));
                                if (ignited.size() >= maxIgnitions) {
                                    break outer;
                                }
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
        BlockCoord[] candidates = (Math.abs(toX) >= Math.abs(toZ))
                ? new BlockCoord[]{
                        new BlockCoord(x + stepX, y, z),
                        new BlockCoord(x, y + 1, z),
                        new BlockCoord(x, y, z + stepZ)
                }
                : new BlockCoord[]{
                        new BlockCoord(x, y, z + stepZ),
                        new BlockCoord(x, y + 1, z),
                        new BlockCoord(x + stepX, y, z)
                };

        for (BlockCoord c : candidates) {
            if (c.y() < world.minY() || c.y() > world.maxY() || !world.isLoaded(c.x(), c.y(), c.z())) {
                continue;
            }
            if (world.get(c.x(), c.y(), c.z()).isAir()) {
                // Ensure the chosen face actually faces toward the fireball (dot > -0.05)
                double dot = (c.x() - x) * toX + (c.y() - y) * toY + (c.z() - z) * toZ;
                if (dot >= -0.05 || (c.y() == y + 1 && toY > -2.0)) {
                    return c;
                }
            }
        }
        return null;
    }

    /** Checks whether any excavated block of a subsurface blast reaches open sky above. */
    private static boolean checkSurfaceBreach(VoxelWorldView world, Set<BlockCoord> destroyed) {
        int topY = destroyed.stream().mapToInt(BlockCoord::y).max().orElse(world.minY());
        for (BlockCoord c : destroyed) {
            if (c.y() < topY - 2) {
                continue;
            }
            // If there is no solid overburden roof above this top excavated block, it breached the surface!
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

    private static Vec3 fibonacciDirection(int index, int total) {
        double y = 1.0 - ((index + 0.5) / total) * 2.0;
        double r = Math.sqrt(Math.max(0.0, 1.0 - y * y));
        double theta = GOLDEN_ANGLE * index;
        return new Vec3(Math.cos(theta) * r, y, Math.sin(theta) * r);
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
        int[][] horiz = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : horiz) {
            int nx = x + d[0];
            int nz = z + d[1];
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
            for (int[] d2 : horiz) {
                int wx = nx + d2[0];
                int wz = nz + d2[1];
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
}
