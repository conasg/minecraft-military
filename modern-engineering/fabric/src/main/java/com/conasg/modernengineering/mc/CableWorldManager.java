package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Aabb;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableInitializer;
import com.conasg.modernengineering.core.CableRaycast;
import com.conasg.modernengineering.core.CableSolver;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.CableWatchSet;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.core.VoxelCollider;
import com.conasg.modernengineering.mc.network.CableRemovePayload;
import com.conasg.modernengineering.mc.network.CableSyncPayload;
import com.conasg.modernengineering.mc.network.CableUpsertPayload;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Per-level persistent manager for all flexible cables, watch-set invalidation,
 * loose-cable auto-despawn, Conduit Gland far-side LED synchronization, and
 * Power/Data circuit connectivity queries.
 */
public final class CableWorldManager extends SavedData {

    public static final int SCHEMA_VERSION = 1;
    private static final double MAX_CUT_REACH = 7.5;

    private record IdentityEntry(BlockPos pos, String vlan, String key) {
        static final Codec<IdentityEntry> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        BlockPos.CODEC.fieldOf("pos").forGetter(IdentityEntry::pos),
                        Codec.STRING.fieldOf("vlan").forGetter(IdentityEntry::vlan),
                        Codec.STRING.optionalFieldOf("key", "").forGetter(IdentityEntry::key)
                ).apply(instance, IdentityEntry::new));
    }

    private static final Codec<CableWorldManager> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.INT.optionalFieldOf("schemaVersion", SCHEMA_VERSION).forGetter(m -> SCHEMA_VERSION),
                    CableSnapshot.CODEC.listOf().optionalFieldOf("cables", List.of())
                            .forGetter(CableWorldManager::serializeAll),
                    BlockPos.CODEC.listOf().optionalFieldOf("muted_devices", List.of())
                            .forGetter(m -> new ArrayList<>(m.mutedDevices)),
                    Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("labels", Map.of())
                            .forGetter(CableWorldManager::serializeLabels),
                    IdentityEntry.CODEC.listOf().optionalFieldOf("identities", List.of())
                            .forGetter(CableWorldManager::serializeIdentities)
            ).apply(instance, CableWorldManager::fromSaved));

    private static final SavedDataType<CableWorldManager> TYPE = new SavedDataType<>(
            ModernEngineering.id("cables"),
            CableWorldManager::new,
            CODEC,
            DataFixTypes.LEVEL);

    private final Map<UUID, CableState> cables = new HashMap<>();
    private final Set<BlockPos> mutedDevices = new HashSet<>();
    private final Map<BlockPos, String> customLabels = new HashMap<>();
    private final Map<BlockPos, NetworkIdentity> deviceIdentities = new HashMap<>();
    private final Map<UUID, Set<BlockCoord>> watchedByCable = new HashMap<>();
    private final Long2ObjectOpenHashMap<Set<UUID>> watchIndex = new Long2ObjectOpenHashMap<>();
    private final Set<UUID> activeCables = new HashSet<>();
    private final Map<UUID, Integer> looseDespawnTimers = new HashMap<>();
    private final LongOpenHashSet dirtyBlocks = new LongOpenHashSet();
    private final LongOpenHashSet dirtyGlands = new LongOpenHashSet();
    private boolean updatingGlandLeds = false;

    public CableWorldManager() {
    }

    private static CableWorldManager fromSaved(int schemaVersion,
                                               List<CableSnapshot> snapshots,
                                               List<BlockPos> muted,
                                               Map<String, String> labels,
                                               List<IdentityEntry> identities) {
        if (schemaVersion > SCHEMA_VERSION) {
            ModernEngineering.LOGGER.warn("Loading CableWorldManager schema v{} with v{} reader; attempting forward-compatible load",
                    schemaVersion, SCHEMA_VERSION);
        }
        CableWorldManager manager = new CableWorldManager();
        for (CableSnapshot snap : snapshots) {
            if (snap.nodes().size() >= 2) {
                CableState state = snap.toState();
                manager.cables.put(state.id(), state);
                manager.rebuildWatchEntry(state);
                if (!state.isSleeping()) {
                    manager.activeCables.add(state.id());
                } else if (state.isCompletelyLoose()) {
                    manager.looseDespawnTimers.put(state.id(), ModernEngineeringConfig.looseCableDespawnTicks());
                }
            }
        }
        for (BlockPos p : muted) {
            manager.mutedDevices.add(p.immutable());
        }
        for (Map.Entry<String, String> e : labels.entrySet()) {
            try {
                long packed = Long.parseLong(e.getKey());
                manager.customLabels.put(BlockPos.of(packed).immutable(), e.getValue());
            } catch (NumberFormatException ignored) {
                // Skip malformed legacy label key
            }
        }
        for (IdentityEntry entry : identities) {
            NetworkIdentity id = new NetworkIdentity(entry.vlan(), entry.key());
            if (!NetworkIdentity.OPEN.equals(id)) {
                manager.deviceIdentities.put(entry.pos().immutable(), id);
            }
        }
        return manager;
    }

    private List<IdentityEntry> serializeIdentities() {
        List<IdentityEntry> out = new ArrayList<>(deviceIdentities.size());
        for (Map.Entry<BlockPos, NetworkIdentity> e : deviceIdentities.entrySet()) {
            out.add(new IdentityEntry(e.getKey(), e.getValue().vlan(), e.getValue().networkKey()));
        }
        return out;
    }

    public NetworkIdentity effectiveIdentity(BlockPos pos, @Nullable NetworkIdentity fallback) {
        NetworkIdentity stored = deviceIdentities.get(pos);
        if (stored != null) {
            return stored;
        }
        return fallback != null ? fallback : NetworkIdentity.OPEN;
    }

    public void setDeviceIdentity(BlockPos pos, @Nullable NetworkIdentity identity) {
        BlockPos imm = pos.immutable();
        if (identity == null || NetworkIdentity.OPEN.equals(identity)) {
            if (deviceIdentities.remove(imm) != null) {
                setDirty();
            }
        } else {
            if (!identity.equals(deviceIdentities.put(imm, identity))) {
                setDirty();
            }
        }
    }

    private Map<String, String> serializeLabels() {
        Map<String, String> out = new HashMap<>(customLabels.size());
        for (Map.Entry<BlockPos, String> e : customLabels.entrySet()) {
            out.put(Long.toString(e.getKey().asLong()), e.getValue());
        }
        return out;
    }

    public boolean isDeviceDataEnabled(BlockPos pos) {
        return !mutedDevices.contains(pos);
    }

    public void setDeviceDataEnabled(BlockPos pos, boolean enabled) {
        BlockPos imm = pos.immutable();
        boolean changed = enabled ? mutedDevices.remove(imm) : mutedDevices.add(imm);
        if (changed) {
            setDirty();
        }
    }

    public boolean toggleDeviceDataEnabled(BlockPos pos) {
        boolean next = !isDeviceDataEnabled(pos);
        setDeviceDataEnabled(pos, next);
        return next;
    }

    @Nullable
    public String customLabel(BlockPos pos) {
        return customLabels.get(pos);
    }

    public void setCustomLabel(BlockPos pos, @Nullable String label) {
        BlockPos imm = pos.immutable();
        if (label == null || label.isBlank()) {
            if (customLabels.remove(imm) != null) {
                setDirty();
            }
        } else {
            String trimmed = label.trim();
            if (trimmed.length() > 28) {
                trimmed = trimmed.substring(0, 28);
            }
            customLabels.put(imm, trimmed);
            setDirty();
        }
    }

    private List<CableSnapshot> serializeAll() {
        List<CableSnapshot> out = new ArrayList<>(cables.size());
        for (CableState state : cables.values()) {
            out.add(CableSnapshot.fromState(state));
        }
        return out;
    }

    public static CableWorldManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(CableWorldManager::onServerTick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            get(player.level()).syncAllTo(player);
        });
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) ->
                get(destination).syncAllTo(player));
    }

    /** Called by {@link com.conasg.modernengineering.mc.mixin.LevelBlockChangeMixin} on every server block change. */
    public static void onBlockChanged(ServerLevel level, BlockPos pos) {
        CableWorldManager manager = level.getDataStorage().get(TYPE);
        if (manager == null || manager.updatingGlandLeds) {
            return;
        }
        long packed = pos.asLong();
        boolean topologyChanged = false;
        if (!manager.watchIndex.isEmpty() && manager.watchIndex.containsKey(packed)) {
            manager.dirtyBlocks.add(packed);
            topologyChanged = true;
        }
        // If a Conduit Gland, Breaker Panel, or Light Switch changed, refresh LEDs and invalidate power cache
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            return;
        }
        var block = chunk.getBlockState(pos).getBlock();
        if (block instanceof ConduitGlandBlock) {
            manager.dirtyGlands.add(packed);
            topologyChanged = true;
        } else {
            if (block instanceof BreakerPanelBlock || block instanceof LightSwitchBlock) {
                topologyChanged = true;
            }
            BlockPos.MutableBlockPos adj = new BlockPos.MutableBlockPos();
            for (Direction dir : Direction.values()) {
                adj.setWithOffset(pos, dir);
                LevelChunk beside;
                if (!chunk.getPos().equals(ChunkPos.containing(adj))) {
                    beside = level.getChunkSource().getChunkNow(adj.getX() >> 4, adj.getZ() >> 4);
                } else {
                    beside = chunk;
                }
                if (beside != null && beside.getBlockState(adj).getBlock() instanceof ConduitGlandBlock) {
                    manager.dirtyGlands.add(adj.asLong());
                    topologyChanged = true;
                }
            }
        }
        if (topologyChanged) {
            PowerGridRouter.invalidate(level.dimension());
        }
    }

    private static void onServerTick(MinecraftServer server) {
        var profiler = net.minecraft.util.profiling.Profiler.get();
        profiler.push("modern_engineering:cables");
        try {
            for (ServerLevel level : server.getAllLevels()) {
                CableWorldManager manager = level.getDataStorage().get(TYPE);
                if (manager != null) {
                    manager.tick(level);
                }
            }
        } finally {
            profiler.pop();
        }
    }

    private void tick(ServerLevel level) {
        boolean anyChangedPersistence = false;

        // 1. Drain debounced block changes and wake affected cables
        if (!dirtyBlocks.isEmpty()) {
            Set<UUID> toWake = new HashSet<>();
            dirtyBlocks.forEach((long packed) -> {
                Set<UUID> ids = watchIndex.get(packed);
                if (ids != null) {
                    toWake.addAll(ids);
                }
            });
            dirtyBlocks.clear();

            for (UUID id : toWake) {
                CableState cable = cables.get(id);
                if (cable == null) {
                    continue;
                }
                if (cable.type().isConcealed()) {
                    if (!isAnchorSupported(level, cable.start()) || !isAnchorSupported(level, cable.end())) {
                        removeCableInternal(level, id);
                        anyChangedPersistence = true;
                    }
                    continue;
                }
                checkAnchorSupports(level, cable);
                CableSolver.wake(cable);
                activeCables.add(id);
                looseDespawnTimers.remove(id);
            }
        }

        // 2. Refresh any Conduit Gland LEDs whose chains or attached cables changed
        if (!dirtyGlands.isEmpty()) {
            LongOpenHashSet toRefresh = new LongOpenHashSet(dirtyGlands);
            dirtyGlands.clear();
            toRefresh.forEach((long packed) -> refreshGlandChainLeds(level, BlockPos.of(packed)));
        }

        // 3. Step only ACTIVE cables with a shared per-tick spatial cache
        if (!activeCables.isEmpty()) {
            VoxelCollider.SpatialCache cache = new LevelVoxelCollider(level).newCache();
            Iterator<UUID> iter = activeCables.iterator();

            while (iter.hasNext()) {
                UUID id = iter.next();
                CableState cable = cables.get(id);
                if (cable == null) {
                    iter.remove();
                    continue;
                }
                if (!allSpannedChunksLoaded(level, cable)) {
                    continue;
                }
                CableSolver.stepTick(cable, cache);
                broadcastUpsert(level, cable);

                if (cable.isSleeping()) {
                    rebuildWatchEntry(cable);
                    iter.remove();
                    anyChangedPersistence = true;
                    if (cable.isCompletelyLoose()) {
                        looseDespawnTimers.put(id, ModernEngineeringConfig.looseCableDespawnTicks());
                    }
                }
            }
        }

        // 4. Auto-despawn completely disconnected segments after they settle on the ground
        if (!looseDespawnTimers.isEmpty()) {
            List<UUID> expired = null;
            for (Map.Entry<UUID, Integer> entry : looseDespawnTimers.entrySet()) {
                int remaining = entry.getValue() - 1;
                if (remaining <= 0) {
                    if (expired == null) {
                        expired = new ArrayList<>();
                    }
                    expired.add(entry.getKey());
                } else {
                    entry.setValue(remaining);
                }
            }
            if (expired != null) {
                for (UUID id : expired) {
                    removeCableInternal(level, id);
                }
                anyChangedPersistence = true;
            }
        }

        // 5. Route live Team Reborn Energy across all connected POWER & COMBINED circuits
        if (!cables.isEmpty()) {
            PowerGridRouter.tickPowerGrid(level, cables.values());
        }

        if (anyChangedPersistence) {
            setDirty();
        }
    }

    /**
     * Checks whether a new cable of {@code type} can be pinned at {@code (blockPos, pinPoint)}.
     */
    @Nullable
    public String checkPinCapacity(ServerLevel level, BlockPos blockPos, Vec3d pinPoint,
                                   CableType type, @Nullable UUID ignoreCableId) {
        if (ignoreCableId == null && cables.size() >= ModernEngineeringConfig.maxCablesPerDimension()) {
            return "Dimension cable limit (" + ModernEngineeringConfig.maxCablesPerDimension() + ") reached";
        }
        BlockState blockState = level.getBlockState(blockPos);
        boolean isHub = blockState.getBlock() instanceof JunctionHubBlock
                || blockState.getBlock() instanceof PoleTransformerBlock
                || blockState.getBlock() instanceof SubstationTransformerBlock
                || blockState.getBlock() instanceof HvBushingBlock;
        boolean isInsulator = blockState.getBlock() instanceof InsulatorBlock;
        boolean isGland = blockState.getBlock() instanceof ConduitGlandBlock;
        boolean isDeviceBlock = blockState.getBlock() instanceof com.conasg.modernengineering.api.CablePortProvider
                || blockState.getBlock() instanceof BreakerPanelBlock
                || blockState.getBlock() instanceof GeneratorBlock
                || blockState.getBlock() instanceof SolarPanelBlock
                || blockState.getBlock() instanceof BatteryBankBlock
                || blockState.getBlock() instanceof WirelessTransceiverBlock
                || blockState.getBlock() instanceof ShortRangeAntennaBlock
                || blockState.getBlock() instanceof LongRangeAntennaBlock
                || blockState.getBlock() instanceof SatelliteDishBlock
                || blockState.getBlock() instanceof EngineeringMonitorBlock;

        int maxPins = isHub ? 12 : (isInsulator ? 10 : ((isGland || isDeviceBlock) ? 8 : 4));

        BlockCoord coord = new BlockCoord(blockPos.getX(), blockPos.getY(), blockPos.getZ());
        int count = 0;
        for (CableState c : cables.values()) {
            if (ignoreCableId != null && c.id().equals(ignoreCableId)) {
                continue;
            }
            if (endpointMatchesPin(c.start(), coord, pinPoint)) {
                count++;
            }
            if (endpointMatchesPin(c.end(), coord, pinPoint)) {
                count++;
            }
        }
        if (count >= maxPins) {
            return (isHub || isInsulator || isGland) ? "message.modern_engineering.hub_full" : "message.modern_engineering.pin_limit_bare";
        }
        return null;
    }

    private static boolean endpointMatchesPin(CableEndpoint ep, BlockCoord coord, Vec3d pinPoint) {
        return ep.pinned()
                && coord.equals(ep.anchorBlock())
                && ep.pinPoint() != null
                && ep.pinPoint().distanceToSq(pinPoint) < 0.08 * 0.08;
    }

    /**
     * Toggles a concealed indoor Power+Data wire between {@code a} and {@code b}.
     * If a concealed link already exists between those two blocks, removes it and returns {@code null};
     * otherwise creates a zero-physics sleeping 2-node concealed link and returns it.
     */
    @Nullable
    public CableState toggleConcealedLink(ServerLevel level, BlockPos a, BlockPos b) {
        BlockCoord ca = new BlockCoord(a.getX(), a.getY(), a.getZ());
        BlockCoord cb = new BlockCoord(b.getX(), b.getY(), b.getZ());
        for (CableState existing : new ArrayList<>(cables.values())) {
            if (!existing.type().isConcealed() || !existing.isIntactLink()) {
                continue;
            }
            BlockCoord s = existing.start().anchorBlock();
            BlockCoord e = existing.end().anchorBlock();
            if ((ca.equals(s) && cb.equals(e)) || (ca.equals(e) && cb.equals(s))) {
                removeCableInternal(level, existing.id());
                setDirty();
                return null;
            }
        }
        Vec3d pa = ca.center();
        Vec3d pb = cb.center();
        double dist = Math.max(0.05, pa.distanceTo(pb));
        CableEndpoint epA = CableEndpoint.pinned(ca, pa, Vec3d.UP);
        CableEndpoint epB = CableEndpoint.pinned(cb, pb, Vec3d.UP);
        CableState created = new CableState(
                UUID.randomUUID(),
                CableType.CONCEALED,
                epA,
                epB,
                dist,
                dist,
                new Vec3d[]{pa, pb},
                true
        );
        cables.put(created.id(), created);
        rebuildWatchEntry(created);
        markEndpointGlandsDirty(created);
        PowerGridRouter.invalidate(level.dimension());
        broadcastUpsert(level, created);
        setDirty();
        return created;
    }

    /** Returns true if a concealed link already connects {@code a} and {@code b}. */
    public boolean hasConcealedLink(BlockPos a, BlockPos b) {
        BlockCoord ca = new BlockCoord(a.getX(), a.getY(), a.getZ());
        BlockCoord cb = new BlockCoord(b.getX(), b.getY(), b.getZ());
        for (CableState c : cables.values()) {
            if (!c.type().isConcealed() || !c.isIntactLink()) {
                continue;
            }
            BlockCoord s = c.start().anchorBlock();
            BlockCoord e = c.end().anchorBlock();
            if ((ca.equals(s) && cb.equals(e)) || (ca.equals(e) && cb.equals(s))) {
                return true;
            }
        }
        return false;
    }

    /** Places and immediately settles a new cable between two endpoints. */
    public CableState placeCable(ServerLevel level, CableType type, CableEndpoint start, CableEndpoint end) {
        return placeCable(level, type, start, end, CableTension.NORMAL);
    }

    /** Places and immediately settles a new cable with an explicit tension preset. */
    public CableState placeCable(ServerLevel level, CableType type, CableEndpoint start,
                                 CableEndpoint end, CableTension tension) {
        boolean drape = type.spec().drapeToGround() && tension != CableTension.TAUT;
        return placeCable(level, type, start, end, tension, drape);
    }

    /** Places and immediately settles a new cable with explicit tension and ground-draping control. */
    public CableState placeCable(ServerLevel level, CableType type, CableEndpoint start,
                                 CableEndpoint end, CableTension tension, boolean drapeToGround) {
        LevelVoxelCollider collider = new LevelVoxelCollider(level);
        CableState state = CableInitializer.createSettled(UUID.randomUUID(), type, start, end, tension, drapeToGround, collider);
        cables.put(state.id(), state);
        rebuildWatchEntry(state);
        markEndpointGlandsDirty(state);
        PowerGridRouter.invalidate(level.dimension());
        setDirty();
        broadcastUpsert(level, state);
        return state;
    }

    /** Retensions an existing intact cable in place to the requested preset with immediate visual response. */
    public boolean retensionCable(ServerLevel level, UUID cableId, CableTension tension) {
        CableState cable = cables.get(cableId);
        if (cable == null || !CableSolver.retension(cable, tension)) {
            return false;
        }
        // Step a few ticks immediately so the client sees an instant snap, then keep active for smooth settling
        VoxelCollider.SpatialCache cache = new LevelVoxelCollider(level).newCache();
        for (int i = 0; i < 4 && !cable.isSleeping(); i++) {
            CableSolver.stepTick(cable, cache);
        }
        if (!cable.isSleeping()) {
            activeCables.add(cableId);
        }
        rebuildWatchEntry(cable);
        broadcastUpsert(level, cable);
        setDirty();
        return true;
    }

    /** Removes a cable directly by UUID (used when splicing or re-anchoring a severed piece). */
    public void removeCableSilent(ServerLevel level, UUID cableId) {
        if (cables.containsKey(cableId)) {
            removeCableInternal(level, cableId);
            setDirty();
        }
    }

    /** Cuts a cable mid-span, or deletes it immediately if already completely loose. */
    public boolean cutCable(ServerLevel level, ServerPlayer player, UUID cableId, int segmentIndex) {
        CableState orig = cables.get(cableId);
        if (orig == null) {
            return false;
        }
        if (orig.isCompletelyLoose()) {
            return removeCable(level, player, cableId);
        }
        int clampedSeg = Math.max(0, Math.min(orig.nodeCount() - 2, segmentIndex));
        Vec3d cutPos = orig.node(clampedSeg).lerp(orig.node(clampedSeg + 1), 0.5);
        Vec3d eye = new Vec3d(player.getX(), player.getEyeY(), player.getZ());
        if (eye.distanceTo(cutPos) > MAX_CUT_REACH) {
            return false;
        }
        BlockPos cutBlock = BlockPos.containing(cutPos.x(), cutPos.y(), cutPos.z());
        if (!level.isLoaded(cutBlock) || !level.mayInteract(player, cutBlock)) {
            return false;
        }

        removeCableInternal(level, cableId);

        CableSolver.CutResult split = CableSolver.cutAt(orig, clampedSeg, UUID.randomUUID(), UUID.randomUUID());
        if (split.left() != null) {
            cables.put(split.left().id(), split.left());
            rebuildWatchEntry(split.left());
            markEndpointGlandsDirty(split.left());
            activeCables.add(split.left().id());
            broadcastUpsert(level, split.left());
        }
        if (split.right() != null) {
            cables.put(split.right().id(), split.right());
            rebuildWatchEntry(split.right());
            markEndpointGlandsDirty(split.right());
            activeCables.add(split.right().id());
            broadcastUpsert(level, split.right());
        }
        setDirty();
        level.playSound(null, cutPos.x(), cutPos.y(), cutPos.z(),
                SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.85f, 1.15f);
        return true;
    }

    /** Removes an entire cable piece. */
    public boolean removeCable(ServerLevel level, ServerPlayer player, UUID cableId) {
        CableState orig = cables.get(cableId);
        if (orig == null) {
            return false;
        }
        Vec3d eye = new Vec3d(player.getX(), player.getEyeY(), player.getZ());
        if (!orig.bounds(MAX_CUT_REACH).contains(eye)) {
            return false;
        }
        Vec3d mid = orig.node(orig.nodeCount() / 2);
        BlockPos midBlock = BlockPos.containing(mid.x(), mid.y(), mid.z());
        if (!level.isLoaded(midBlock) || !level.mayInteract(player, midBlock)) {
            return false;
        }
        removeCableInternal(level, cableId);
        setDirty();
        level.playSound(null, mid.x(), mid.y(), mid.z(),
                SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 0.9f);
        return true;
    }

    @Nullable
    public CableState getCable(UUID id) {
        return cables.get(id);
    }

    @Nullable
    public CableRaycast.Hit raycast(Vec3d origin, Vec3d dir, double maxDistance) {
        return CableRaycast.raycast(origin, dir, maxDistance, 0.12, cables.values());
    }

    @Nullable
    public CableState findTargetedDangling(Vec3d origin, Vec3d dir, double maxDistance) {
        List<CableState> candidates = new ArrayList<>();
        for (CableState c : cables.values()) {
            if (c.start().pinned() ^ c.end().pinned()) {
                candidates.add(c);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        CableRaycast.Hit hit = CableRaycast.raycast(origin, dir, maxDistance, 0.14, candidates);
        return hit != null ? cables.get(hit.cableId()) : null;
    }

    /**
     * Public connectivity API for external mods (Ordnance generators, radars, cameras, computers):
     * traces the complete Power or Data circuit across cables, hubs, insulators, racks, and
     * stackable Conduit Glands.
     */
    public static Set<BlockPos> connectedBlocks(ServerLevel level, BlockPos origin, CableDomain domain) {
        CableWorldManager manager = level.getDataStorage().get(TYPE);
        if (manager == null) {
            return Set.of(origin);
        }
        CircuitGraph.TraceResult trace = CircuitGraph.traceFromBlock(
                new BlockCoord(origin.getX(), origin.getY(), origin.getZ()),
                domain,
                manager.cables.values(),
                new LevelTopologyContext(level)
        );
        Set<BlockPos> result = new HashSet<>(trace.anchorBlocks().size());
        for (BlockCoord c : trace.anchorBlocks()) {
            result.add(new BlockPos(c.x(), c.y(), c.z()));
        }
        return result;
    }

    public static Set<BlockPos> connectedBlocks(ServerLevel level, BlockPos origin, CableType type) {
        return connectedBlocks(level, origin, type.domain());
    }

    public Collection<CableState> allCables() {
        return cables.values();
    }

    public void syncAllTo(ServerPlayer player) {
        ServerPlayNetworking.send(player, new CableSyncPayload(serializeAll()));
    }

    /**
     * Updates the far-side Red/Green indicator LEDs on every {@link ConduitGlandBlock} in the
     * chain containing {@code pos}:
     * <ul>
     *   <li>The {@code +axis} face LEDs glow green iff a cable of that domain is attached on the {@code -axis} far side.</li>
     *   <li>The {@code -axis} face LEDs glow green iff a cable of that domain is attached on the {@code +axis} far side.</li>
     * </ul>
     */
    private void refreshGlandChainLeds(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            return;
        }
        BlockState startState = level.getBlockState(pos);
        if (!(startState.getBlock() instanceof ConduitGlandBlock)) {
            return;
        }
        List<BlockPos> chain = ConduitGlandBlock.findChain(level, pos);
        if (chain.isEmpty()) {
            return;
        }
        Direction.Axis axis = startState.getValue(ConduitGlandBlock.AXIS);
        BlockPos negEnd = chain.get(0);
        BlockPos posEnd = chain.get(chain.size() - 1);

        boolean negHasPower = hasIntactCableOnGlandSide(negEnd, axis, false, CableDomain.POWER);
        boolean negHasData = hasIntactCableOnGlandSide(negEnd, axis, false, CableDomain.DATA);
        boolean posHasPower = hasIntactCableOnGlandSide(posEnd, axis, true, CableDomain.POWER);
        boolean posHasData = hasIntactCableOnGlandSide(posEnd, axis, true, CableDomain.DATA);

        updatingGlandLeds = true;
        try {
            for (BlockPos glandPos : chain) {
                BlockState cur = level.getBlockState(glandPos);
                if (!(cur.getBlock() instanceof ConduitGlandBlock)) {
                    continue;
                }
                // Show far-side connection state on each exposed end
                boolean showPosPower = glandPos.equals(posEnd) && negHasPower;
                boolean showPosData = glandPos.equals(posEnd) && negHasData;
                boolean showNegPower = glandPos.equals(negEnd) && posHasPower;
                boolean showNegData = glandPos.equals(negEnd) && posHasData;

                BlockState updated = cur
                        .setValue(ConduitGlandBlock.POS_POWER_LED, showPosPower)
                        .setValue(ConduitGlandBlock.POS_DATA_LED, showPosData)
                        .setValue(ConduitGlandBlock.NEG_POWER_LED, showNegPower)
                        .setValue(ConduitGlandBlock.NEG_DATA_LED, showNegData);
                if (!updated.equals(cur)) {
                    level.setBlock(glandPos, updated, 3);
                }
            }
        } finally {
            updatingGlandLeds = false;
        }
    }

    private boolean hasIntactCableOnGlandSide(BlockPos glandPos, Direction.Axis axis,
                                              boolean positiveFace, CableDomain domain) {
        BlockCoord coord = new BlockCoord(glandPos.getX(), glandPos.getY(), glandPos.getZ());
        for (CableState c : cables.values()) {
            if (!c.isIntactLink() || !c.type().carries(domain)) {
                continue;
            }
            if (isPinnedOnGlandSide(c.start(), coord, axis, positiveFace)
                    || isPinnedOnGlandSide(c.end(), coord, axis, positiveFace)) {
                return true;
            }
        }
        return false;
    }

    /** Physically severs any cables passing through the given blast sphere (for explosions/shells). */
    public int severInSphere(ServerLevel level, Vec3d center, double radius) {
        double rSq = radius * radius;
        List<Map.Entry<UUID, Integer>> toSever = new ArrayList<>();
        for (CableState cable : cables.values()) {
            if (!cable.bounds(radius).contains(center)) {
                continue;
            }
            Vec3d[] nodes = cable.nodes();
            int bestSeg = -1;
            double bestDistSq = rSq;
            for (int i = 0; i < nodes.length - 1; i++) {
                Vec3d mid = nodes[i].lerp(nodes[i + 1], 0.5);
                double dSq = mid.distanceToSq(center);
                if (dSq <= bestDistSq) {
                    bestDistSq = dSq;
                    bestSeg = i;
                }
            }
            if (bestSeg >= 0) {
                toSever.add(Map.entry(cable.id(), bestSeg));
            }
        }
        int severed = 0;
        for (Map.Entry<UUID, Integer> entry : toSever) {
            CableState orig = cables.get(entry.getKey());
            if (orig == null) {
                continue;
            }
            removeCableInternal(level, orig.id());
            CableSolver.CutResult split = CableSolver.cutAt(orig, entry.getValue(), UUID.randomUUID(), UUID.randomUUID());
            if (split.left() != null) {
                cables.put(split.left().id(), split.left());
                rebuildWatchEntry(split.left());
                markEndpointGlandsDirty(split.left());
                activeCables.add(split.left().id());
                broadcastUpsert(level, split.left());
            }
            if (split.right() != null) {
                cables.put(split.right().id(), split.right());
                rebuildWatchEntry(split.right());
                markEndpointGlandsDirty(split.right());
                activeCables.add(split.right().id());
                broadcastUpsert(level, split.right());
            }
            severed++;
        }
        if (severed > 0) {
            setDirty();
        }
        return severed;
    }

    private static boolean isPinnedOnGlandSide(CableEndpoint ep, BlockCoord coord,
                                               Direction.Axis axis, boolean positiveFace) {
        if (!ep.pinned() || !coord.equals(ep.anchorBlock()) || ep.pinNormal() == null) {
            return false;
        }
        double n = switch (axis) {
            case X -> ep.pinNormal().x();
            case Y -> ep.pinNormal().y();
            case Z -> ep.pinNormal().z();
        };
        return positiveFace ? n > 0.5 : n < -0.5;
    }

    private void markEndpointGlandsDirty(CableState state) {
        if (state.start().pinned() && state.start().anchorBlock() != null) {
            BlockCoord c = state.start().anchorBlock();
            dirtyGlands.add(BlockPos.asLong(c.x(), c.y(), c.z()));
        }
        if (state.end().pinned() && state.end().anchorBlock() != null) {
            BlockCoord c = state.end().anchorBlock();
            dirtyGlands.add(BlockPos.asLong(c.x(), c.y(), c.z()));
        }
    }

    private void removeCableInternal(ServerLevel level, UUID cableId) {
        CableState removed = cables.remove(cableId);
        if (removed != null) {
            markEndpointGlandsDirty(removed);
            PowerGridRouter.invalidate(level.dimension());
        }
        activeCables.remove(cableId);
        looseDespawnTimers.remove(cableId);
        clearWatchEntry(cableId);
        broadcastRemove(level, cableId);
    }

    private void checkAnchorSupports(ServerLevel level, CableState cable) {
        if (cable.start().pinned() && !isAnchorSupported(level, cable.start())) {
            BlockCoord old = cable.start().anchorBlock();
            cable.setStart(CableEndpoint.free());
            if (old != null) {
                dirtyGlands.add(BlockPos.asLong(old.x(), old.y(), old.z()));
            }
        }
        if (cable.end().pinned() && !isAnchorSupported(level, cable.end())) {
            BlockCoord old = cable.end().anchorBlock();
            cable.setEnd(CableEndpoint.free());
            if (old != null) {
                dirtyGlands.add(BlockPos.asLong(old.x(), old.y(), old.z()));
            }
        }
    }

    private boolean isAnchorSupported(ServerLevel level, CableEndpoint ep) {
        if (!ep.pinned() || ep.anchorBlock() == null) {
            return false;
        }
        BlockPos pos = new BlockPos(ep.anchorBlock().x(), ep.anchorBlock().y(), ep.anchorBlock().z());
        if (!level.hasChunkAt(pos)) {
            return true;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        return !shape.isEmpty();
    }

    private boolean allSpannedChunksLoaded(ServerLevel level, CableState cable) {
        Aabb b = cable.bounds(1.0);
        int minCx = ((int) Math.floor(b.minX())) >> 4;
        int maxCx = ((int) Math.floor(b.maxX())) >> 4;
        int minCz = ((int) Math.floor(b.minZ())) >> 4;
        int maxCz = ((int) Math.floor(b.maxZ())) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private void rebuildWatchEntry(CableState state) {
        clearWatchEntry(state.id());
        Set<BlockCoord> watched;
        if (state.type().isConcealed()) {
            watched = new HashSet<>(2);
            if (state.start().anchorBlock() != null) {
                watched.add(state.start().anchorBlock());
            }
            if (state.end().anchorBlock() != null) {
                watched.add(state.end().anchorBlock());
            }
        } else {
            watched = CableWatchSet.compute(state);
        }
        watchedByCable.put(state.id(), watched);
        for (BlockCoord c : watched) {
            long packed = BlockPos.asLong(c.x(), c.y(), c.z());
            watchIndex.computeIfAbsent(packed, k -> new HashSet<>()).add(state.id());
        }
    }

    private void clearWatchEntry(UUID cableId) {
        Set<BlockCoord> prev = watchedByCable.remove(cableId);
        if (prev == null) {
            return;
        }
        for (BlockCoord c : prev) {
            long packed = BlockPos.asLong(c.x(), c.y(), c.z());
            Set<UUID> set = watchIndex.get(packed);
            if (set != null) {
                set.remove(cableId);
                if (set.isEmpty()) {
                    watchIndex.remove(packed);
                }
            }
        }
    }

    private void broadcastUpsert(ServerLevel level, CableState cable) {
        CableUpsertPayload payload = new CableUpsertPayload(CableSnapshot.fromState(cable));
        boolean sleeping = cable.isSleeping();
        Aabb expanded = sleeping ? null : cable.bounds(ModernEngineeringConfig.cableBroadcastRangeBlocks());
        for (ServerPlayer player : level.players()) {
            if (sleeping || expanded.contains(new Vec3d(player.getX(), player.getY(), player.getZ()))) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    private void broadcastRemove(ServerLevel level, UUID cableId) {
        CableRemovePayload payload = new CableRemovePayload(cableId);
        for (ServerPlayer player : level.players()) {
            ServerPlayNetworking.send(player, payload);
        }
    }
}
