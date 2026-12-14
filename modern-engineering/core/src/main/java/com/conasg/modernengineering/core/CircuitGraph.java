package com.conasg.modernengineering.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java domain-aware circuit tracer across wired cables (Power, Data, Combined),
 * multi-port hubs/insulators, bare-surface corners, 2-lane cable racks, stackable straight-through
 * conduit glands, toggleable breaker panels, and encrypted wireless data links.
 */
public final class CircuitGraph {

    private CircuitGraph() {
    }

    /** Supplies world-block connector semantics (hubs, glands, breakers, wireless radio links). */
    public interface TopologyContext {
        /** True if all same-domain cables attached anywhere on {@code block} bridge together (Hub, Insulator, closed Breaker, Devices). */
        boolean isMultiPortConnector(BlockCoord block);

        /**
         * If {@code block} is part of a straight-through conduit gland chain, returns all blocks in
         * that chain so cables on opposite exposed faces bridge cleanly for the same domain.
         */
        List<BlockCoord> conduitGlandChain(BlockCoord block);

        /**
         * True if {@code block} is an OPEN (OFF) breaker panel for {@code domain}: cables on its
         * LINE and LOAD pins stay isolated rather than bridging across the block.
         */
        default boolean isOpenBreaker(BlockCoord block, CableDomain domain) {
            return false;
        }

        /** True if {@code block} is an OFF inline switch (e.g. Wall Switch) blocking all power bridging. */
        default boolean isHardOpenSwitch(BlockCoord block, CableDomain domain) {
            return false;
        }

        /**
         * For {@link CableDomain#DATA}, returns any remote wireless transceiver blocks currently
         * paired (matching key hash, powered, in range, and unjammed) with {@code block}.
         */
        default List<BlockCoord> wirelessDataPeers(BlockCoord block) {
            return List.of();
        }

        /**
         * Returns any directly-bridged sibling blocks (multi-block monitor tiles, bolted identical
         * stacks such as Battery Banks / Solar Panels / SAM clusters, or a Solar Panel sitting
         * directly on top of a Battery Bank) that share connectivity with {@code block}.
         */
        default List<BlockCoord> adjacentBridges(BlockCoord block, CableDomain domain) {
            return List.of();
        }
    }

    /** Result of tracing a connected Power or Data circuit. */
    public record TraceResult(
            CableDomain domain,
            Set<UUID> cableIds,
            Set<BlockCoord> anchorBlocks,
            Set<BlockCoord> glandBlocks,
            Set<BlockCoord> wirelessReachedBlocks
    ) {
        public boolean isEmpty() {
            return cableIds.isEmpty() && anchorBlocks.isEmpty();
        }
    }

    /** Traces the entire circuit containing {@code seedCable} for {@code domain}. */
    public static TraceResult traceFromCable(
            CableState seedCable,
            CableDomain domain,
            Collection<CableState> allCables,
            TopologyContext ctx
    ) {
        return traceInternal(domain, seedCable.id(), null, allCables, ctx);
    }

    /** Traces the entire circuit containing {@code seedCable} using its primary domain. */
    public static TraceResult traceFromCable(
            CableState seedCable,
            Collection<CableState> allCables,
            TopologyContext ctx
    ) {
        return traceInternal(seedCable.type().domain(), seedCable.id(), null, allCables, ctx);
    }

    /** Traces the entire circuit of {@code domain} connected to {@code seedBlock}. */
    public static TraceResult traceFromBlock(
            BlockCoord seedBlock,
            CableDomain domain,
            Collection<CableState> allCables,
            TopologyContext ctx
    ) {
        return traceInternal(domain, null, seedBlock, allCables, ctx);
    }

    private static TraceResult traceInternal(
            CableDomain domain,
            UUID seedCableId,
            BlockCoord seedBlock,
            Collection<CableState> allCables,
            TopologyContext ctx
    ) {
        Map<UUID, CableState> domainCables = new HashMap<>();
        Map<BlockCoord, List<CableState>> byAnchor = new HashMap<>();

        for (CableState c : allCables) {
            if (!c.type().carries(domain)) {
                continue;
            }
            domainCables.put(c.id(), c);
            if (c.start().pinned() && c.start().anchorBlock() != null) {
                byAnchor.computeIfAbsent(c.start().anchorBlock(), k -> new ArrayList<>()).add(c);
            }
            if (c.end().pinned() && c.end().anchorBlock() != null) {
                byAnchor.computeIfAbsent(c.end().anchorBlock(), k -> new ArrayList<>()).add(c);
            }
        }

        Set<UUID> visitedCables = new HashSet<>();
        Set<BlockCoord> visitedBlocks = new HashSet<>();
        Set<BlockCoord> visitedGlands = new HashSet<>();
        Set<BlockCoord> visitedWirelessNodes = new HashSet<>();
        Set<BlockCoord> visitedBridgeNodes = new HashSet<>();
        Set<BlockCoord> reachedViaWireless = new HashSet<>();

        Queue<CableEntry> cableQueue = new ArrayDeque<>();
        Queue<EndpointNode> endpointQueue = new ArrayDeque<>();

        if (seedCableId != null) {
            CableState seed = domainCables.get(seedCableId);
            if (seed != null) {
                visitedCables.add(seed.id());
                cableQueue.add(new CableEntry(seed, false));
            }
        }
        if (seedBlock != null) {
            visitedBlocks.add(seedBlock);
            endpointQueue.add(new EndpointNode(seedBlock, null, false, false));
        }

        while (!cableQueue.isEmpty() || !endpointQueue.isEmpty()) {
            while (!cableQueue.isEmpty()) {
                CableEntry entry = cableQueue.poll();
                CableState cur = entry.cable();
                boolean isConcealed = cur.type().isConcealed();
                if (cur.start().pinned() && cur.start().anchorBlock() != null) {
                    endpointQueue.add(new EndpointNode(cur.start().anchorBlock(), cur.start().pinPoint(), entry.viaWireless(), isConcealed));
                }
                if (cur.end().pinned() && cur.end().anchorBlock() != null) {
                    endpointQueue.add(new EndpointNode(cur.end().anchorBlock(), cur.end().pinPoint(), entry.viaWireless(), isConcealed));
                }
            }

            while (!endpointQueue.isEmpty()) {
                EndpointNode ep = endpointQueue.poll();
                BlockCoord block = ep.block();
                visitedBlocks.add(block);
                if (ep.viaWireless()) {
                    reachedViaWireless.add(block);
                }

                // 0. Wireless Data Bridge (DATA domain only!)
                if (domain == CableDomain.DATA && visitedWirelessNodes.add(block)) {
                    List<BlockCoord> peers = ctx.wirelessDataPeers(block);
                    if (!peers.isEmpty()) {
                        for (BlockCoord peer : peers) {
                            if (visitedWirelessNodes.add(peer)) {
                                visitedBlocks.add(peer);
                                reachedViaWireless.add(peer);
                                enqueueAllOnBlock(peer, byAnchor, visitedCables, cableQueue, true);
                                // Also queue peer itself in case a device/hub sits on it
                                endpointQueue.add(new EndpointNode(peer, null, true, false));
                            }
                        }
                    }
                }

                // 0b. Multi-block siblings & bolted-stack bridges (monitors, battery banks, solar-on-battery)
                if (visitedBridgeNodes.add(block)) {
                    List<BlockCoord> bridged = ctx.adjacentBridges(block, domain);
                    if (!bridged.isEmpty()) {
                        for (BlockCoord sibling : bridged) {
                            if (visitedBridgeNodes.add(sibling)) {
                                visitedBlocks.add(sibling);
                                if (ep.viaWireless()) {
                                    reachedViaWireless.add(sibling);
                                }
                                enqueueAllOnBlock(sibling, byAnchor, visitedCables, cableQueue, ep.viaWireless());
                                endpointQueue.add(new EndpointNode(sibling, null, ep.viaWireless(), false));
                            }
                        }
                    }
                }

                // 1. Conduit Gland chain bridges all cables of this domain attached to either end
                List<BlockCoord> glandChain = ctx.conduitGlandChain(block);
                if (!glandChain.isEmpty()) {
                    visitedGlands.addAll(glandChain);
                    for (BlockCoord g : glandChain) {
                        visitedBlocks.add(g);
                        if (ep.viaWireless()) {
                            reachedViaWireless.add(g);
                        }
                        enqueueAllOnBlock(g, byAnchor, visitedCables, cableQueue, ep.viaWireless());
                    }
                    continue;
                }

                // 1b. Hard open switch (OFF Wall Light Switch): strictly isolates power across the block
                if (ctx.isHardOpenSwitch(block, domain)) {
                    continue;
                }

                // 2. Open Breaker Panel blocks bridging between separate LINE/LOAD pins (and blocks all concealed wires)
                boolean openBreaker = ctx.isOpenBreaker(block, domain);

                // 3. Multi-port connector (Junction Hub, Insulator, Closed Breaker, NetworkDevice, or seed block)
                if (!openBreaker && (ctx.isMultiPortConnector(block) || ep.pinPoint() == null)) {
                    enqueueAllOnBlock(block, byAnchor, visitedCables, cableQueue, ep.viaWireless());
                    continue;
                }

                // 4. Bare block face, Cable Rack, or Open Breaker: only bridge cables sharing the same pin/terminal
                List<CableState> attached = byAnchor.get(block);
                if (attached == null) {
                    continue;
                }
                for (CableState neighbor : attached) {
                    if (visitedCables.contains(neighbor.id())) {
                        continue;
                    }
                    if (openBreaker && (ep.viaConcealed() || neighbor.type().isConcealed())) {
                        continue;
                    }
                    if (sharesPin(neighbor.start(), block, ep.pinPoint())
                            || sharesPin(neighbor.end(), block, ep.pinPoint())) {
                        visitedCables.add(neighbor.id());
                        cableQueue.add(new CableEntry(neighbor, ep.viaWireless()));
                    }
                }
            }
        }

        return new TraceResult(domain, visitedCables, visitedBlocks, visitedGlands, reachedViaWireless);
    }

    private static void enqueueAllOnBlock(
            BlockCoord block,
            Map<BlockCoord, List<CableState>> byAnchor,
            Set<UUID> visitedCables,
            Queue<CableEntry> queue,
            boolean viaWireless
    ) {
        List<CableState> list = byAnchor.get(block);
        if (list == null) {
            return;
        }
        for (CableState c : list) {
            if (visitedCables.add(c.id())) {
                queue.add(new CableEntry(c, viaWireless));
            }
        }
    }

    private static boolean sharesPin(CableEndpoint ep, BlockCoord block, Vec3d pinPoint) {
        return ep.pinned()
                && block.equals(ep.anchorBlock())
                && ep.pinPoint() != null
                && pinPoint != null
                && ep.pinPoint().distanceToSq(pinPoint) < 0.09 * 0.09;
    }

    private record CableEntry(CableState cable, boolean viaWireless) {
    }

    private record EndpointNode(BlockCoord block, Vec3d pinPoint, boolean viaWireless, boolean viaConcealed) {
    }
}
