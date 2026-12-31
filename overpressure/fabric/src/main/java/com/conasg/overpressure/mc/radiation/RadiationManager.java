package com.conasg.overpressure.mc.radiation;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.mc.OverpressureConfig;
import com.conasg.overpressure.mc.api.OverpressureEvents;
import com.conasg.overpressure.mc.api.OverpressureEvents.BlastModificationKind;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.api.RadiationSource;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import com.conasg.overpressure.mc.network.RadiationDebugPayload;
import com.conasg.overpressure.mc.network.RadiationStatePayload;
import com.conasg.overpressure.mc.world.BlockMaterialMapper;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Block- and item-based radiation manager supporting:
 * <ul>
 *   <li>World-persistent arbitrary radioactive blocks via {@link RadiationSavedData} (no BlockEntities).</li>
 *   <li>Inherent radioactive block &amp; item registries for downstream mods (Uranium Ore, centrifuges, warhead cores).</li>
 *   <li>Strict optical LOS shielding (any solid block in the way blocks radiation damage; burying cleans exposure).</li>
 *   <li>Gradual exposure tick damage (reduced by Iodine &amp; CBRN armor) without applying {@code Irradiated}.</li>
 *   <li>Live telemetry sync to clients for ionizing screen speckles, Geiger clicks, directional cleanup, and debug outlines.</li>
 * </ul>
 */
public final class RadiationManager {

    private static final int EXPOSURE_INTERVAL_TICKS = 10; // evaluate twice per second
    private static final int DECAY_INTERVAL_TICKS = 40;    // decay once every 2 seconds
    private static final int EXPOSURE_RADIUS = 12;
    private static final int INHERENT_SCAN_RADIUS = 10;
    private static final int DEBUG_SYNC_RADIUS = 44;
    /** Dynamic blocks above this threshold drop stackable Contaminated Rubble when mined in Survival. */
    private static final float CONTAMINATED_DROP_THRESHOLD_USV_H = 100.0f;

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final Map<Block, Float> INHERENT_BLOCKS = new ConcurrentHashMap<>();
    private static final Map<TagKey<Block>, Float> INHERENT_BLOCK_TAGS = new ConcurrentHashMap<>();
    private static final Map<Item, Float> RADIOACTIVE_ITEMS = new ConcurrentHashMap<>();
    private static final Map<TagKey<Item>, Float> RADIOACTIVE_ITEM_TAGS = new ConcurrentHashMap<>();

    private static final Set<UUID> DEBUG_VIEWERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Boolean> LAST_NONZERO_STATE = new ConcurrentHashMap<>();

    private static int tickCounter = 0;

    private RadiationManager() {}

    public static void registerHooks() {
        // Mining a hot dynamically-irradiated block in Survival yields uniform, stackable Contaminated Rubble
        // (so picking up hot ground doesn't magically erase the hazard — you must wear CBRN/Iodine and dispose
        // of the rubble in a shielded container, underground behind solid walls, or in lava!).
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel serverLevel) || player.isCreative()) {
                return true;
            }
            if (state.is(OverpressureItems.CONTAMINATED_RUBBLE)
                    || state.is(OverpressureItems.FALLOUT_ASH)
                    || blockEntity instanceof Container) {
                return true;
            }
            RadiationSavedData data = RadiationSavedData.getIfPresent(serverLevel);
            if (data == null) {
                return true;
            }
            RadiationSavedData.Entry entry = data.getBlock(pos);
            if (entry == null || entry.rateUSvPerHour() < CONTAMINATED_DROP_THRESHOLD_USV_H) {
                return true;
            }

            data.clearBlock(pos);
            serverLevel.removeBlock(pos, false);
            serverLevel.levelEvent(null, 2001, pos, Block.getId(state));
            Block.popResource(serverLevel, pos, new ItemStack(OverpressureItems.CONTAMINATED_RUBBLE_ITEM));

            ItemStack tool = player.getMainHandItem();
            if (!tool.isEmpty()) {
                tool.mineBlock(serverLevel, state, pos, player);
            }
            player.causeFoodExhaustion(0.005f);
            return false;
        });

        // Creative breaks, low-level remnants, and container breaks still clean the block position immediately.
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel serverLevel) {
                RadiationSavedData data = RadiationSavedData.getIfPresent(serverLevel);
                if (data != null) {
                    data.clearBlock(pos);
                }
            }
        });
    }

    public static void registerInherentBlock(Block block, float rateUSvPerHour) {
        if (rateUSvPerHour > 0.0f) {
            INHERENT_BLOCKS.put(block, rateUSvPerHour);
        }
    }

    public static void registerInherentBlockTag(TagKey<Block> tag, float rateUSvPerHour) {
        if (rateUSvPerHour > 0.0f) {
            INHERENT_BLOCK_TAGS.put(tag, rateUSvPerHour);
        }
    }

    public static void registerRadioactiveItem(Item item, float rateUSvPerHour) {
        if (rateUSvPerHour > 0.0f) {
            RADIOACTIVE_ITEMS.put(item, rateUSvPerHour);
        } else {
            RADIOACTIVE_ITEMS.remove(item);
        }
    }

    public static void unregisterRadioactiveItem(Item item) {
        RADIOACTIVE_ITEMS.remove(item);
    }

    public static void registerRadioactiveItemTag(TagKey<Item> tag, float rateUSvPerHour) {
        if (rateUSvPerHour > 0.0f) {
            RADIOACTIVE_ITEM_TAGS.put(tag, rateUSvPerHour);
        }
    }

    public static boolean toggleDebugViewer(ServerPlayer player) {
        UUID id = player.getUUID();
        if (DEBUG_VIEWERS.remove(id)) {
            OverpressureNetwork.sendRadiationDebug(player, new RadiationDebugPayload(false, new long[0]));
            return false;
        }
        DEBUG_VIEWERS.add(id);
        syncDebugOutlines(player);
        return true;
    }

    public static void clearSessionState() {
        DEBUG_VIEWERS.clear();
        LAST_NONZERO_STATE.clear();
    }

    /**
     * Irradiates surface blocks across a nuclear crater and surrounding ground-zero ring.
     *
     * @return number of surface blocks marked radioactive
     */
    public static int irradiateSurfaceZone(
            ServerLevel level, Vec3 center, double radiusBlocks, float peakUSvPerHour, float halfLifeSeconds) {
        if (radiusBlocks < 1.5 || peakUSvPerHour < RadiationSavedData.PRUNE_THRESHOLD_USV_H) {
            return 0;
        }
        RadiationSavedData data = RadiationSavedData.get(level);
        int ox = (int) Math.floor(center.x());
        int oy = (int) Math.floor(center.y());
        int oz = (int) Math.floor(center.z());
        int scanR = Math.min(72, (int) Math.ceil(radiusBlocks));
        int marked = 0;

        for (int dx = -scanR; dx <= scanR; dx++) {
            for (int dz = -scanR; dz <= scanR; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > radiusBlocks) {
                    continue;
                }
                int x = ox + dx;
                int z = oz + dz;
                if (!LoadedLand.has(level, x >> 4, z >> 4)) {
                    continue;
                }
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                // Keep contamination localized near blast elevation (avoid irradiating high sky islands or deep caves)
                if (Math.abs(topY - oy) > 28) {
                    continue;
                }
                BlockPos pos = new BlockPos(x, topY, z);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || !state.getFluidState().isEmpty() || !state.isSolid()) {
                    continue;
                }

                double frac = 1.0 - (r / radiusBlocks);
                // Organic density taper: solid inside crater & inner ring, patchy toward outer edge
                int hash = Math.floorMod(x * 73856093 ^ z * 19349663, 100);
                if (frac < 0.35 && hash > (int) (frac * 260.0)) {
                    continue;
                }
                float rate = (float) (peakUSvPerHour * frac * frac);
                if (rate >= RadiationSavedData.PRUNE_THRESHOLD_USV_H) {
                    data.setBlock(pos, rate, halfLifeSeconds);
                    marked++;
                }
            }
        }
        return marked;
    }

    /**
     * Settles thin stackable {@link FalloutAshLayerBlock} blankets across a nuclear fallout zone
     * with ragged, wind-drifted, distance-increasing noise — never turning grass blocks snowy.
     *
     * @return number of surface columns dusted with fallout ash layers
     */
    public static int depositFalloutAsh(
            ServerLevel level,
            Vec3 center,
            double innerCoreRadius,
            double outerFalloutRadius,
            float peakUSvPerHour,
            float halfLifeSeconds,
            long seed) {
        if (!OverpressureConfig.enableFalloutAndRadiation() || outerFalloutRadius < 4.0) {
            return 0;
        }
        RadiationSavedData data = RadiationSavedData.get(level);
        int ox = (int) Math.floor(center.x());
        int oy = (int) Math.floor(center.y());
        int oz = (int) Math.floor(center.z());
        int scanR = Math.min(96, (int) Math.ceil(outerFalloutRadius * 1.32));

        // Deterministic prevailing wind direction from blast seed so fallout drifts in an organic plume
        double windAngle = (((seed >>> 16) & 0xFFFFL) / 65535.0) * Math.PI * 2.0;
        double windX = Math.cos(windAngle);
        double windZ = Math.sin(windAngle);

        int placed = 0;
        int bulkFlags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

        for (int dx = -scanR; dx <= scanR; dx++) {
            for (int dz = -scanR; dz <= scanR; dz++) {
                double r = Math.hypot(dx, dz);
                if (r < innerCoreRadius * 0.55 || r > scanR) {
                    continue;
                }
                int x = ox + dx;
                int z = oz + dz;
                int cx = x >> 4;
                int cz = z >> 4;
                if (!LoadedLand.has(level, cx, cz)) {
                    continue;
                }
                // Feather fallout ash smoothly over the last 16 blocks before any unloaded chunk edge
                int edgeDist = 16;
                if (!LoadedLand.has(level, cx - 1, cz)) edgeDist = Math.min(edgeDist, x & 15);
                if (!LoadedLand.has(level, cx + 1, cz)) edgeDist = Math.min(edgeDist, 15 - (x & 15));
                if (!LoadedLand.has(level, cx, cz - 1)) edgeDist = Math.min(edgeDist, z & 15);
                if (!LoadedLand.has(level, cx, cz + 1)) edgeDist = Math.min(edgeDist, 15 - (z & 15));
                double edgeFeather = edgeDist >= 16 ? 1.0 : (edgeDist / 16.0);

                // Distance-amplified angular & spatial noise + downwind plume stretch
                double dirDot = r > 1e-3 ? ((dx * windX + dz * windZ) / r) : 0.0;
                double windStretch = 1.0 + 0.28 * dirDot;
                double angNoise = (CraterRaytracer.spatialNoise(x * 0.065, 1.3, z * 0.065, seed ^ 0xA5A5L) - 0.5) * 0.44;
                double localEdge = outerFalloutRadius * windStretch * (1.0 + angNoise);
                if (r > localEdge) {
                    continue;
                }

                double normDist = Math.max(0.0, (r - innerCoreRadius * 0.55) / Math.max(1.0, localEdge - innerCoreRadius * 0.55));
                double patchNoise = CraterRaytracer.spatialNoise(x * 0.14, 2.7, z * 0.14, seed ^ 0x5F37L);
                double roll = CraterRaytracer.hash3(x, oy, z, seed ^ 0xF00DL);
                // Smooth organic probability that becomes progressively patchier further from ground zero
                double density = Math.pow(Math.max(0.0, 1.0 - normDist), 0.90) * (0.45 + 0.95 * patchNoise) * edgeFeather;
                if (roll > density) {
                    continue;
                }

                int topSolidY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (Math.abs(topSolidY - oy) > 36) {
                    continue;
                }
                BlockPos groundPos = new BlockPos(x, topSolidY, z);
                BlockState ground = level.getBlockState(groundPos);
                if (ground.isAir()
                        || !ground.getFluidState().isEmpty()
                        || ground.is(Blocks.MAGMA_BLOCK)
                        || ground.is(Blocks.LAVA)
                        || ground.is(Blocks.FIRE)
                        || ground.is(Blocks.SOUL_FIRE)
                        || ground.is(Blocks.ICE)
                        || ground.is(Blocks.FROSTED_ICE)
                        || ground.is(Blocks.PACKED_ICE)
                        || ground.is(Blocks.BLUE_ICE)) {
                    continue;
                }

                // Determine target placement position: stack on existing Ash/Fallout Ash, otherwise place right above ground
                boolean groundIsAsh = ground.is(OverpressureItems.FALLOUT_ASH) || ground.is(OverpressureItems.ASH);
                BlockPos ashPos = groundIsAsh ? groundPos : groundPos.above();
                BlockPos supportPos = ashPos.below();
                BlockState support = level.getBlockState(supportPos);
                BlockState existing = level.getBlockState(ashPos);

                if (existing.is(Blocks.FIRE) || existing.is(Blocks.SOUL_FIRE) || !existing.getFluidState().isEmpty()) {
                    continue;
                }
                boolean canPlaceHere = existing.isAir()
                        || existing.is(OverpressureItems.FALLOUT_ASH)
                        || existing.is(OverpressureItems.ASH)
                        || existing.is(Blocks.SNOW)
                        || (!existing.isSolid() && existing.canBeReplaced());
                if (!canPlaceHere) {
                    continue;
                }

                // Clear SNOWY flag on grass/podzol/mycelium underneath so fallout ash NEVER produces snowy grass blocks!
                if (support.hasProperty(BlockStateProperties.SNOWY) && support.getValue(BlockStateProperties.SNOWY)) {
                    level.setBlock(supportPos, support.setValue(BlockStateProperties.SNOWY, false), bulkFlags);
                }

                // Thickness: 1..3 thin layers near inner rim/downwind core, 1 thin layer across outer fallout drift
                int addedLayers = 1;
                if (normDist < 0.35 && patchNoise > 0.56) {
                    addedLayers = (normDist < 0.16 && patchNoise > 0.72) ? 3 : 2;
                } else if (normDist < 0.55 && patchNoise > 0.76) {
                    addedLayers = 2;
                }
                int finalLayers = (existing.is(OverpressureItems.FALLOUT_ASH) || existing.is(OverpressureItems.ASH))
                        ? Math.min(8, existing.getValue(FalloutAshLayerBlock.LAYERS) + addedLayers)
                        : addedLayers;

                BlockState ashState = OverpressureItems.FALLOUT_ASH.defaultBlockState()
                        .setValue(FalloutAshLayerBlock.LAYERS, finalLayers);
                if (!ashState.canSurvive(level, ashPos)) {
                    continue;
                }
                if (!OverpressureEvents.canModifyBlock(level, ashPos, null, BlastModificationKind.FALLOUT_DEPOSIT)) {
                    continue;
                }
                level.setBlock(ashPos, ashState, bulkFlags);

                // Register dynamic fallout radioactivity on the ash layer itself so shoveling cleans the zone
                if (peakUSvPerHour >= RadiationSavedData.PRUNE_THRESHOLD_USV_H) {
                    double radFrac = Math.max(0.05, 1.0 - normDist);
                    float rate = (float) (peakUSvPerHour * 0.45 * radFrac * radFrac * (0.75 + 0.25 * finalLayers));
                    if (rate >= RadiationSavedData.PRUNE_THRESHOLD_USV_H) {
                        data.setBlock(ashPos, rate, halfLifeSeconds);
                    }
                }
                placed++;
            }
        }
        return placed;
    }

    /** Irradiates exposed rock lining the inside of a contained underground nuclear cavern. */
    public static int irradiateCavityWall(
            ServerLevel level, Vec3 center, double radiusBlocks, float peakUSvPerHour, float halfLifeSeconds) {
        RadiationSavedData data = RadiationSavedData.get(level);
        int ox = (int) Math.floor(center.x());
        int oy = (int) Math.floor(center.y());
        int oz = (int) Math.floor(center.z());
        int r = Math.min(24, (int) Math.ceil(radiusBlocks));
        int marked = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > radiusBlocks) {
                        continue;
                    }
                    p.set(ox + dx, oy + dy, oz + dz);
                    if (!LoadedLand.has(level, p.getX() >> 4, p.getZ() >> 4)) {
                        continue;
                    }
                    BlockState st = level.getBlockState(p);
                    if (!st.isAir() && st.isSolid() && hasAirNeighbor(level, p)) {
                        float frac = (float) Math.max(0.15, 1.0 - d / radiusBlocks);
                        data.setBlock(p.immutable(), peakUSvPerHour * frac * frac, halfLifeSeconds);
                        marked++;
                    }
                }
            }
        }
        return marked;
    }

    public static float getBlockEmissionUSvH(ServerLevel level, BlockPos pos) {
        float total = 0.0f;
        RadiationSavedData data = RadiationSavedData.getIfPresent(level);
        RadiationSavedData.Entry dyn = data != null ? data.getBlock(pos) : null;
        if (dyn != null) {
            total += dyn.rateUSvPerHour();
        }
        BlockState state = level.getBlockState(pos);
        total += getInherentBlockRate(state);
        if (!state.is(OverpressureRadiation.RADIATION_SHIELDED_CONTAINERS)
                && (!RADIOACTIVE_ITEMS.isEmpty() || !RADIOACTIVE_ITEM_TAGS.isEmpty())
                && level.getBlockEntity(pos) instanceof Container container) {
            total = Math.max(total, getContainerMaxRadiationRate(container));
        }
        return total;
    }

    public static float getInherentBlockRate(BlockState state) {
        if (INHERENT_BLOCKS.isEmpty() && INHERENT_BLOCK_TAGS.isEmpty()) {
            return 0.0f;
        }
        float rate = INHERENT_BLOCKS.getOrDefault(state.getBlock(), 0.0f);
        for (Map.Entry<TagKey<Block>, Float> e : INHERENT_BLOCK_TAGS.entrySet()) {
            if (state.is(e.getKey())) {
                rate = Math.max(rate, e.getValue());
            }
        }
        return rate;
    }

    /** Base radiation emission (µSv/h) of a single item of {@code stack}'s type, independent of stack size. */
    public static float getSingleItemRadiationRate(ItemStack stack) {
        if (stack.isEmpty() || (RADIOACTIVE_ITEMS.isEmpty() && RADIOACTIVE_ITEM_TAGS.isEmpty())) {
            return 0.0f;
        }
        float perItem = RADIOACTIVE_ITEMS.getOrDefault(stack.getItem(), 0.0f);
        for (Map.Entry<TagKey<Item>, Float> e : RADIOACTIVE_ITEM_TAGS.entrySet()) {
            if (stack.is(e.getKey())) {
                perItem = Math.max(perItem, e.getValue());
            }
        }
        return perItem;
    }

    public static float getItemRadiationRate(ItemStack stack) {
        float perItem = getSingleItemRadiationRate(stack);
        if (perItem <= 0.0f) {
            return 0.0f;
        }
        // Mild square-root stack scaling so holding 16 cores is hotter than 1 without exploding linearly
        return perItem * (float) Math.sqrt(stack.getCount());
    }

    /**
     * Returns the radioactivity (µSv/h) of the single most radioactive item stored inside {@code container}.
     * Used so an unshielded chest/barrel/hopper radiates as strongly as its hottest single item inside.
     */
    public static float getContainerMaxRadiationRate(Container container) {
        float maxRate = 0.0f;
        int size = container.getContainerSize();
        for (int i = 0; i < size; i++) {
            float r = getSingleItemRadiationRate(container.getItem(i));
            if (r > maxRate) {
                maxRate = r;
            }
        }
        return maxRate;
    }

    public static void tickServer(MinecraftServer server) {
        if (!OverpressureConfig.enableFalloutAndRadiation()) {
            return;
        }
        tickCounter++;
        boolean doExposure = (tickCounter % EXPOSURE_INTERVAL_TICKS) == 0;
        boolean doDecay = (tickCounter % DECAY_INTERVAL_TICKS) == 0;
        if (!doExposure && !doDecay) {
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            if (doDecay) {
                RadiationSavedData data = RadiationSavedData.getIfPresent(level);
                if (data != null && data.size() > 0) {
                    data.tickDecay(level, DECAY_INTERVAL_TICKS / 20.0f);
                }
            }
            if (doExposure) {
                for (ServerPlayer player : level.players()) {
                    if (!player.isAlive()) {
                        continue;
                    }
                    tickPlayerExposure(level, player);
                    if (doDecay && DEBUG_VIEWERS.contains(player.getUUID())) {
                        syncDebugOutlines(player);
                    }
                }
            }
        }
    }

    public record ExposureSample(
            float rawExposedUSvH,
            float effectiveExposedUSvH,
            float geigerUSvH,
            BlockPos hotspot,
            int exposedBlockCount) {}

    public static ExposureSample samplePlayerExposure(ServerLevel level, ServerPlayer player, boolean includeProspecting) {
        RadiationSavedData data = RadiationSavedData.getIfPresent(level);
        double px = player.getX();
        double py = player.getY() + player.getBbHeight() * 0.55;
        double pz = player.getZ();
        BlockPos feetBlock = player.blockPosition().below();

        float rawExposed = 0.0f;
        float geigerRate = 0.0f;
        BlockPos bestHotspot = null;
        float bestHotScore = 0.0f;
        int exposedCount = 0;

        // 1. Dynamic irradiated world blocks (strict LOS shielding — any solid block in the way blocks it!)
        if (data != null && data.size() > 0) {
            int maxRSq = EXPOSURE_RADIUS * EXPOSURE_RADIUS;
            BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
            for (RadiationSavedData.Entry e : data.entries().values()) {
                bp.set(e.posLong());
                double dx = (bp.getX() + 0.5) - px;
                double dy = (bp.getY() + 0.5) - py;
                double dz = (bp.getZ() + 0.5) - pz;
                double distSq = dx * dx + dy * dy + dz * dz;
                if (distSq > maxRSq) {
                    continue;
                }
                boolean standingOn = bp.equals(feetBlock);
                boolean losClear = standingOn || hasRadiationLineOfSight(level, bp, px, py, pz);
                if (!losClear) {
                    continue;
                }
                // Inverse-square attenuation + direct contact bonus for stepping straight on a hot block
                float contrib = (float) (e.rateUSvPerHour() / (1.0 + distSq * 0.45));
                if (standingOn) {
                    contrib *= 1.65f;
                }
                rawExposed += contrib;
                geigerRate += contrib;
                exposedCount++;
                if (contrib > bestHotScore) {
                    bestHotScore = contrib;
                    bestHotspot = bp.immutable();
                }
            }
        }

        // 2. Inherent radioactive blocks (e.g. Uranium Ore, centrifuges, reactor cores registered by Ordnance)
        if (!INHERENT_BLOCKS.isEmpty() || !INHERENT_BLOCK_TAGS.isEmpty()) {
            int ox = player.blockPosition().getX();
            int oy = player.blockPosition().getY();
            int oz = player.blockPosition().getZ();
            int r = includeProspecting ? INHERENT_SCAN_RADIUS : 7;
            BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -6; dy <= 6; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        int dSq = dx * dx + dy * dy + dz * dz;
                        if (dSq > r * r) {
                            continue;
                        }
                        bp.set(ox + dx, oy + dy, oz + dz);
                        if (!LoadedLand.has(level, bp.getX() >> 4, bp.getZ() >> 4)) {
                            continue;
                        }
                        float inh = getInherentBlockRate(level.getBlockState(bp));
                        if (inh <= 0.0f) {
                            continue;
                        }
                        boolean standingOn = bp.equals(feetBlock);
                        boolean losClear = standingOn || hasRadiationLineOfSight(level, bp, px, py, pz);
                        float contrib = inh / (1.0f + dSq * 0.45f);
                        if (losClear) {
                            rawExposed += contrib;
                            geigerRate += contrib;
                            exposedCount++;
                            if (contrib > bestHotScore) {
                                bestHotScore = contrib;
                                bestHotspot = bp.immutable();
                            }
                        } else if (includeProspecting && dSq <= 25) {
                            // Geiger Counter can detect mild buried Uranium Ore veins through up to 4 blocks of rock!
                            float damped = contrib * 0.35f;
                            geigerRate += damped;
                            if (damped > bestHotScore) {
                                bestHotScore = damped;
                                bestHotspot = bp.immutable();
                            }
                        }
                    }
                }
            }
        }

        // 3. Radioactive items carried directly in player inventory or held on GUI cursor
        if (!RADIOACTIVE_ITEMS.isEmpty() || !RADIOACTIVE_ITEM_TAGS.isEmpty()) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                float itemRad = getItemRadiationRate(inv.getItem(i));
                if (itemRad > 0.0f) {
                    rawExposed += itemRad;
                    geigerRate += itemRad;
                }
            }
            if (player.containerMenu != null) {
                float cursorRad = getItemRadiationRate(player.containerMenu.getCarried());
                if (cursorRad > 0.0f) {
                    rawExposed += cursorRad;
                    geigerRate += cursorRad;
                }
            }

            // 4. Nearby unshielded containers (chests, barrels, hoppers, shulker boxes, etc.)
            //    Each unshielded container radiates at the rate of the SINGLE most radioactive item inside it,
            //    respecting LOS block shielding. Containers tagged #overpressure:radiation_shielded_containers
            //    (e.g. lead-lined chests / nuclear waste barrels) block 100% of interior radiation.
            int pcx = player.blockPosition().getX() >> 4;
            int pcz = player.blockPosition().getZ() >> 4;
            int maxRSq = EXPOSURE_RADIUS * EXPOSURE_RADIUS;
            for (int cx = pcx - 1; cx <= pcx + 1; cx++) {
                for (int cz = pcz - 1; cz <= pcz + 1; cz++) {
                    if (!LoadedLand.has(level, cx, cz)) {
                        continue;
                    }
                    LevelChunk chunk = level.getChunk(cx, cz);
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (!(be instanceof Container container)) {
                            continue;
                        }
                        BlockPos bp = be.getBlockPos();
                        double dx = (bp.getX() + 0.5) - px;
                        double dy = (bp.getY() + 0.5) - py;
                        double dz = (bp.getZ() + 0.5) - pz;
                        double distSq = dx * dx + dy * dy + dz * dz;
                        if (distSq > maxRSq) {
                            continue;
                        }
                        if (be.getBlockState().is(OverpressureRadiation.RADIATION_SHIELDED_CONTAINERS)) {
                            continue;
                        }
                        float maxItemRate = getContainerMaxRadiationRate(container);
                        if (maxItemRate <= 0.0f) {
                            continue;
                        }
                        boolean standingOn = bp.equals(feetBlock);
                        boolean losClear = standingOn || hasRadiationLineOfSight(level, bp, px, py, pz);
                        if (!losClear) {
                            continue;
                        }
                        float contrib = (float) (maxItemRate / (1.0 + distSq * 0.45));
                        if (standingOn) {
                            contrib *= 1.65f;
                        }
                        rawExposed += contrib;
                        geigerRate += contrib;
                        exposedCount++;
                        if (contrib > bestHotScore) {
                            bestHotScore = contrib;
                            bestHotspot = bp.immutable();
                        }
                    }
                }
            }
        }

        // 5. Vehicles and other entities carrying something radioactive
        for (Entity entity : level.getEntities(player, player.getBoundingBox().inflate(EXPOSURE_RADIUS),
                e -> e instanceof RadiationSource)) {
            float rate = ((RadiationSource) entity).radiationUSvH();
            net.minecraft.world.phys.Vec3 middle = entity.getBoundingBox().getCenter();
            BlockPos at = BlockPos.containing(middle);
            if (rate <= 0.0f || !hasRadiationLineOfSight(level, at, px, py, pz)) {
                continue;
            }
            float contrib = (float) (rate / (1.0 + middle.distanceToSqr(px, py, pz) * 0.45));
            rawExposed += contrib;
            geigerRate += contrib;
            exposedCount++;
            if (contrib > bestHotScore) {
                bestHotScore = contrib;
                bestHotspot = at;
            }
        }

        // Apply protective reductions: CBRN suit (21%/piece -> 84% full) + Potassium Iodide (55% reduction)
        float armorShield = computeArmorShielding(player);
        boolean hasIodine = player.hasEffect(OverpressureEffects.RADIATION_RESISTANCE);
        float iodineMult = hasIodine ? 0.45f : 1.0f;
        float effective = rawExposed * (1.0f - armorShield) * iodineMult;

        return new ExposureSample(rawExposed, effective, geigerRate, bestHotspot, exposedCount);
    }

    private static void tickPlayerExposure(ServerLevel level, ServerPlayer player) {
        boolean holdingGeiger = player.getMainHandItem().is(OverpressureItems.GEIGER_COUNTER)
                || player.getOffhandItem().is(OverpressureItems.GEIGER_COUNTER);
        ExposureSample sample = samplePlayerExposure(level, player, holdingGeiger);

        // Apply gradual direct tick damage when exposed above threshold (does NOT apply Irradiated!)
        if (!player.isCreative() && !player.isSpectator()
                && sample.effectiveExposedUSvH() >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H) {
            // Smooth logarithmic scaling:
            //   500 µSv/h  -> ~0.18 HP / 0.5s (gentle warning tickle)
            //   5 mSv/h    -> ~0.65 HP / 0.5s (steady danger)
            //   50 mSv/h   -> ~1.45 HP / 0.5s (hot crater floor)
            //   500+ mSv/h -> ~2.60 HP / 0.5s (blistering ground zero)
            double decades = Math.log10(sample.effectiveExposedUSvH() / OverpressureRadiation.DAMAGE_THRESHOLD_USV_H);
            float dmg = (float) Math.min(3.5, 0.18 + decades * 0.65);
            player.hurtServer(level, level.damageSources().magic(), dmg);
        }

        // Sync live telemetry to client (drives ionizing speckles, synced clicks, and the 3D handheld Geiger Counter LCD)
        boolean nonZero = sample.rawExposedUSvH() >= 2.0f || holdingGeiger;
        boolean wasNonZero = LAST_NONZERO_STATE.getOrDefault(player.getUUID(), false);
        if (nonZero || wasNonZero) {
            LAST_NONZERO_STATE.put(player.getUUID(), nonZero);
            BlockPos h = sample.hotspot();
            OverpressureNetwork.sendRadiationState(player, new RadiationStatePayload(
                    sample.effectiveExposedUSvH(),
                    sample.geigerUSvH(),
                    h != null,
                    h != null ? h.getX() : 0,
                    h != null ? h.getY() : 0,
                    h != null ? h.getZ() : 0
            ));
        }
    }

    private static void syncDebugOutlines(ServerPlayer player) {
        ServerLevel level = player.level();
        RadiationSavedData data = RadiationSavedData.getIfPresent(level);
        List<Long> near = new ArrayList<>();
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        double maxSq = DEBUG_SYNC_RADIUS * DEBUG_SYNC_RADIUS;
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();

        if (data != null && data.size() > 0) {
            for (Long posLong : data.entries().keySet()) {
                bp.set(posLong);
                double dx = bp.getX() - px;
                double dy = bp.getY() - py;
                double dz = bp.getZ() - pz;
                if (dx * dx + dy * dy + dz * dz <= maxSq) {
                    near.add(posLong);
                    if (near.size() >= 1500) {
                        break;
                    }
                }
            }
        }
        // Also highlight nearby unshielded containers holding radioactive items when debug outlines are enabled
        if ((!RADIOACTIVE_ITEMS.isEmpty() || !RADIOACTIVE_ITEM_TAGS.isEmpty()) && near.size() < 1500) {
            int pcx = player.blockPosition().getX() >> 4;
            int pcz = player.blockPosition().getZ() >> 4;
            for (int cx = pcx - 2; cx <= pcx + 2; cx++) {
                for (int cz = pcz - 2; cz <= pcz + 2; cz++) {
                    if (!LoadedLand.has(level, cx, cz)) {
                        continue;
                    }
                    for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                        if (!(be instanceof Container container)
                                || be.getBlockState().is(OverpressureRadiation.RADIATION_SHIELDED_CONTAINERS)) {
                            continue;
                        }
                        BlockPos cpos = be.getBlockPos();
                        double dx = cpos.getX() - px;
                        double dy = cpos.getY() - py;
                        double dz = cpos.getZ() - pz;
                        if (dx * dx + dy * dy + dz * dz <= maxSq && getContainerMaxRadiationRate(container) > 0.0f) {
                            near.add(cpos.asLong());
                            if (near.size() >= 1500) {
                                break;
                            }
                        }
                    }
                }
            }
        }
        long[] arr = new long[near.size()];
        for (int i = 0; i < near.size(); i++) {
            arr[i] = near.get(i);
        }
        OverpressureNetwork.sendRadiationDebug(player, new RadiationDebugPayload(true, arr));
    }

    /**
     * Exact voxel LOS raycast between radioactive block {@code source} and target point {@code (tx, ty, tz)}.
     * Any solid opaque block strictly between the source block and player shields 100% of exposure!
     */
    private static boolean hasRadiationLineOfSight(
            ServerLevel level, BlockPos source, double tx, double ty, double tz) {
        // Start slightly outside the face of the source block facing the player
        double sx = source.getX() + 0.5;
        double sy = source.getY() + 0.5;
        double sz = source.getZ() + 0.5;
        double dx = tx - sx;
        double dy = ty - sy;
        double dz = tz - sz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist <= 1.25) {
            return true;
        }
        int steps = Math.min(28, (int) Math.ceil(dist * 2.0));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 1; i < steps; i++) {
            double t = i / (double) steps;
            int bx = (int) Math.floor(sx + dx * t);
            int by = (int) Math.floor(sy + dy * t);
            int bz = (int) Math.floor(sz + dz * t);
            if (bx == source.getX() && by == source.getY() && bz == source.getZ()) {
                continue;
            }
            cursor.set(bx, by, bz);
            if (!LoadedLand.has(level, bx >> 4, bz >> 4)) {
                continue;
            }
            BlockState st = level.getBlockState(cursor);
            if (!st.isAir() && BlockMaterialMapper.classify(st).opaqueToOptical()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasAirNeighbor(ServerLevel level, BlockPos pos) {
        return level.isEmptyBlock(pos.above()) || level.isEmptyBlock(pos.below())
                || level.isEmptyBlock(pos.north()) || level.isEmptyBlock(pos.south())
                || level.isEmptyBlock(pos.east()) || level.isEmptyBlock(pos.west());
    }

    private static float computeArmorShielding(LivingEntity entity) {
        float shield = 0.0f;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack piece = entity.getItemBySlot(slot);
            if (!piece.isEmpty() && piece.is(OverpressureItems.RADIATION_PROTECTIVE)) {
                shield += 0.21f; // 4 pieces = 84% protection (93% combined with Iodine!)
            }
        }
        return Math.min(0.86f, shield);
    }
}
