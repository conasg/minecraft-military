package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Thermal water-evaporation, frozen-water surface thawing, and maritime steam-plume classifier.
 *
 * <p>Solves Minecraft's broken fluid/ice blast artifacts via pure basin &amp; surface geometry:
 * <ul>
 *   <li><b>Shallow / confined water (depth &le; 2: fountains, village farm troughs, puddles):</b>
 *       Evaporates completely into air + white steam puffs inside the high-heat LOS zone.</li>
 *   <li><b>Small pond / lake (&le; 1,200 surface columns, depth &le; 8):</b> Untouched by distant blasts,
 *       boiled dry if a nuclear fireball detonates inside or overlapping it — producing a massive white steam cloud.</li>
 *   <li><b>Oceans &amp; large rivers (&gt; 1,200 columns or depth &gt; 8):</b> Zero water blocks removed;
 *       a detonation on/in it switches the plume into a Crossroads Baker white water-spray &amp; steam column.</li>
 *   <li><b>Water-level surface ice (frozen lakes/rivers/seas):</b> Thaws cleanly into flush
 *       {@code water} source blocks (never air holes!) across the ragged thermal melt zone, while
 *       elevated/mid-air ice, ice spikes, and glaciers are NEVER turned into falling water streams.</li>
 * </ul>
 */
public final class WaterEvaporationPlanner {

    private static final int SHALLOW_MAX_DEPTH = 2;
    private static final int SMALL_LAKE_MAX_DEPTH = 8;
    private static final int SMALL_LAKE_MAX_COLUMNS = 1_200;

    public record WaterResult(
            List<BlockCoord> evaporatedWaterBlocks,
            List<BlockCoord> meltedLakeIceBlocks,
            List<BlockCoord> steamEmitterPositions,
            boolean oceanOrLakeSteamPlume) {

        public static final WaterResult EMPTY = new WaterResult(List.of(), List.of(), List.of(), false);
    }

    private WaterEvaporationPlanner() {}

    /**
     * Classifies whether {@code (x, y, z)} is a surface {@code ice} block sitting flush on a body
     * of water (frozen lake, frozen river, or frozen ocean) as opposed to dry/elevated/mid-air ice
     * (ice spikes, glaciers, bridges, or hanging blocks).
     *
     * <p>An ice block is water-level if and only if:
     * <ol>
     *   <li>It is {@code "ice"} (NOT {@code "packed_ice"} / blue ice), AND</li>
     *   <li>The block directly underneath is {@code "water"}, OR the block underneath is solid
     *       (never air/non-solid!) AND at least one horizontal neighbor at the same {@code y} is
     *       {@code "water"} or {@code "ice"} resting directly on {@code "water"}.</li>
     * </ol>
     */
    public static boolean isWaterLevelIce(VoxelWorldView world, int x, int y, int z) {
        if (y <= world.minY() || y > world.maxY() || !world.isLoaded(x, y, z)) {
            return false;
        }
        if (!"ice".equals(world.get(x, y, z).id())) {
            return false;
        }
        if (!world.isLoaded(x, y - 1, z)) {
            return false;
        }
        VoxelMaterial below = world.get(x, y - 1, z);
        if ("water".equals(below.id())) {
            return true;
        }
        if (!below.solid()) {
            // Overhanging / mid-air ice: NEVER treat as water-level (must never melt into falling streams!)
            return false;
        }
        // Shallow frozen shoreline resting on dirt/sand/gravel right beside water or lake ice
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = x + d[0];
            int nz = z + d[1];
            if (!world.isLoaded(nx, y, nz)) {
                continue;
            }
            String nid = world.get(nx, y, nz).id();
            if ("water".equals(nid)) {
                return true;
            }
            if ("ice".equals(nid) && world.isLoaded(nx, y - 1, nz)
                    && "water".equals(world.get(nx, y - 1, nz).id())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Quick check at detonation origin: did this detonation occur directly on/in a substantial
     * body of water or frozen lake/sea so the client plume should shift to white steam/spray?
     */
    public static boolean isMaritimeDetonation(VoxelWorldView world, Vec3 origin) {
        int ox = (int) Math.floor(origin.x());
        int oy = (int) Math.floor(origin.y());
        int oz = (int) Math.floor(origin.z());
        int waterHits = 0;
        for (int dx = -3; dx <= 3; dx += 2) {
            for (int dz = -3; dz <= 3; dz += 2) {
                for (int dy = 1; dy >= -3; dy--) {
                    int y = oy + dy;
                    if (y >= world.minY() && y <= world.maxY() && world.isLoaded(ox + dx, y, oz + dz)) {
                        String id = world.get(ox + dx, y, oz + dz).id();
                        if ("water".equals(id) || isWaterLevelIce(world, ox + dx, y, oz + dz)) {
                            waterHits++;
                            break;
                        }
                    }
                }
            }
        }
        return waterHits >= 6;
    }

    public static WaterResult plan(VoxelWorldView world, BlastSpec spec) {
        return plan(world, spec, Set.of());
    }

    /**
     * Plans thermal water evaporation, clean thawing of frozen lake/river/ocean surface ice into
     * flush water blocks, and flash-vaporization of isolated shallow water blocks left unsupported
     * over a crater (never carving holes out of oceans or rivers).
     */
    public static WaterResult plan(VoxelWorldView world, BlastSpec spec, Set<BlockCoord> craterDestroyed) {
        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        boolean isNuclear = spec.profile().doubleFlash();
        boolean maritime = isMaritimeDetonation(world, spec.origin());

        double evapR;
        if (isNuclear) {
            evapR = Math.min(spec.maxEffectRadiusBlocks() * 0.55,
                    Math.max(radii.fireballRadius() * 2.2, radii.thermalIgnitionRadius() * 0.45));
        } else if (spec.profile().thermalFraction() >= 0.25) {
            evapR = Math.min(spec.maxEffectRadiusBlocks() * 0.4, Math.max(4.0, radii.fireballRadius() * 2.6));
        } else if (spec.energyMJ() >= 150.0) {
            evapR = Math.min(spec.maxEffectRadiusBlocks() * 0.3, Math.max(3.0, radii.fireballRadius() * 1.8));
        } else {
            evapR = 0.0;
        }

        // Frozen lake/river/sea ice thaws cleanly into flush water across the crater + thermal melt zone
        double iceMeltR;
        if (isNuclear) {
            iceMeltR = Math.min(spec.maxEffectRadiusBlocks() * 0.48,
                    Math.max(radii.craterRadiusSoil() * 2.2, radii.fireballRadius() * 2.5));
        } else if (spec.energyMJ() >= 50.0 || spec.profile().thermalFraction() >= 0.25) {
            iceMeltR = Math.min(spec.maxEffectRadiusBlocks() * 0.38,
                    Math.max(4.0, Math.max(radii.craterRadiusSoil() * 1.75, radii.fireballRadius() * 2.2)));
        } else {
            iceMeltR = 0.0;
        }

        // Cache basin classification per connected surface water component:
        // 1 = shallow/fountain, 2 = small lake/pond, 3 = ocean/large river
        Map<Long, Integer> basinClassCache = new HashMap<>();
        Set<BlockCoord> evaporatedSet = new HashSet<>();
        List<BlockCoord> evaporated = new ArrayList<>();
        Set<BlockCoord> meltedIceSet = new HashSet<>();
        List<BlockCoord> meltedIce = new ArrayList<>();
        List<BlockCoord> steamSpots = new ArrayList<>();
        boolean heavySteam = maritime;

        int ox = (int) Math.floor(spec.origin().x());
        int oy = (int) Math.floor(spec.origin().y());
        int oz = (int) Math.floor(spec.origin().z());
        int groundRefY = spec.burstGeometry() instanceof BurstGeometry.Airburst(double h)
                ? (int) Math.floor(spec.origin().y() - h)
                : oy;
        Vec3 losOrigin = spec.burstGeometry() instanceof BurstGeometry.Airburst
                ? spec.origin()
                : spec.origin().add(0.0, Math.min(5.0, Math.max(2.0, radii.fireballRadius() * 0.3)), 0.0);

        // 1. Thermal water evaporation for fountains/troughs & direct-hit small ponds
        if (evapR >= 2.0) {
            int scanR = (int) Math.ceil(evapR);

            for (int dx = -scanR; dx <= scanR; dx++) {
                for (int dz = -scanR; dz <= scanR; dz++) {
                    double r = Math.hypot(dx, dz);
                    if (r > evapR) {
                        continue;
                    }
                    int x = ox + dx;
                    int z = oz + dz;

                    int topWaterY = findTopWaterY(world, x, z, groundRefY);
                    if (topWaterY == Integer.MIN_VALUE) {
                        continue;
                    }

                    // Measure vertical water column depth (capped at SMALL_LAKE_MAX_DEPTH + 1)
                    int depth = 0;
                    while (depth <= SMALL_LAKE_MAX_DEPTH
                            && topWaterY - depth >= world.minY()
                            && world.isLoaded(x, topWaterY - depth, z)
                            && "water".equals(world.get(x, topWaterY - depth, z).id())) {
                        depth++;
                    }

                    if (depth > SMALL_LAKE_MAX_DEPTH) {
                        continue; // Deep water (ocean/deep lake) -> NEVER drain!
                    }

                    long colKey = packCol(x, z);
                    int basinClass = basinClassCache.getOrDefault(colKey, 0);
                    if (basinClass == 0) {
                        basinClass = classifyWaterBasin(world, x, topWaterY, z, basinClassCache);
                    }

                    if (basinClass == 3) {
                        continue; // Ocean / massive river -> NEVER create ugly water craters!
                    }

                    if (basinClass == 2) {
                        // Small lake / pond: ONLY evaporates if a nuclear fireball detonates inside/overlapping it!
                        if (!isNuclear || !maritime || r > radii.fireballRadius() * 1.65) {
                            continue;
                        }
                        heavySteam = true;
                    } else {
                        // Shallow fountain / village farm trough / puddle: check optical LOS & heat
                        double dist3D = Math.sqrt(dx * dx + dz * dz + Math.pow((topWaterY + 0.5) - spec.origin().y(), 2.0));
                        if (BlastPhysics.thermalFluenceJPerCm2(spec, dist3D) < 10.0) {
                            continue;
                        }
                        if (!CraterRaytracer.hasOpticalLineOfSight(world, losOrigin, new Vec3(x + 0.5, topWaterY + 1.1, z + 0.5))) {
                            continue;
                        }
                    }

                    for (int d = 0; d < depth; d++) {
                        BlockCoord wc = new BlockCoord(x, topWaterY - d, z);
                        if (evaporatedSet.add(wc)) {
                            evaporated.add(wc);
                        }
                    }
                    if (((x + z) & 1) == 0) {
                        steamSpots.add(new BlockCoord(x, topWaterY + 1, z));
                    }
                }
            }
        }

        // 2. Cleanly thaw water-level surface ice (frozen lakes, rivers, seas) into flush water blocks
        //    with an organic ragged melt edge — zero air holes and zero mid-air waterfall streams!
        if (iceMeltR >= 2.0) {
            int scanR = (int) Math.ceil(iceMeltR * 1.24);
            long iceSeed = spec.seed() ^ 0x1CE0_BA51L;
            double solidMeltCore = Math.max(3.0, Math.max(radii.craterRadiusSoil() * 1.15, radii.fireballRadius() * 1.35));

            for (int dx = -scanR; dx <= scanR; dx++) {
                for (int dz = -scanR; dz <= scanR; dz++) {
                    double r = Math.hypot(dx, dz);
                    if (r > scanR) {
                        continue;
                    }
                    int x = ox + dx;
                    int z = oz + dz;

                    int iceY = findTopWaterLevelIceY(world, x, z, groundRefY);
                    if (iceY == Integer.MIN_VALUE) {
                        continue;
                    }

                    double invR = 1.0 / Math.max(1.0, r);
                    double ang = CraterRaytracer.spatialNoise(dx * invR * 2.2, 0.5, dz * invR * 2.2, iceSeed);
                    double patch = CraterRaytracer.spatialNoise(x * 0.08, 0.5, z * 0.08, iceSeed ^ 0x4242L);
                    double localEdge = iceMeltR * (0.76 + 0.44 * ang + 0.16 * (patch - 0.5));
                    if (r > localEdge) {
                        continue;
                    }

                    // Solid melt inside core, ragged organic ice edge further out
                    if (r > solidMeltCore) {
                        double bandFrac = (r - solidMeltCore) / Math.max(1.0, localEdge - solidMeltCore);
                        double meltProb = Math.pow(Math.max(0.0, 1.0 - bandFrac), 1.25) * (0.35 + 1.10 * patch);
                        if (CraterRaytracer.hash3(x, iceY, z, iceSeed ^ 0x9911L) > meltProb) {
                            continue;
                        }
                    }

                    BlockCoord ic = new BlockCoord(x, iceY, z);
                    if (meltedIceSet.add(ic)) {
                        meltedIce.add(ic);
                        if (((x + z) & 3) == 0) {
                            steamSpots.add(new BlockCoord(x, iceY + 1, z));
                        }
                    }
                }
            }
        }

        // 3. Flash-vaporize ONLY small isolated puddles/fountains (never rivers or oceans!) if left
        //    hovering directly above an excavated crater block.
        if (!craterDestroyed.isEmpty()) {
            Map<Long, Integer> topDestroyedYByCol = new HashMap<>();
            for (BlockCoord c : craterDestroyed) {
                topDestroyedYByCol.merge(packCol(c.x(), c.z()), c.y(), Math::max);
            }
            for (Map.Entry<Long, Integer> e : topDestroyedYByCol.entrySet()) {
                int x = unpackX(e.getKey());
                int z = unpackZ(e.getKey());
                int y = e.getValue() + 1;
                if (y > world.maxY() || !world.isLoaded(x, y, z) || !"water".equals(world.get(x, y, z).id())) {
                    continue;
                }
                long colKey = packCol(x, z);
                int basinClass = basinClassCache.getOrDefault(colKey, 0);
                if (basinClass == 0) {
                    basinClass = classifyWaterBasin(world, x, y, z, basinClassCache);
                }
                if (basinClass == 3) {
                    continue; // Never delete ocean/river water blocks!
                }
                int removedInCol = 0;
                while (y <= world.maxY() && world.isLoaded(x, y, z)
                        && "water".equals(world.get(x, y, z).id())
                        && removedInCol < 4) {
                    BlockCoord wc = new BlockCoord(x, y, z);
                    if (evaporatedSet.add(wc)) {
                        evaporated.add(wc);
                    }
                    removedInCol++;
                    y++;
                }
                if (removedInCol > 0 && ((x + z) & 1) == 0) {
                    steamSpots.add(new BlockCoord(x, e.getValue() + removedInCol + 1, z));
                }
            }
        }

        if (evaporated.size() + meltedIce.size() >= 180) {
            heavySteam = true;
        }
        return new WaterResult(evaporated, meltedIce, steamSpots, heavySteam);
    }

    /**
     * Bounded BFS classifying the connected surface water body into:
     * 1 = shallow/fountain (<= 48 columns & max depth <= 2),
     * 2 = small lake/pond (<= 1200 columns & max depth <= 8),
     * 3 = ocean/large river (exceeds column or depth bounds).
     */
    private static int classifyWaterBasin(
            VoxelWorldView world, int startX, int waterY, int startZ, Map<Long, Integer> cache) {

        Queue<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        long startKey = packCol(startX, startZ);
        queue.add(startKey);
        visited.add(startKey);

        int maxDepthSeen = 1;
        boolean exceededLake = false;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        while (!queue.isEmpty()) {
            long key = queue.poll();
            int cx = unpackX(key);
            int cz = unpackZ(key);

            int d = 0;
            while (d <= SMALL_LAKE_MAX_DEPTH
                    && waterY - d >= world.minY()
                    && world.isLoaded(cx, waterY - d, cz)
                    && "water".equals(world.get(cx, waterY - d, cz).id())) {
                d++;
            }
            if (d > maxDepthSeen) {
                maxDepthSeen = d;
            }
            if (maxDepthSeen > SMALL_LAKE_MAX_DEPTH) {
                exceededLake = true;
                break;
            }

            for (int[] dir : dirs) {
                int nx = cx + dir[0];
                int nz = cz + dir[1];
                long nk = packCol(nx, nz);
                if (visited.contains(nk)) {
                    continue;
                }
                if (!world.isLoaded(nx, waterY, nz)) {
                    // Runs off into unloaded chunks -> treat as ocean/river so we never carve chunk-edge waterfalls!
                    exceededLake = true;
                    break;
                }
                if ("water".equals(world.get(nx, waterY, nz).id())) {
                    visited.add(nk);
                    if (visited.size() > SMALL_LAKE_MAX_COLUMNS) {
                        exceededLake = true;
                        break;
                    }
                    queue.add(nk);
                }
            }
            if (exceededLake) {
                break;
            }
        }

        int result = exceededLake ? 3
                : ((visited.size() <= 48 && maxDepthSeen <= SHALLOW_MAX_DEPTH) ? 1 : 2);
        for (long k : visited) {
            cache.put(k, result);
        }
        return result;
    }

    private static int findTopWaterY(VoxelWorldView world, int x, int z, int refY) {
        int top = Math.min(world.maxY() - 1, refY + 14);
        int bot = Math.max(world.minY(), refY - 14);
        for (int y = top; y >= bot; y--) {
            if (!world.isLoaded(x, y, z)) {
                return Integer.MIN_VALUE;
            }
            String id = world.get(x, y, z).id();
            if ("water".equals(id)) {
                return y;
            }
            if (world.get(x, y, z).solid()) {
                return Integer.MIN_VALUE; // Solid ground/roof above -> no open surface water here
            }
        }
        return Integer.MIN_VALUE;
    }

    private static int findTopWaterLevelIceY(VoxelWorldView world, int x, int z, int refY) {
        int top = Math.min(world.maxY() - 1, refY + 16);
        int bot = Math.max(world.minY() + 1, refY - 16);
        for (int y = top; y >= bot; y--) {
            if (!world.isLoaded(x, y, z)) {
                return Integer.MIN_VALUE;
            }
            VoxelMaterial mat = world.get(x, y, z);
            String id = mat.id();
            if ("snow".equals(id) || "ash".equals(id) || "fallout_ash".equals(id) || mat.isAir()) {
                continue; // Snow resting on top of a frozen lake doesn't hide the ice sheet underneath!
            }
            if ("ice".equals(id)) {
                return isWaterLevelIce(world, x, y, z) ? y : Integer.MIN_VALUE;
            }
            if (mat.solid() || mat.isFluid()) {
                return Integer.MIN_VALUE;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static long packCol(int x, int z) {
        return (((long) x) << 32) | (z & 0xFFFFFFFFL);
    }

    private static int unpackX(long key) {
        return (int) (key >> 32);
    }

    private static int unpackZ(long key) {
        return (int) key;
    }
}
