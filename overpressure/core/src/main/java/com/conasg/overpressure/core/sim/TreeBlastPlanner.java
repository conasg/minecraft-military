package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java whole-tree blast response planner.
 *
 * <p>Rather than letting noisy per-voxel fragile passes bite ragged holes out of individual trees,
 * this planner groups connected natural trees ({@code wood_log} trunks/branches + nearest-owned
 * {@code leaves} canopies) and assigns each whole tree one coherent physical fate driven by local
 * diffracted overpressure and distance-increasing spatial noise:
 * <ol>
 *   <li>{@link TreeFate#VAPORIZED}: entire tree disappears inside the excavated crater bowl (or inner
 *       core of non-thermal kinetic blasts).</li>
 *   <li>{@link TreeFate#CHARRED_STUMP}: closest surviving thermal-fireball trees sheared down to a
 *       jagged 1–2 block smoldering charred stump (no ash, scoured away by the shockwave).</li>
 *   <li>{@link TreeFate#CHARRED_TRUNK}: inner thermal-fireball zone — leaves &amp; branches blown off
 *       and surviving vertical trunk charred black ("charred twigs").</li>
 *   <li>{@link TreeFate#FELLED}: leaves/branches stripped, short stump left standing, and trunk logs
 *       laid horizontally along the terrain pointing radially away from ground zero (charred in the
 *       inner fireball zone, bark-stripped further out).</li>
 *   <li>{@link TreeFate#STRIPPED_TRUNK}: leaves and side branches removed and bark stripped off the
 *       surviving bare vertical trunk(s).</li>
 *   <li>{@link TreeFate#DEFOLIATED}: canopy leaves blown off cleanly, trunk and branches intact.</li>
 *   <li>{@link TreeFate#INTACT}: outside the noisy outer edge or shielded behind cover.</li>
 * </ol>
 */
public final class TreeBlastPlanner {

    public enum TreeFate {
        VAPORIZED,
        CHARRED_STUMP,
        CHARRED_TRUNK,
        FELLED,
        STRIPPED_TRUNK,
        DEFOLIATED,
        INTACT
    }

    public enum FallAxis {
        X,
        Z
    }

    /** A horizontal log block placed on terrain as part of a radially felled tree trunk. */
    public record FelledLogPlacement(BlockCoord targetPos, BlockCoord sourceLogPos, FallAxis axis, boolean charred) {}

    /** Complete scheduled blast transformation for one natural tree. */
    public record TreeAction(
            BlockCoord rootPos,
            TreeFate fate,
            int delayTicks,
            List<BlockCoord> blocksToRemove,
            List<BlockCoord> logsToStrip,
            List<BlockCoord> logsToChar,
            List<FelledLogPlacement> felledLogs) {}

    /** Result of whole-tree blast planning, including all claimed voxel coordinates to exempt from noisy chipping. */
    public record TreePlanResult(List<TreeAction> actions, Set<BlockCoord> claimedBlocks) {
        public static final TreePlanResult EMPTY = new TreePlanResult(List.of(), Set.of());
    }

    private static final int MAX_LOGS_PER_TREE = 320;
    private static final int MAX_LEAF_DISTANCE = 5;

    private static final int[] CARD_DX = {1, -1, 0, 0, 0, 0};
    private static final int[] CARD_DY = {0, 0, 1, -1, 0, 0};
    private static final int[] CARD_DZ = {0, 0, 0, 0, 1, -1};

    /** Blocks a tick at which the wind behind the shock wave strips one tree after another. */
    private static final double WIND_STRIPS = 8.0;

    private TreeBlastPlanner() {}

    /** Ticks until a tree that far away is bare: the shock wave has to get there, and then the wind behind it needs a moment. */
    static int strippedAfter(BlastSpec spec, double distance) {
        return BlastPhysics.shockwaveArrivalTicks(spec, distance) + (int) Math.round(distance / WIND_STRIPS);
    }

    /**
     * Scans resident chunks within the blast's tree-effect radius, identifies natural trees, and
     * computes coherent whole-tree blast actions sorted by shockwave arrival tick.
     */
    public static TreePlanResult plan(
            VoxelWorldView world,
            BlastSpec spec,
            WavefrontSolver wavefront,
            Set<BlockCoord> craterDestroyed) {

        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        double maxR = Math.min(
                spec.maxEffectRadiusBlocks(),
                Math.max(radii.craterRadiusSoil() * 3.0, radii.fragileGlassRadius() * 1.05));
        if (maxR < 3.0) {
            return TreePlanResult.EMPTY;
        }

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());
        int rInt = (int) Math.ceil(maxR);

        int minX = ox - rInt;
        int maxX = ox + rInt;
        int minY = Math.max(world.minY(), oy - Math.min(72, rInt));
        int maxY = Math.min(world.maxY(), oy + Math.min(84, rInt));
        int minZ = oz - rInt;
        int maxZ = oz + rInt;

        // 1. Discover connected WOOD_LOG components (natural trees only — excludes log-framed houses!)
        Set<BlockCoord> visitedLogs = new HashSet<>();
        List<RawTree> trees = new ArrayList<>();

        int minCX = minX >> 4, maxCX = maxX >> 4;
        int minSY = minY >> 4, maxSY = maxY >> 4;
        int minCZ = minZ >> 4, maxCZ = maxZ >> 4;
        double maxRSq = maxR * maxR;

        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                for (int sy = minSY; sy <= maxSY; sy++) {
                    if (!world.sectionMaybeHasFragile(cx, sy, cz) && !world.sectionMaybeHasFlammable(cx, sy, cz)) {
                        continue;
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
                                double dz = (z + 0.5) - spec.origin().z();
                                if (dx * dx + dz * dz > maxRSq) {
                                    continue;
                                }
                                if (!isLog(world, x, y, z)) {
                                    continue;
                                }
                                BlockCoord seedCoord = new BlockCoord(x, y, z);
                                if (!visitedLogs.add(seedCoord)) {
                                    continue;
                                }
                                RawTree candidate = collectLogComponent(world, seedCoord, visitedLogs);
                                if (candidate != null) {
                                    trees.add(candidate);
                                }
                            }
                        }
                    }
                }
            }
        }

        if (trees.isEmpty()) {
            return TreePlanResult.EMPTY;
        }

        // 2. Multi-source Voronoi BFS from all tree logs to assign each connected LEAF block cleanly
        //    to its nearest tree (prevents touching canopies in dense forests from half-stripping neighbors).
        assignCanopyLeaves(world, trees);

        // 3. Evaluate coherent whole-tree fate with physical overpressure shielding + distance-scaled organic noise.
        //    Track occupied landing tiles so neighboring tipped trees never stack/clip into each other.
        Set<BlockCoord> claimed = new HashSet<>(trees.size() * 48);
        for (RawTree tree : trees) {
            claimed.addAll(tree.logs);
            claimed.addAll(tree.leaves);
        }
        Set<BlockCoord> occupiedLanding = new HashSet<>(trees.size() * 12);
        List<TreeAction> actions = new ArrayList<>(trees.size());
        long seed = spec.seed() ^ 0x712E_B1A5L;
        double craterR = Math.max(2.0, radii.craterRadiusSoil());
        boolean hasSurfaceCrater = spec.profile().craterCoupling() > 0.0
                && !(spec.burstGeometry() instanceof BurstGeometry.Airburst);
        double craterCutR = hasSurfaceCrater ? radii.craterRadiusSoil() : 0.0;
        boolean hasThermalFireball = spec.profile().thermalFraction() > 0.01 && radii.fireballRadius() >= 2.0;
        double innerVapR = Math.max(craterR * 1.12, radii.fireballRadius() * 1.02);
        double stumpOuterR = hasThermalFireball
                ? Math.max(craterCutR * 1.32, innerVapR * 1.18)
                : innerVapR;
        double outerTreeR = Math.min(
                spec.maxEffectRadiusBlocks() * 0.94,
                Math.max(innerVapR * 2.8, radii.fragileGlassRadius() * 1.02));
        double bandSpan = Math.max(6.0, outerTreeR - innerVapR);

        for (RawTree tree : trees) {
            double rx = tree.rootCenterX - spec.origin().x();
            double rz = tree.rootCenterZ - spec.origin().z();
            double horizDist = Math.hypot(rx, rz);
            double dist3D = Math.sqrt(rx * rx + Math.pow(tree.minY + 2.0 - spec.origin().y(), 2.0) + rz * rz);

            // Sample diffracted overpressure at mid-trunk and upper-canopy so hills/bunkers shield trees cleanly
            double pTrunk = wavefront.sampleOverpressureKPa(tree.rootCenterX, tree.minY + 2.5, tree.rootCenterZ);
            double pCrown = wavefront.sampleOverpressureKPa(tree.rootCenterX, tree.maxY + 0.5, tree.rootCenterZ);
            double localP = Math.max(pTrunk, pCrown * 0.85);
            double openP = Math.max(1.0, BlastPhysics.peakOverpressureKPa(spec, Math.max(1.0, dist3D)));
            double coverTransmission = Math.max(0.0, Math.min(1.0, localP / openP));

            // Per-tree organic noise that grows progressively stronger further from ground zero
            double rawFrac = Math.max(0.0, Math.min(1.3, (horizDist - innerVapR) / bandSpan));
            double ux = horizDist > 1e-4 ? rx / horizDist : 1.0;
            double uz = horizDist > 1e-4 ? rz / horizDist : 0.0;
            double lobeNoise = CraterRaytracer.spatialNoise(ux * 2.2, 0.35, uz * 2.2, seed ^ 0x3311L) - 0.5;
            double treeRand = CraterRaytracer.hash3(tree.rootPos.x(), tree.rootPos.y(), tree.rootPos.z(), seed ^ 0x9922L) - 0.5;
            double tipRoll = CraterRaytracer.hash3(tree.rootPos.x(), tree.rootPos.y() + 17, tree.rootPos.z(), seed ^ 0xF311L);
            double stumpRoll = CraterRaytracer.hash3(tree.rootPos.x(), tree.rootPos.y() + 31, tree.rootPos.z(), seed ^ 0x57A1L);
            double noiseAmp = 0.08 + 0.32 * Math.min(1.0, rawFrac);
            double noiseShift = noiseAmp * (lobeNoise * 1.05 + treeRand * 0.85);

            // Only shift trees into milder tiers when genuinely shielded behind a steep mountain ridge
            // or bunker (coverTransmission < 0.28); rolling hills incur slight staircase drag in the
            // coarse wavefront grid and should still produce full felled and stripped-trunk zones!
            double shieldShift = coverTransmission < 0.28
                    ? ((0.28 - coverTransmission) / 0.28) * 0.55
                    : 0.0;
            double chunkFeather = world.loadedBoundaryFeather(tree.rootPos.x(), tree.rootPos.z());
            double boundaryShift = (1.0 - chunkFeather) * 0.85;
            double zoneFrac = ((horizDist - innerVapR) / bandSpan) + noiseShift + shieldShift + boundaryShift;

            boolean baseInCrater = (craterDestroyed != null && craterDestroyed.contains(tree.rootPos))
                    || (craterCutR > 0.0 && horizDist <= craterCutR * (0.92 + 0.08 * lobeNoise));
            TreeFate fate;
            boolean eligibleToTip = false;
            boolean charIfStandingOrFelled = false;
            double tipChance = 0.0;
            if (baseInCrater) {
                fate = TreeFate.VAPORIZED;
            } else if (horizDist <= stumpOuterR * (0.98 + 0.14 * lobeNoise)) {
                fate = hasThermalFireball ? TreeFate.CHARRED_STUMP : TreeFate.VAPORIZED;
            } else if (localP < 8.0 || zoneFrac > 1.0) {
                fate = TreeFate.INTACT;
            } else if (zoneFrac <= 0.35 && localP >= 38.0) {
                // Inner blowdown & fireball zone: tips radially on flat ground, otherwise charred/stripped snag
                charIfStandingOrFelled = hasThermalFireball;
                fate = TreeFate.FELLED;
                eligibleToTip = true;
                tipChance = 1.0;
            } else if (hasThermalFireball && zoneFrac <= 0.42 && localP >= 24.0) {
                // Fireball thermal edge: bare standing charred trunks ("charred twigs") with tapering tip chance
                charIfStandingOrFelled = true;
                fate = TreeFate.CHARRED_TRUNK;
                double innerProgress = Math.max(0.0, Math.min(1.0, (zoneFrac - 0.35) / 0.07));
                tipChance = 0.42 * (1.0 - 0.40 * innerProgress);
                eligibleToTip = tipRoll < tipChance;
            } else if (zoneFrac <= 0.72 && localP >= 18.0) {
                // Mid blast wind: bark-stripped trunks with tapering chance to tip over on flat ground
                fate = TreeFate.STRIPPED_TRUNK;
                double midStart = hasThermalFireball ? 0.42 : 0.35;
                double midSpan = Math.max(0.10, 0.72 - midStart);
                double midProgress = Math.max(0.0, Math.min(1.0, (zoneFrac - midStart) / midSpan));
                tipChance = (hasThermalFireball ? 0.28 : 0.42) * (1.0 - 0.65 * midProgress);
                eligibleToTip = tipRoll < tipChance;
            } else {
                fate = TreeFate.DEFOLIATED;
            }

            if (fate == TreeFate.INTACT) {
                continue;
            }

            int delayTicks = strippedAfter(spec, dist3D);
            List<BlockCoord> toRemove = new ArrayList<>();
            List<BlockCoord> logsToStrip = new ArrayList<>();
            List<BlockCoord> logsToChar = new ArrayList<>();
            List<FelledLogPlacement> felled = List.of();

            if (eligibleToTip) {
                int stumpHeight = 1;
                List<FelledLogPlacement> candidateFell = planFelledTrunkOnFlatGround(
                        world, tree, stumpHeight, ux, uz, charIfStandingOrFelled,
                        craterDestroyed, claimed, occupiedLanding);
                if (!candidateFell.isEmpty()) {
                    fate = TreeFate.FELLED;
                    felled = candidateFell;
                    for (FelledLogPlacement p : felled) {
                        occupiedLanding.add(p.targetPos());
                    }
                    int stumpTopY = tree.minY + stumpHeight - 1;
                    toRemove.addAll(tree.leaves);
                    for (BlockCoord log : tree.logs) {
                        boolean isStump = log.y() <= stumpTopY && tree.trunkColumns.contains(packCol(log.x(), log.z()));
                        if (isStump) {
                            if (charIfStandingOrFelled) {
                                logsToChar.add(log);
                            } else {
                                logsToStrip.add(log);
                            }
                        } else {
                            toRemove.add(log);
                        }
                    }
                } else {
                    // Not enough flat, clear ground to tip onto (steep slope, cliff, water, or blocked):
                    // gracefully keep as a bare standing charred or stripped trunk instead of a stump with no log!
                    fate = charIfStandingOrFelled ? TreeFate.CHARRED_TRUNK : TreeFate.STRIPPED_TRUNK;
                }
            }

            if (fate != TreeFate.FELLED) {
                switch (fate) {
                    case VAPORIZED -> {
                        toRemove.addAll(tree.leaves);
                        toRemove.addAll(tree.logs);
                    }
                    case CHARRED_STUMP -> {
                        toRemove.addAll(tree.leaves);
                        int stumpHeight = stumpRoll < 0.45 ? 2 : 1;
                        int stumpTopY = tree.minY + stumpHeight - 1;
                        for (BlockCoord log : tree.logs) {
                            boolean isStump = log.y() <= stumpTopY
                                    && tree.trunkColumns.contains(packCol(log.x(), log.z()));
                            if (isStump) {
                                logsToChar.add(log);
                            } else {
                                toRemove.add(log);
                            }
                        }
                    }
                    case CHARRED_TRUNK -> {
                        toRemove.addAll(tree.leaves);
                        for (BlockCoord log : tree.logs) {
                            if (tree.trunkColumns.contains(packCol(log.x(), log.z()))) {
                                logsToChar.add(log);
                            } else {
                                toRemove.add(log);
                            }
                        }
                    }
                    case DEFOLIATED -> {
                        toRemove.addAll(tree.leaves);
                    }
                    case STRIPPED_TRUNK -> {
                        toRemove.addAll(tree.leaves);
                        for (BlockCoord log : tree.logs) {
                            if (tree.trunkColumns.contains(packCol(log.x(), log.z()))) {
                                logsToStrip.add(log);
                            } else {
                                toRemove.add(log);
                            }
                        }
                    }
                    case FELLED, INTACT -> {}
                }
            }

            if (!toRemove.isEmpty() || !logsToStrip.isEmpty() || !logsToChar.isEmpty() || !felled.isEmpty()) {
                actions.add(new TreeAction(tree.rootPos, fate, delayTicks, toRemove, logsToStrip, logsToChar, felled));
            }
        }

        actions.sort(Comparator.comparingInt(TreeAction::delayTicks));
        return new TreePlanResult(actions, claimed);
    }

    /**
     * Attempts to rotate the tree's stripped vertical trunk 90 degrees onto reasonably flat, clear
     * terrain pointing away from the blast along the dominant cardinal axis ({@code ±X} or {@code ±Z})
     * so logs connect end-to-end as a continuous fallen trunk rather than a diagonal checkerboard.
     *
     * <p>Returns an empty list if there is not enough flat, unobstructed ground for at least 3 blocks
     * (or 75% of the trunk's length), allowing the caller to fall back cleanly to {@link TreeFate#STRIPPED_TRUNK}.
     */
    private static List<FelledLogPlacement> planFelledTrunkOnFlatGround(
            VoxelWorldView world,
            RawTree tree,
            int stumpHeight,
            double ux,
            double uz,
            boolean charred,
            Set<BlockCoord> craterDestroyed,
            Set<BlockCoord> treeOwned,
            Set<BlockCoord> occupiedLanding) {

        int trunkHeight = Math.max(1, tree.maxTrunkY - tree.minY + 1);
        int desiredLen = Math.min(10, Math.max(3, trunkHeight - stumpHeight));
        if (trunkHeight < 4) {
            return List.of();
        }

        // Tip strictly along the dominant cardinal direction away from the blast so every rotated log
        // joins cleanly end-to-end with matching AXIS (X or Z)!
        FallAxis axis = Math.abs(ux) >= Math.abs(uz) ? FallAxis.X : FallAxis.Z;
        int dirX = axis == FallAxis.X ? (ux >= 0.0 ? 1 : -1) : 0;
        int dirZ = axis == FallAxis.Z ? (uz >= 0.0 ? 1 : -1) : 0;

        // Collect the outward-facing base columns of the trunk (1 column for 1x1 trees, 2 columns for 2x2 mega-trees)
        List<int[]> baseLeadingCols = findLeadingTrunkColumns(tree, dirX, dirZ);
        if (baseLeadingCols.isEmpty()) {
            return List.of();
        }

        int minRequiredLen = Math.max(3, (int) Math.ceil(desiredLen * 0.75));
        List<FelledLogPlacement> placements = new ArrayList<>(desiredLen * baseLeadingCols.size());
        Set<BlockCoord> placedSet = new HashSet<>(desiredLen * baseLeadingCols.size() * 2);

        for (int[] col : baseLeadingCols) {
            int startX = col[0];
            int startZ = col[1];
            int baseY = tree.minY;
            int minRestY = Integer.MAX_VALUE;
            int maxRestY = Integer.MIN_VALUE;
            int prevY = baseY;
            List<FelledLogPlacement> colPlacements = new ArrayList<>(desiredLen);

            for (int step = 1; step <= desiredLen; step++) {
                int tx = startX + dirX * step;
                int tz = startZ + dirZ * step;
                if (!world.isLoaded(tx, baseY, tz)) {
                    break;
                }

                // Require reasonably flat ground within ±1 block of the tree's base elevation (no cliff-climbing or chasm-bridging)
                int restY = findFlatRestGroundY(world, tx, baseY, tz, craterDestroyed, treeOwned, occupiedLanding);
                if (restY == Integer.MIN_VALUE) {
                    break;
                }
                if (Math.abs(restY - prevY) > 1) {
                    break;
                }
                int nextMin = Math.min(minRestY, restY);
                int nextMax = Math.max(maxRestY, restY);
                if (nextMax - nextMin > 1) {
                    // Ground must stay flat within a 1-block elevation band across the whole fallen trunk!
                    break;
                }

                BlockCoord target = new BlockCoord(tx, restY, tz);
                if (occupiedLanding.contains(target) || !placedSet.add(target)) {
                    break;
                }
                colPlacements.add(new FelledLogPlacement(target, tree.sampleTrunkLog, axis, charred));
                minRestY = nextMin;
                maxRestY = nextMax;
                prevY = restY;
            }

            if (colPlacements.size() < minRequiredLen) {
                return List.of(); // Insufficient flat ground for a clean tip-over
            }
            placements.addAll(colPlacements);
        }

        return placements;
    }

    /**
     * Finds the leading-edge base column(s) of {@code tree} facing {@code (dirX, dirZ)} so a 1x1
     * tree tips as a 1-wide trunk and a 2x2 mega-tree tips cleanly as a 2-wide fallen trunk.
     */
    private static List<int[]> findLeadingTrunkColumns(RawTree tree, int dirX, int dirZ) {
        int bestProj = Integer.MIN_VALUE;
        for (long key : tree.trunkColumns) {
            int cx = unpackColX(key);
            int cz = unpackColZ(key);
            int proj = cx * dirX + cz * dirZ;
            if (proj > bestProj) {
                bestProj = proj;
            }
        }
        List<int[]> cols = new ArrayList<>(2);
        for (long key : tree.trunkColumns) {
            int cx = unpackColX(key);
            int cz = unpackColZ(key);
            if (cx * dirX + cz * dirZ == bestProj) {
                cols.add(new int[]{cx, cz});
            }
        }
        return cols;
    }

    private static int findFlatRestGroundY(
            VoxelWorldView world,
            int x,
            int baseY,
            int z,
            Set<BlockCoord> craterDestroyed,
            Set<BlockCoord> treeOwned,
            Set<BlockCoord> occupiedLanding) {
        // Strict flat-ground search: only accept resting elevation within [baseY - 1 .. baseY + 1]
        int topSearch = Math.min(world.maxY() - 1, baseY + 1);
        int botSearch = Math.max(world.minY() + 1, baseY - 1);

        for (int y = topSearch; y >= botSearch; y--) {
            BlockCoord pos = new BlockCoord(x, y, z);
            BlockCoord below = new BlockCoord(x, y - 1, z);
            if (occupiedLanding.contains(pos) || !isPassableForFallenLog(world, pos, craterDestroyed, treeOwned)) {
                continue;
            }
            // Also require air/passable headroom directly above the resting log so it doesn't wedge under a ceiling/bunker
            if (y + 1 <= world.maxY() && world.isLoaded(x, y + 1, z)) {
                BlockCoord above = new BlockCoord(x, y + 1, z);
                if (!isPassableForFallenLog(world, above, craterDestroyed, treeOwned)) {
                    continue;
                }
            }
            VoxelMaterial belowMat = world.get(below.x(), below.y(), below.z());
            if (belowMat.isFluid()) {
                return Integer.MIN_VALUE; // Do not bridge across rivers/lakes
            }
            boolean belowSolidGround = belowMat.solid()
                    && !belowMat.isFragile()
                    && !"leaves".equals(belowMat.id())
                    && !"wood_log".equals(belowMat.id())
                    && !"ice".equals(belowMat.id())
                    && (craterDestroyed == null || !craterDestroyed.contains(below));
            if (belowSolidGround) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isPassableForFallenLog(
            VoxelWorldView world,
            BlockCoord pos,
            Set<BlockCoord> craterDestroyed,
            Set<BlockCoord> treeOwned) {
        if (craterDestroyed != null && craterDestroyed.contains(pos)) {
            return true;
        }
        if (treeOwned != null && treeOwned.contains(pos)) {
            return true;
        }
        VoxelMaterial mat = world.get(pos.x(), pos.y(), pos.z());
        if (mat.isAir()) {
            return true;
        }
        if (mat.isFluid()) {
            return false;
        }
        return "tall_grass".equals(mat.id())
                || "leaves".equals(mat.id())
                || "snow".equals(mat.id())
                || "ash".equals(mat.id())
                || "fallout_ash".equals(mat.id());
    }

    private static RawTree collectLogComponent(
            VoxelWorldView world, BlockCoord start, Set<BlockCoord> visitedLogs) {
        List<BlockCoord> logs = new ArrayList<>(16);
        ArrayDeque<BlockCoord> queue = new ArrayDeque<>();
        queue.add(start);
        logs.add(start);

        int minX = start.x(), maxX = start.x();
        int minY = start.y(), maxY = start.y();
        int minZ = start.z(), maxZ = start.z();

        while (!queue.isEmpty() && logs.size() < MAX_LOGS_PER_TREE) {
            BlockCoord cur = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        int nx = cur.x() + dx;
                        int ny = cur.y() + dy;
                        int nz = cur.z() + dz;
                        if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                            continue;
                        }
                        if (!isLog(world, nx, ny, nz)) {
                            continue;
                        }
                        BlockCoord next = new BlockCoord(nx, ny, nz);
                        if (visitedLogs.add(next)) {
                            logs.add(next);
                            queue.add(next);
                            if (nx < minX) minX = nx;
                            if (nx > maxX) maxX = nx;
                            if (ny < minY) minY = ny;
                            if (ny > maxY) maxY = ny;
                            if (nz < minZ) minZ = nz;
                            if (nz > maxZ) maxZ = nz;
                            if (logs.size() >= MAX_LOGS_PER_TREE) {
                                break;
                            }
                        }
                    }
                }
            }
        }

        int height = maxY - minY + 1;
        if (height < 3) {
            return null; // Fallen log or decorative post, not a standing tree
        }

        // Identify base trunk columns (1x1 or 2x2 root columns at the bottom of the tree)
        Set<Long> trunkColumns = new HashSet<>();
        double rootSumX = 0.0;
        double rootSumZ = 0.0;
        int rootCount = 0;
        BlockCoord rootPos = start;
        boolean rootedOnNaturalSoil = false;

        for (BlockCoord log : logs) {
            if (log.y() <= minY + 1) {
                trunkColumns.add(packCol(log.x(), log.z()));
            }
            if (log.y() == minY) {
                rootSumX += log.x() + 0.5;
                rootSumZ += log.z() + 0.5;
                rootCount++;
                rootPos = log;
                if (log.y() - 1 >= world.minY()) {
                    VoxelMaterial under = world.get(log.x(), log.y() - 1, log.z());
                    String uid = under.id();
                    if ("dirt".equals(uid) || "sand".equals(uid) || "snow".equals(uid)) {
                        rootedOnNaturalSoil = true;
                    }
                }
            }
        }
        if (rootCount == 0) {
            return null;
        }

        // Check nearby leaves around the log component to distinguish natural trees from wooden log buildings
        int adjacentLeaves = 0;
        for (BlockCoord log : logs) {
            for (int d = 0; d < 6; d++) {
                int nx = log.x() + CARD_DX[d];
                int ny = log.y() + CARD_DY[d];
                int nz = log.z() + CARD_DZ[d];
                if (ny >= world.minY() && ny <= world.maxY() && world.isLoaded(nx, ny, nz)
                        && isLeaves(world, nx, ny, nz)) {
                    adjacentLeaves++;
                    if (adjacentLeaves >= 3) {
                        break;
                    }
                }
            }
            if (adjacentLeaves >= 3) {
                break;
            }
        }

        int spanX = maxX - minX + 1;
        int spanZ = maxZ - minZ + 1;
        boolean looksLikeNaturalTree = adjacentLeaves >= 3
                || (rootedOnNaturalSoil && height >= 4 && spanX <= 5 && spanZ <= 5 && rootCount <= 4);
        if (!looksLikeNaturalTree) {
            return null;
        }

        int maxTrunkY = minY;
        BlockCoord sampleTrunkLog = rootPos;
        for (BlockCoord log : logs) {
            if (trunkColumns.contains(packCol(log.x(), log.z())) && log.y() > maxTrunkY) {
                maxTrunkY = log.y();
                sampleTrunkLog = log;
            }
        }

        return new RawTree(
                rootPos,
                sampleTrunkLog,
                rootSumX / rootCount,
                rootSumZ / rootCount,
                minY,
                maxY,
                maxTrunkY,
                logs,
                trunkColumns);
    }

    private static void assignCanopyLeaves(VoxelWorldView world, List<RawTree> trees) {
        record LeafStep(BlockCoord pos, int treeIndex, int dist) {}

        ArrayDeque<LeafStep> queue = new ArrayDeque<>();
        Map<BlockCoord, Integer> owner = new HashMap<>(trees.size() * 64);

        // Seed simultaneous BFS from every log of every discovered tree
        for (int ti = 0; ti < trees.size(); ti++) {
            RawTree tree = trees.get(ti);
            for (BlockCoord log : tree.logs) {
                for (int d = 0; d < 6; d++) {
                    int nx = log.x() + CARD_DX[d];
                    int ny = log.y() + CARD_DY[d];
                    int nz = log.z() + CARD_DZ[d];
                    if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                        continue;
                    }
                    if (isLeaves(world, nx, ny, nz)) {
                        BlockCoord lc = new BlockCoord(nx, ny, nz);
                        if (owner.putIfAbsent(lc, ti) == null) {
                            tree.leaves.add(lc);
                            queue.add(new LeafStep(lc, ti, 1));
                        }
                    }
                }
            }
        }

        while (!queue.isEmpty()) {
            LeafStep cur = queue.poll();
            if (cur.dist >= MAX_LEAF_DISTANCE) {
                continue;
            }
            RawTree tree = trees.get(cur.treeIndex);
            for (int d = 0; d < 6; d++) {
                int nx = cur.pos.x() + CARD_DX[d];
                int ny = cur.pos.y() + CARD_DY[d];
                int nz = cur.pos.z() + CARD_DZ[d];
                if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                    continue;
                }
                if (!isLeaves(world, nx, ny, nz)) {
                    continue;
                }
                BlockCoord next = new BlockCoord(nx, ny, nz);
                if (owner.putIfAbsent(next, cur.treeIndex) == null) {
                    tree.leaves.add(next);
                    queue.add(new LeafStep(next, cur.treeIndex, cur.dist + 1));
                }
            }
        }
    }

    private static boolean isLog(VoxelWorldView world, int x, int y, int z) {
        return "wood_log".equals(world.get(x, y, z).id());
    }

    private static boolean isLeaves(VoxelWorldView world, int x, int y, int z) {
        return "leaves".equals(world.get(x, y, z).id());
    }

    private static long packCol(int x, int z) {
        return (((long) x) << 32) | (z & 0xFFFF_FFFFL);
    }

    private static int unpackColX(long key) {
        return (int) (key >> 32);
    }

    private static int unpackColZ(long key) {
        return (int) key;
    }

    private static final class RawTree {
        final BlockCoord rootPos;
        final BlockCoord sampleTrunkLog;
        final double rootCenterX;
        final double rootCenterZ;
        final int minY;
        final int maxY;
        final int maxTrunkY;
        final List<BlockCoord> logs;
        final Set<Long> trunkColumns;
        final List<BlockCoord> leaves = new ArrayList<>();

        RawTree(
                BlockCoord rootPos,
                BlockCoord sampleTrunkLog,
                double rootCenterX,
                double rootCenterZ,
                int minY,
                int maxY,
                int maxTrunkY,
                List<BlockCoord> logs,
                Set<Long> trunkColumns) {
            this.rootPos = rootPos;
            this.sampleTrunkLog = sampleTrunkLog;
            this.rootCenterX = rootCenterX;
            this.rootCenterZ = rootCenterZ;
            this.minY = minY;
            this.maxY = maxY;
            this.maxTrunkY = maxTrunkY;
            this.logs = logs;
            this.trunkColumns = trunkColumns;
        }
    }
}
