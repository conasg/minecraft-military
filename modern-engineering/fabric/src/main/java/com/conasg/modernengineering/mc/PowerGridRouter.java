package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CircuitGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.EnergyStorageUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Distributes Team Reborn Energy across all active {@link CableDomain#POWER} circuits
 * (Power &amp; Combined cables, Junction Hubs, Insulators, Cable Racks, Conduit Glands,
 * CLOSED Breaker Panels, bolted Battery Bank stacks, and Solar-on-Battery stacks).
 * <p>
 * Tracks actual per-tick extracted/inserted energy per block so Power Grid Monitors can display
 * real measured transfer rates even for third-party EnergyStorage blocks.
 */
public final class PowerGridRouter {

    private static final long MAX_TRANSFER_PER_PAIR_PER_TICK = 512L;
    private static final long CIRCUIT_CACHE_TTL_TICKS = 40L;

    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> LAST_EXTRACTED = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> LAST_INSERTED = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, CachedCircuits> CIRCUIT_CACHE = new ConcurrentHashMap<>();

    private record CachedCircuits(List<List<BlockPos>> circuits, long expiresAtTick) {
    }

    private record NodeStorage(BlockPos pos, EnergyStorage storage) {
    }

    private PowerGridRouter() {
    }

    public static long measuredExtractPerTick(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Long> map = LAST_EXTRACTED.get(level.dimension());
        return map != null ? map.getOrDefault(pos, 0L) : 0L;
    }

    public static long measuredInsertPerTick(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Long> map = LAST_INSERTED.get(level.dimension());
        return map != null ? map.getOrDefault(pos, 0L) : 0L;
    }

    public static void invalidate(ResourceKey<Level> dimension) {
        CIRCUIT_CACHE.remove(dimension);
    }

    public static void clearAll() {
        LAST_EXTRACTED.clear();
        LAST_INSERTED.clear();
        CIRCUIT_CACHE.clear();
    }

    /**
     * Pushes energy directly to touching machine/battery neighbors (ignoring open Breaker Panels)
     * so bolted-together equipment banks share power even before any cable is laid.
     */
    public static void pushToTouching(ServerLevel level, BlockPos pos, EnergyStorage src, boolean isBattery) {
        if (src.getAmount() <= 0L) {
            return;
        }
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            BlockPos adj = pos.relative(dir);
            if (!level.hasChunkAt(adj)) {
                continue;
            }
            if (level.getBlockState(adj).getBlock() instanceof BreakerPanelBlock
                    || level.getBlockState(adj).getBlock() instanceof LightSwitchBlock) {
                continue;
            }
            EnergyStorage dst = EnergyStorage.SIDED.find(level, adj, dir.getOpposite());
            if (dst == null || dst == src || !dst.supportsInsertion()) {
                continue;
            }
            if (isBattery && dst.supportsExtraction()) {
                // Equalize gently between adjacent batteries so stacked banks share charge evenly
                long diff = src.getAmount() - dst.getAmount();
                if (diff > 2L) {
                    EnergyStorageUtil.move(src, dst, Math.min(MAX_TRANSFER_PER_PAIR_PER_TICK, diff / 2L), null);
                }
            } else {
                EnergyStorageUtil.move(src, dst, MAX_TRANSFER_PER_PAIR_PER_TICK, null);
            }
            if (src.getAmount() <= 0L) {
                break;
            }
        }
    }

    public static void tickPowerGrid(ServerLevel level, Collection<CableState> cables) {
        Map<BlockPos, Long> extractedThisTick = new HashMap<>();
        Map<BlockPos, Long> insertedThisTick = new HashMap<>();

        if (!cables.isEmpty()) {
            ResourceKey<Level> dim = level.dimension();
            long now = level.getGameTime();
            CachedCircuits cached = CIRCUIT_CACHE.get(dim);
            List<List<BlockPos>> circuits;
            if (cached != null && now < cached.expiresAtTick()) {
                circuits = cached.circuits();
            } else {
                circuits = compileCircuits(level, cables);
                CIRCUIT_CACHE.put(dim, new CachedCircuits(circuits, now + CIRCUIT_CACHE_TTL_TICKS));
            }
            for (List<BlockPos> anchors : circuits) {
                routeCircuit(level, anchors, extractedThisTick, insertedThisTick);
            }
        }

        LAST_EXTRACTED.put(level.dimension(), extractedThisTick);
        LAST_INSERTED.put(level.dimension(), insertedThisTick);
    }

    private static List<List<BlockPos>> compileCircuits(ServerLevel level, Collection<CableState> cables) {
        LevelTopologyContext topo = new LevelTopologyContext(level);
        Set<UUID> visitedCables = new HashSet<>();
        List<List<BlockPos>> compiled = new ArrayList<>();

        for (CableState cable : cables) {
            if (!cable.isIntactLink() || !cable.type().carries(CableDomain.POWER)) {
                continue;
            }
            if (visitedCables.contains(cable.id())) {
                continue;
            }
            CircuitGraph.TraceResult circuit = CircuitGraph.traceFromCable(cable, CableDomain.POWER, cables, topo);
            visitedCables.addAll(circuit.cableIds());
            if (circuit.anchorBlocks().size() >= 2) {
                List<BlockPos> anchors = new ArrayList<>(circuit.anchorBlocks().size());
                for (BlockCoord c : circuit.anchorBlocks()) {
                    anchors.add(new BlockPos(c.x(), c.y(), c.z()));
                }
                compiled.add(anchors);
            }
        }
        return compiled;
    }

    private static void routeCircuit(ServerLevel level, List<BlockPos> anchorBlocks,
                                     Map<BlockPos, Long> extractedMap, Map<BlockPos, Long> insertedMap) {
        if (anchorBlocks.size() < 2) {
            return;
        }
        List<NodeStorage> pureSources = new ArrayList<>();
        List<NodeStorage> batteries = new ArrayList<>();
        List<NodeStorage> consumers = new ArrayList<>();

        for (BlockPos pos : anchorBlocks) {
            if (!level.hasChunkAt(pos)) {
                continue;
            }
            EnergyStorage storage = EnergyStorage.SIDED.find(level, pos, null);
            if (storage == null) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            NodeStorage node = new NodeStorage(pos, storage);
            boolean isBattery = be instanceof BatteryBankBlockEntity;
            if (isBattery) {
                batteries.add(node);
            } else {
                boolean canExtract = storage.supportsExtraction();
                boolean canInsert = storage.supportsInsertion();
                if (canExtract && !canInsert) {
                    pureSources.add(node);
                } else if (canInsert && !canExtract) {
                    consumers.add(node);
                } else if (canExtract && canInsert) {
                    batteries.add(node);
                }
            }
        }

        // Phase 1: Pure sources (Solar Panels, Coal Generators) -> Direct consumers
        transferAll(pureSources, consumers, extractedMap, insertedMap);
        // Phase 2: Surplus from pure sources -> Charge batteries
        transferAll(pureSources, batteries, extractedMap, insertedMap);
        // Phase 3: Batteries -> Any consumers still hungry (nighttime / peak load)
        transferAll(batteries, consumers, extractedMap, insertedMap);
    }

    private static void transferAll(List<NodeStorage> fromList, List<NodeStorage> toList,
                                    Map<BlockPos, Long> extractedMap, Map<BlockPos, Long> insertedMap) {
        if (fromList.isEmpty() || toList.isEmpty()) {
            return;
        }
        for (NodeStorage src : fromList) {
            long available = src.storage().getAmount();
            if (available <= 0L) {
                continue;
            }
            List<NodeStorage> hungry = new ArrayList<>(toList.size());
            for (NodeStorage dst : toList) {
                if (src.storage() != dst.storage() && dst.storage().getAmount() < dst.storage().getCapacity()) {
                    hungry.add(dst);
                }
            }
            if (hungry.isEmpty()) {
                continue;
            }
            // Pass 1: fair-share split so one large buffer never starves sibling consumers
            long fairShare = Math.min(MAX_TRANSFER_PER_PAIR_PER_TICK, Math.max(1L, available / hungry.size()));
            for (NodeStorage dst : hungry) {
                if (src.storage().getAmount() <= 0L) {
                    break;
                }
                long moved = EnergyStorageUtil.move(src.storage(), dst.storage(), fairShare, null);
                if (moved > 0L) {
                    extractedMap.merge(src.pos(), moved, Long::sum);
                    insertedMap.merge(dst.pos(), moved, Long::sum);
                }
            }
            // Pass 2: sweep any leftover energy to receivers that still have room
            for (NodeStorage dst : hungry) {
                if (src.storage().getAmount() <= 0L) {
                    break;
                }
                if (dst.storage().getAmount() < dst.storage().getCapacity()) {
                    long moved = EnergyStorageUtil.move(src.storage(), dst.storage(), MAX_TRANSFER_PER_PAIR_PER_TICK, null);
                    if (moved > 0L) {
                        extractedMap.merge(src.pos(), moved, Long::sum);
                        insertedMap.merge(dst.pos(), moved, Long::sum);
                    }
                }
            }
        }
    }
}
