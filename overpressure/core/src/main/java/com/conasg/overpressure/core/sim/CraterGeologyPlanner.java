package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java post-excavation crater geology and thermal-scorch planner.
 *
 * <p>Models three real physical phenomena that turn a bare mathematical hole into a believable
 * blast site:
 * <ol>
 *   <li><b>Raised Ejecta Lip / Rim:</b> Material excavated from medium-to-nuclear craters piles up
 *       around the perimeter (1.0–1.45× crater radius), matching local terrain material (soil, rubble, sand).</li>
 *   <li><b>Floor Vitrification &amp; Melt Pool:</b> Surface nuclear fireballs flash-melt ground zero into
 *       obsidian, glowing magma crust, recessed lava pockets, and greenish Trinitite glass over sand;
 *       conventional HE blasts char and crack the crater floor without melting rock into lava.</li>
 *   <li><b>Patchy LOS-Shadowed Thermal Scorch Ring:</b> Radiant heat kills vegetation/grass around the
 *       crater in a natural patchy gradient (dense near the rim, sporadic further out) while respecting
 *       optical blast shadows behind hills and concrete walls.</li>
 * </ol>
 */
public final class CraterGeologyPlanner {

    public enum EjectaKind {
        SOIL,
        RUBBLE,
        SAND,
        SCORCHED_RUBBLE
    }

    public enum FloorKind {
        MOLTEN_LAVA,
        MAGMA_CRUST,
        VITRIFIED_OBSIDIAN,
        TRINITITE_GLASS,
        CHARRED_ROCK,
        CRACKED_RUBBLE,
        SCORCHED_SOIL
    }

    public enum ScorchKind {
        HEAVY_SCORCH,
        DEAD_GRASS,
        VITRIFY_SAND,
        MELT_SNOW
    }

    public record RimPlacement(BlockCoord pos, EjectaKind kind, int delayTicks) {}

    public record FloorAlteration(BlockCoord pos, FloorKind kind, int delayTicks) {}

    public record SurfaceScorch(BlockCoord pos, ScorchKind kind, boolean igniteGround, int delayTicks) {}

    public record GeologyResult(
            List<RimPlacement> rimEjecta,
            List<FloorAlteration> floorAlterations,
            List<SurfaceScorch> surfaceScorches) {

        public static final GeologyResult EMPTY = new GeologyResult(List.of(), List.of(), List.of());
    }

    private CraterGeologyPlanner() {}

    public static GeologyResult plan(VoxelWorldView world, BlastSpec spec, CraterRaytracer.TraceResult trace) {
        if (!spec.destroysTerrain() && spec.profile().thermalFraction() <= 0.05) {
            return GeologyResult.EMPTY;
        }

        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        boolean isNuclear = spec.profile().doubleFlash();
        boolean surfaceContact = !(spec.burstGeometry() instanceof BurstGeometry.Airburst(double h)
                && h > radii.fireballRadius() * 1.15);

        Set<BlockCoord> destroyedSet = new HashSet<>(trace.destroyedBlocks().size() * 2);
        Map<Long, Integer> lowestDestroyedYByCol = new HashMap<>();

        int soilCount = 0, rockCount = 0, sandCount = 0;
        double maxHorizCraterR = 0.0;
        int minDestroyedY = (int) Math.floor(spec.origin().y());

        for (CraterRaytracer.DestroyedBlock b : trace.destroyedBlocks()) {
            BlockCoord p = b.pos();
            destroyedSet.add(p);
            long colKey = packCol(p.x(), p.z());
            lowestDestroyedYByCol.merge(colKey, p.y(), Math::min);
            if (p.y() < minDestroyedY) {
                minDestroyedY = p.y();
            }
            if (p.y() <= (int) Math.floor(spec.origin().y())) {
                double hr = Math.hypot((p.x() + 0.5) - spec.origin().x(), (p.z() + 0.5) - spec.origin().z());
                if (hr > maxHorizCraterR) {
                    maxHorizCraterR = hr;
                }
            }
            VoxelMaterial mat = world.get(p.x(), p.y(), p.z());
            if ("sand".equals(mat.id())) {
                sandCount++;
            } else if (mat.blastResistance() >= 2.5f) {
                rockCount++;
            } else if (mat.solid()) {
                soilCount++;
            }
        }

        EjectaKind dominantEjecta = (sandCount > soilCount && sandCount > rockCount)
                ? EjectaKind.SAND
                : (rockCount > soilCount ? EjectaKind.RUBBLE : EjectaKind.SOIL);

        double actualRadius = Math.max(maxHorizCraterR, radii.craterRadiusSoil());
        double actualDepth = Math.max(0.0, Math.floor(spec.origin().y()) - minDestroyedY);

        // Contained deep-underground blasts produce a full 360-degree scorched/vitrified spherical shell
        // (floor, walls, AND ceiling!) with NO surface ejecta rim and NO surface grass scorch.
        if (!trace.breachedSurface()) {
            List<FloorAlteration> shellAlts = planUndergroundCavityShell(
                    world, spec, destroyedSet, actualRadius, isNuclear);
            return new GeologyResult(List.of(), shellAlts, List.of());
        }

        // 1. Surface crater floor vitrification, melt pool & charring
        List<FloorAlteration> floorAlts = planCraterFloor(
                world, spec, destroyedSet, lowestDestroyedYByCol,
                actualRadius, isNuclear && surfaceContact);

        // 2. Raised upturned ejecta rim for medium-to-nuclear craters
        List<RimPlacement> rimEjecta = planEjectaRim(
                world, spec, destroyedSet, lowestDestroyedYByCol,
                actualRadius, actualDepth, dominantEjecta, isNuclear);

        // 3. Patchy LOS-shadowed surface thermal scorch / dead grass ring (projects cleanly under airbursts!)
        List<SurfaceScorch> scorches = planSurfaceScorch(
                world, spec, radii, destroyedSet, actualRadius, isNuclear);

        return new GeologyResult(rimEjecta, floorAlts, scorches);
    }

    private static List<FloorAlteration> planCraterFloor(
            VoxelWorldView world,
            BlastSpec spec,
            Set<BlockCoord> destroyedSet,
            Map<Long, Integer> lowestDestroyedYByCol,
            double actualRadius,
            boolean nuclearMelt) {

        if (destroyedSet.isEmpty() || (spec.energyMJ() < 50.0 && !nuclearMelt)) {
            return List.of();
        }

        List<FloorAlteration> out = new ArrayList<>();
        Set<BlockCoord> visited = new HashSet<>();
        long seed = spec.seed() ^ 0x464C_4F4FL;
        double invR = 1.0 / Math.max(1.5, actualRadius);

        // Identify exposed floor blocks directly beneath excavated columns
        for (Map.Entry<Long, Integer> entry : lowestDestroyedYByCol.entrySet()) {
            int x = unpackColX(entry.getKey());
            int z = unpackColZ(entry.getKey());
            int floorY = entry.getValue() - 1;
            if (floorY < world.minY() || floorY > world.maxY() || !world.isLoaded(x, floorY, z)) {
                continue;
            }
            BlockCoord floorPos = new BlockCoord(x, floorY, z);
            if (!visited.add(floorPos) || destroyedSet.contains(floorPos)) {
                continue;
            }
            VoxelMaterial mat = world.get(x, floorY, z);
            if (!mat.solid() || mat.isIndestructible()) {
                continue;
            }

            double dx = (x + 0.5) - spec.origin().x();
            double dz = (z + 0.5) - spec.origin().z();
            double rNorm = Math.hypot(dx, dz) * invR;
            double n = CraterRaytracer.spatialNoise(x * 0.28, floorY * 0.28, z * 0.28, seed);
            double rJitter = CraterRaytracer.hash3(x, floorY, z, seed ^ 0x1337L);
            int delay = 0; // Floor melts & chars instantaneously inside the detonation fireball!

            if (nuclearMelt) {
                boolean isSand = "sand".equals(mat.id());
                if (rNorm < 0.26 + (n - 0.5) * 0.14) {
                    // Ground-zero thermal melt pool: obsidian crust + glowing magma + recessed lava pockets!
                    boolean safeForLava = isSurroundedBySolidAtLevel(world, destroyedSet, x, floorY, z);
                    if (safeForLava && rJitter < 0.18 && n > 0.42) {
                        out.add(new FloorAlteration(floorPos, FloorKind.MOLTEN_LAVA, delay));
                    } else if (rJitter < 0.46) {
                        out.add(new FloorAlteration(floorPos, FloorKind.MAGMA_CRUST, delay));
                    } else {
                        out.add(new FloorAlteration(floorPos, FloorKind.VITRIFIED_OBSIDIAN, delay));
                    }
                } else if (rNorm < 0.62 + (n - 0.5) * 0.18) {
                    if (isSand && rJitter < 0.52) {
                        out.add(new FloorAlteration(floorPos, FloorKind.TRINITITE_GLASS, delay));
                    } else if (rJitter < 0.48) {
                        out.add(new FloorAlteration(floorPos, FloorKind.VITRIFIED_OBSIDIAN, delay));
                    } else if (rJitter < 0.68) {
                        out.add(new FloorAlteration(floorPos, FloorKind.MAGMA_CRUST, delay));
                    } else {
                        out.add(new FloorAlteration(floorPos, FloorKind.CHARRED_ROCK, delay));
                    }
                } else if (n > 0.32) {
                    FloorKind wallKind = mat.blastResistance() < 1.5f ? FloorKind.SCORCHED_SOIL : FloorKind.CHARRED_ROCK;
                    out.add(new FloorAlteration(floorPos, wallKind, delay));
                }
            } else if (spec.profile().thermalFraction() <= 0.0) {
                // Pure kinetic impact: mechanical fracturing & churned soil/rubble without burning or charring
                if (rNorm < 0.88 && n > 0.30) {
                    FloorKind kind = mat.blastResistance() < 1.5f
                            ? FloorKind.SCORCHED_SOIL
                            : FloorKind.CRACKED_RUBBLE;
                    out.add(new FloorAlteration(floorPos, kind, delay));
                }
            } else {
                // Conventional HE / Napalm / Thermobaric: charred dirt & cracked rubble lining (no lava)
                if (rNorm < 0.85 && n > 0.34) {
                    FloorKind kind = mat.blastResistance() < 1.5f
                            ? FloorKind.SCORCHED_SOIL
                            : (rJitter < 0.35 ? FloorKind.CHARRED_ROCK : FloorKind.CRACKED_RUBBLE);
                    out.add(new FloorAlteration(floorPos, kind, delay));
                }
            }
        }

        out.sort(Comparator.comparingInt(FloorAlteration::delayTicks));
        return out;
    }

    /**
     * Lines ALL exposed inner surfaces of a contained subterranean spherical blast cavity —
     * floor, side walls, AND ceiling — with scorched rock/soil (conventional HE) or vitrified
     * obsidian, magma crust, charred basalt, and bottom-pooled lava (nuclear).
     */
    private static List<FloorAlteration> planUndergroundCavityShell(
            VoxelWorldView world,
            BlastSpec spec,
            Set<BlockCoord> destroyedSet,
            double actualRadius,
            boolean nuclearMelt) {

        if (destroyedSet.isEmpty() || (spec.energyMJ() < 40.0 && !nuclearMelt)) {
            return List.of();
        }

        List<FloorAlteration> out = new ArrayList<>();
        Set<BlockCoord> visited = new HashSet<>();
        long seed = spec.seed() ^ 0x5348_454CL;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        double oy = spec.origin().y();
        double invR = 1.0 / Math.max(2.0, actualRadius);

        for (BlockCoord carved : destroyedSet) {
            for (int[] d : dirs) {
                int x = carved.x() + d[0];
                int y = carved.y() + d[1];
                int z = carved.z() + d[2];
                if (y < world.minY() || y > world.maxY() || !world.isLoaded(x, y, z)) {
                    continue;
                }
                BlockCoord shellPos = new BlockCoord(x, y, z);
                if (destroyedSet.contains(shellPos) || !visited.add(shellPos)) {
                    continue;
                }
                VoxelMaterial mat = world.get(x, y, z);
                if (!mat.solid() || mat.isIndestructible()) {
                    continue;
                }

                double dyNorm = ((y + 0.5) - oy) * invR;
                double n = CraterRaytracer.spatialNoise(x * 0.28, y * 0.28, z * 0.28, seed);
                double rJitter = CraterRaytracer.hash3(x, y, z, seed ^ 0x2468L);
                boolean isFloor = d[1] < 0 && dyNorm < -0.20;

                if (nuclearMelt) {
                    boolean isSand = "sand".equals(mat.id());
                    if (isFloor && rJitter < 0.16 && n > 0.42
                            && isSurroundedBySolidAtLevel(world, destroyedSet, x, y, z)) {
                        // Molten lava pools strictly on the lower floor of the sphere (never dripping from ceiling!)
                        out.add(new FloorAlteration(shellPos, FloorKind.MOLTEN_LAVA, 0));
                    } else if (isSand && rJitter < 0.48) {
                        out.add(new FloorAlteration(shellPos, FloorKind.TRINITITE_GLASS, 0));
                    } else if (rJitter < 0.48) {
                        out.add(new FloorAlteration(shellPos, FloorKind.VITRIFIED_OBSIDIAN, 0));
                    } else if (rJitter < 0.74) {
                        out.add(new FloorAlteration(shellPos, FloorKind.MAGMA_CRUST, 0));
                    } else {
                        out.add(new FloorAlteration(shellPos, FloorKind.CHARRED_ROCK, 0));
                    }
                } else {
                    // Conventional HE / bunker buster: scorched earth & charred rock across ALL walls and ceiling!
                    if (n > 0.14) {
                        FloorKind kind = mat.blastResistance() < 1.5f
                                ? FloorKind.SCORCHED_SOIL
                                : (rJitter < 0.56 ? FloorKind.CHARRED_ROCK : FloorKind.CRACKED_RUBBLE);
                        out.add(new FloorAlteration(shellPos, kind, 0));
                    }
                }
            }
        }
        return out;
    }

    private static List<RimPlacement> planEjectaRim(
            VoxelWorldView world,
            BlastSpec spec,
            Set<BlockCoord> destroyedSet,
            Map<Long, Integer> lowestDestroyedYByCol,
            double actualRadius,
            double actualDepth,
            EjectaKind dominantEjecta,
            boolean isNuclear) {

        if (!spec.destroysTerrain() || actualRadius < 2.2 || actualDepth < 1.0) {
            return List.of();
        }
        if (spec.burstGeometry() instanceof BurstGeometry.Airburst(double h) && h > actualRadius * 0.7) {
            return List.of();
        }

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());

        double innerR = actualRadius * 0.86;
        double outerR = actualRadius * 1.38;
        int scanR = (int) Math.ceil(outerR) + 1;
        // Smooth upturned lip height (~15% of depth, 1..2.4 blocks -> clean 1-2 block sloped berm, rare 3-block crest)
        double peakHeight = Math.max(1.0, Math.min(2.4, actualDepth * 0.15));
        long seed = spec.seed() ^ 0x5249_4D45L;

        List<RimPlacement> placements = new ArrayList<>();

        for (int dx = -scanR; dx <= scanR; dx++) {
            for (int dz = -scanR; dz <= scanR; dz++) {
                double r = Math.hypot(dx, dz);
                if (r < innerR || r > outerR) {
                    continue;
                }
                int x = ox + dx;
                int z = oz + dz;

                // Skip columns that were excavated inside the crater bowl itself
                if (lowestDestroyedYByCol.containsKey(packCol(x, z))) {
                    continue;
                }

                int surfaceY = findLocalSurfaceY(world, destroyedSet, x, z, oy);
                if (surfaceY == Integer.MIN_VALUE || Math.abs(surfaceY - oy) > 5) {
                    continue; // Don't stack dirt on tall roofs/cliffs or over water/trees
                }

                // Require a stable terrain footprint (avoid perching rim mounds on isolated 1-block riverbank pinnacles)
                if (!hasStableTerrainSupport(world, destroyedSet, x, surfaceY, z)) {
                    continue;
                }

                // Smooth asymmetric Gaussian lip peaking gently around ~1.08 * R,
                // using ONLY low-frequency continuous noise (zero chaotic single-block spikes!)
                double rNorm = r / actualRadius;
                double bandPos = (rNorm - 1.08) / (rNorm < 1.08 ? 0.15 : 0.24);
                double profile = Math.exp(-bandPos * bandPos);

                double nSmooth = CraterRaytracer.spatialNoise(x * 0.11, 0.5, z * 0.11, seed);
                double desiredH = peakHeight * profile * (0.72 + 0.48 * nSmooth);
                int layers = (int) Math.round(desiredH);
                if (layers <= 0) {
                    continue;
                }

                // Smooth inner-lip stepping: columns immediately bordering the excavated bowl step up
                // at most 1 block so the crater edge slopes smoothly instead of forming a sheer vertical cliff!
                boolean bordersCrater = lowestDestroyedYByCol.containsKey(packCol(x + 1, z))
                        || lowestDestroyedYByCol.containsKey(packCol(x - 1, z))
                        || lowestDestroyedYByCol.containsKey(packCol(x, z + 1))
                        || lowestDestroyedYByCol.containsKey(packCol(x, z - 1));
                if (bordersCrater && layers > 1) {
                    layers = 1;
                }

                double matRoll = CraterRaytracer.hash3(x, surfaceY, z, seed ^ 0x777L);
                VoxelMaterial groundMat = world.get(x, surfaceY, z);
                EjectaKind kind = chooseRimMaterial(groundMat, dominantEjecta, isNuclear, matRoll);
                // Rim throws up immediately as the crater forms at detonation!
                int delay = 0;

                for (int layer = 1; layer <= layers; layer++) {
                    int py = surfaceY + layer;
                    if (py > world.maxY() || !world.isLoaded(x, py, z)) {
                        break;
                    }
                    VoxelMaterial existing = world.get(x, py, z);
                    if (existing.isFluid() || (existing.solid() && !existing.isFragile())) {
                        break; // Stop cleanly if we hit a wall, cliff, or water!
                    }
                    placements.add(new RimPlacement(new BlockCoord(x, py, z), kind, delay));
                }
            }
        }

        placements.sort(Comparator.comparingInt(RimPlacement::delayTicks)
                .thenComparingInt(r -> r.pos().y()));
        return placements;
    }

    private static List<SurfaceScorch> planSurfaceScorch(
            VoxelWorldView world,
            BlastSpec spec,
            BlastRadii radii,
            Set<BlockCoord> destroyedSet,
            double actualRadius,
            boolean isNuclear) {

        if (spec.profile().thermalFraction() <= 0.0) {
            return List.of();
        }
        double scorchRadius;
        if (isNuclear) {
            scorchRadius = Math.min(spec.maxEffectRadiusBlocks() * 0.45,
                    Math.max(actualRadius * 2.15, radii.thermalIgnitionRadius() * 0.38));
        } else if (spec.profile().fieldType() == BlastProfile.FieldType.NAPALM_FIRE
                || spec.profile().overpressureMultiplier() >= 1.4) {
            scorchRadius = Math.min(spec.maxEffectRadiusBlocks() * 0.42,
                    Math.max(actualRadius * 2.0, radii.fireballRadius() * 2.8));
        } else if (spec.energyMJ() >= 100.0) {
            scorchRadius = Math.min(spec.maxEffectRadiusBlocks() * 0.35, actualRadius * 1.75);
        } else {
            return List.of();
        }

        if (scorchRadius < 2.0) {
            return List.of();
        }

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());
        // For airbursts, anchor surface lookup at the ground below the burst altitude!
        int groundRefY = spec.burstGeometry() instanceof BurstGeometry.Airburst(double h)
                ? (int) Math.floor(spec.origin().y() - h)
                : oy;
        int scanR = (int) Math.ceil(scorchRadius * 1.38);
        long seed = spec.seed() ^ 0x5343_4F52L;
        Vec3[] thermalSources = CraterRaytracer.fireballThermalSources(world, spec, radii);
        Vec3 losCore = thermalSources[0];
        Vec3 losCrown = thermalSources[1];
        double windAngle = (((spec.seed() >>> 16) & 0xFFFFL) / 65535.0) * Math.PI * 2.0;
        double windX = Math.cos(windAngle);
        double windZ = Math.sin(windAngle);

        List<SurfaceScorch> out = new ArrayList<>();

        for (int dx = -scanR; dx <= scanR; dx++) {
            for (int dz = -scanR; dz <= scanR; dz++) {
                double r = Math.hypot(dx, dz);
                if (r < actualRadius * 0.80 || r > scanR) {
                    continue;
                }
                int x = ox + dx;
                int z = oz + dz;

                double chunkFeather = world.loadedBoundaryFeather(x, z);
                if (chunkFeather <= 0.01) {
                    continue;
                }

                // Distance-amplified angular lobes, subtle downwind stretch, and multi-octave spatial noise
                // so the outer scorch ring feathers organically into surviving grass instead of a compass circle!
                double invR = 1.0 / Math.max(1.0, r);
                double windStretch = 1.0 + 0.14 * ((dx * windX + dz * windZ) * invR);
                double dirNoise = CraterRaytracer.spatialNoise(dx * invR * 2.4, 0.7, dz * invR * 2.4, seed ^ 0x3141L);
                double nLarge = CraterRaytracer.spatialNoise(x * 0.045, 0.5, z * 0.045, seed ^ 0x2718L);
                double localEdge = scorchRadius * windStretch * (0.72 + 0.56 * dirNoise + 0.24 * (nLarge - 0.5));
                if (r > localEdge) {
                    continue;
                }

                int surfaceY = findLocalSurfaceY(world, destroyedSet, x, z, groundRefY);
                if (surfaceY == Integer.MIN_VALUE) {
                    continue;
                }
                BlockCoord surfPos = new BlockCoord(x, surfaceY, z);
                if (destroyedSet.contains(surfPos)) {
                    continue;
                }

                VoxelMaterial mat = world.get(x, surfaceY, z);
                // Water-level ice is handled cleanly by WaterEvaporationPlanner; dry/glacial ice is never melted to water
                if ("ice".equals(mat.id()) || "packed_ice".equals(mat.id())) {
                    continue;
                }

                double bandFrac = Math.max(0.0, (r - actualRadius) / Math.max(1.0, localEdge - actualRadius));
                double nCoarse = CraterRaytracer.spatialNoise(x * 0.075, 0.5, z * 0.075, seed);
                double nMed = CraterRaytracer.spatialNoise(x * 0.19, 1.5, z * 0.19, seed ^ 0x7711L);
                double patch = 0.65 * nCoarse + 0.35 * nMed;
                double nFine = CraterRaytracer.hash3(x, groundRefY, z, seed ^ 0x999L);

                double killProb;
                if ("snow".equals(mat.id())) {
                    // Snow melts slightly more evenly than grass scorches, still tapering organically at outer edge
                    killProb = Math.pow(Math.max(0.0, 1.0 - bandFrac), 1.10) * (0.40 + 1.05 * patch);
                } else {
                    // True progressive noise gradient for grass/soil: heavy right on crater rim, rapidly
                    // opening into patchy surviving grass clumps across mid-range and sparse streaks further out.
                    double rimBoost = bandFrac < 0.14 ? (1.0 - bandFrac / 0.14) * 0.45 : 0.0;
                    double baseGrad = Math.pow(Math.max(0.0, 1.0 - bandFrac), 1.80);
                    killProb = Math.min(0.96, rimBoost + baseGrad * (0.20 + 1.15 * patch));
                }
                killProb *= chunkFeather;
                if (nFine > killProb) {
                    continue;
                }

                // Optical fireball-shadow check outside immediate rim: grass behind a bunker wall or steep ridge stays green,
                // while elevated nuclear fireball domes shine cleanly over low foreground houses and bumps!
                double vis = 1.0;
                if (r > actualRadius * 1.30) {
                    Vec3 target = new Vec3(x + 0.5, surfaceY + 1.15, z + 0.5);
                    vis = CraterRaytracer.thermalVisibilityFactor(world, losCore, losCrown, target);
                    if (vis <= 0.0) {
                        continue;
                    }
                    if (vis < 1.0 && nFine > killProb * vis) {
                        continue;
                    }
                }

                ScorchKind kind;
                if ("snow".equals(mat.id())) {
                    kind = ScorchKind.MELT_SNOW;
                } else if ("sand".equals(mat.id()) && isNuclear && bandFrac < 0.35 && nFine < 0.25) {
                    kind = ScorchKind.VITRIFY_SAND;
                } else if (bandFrac < 0.28 && nCoarse > 0.42) {
                    kind = ScorchKind.HEAVY_SCORCH;
                } else {
                    kind = ScorchKind.DEAD_GRASS;
                }

                // Organic clustered ground flash-fires across the scorched nuclear/thermobaric zone
                // (never sparse Fibonacci lines — realistic burning patches over exposed earth!)
                boolean igniteGround = false;
                if (isNuclear && kind != ScorchKind.MELT_SNOW && bandFrac < 0.72) {
                    double firePatch = CraterRaytracer.spatialNoise(x * 0.14 + 3.1, 0.5, z * 0.14 - 2.7, seed ^ 0xF1AE);
                    double fireProb = Math.pow(1.0 - bandFrac / 0.72, 1.15) * (firePatch > 0.44 ? 0.34 : 0.08) * vis * chunkFeather;
                    igniteGround = nFine < fireProb;
                }

                // Prompt thermal scorch & fire occur immediately at detonation (t = 0) for nuclear flashes!
                int delay = isNuclear ? 0 : BlastPhysics.shockwaveArrivalTicks(spec, r);
                out.add(new SurfaceScorch(surfPos, kind, igniteGround, delay));
            }
        }

        out.sort(Comparator.comparingInt(SurfaceScorch::delayTicks));
        return out;
    }

    private static boolean isSurroundedBySolidAtLevel(
            VoxelWorldView world, Set<BlockCoord> destroyed, int x, int y, int z) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            BlockCoord n = new BlockCoord(x + d[0], y, z + d[1]);
            if (destroyed.contains(n) || !world.get(n.x(), n.y(), n.z()).solid()) {
                return false;
            }
        }
        return world.get(x, y - 1, z).solid();
    }

    private static boolean isTerrainGround(VoxelMaterial m) {
        return m.solid() && !m.isFragile() && !m.flammable() && !m.isFluid() && !m.isIndestructible();
    }

    /**
     * Checks that {@code (x, y, z)} is supported underneath and has at least 2 adjacent solid terrain
     * neighbors at {@code y} or {@code y-1} so rim blocks never perch on overhanging edges or 1-block spikes.
     */
    private static boolean hasStableTerrainSupport(
            VoxelWorldView world, Set<BlockCoord> destroyed, int x, int y, int z) {
        if (y - 1 < world.minY() || destroyed.contains(new BlockCoord(x, y - 1, z))
                || !world.get(x, y - 1, z).solid()) {
            return false;
        }
        int supportedSides = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = x + d[0];
            int nz = z + d[1];
            if (!world.isLoaded(nx, y, nz)) {
                continue;
            }
            VoxelMaterial atY = world.get(nx, y, nz);
            VoxelMaterial belowY = world.get(nx, y - 1, nz);
            if ((!destroyed.contains(new BlockCoord(nx, y, nz)) && isTerrainGround(atY))
                    || (!destroyed.contains(new BlockCoord(nx, y - 1, nz)) && isTerrainGround(belowY))) {
                supportedSides++;
            }
        }
        return supportedSides >= 3;
    }

    /**
     * Finds the true solid terrain floor at {@code (x, z)}, passing straight through tree canopies
     * (leaves/logs), foliage, and wooden structures, and aborting if open water is hit first.
     */
    private static int findLocalSurfaceY(VoxelWorldView world, Set<BlockCoord> destroyed, int x, int z, int refY) {
        int top = Math.min(world.maxY() - 1, refY + 18);
        int bot = Math.max(world.minY() + 1, refY - 16);
        for (int y = top; y >= bot; y--) {
            if (!world.isLoaded(x, y, z)) {
                return Integer.MIN_VALUE;
            }
            BlockCoord cur = new BlockCoord(x, y, z);
            if (destroyed.contains(cur)) {
                continue;
            }
            VoxelMaterial mat = world.get(x, y, z);
            if (mat.isFluid()) {
                return Integer.MIN_VALUE; // Open water (river/lake/ocean) — never stack rim or scorch underwater!
            }
            if (isTerrainGround(mat)) {
                BlockCoord above = new BlockCoord(x, y + 1, z);
                VoxelMaterial aboveMat = world.get(x, y + 1, z);
                if (aboveMat.isFluid()) {
                    return Integer.MIN_VALUE;
                }
                if (destroyed.contains(above) || !isTerrainGround(aboveMat)) {
                    return y;
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    private static EjectaKind chooseRimMaterial(
            VoxelMaterial localGround, EjectaKind dominant, boolean isNuclear, double roll) {
        if ("sand".equals(localGround.id())) {
            return EjectaKind.SAND;
        }
        if (isNuclear && roll < 0.35) {
            return EjectaKind.SCORCHED_RUBBLE;
        }
        if (localGround.blastResistance() >= 2.5f) {
            return roll < 0.65 ? EjectaKind.RUBBLE : dominant;
        }
        return roll < 0.65 ? dominant : EjectaKind.SOIL;
    }

    private static long packCol(int x, int z) {
        return (((long) x) << 32) | (z & 0xFFFFFFFFL);
    }

    private static int unpackColX(long key) {
        return (int) (key >> 32);
    }

    private static int unpackColZ(long key) {
        return (int) key;
    }
}
