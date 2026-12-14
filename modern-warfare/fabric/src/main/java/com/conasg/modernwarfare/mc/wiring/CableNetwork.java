package com.conasg.modernwarfare.mc.wiring;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernwarfare.mc.BatteryBlock;
import com.conasg.modernwarfare.mc.CiwsBlock;
import com.conasg.modernwarfare.mc.ConsoleBlock;
import com.conasg.modernwarfare.mc.JammerBlock;
import com.conasg.modernwarfare.mc.LaserTurretBlock;
import com.conasg.modernwarfare.mc.LauncherBlock;
import com.conasg.modernwarfare.mc.PanelBlock;
import com.conasg.modernwarfare.mc.RadarBlock;
import com.conasg.modernwarfare.mc.SirenBlock;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/**
 * Resolves ModernWarfare installation connectivity via Flexible Cables ({@link EngineeringNetworkApi}) plus
 * direct physical adjacency between bolted-together ModernWarfare blocks (for example, a cluster of SAM
 * batteries or missile silos touching one another with a single ModernEngineering run back to command).
 *
 * <p>Data discovery traverses ModernEngineering {@code DATA} &amp; {@code COMBINED} cables, Junction Hubs,
 * Insulators, Cable Racks, Conduit Glands, and encrypted Wireless Radio Bridges, while honoring
 * global per-device Data ON/OFF mutes from any Data Network Monitor.
 */
public final class CableNetwork {

    private static final int MAX_NODES = 1024;

    private CableNetwork() {
    }

    /** The first radar reachable from {@code consumer}, or empty if none is linked. */
    public static Optional<BlockPos> findRadar(Level level, BlockPos consumer) {
        List<BlockPos> all = findRadars(level, consumer);
        return all.isEmpty() ? Optional.empty() : Optional.of(all.get(0));
    }

    /**
     * Every radar reachable from {@code consumer} via ModernEngineering data/wireless circuits and
     * bolted-together ModernWarfare neighbours. Radars are picture sources and never relay onward.
     */
    public static List<BlockPos> findRadars(Level level, BlockPos consumer) {
        if (!(level instanceof ServerLevel server)) {
            return List.of();
        }
        if (!EngineeringNetworkApi.isDeviceDataEnabled(server, consumer)) {
            return List.of();
        }
        NetworkIdentity callerId = EngineeringNetworkApi.effectiveIdentity(server, consumer);

        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        List<BlockPos> radars = new ArrayList<>();
        BlockPos start = consumer.immutable();
        queue.add(start);
        visited.add(start);

        int budget = MAX_NODES;
        while (!queue.isEmpty() && budget-- > 0) {
            BlockPos pos = queue.poll();

            // 1. Direct physical adjacency (bolted-together installations)
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (visited.contains(next)) {
                    continue;
                }
                BlockState to = server.getBlockState(next);
                if (to.getBlock() instanceof RadarBlock) {
                    BlockPos imm = next.immutable();
                    visited.add(imm);
                    if (EngineeringNetworkApi.isDeviceDataEnabled(server, imm)
                            && callerId.canCommunicateWith(EngineeringNetworkApi.effectiveIdentity(server, imm))) {
                        radars.add(imm);
                    }
                } else if (isOrdnanceRelay(to.getBlock())) {
                    BlockPos imm = next.immutable();
                    if (EngineeringNetworkApi.isDeviceDataEnabled(server, imm)) {
                        visited.add(imm);
                        queue.add(imm);
                    }
                }
            }

            // 2. ModernEngineering DATA circuit jumps (Data/Combined cables, hubs, glands, wireless links)
            for (BlockPos remote : EngineeringNetworkApi.reachableDataNodes(server, pos)) {
                BlockPos far = remote.immutable();
                if (!visited.add(far) || !server.hasChunkAt(far)) {
                    continue;
                }
                if (!EngineeringNetworkApi.isDeviceDataEnabled(server, far)) {
                    continue;
                }
                Block block = server.getBlockState(far).getBlock();
                if (block instanceof RadarBlock) {
                    if (callerId.canCommunicateWith(EngineeringNetworkApi.effectiveIdentity(server, far))) {
                        radars.add(far);
                    }
                } else if (isOrdnanceRelay(block)) {
                    queue.add(far);
                }
            }
        }
        return radars;
    }

    /** Every launch tube reachable from {@code console} via ModernEngineering data/wireless circuits and adjacency. */
    public static List<BlockPos> findLaunchers(Level level, BlockPos console) {
        if (!(level instanceof ServerLevel server)) {
            return List.of();
        }
        if (!EngineeringNetworkApi.isDeviceDataEnabled(server, console)) {
            return List.of();
        }
        NetworkIdentity callerId = EngineeringNetworkApi.effectiveIdentity(server, console);

        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        List<BlockPos> launchers = new ArrayList<>();
        BlockPos start = console.immutable();
        queue.add(start);
        visited.add(start);

        int budget = MAX_NODES;
        while (!queue.isEmpty() && budget-- > 0) {
            BlockPos pos = queue.poll();

            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (visited.contains(next)) {
                    continue;
                }
                BlockState to = server.getBlockState(next);
                if (isOrdnanceRelay(to.getBlock())) {
                    BlockPos imm = next.immutable();
                    if (EngineeringNetworkApi.isDeviceDataEnabled(server, imm)) {
                        visited.add(imm);
                        queue.add(imm);
                        if (to.getBlock() instanceof LauncherBlock
                                && callerId.canCommunicateWith(EngineeringNetworkApi.effectiveIdentity(server, imm))) {
                            launchers.add(imm);
                        }
                    }
                }
            }

            for (BlockPos remote : EngineeringNetworkApi.reachableDataNodes(server, pos)) {
                BlockPos far = remote.immutable();
                if (!visited.add(far) || !server.hasChunkAt(far)) {
                    continue;
                }
                if (!EngineeringNetworkApi.isDeviceDataEnabled(server, far)) {
                    continue;
                }
                Block block = server.getBlockState(far).getBlock();
                if (block instanceof RadarBlock) {
                    continue; // radars do not relay console -> tube fire commands
                }
                if (block instanceof LauncherBlock
                        && callerId.canCommunicateWith(EngineeringNetworkApi.effectiveIdentity(server, far))) {
                    launchers.add(far);
                }
                if (isOrdnanceRelay(block)) {
                    queue.add(far);
                }
            }
        }
        return launchers;
    }

    /**
     * Every ModernWarfare command endpoint (panels, consoles, etc.) reachable from {@code origins} on
     * the ModernEngineering {@code DATA} circuit and direct adjacency. Used for relaying Strike target
     * coordinates from Radar/UAV monitors to Strike monitors and fire-control consoles.
     */
    public static Set<BlockPos> findDataEndpoints(ServerLevel server, Collection<BlockPos> origins) {
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new LinkedHashSet<>();
        for (BlockPos o : origins) {
            BlockPos imm = o.immutable();
            if (EngineeringNetworkApi.isDeviceDataEnabled(server, imm) && visited.add(imm)) {
                queue.add(imm);
            }
        }
        int budget = MAX_NODES;
        while (!queue.isEmpty() && budget-- > 0) {
            BlockPos pos = queue.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir).immutable();
                if (visited.contains(next)) {
                    continue;
                }
                Block block = server.getBlockState(next).getBlock();
                if ((isOrdnanceRelay(block) || block instanceof ConsoleBlock)
                        && EngineeringNetworkApi.isDeviceDataEnabled(server, next)) {
                    visited.add(next);
                    queue.add(next);
                }
            }
            for (BlockPos remote : EngineeringNetworkApi.reachableDataNodes(server, pos)) {
                BlockPos far = remote.immutable();
                if (!server.hasChunkAt(far) || visited.contains(far)) {
                    continue;
                }
                if (!EngineeringNetworkApi.isDeviceDataEnabled(server, far)) {
                    continue;
                }
                Block block = server.getBlockState(far).getBlock();
                if (isOrdnanceRelay(block) || block instanceof ConsoleBlock) {
                    visited.add(far);
                    queue.add(far);
                }
            }
        }
        return visited;
    }

    /**
     * All blocks reachable from {@code source} on the ModernEngineering {@code POWER} circuit plus direct
     * orthogonal neighbours. Used by {@link com.conasg.modernwarfare.mc.GeneratorBlockEntity} for live
     * consumer telemetry (actual energy transport is handled by ModernEngineering' PowerGridRouter).
     */
    public static Set<BlockPos> findPowerNodes(ServerLevel server, BlockPos source) {
        Set<BlockPos> nodes = new LinkedHashSet<>(EngineeringNetworkApi.reachablePowerNodes(server, source));
        for (Direction dir : Direction.values()) {
            nodes.add(source.relative(dir).immutable());
        }
        nodes.remove(source.immutable());
        return nodes;
    }

    /** ModernWarfare blocks that form bolted-together clusters and propagate data signals when touching. */
    private static boolean isOrdnanceRelay(Block block) {
        return block instanceof BatteryBlock
                || block instanceof LaserTurretBlock
                || block instanceof CiwsBlock
                || block instanceof JammerBlock
                || block instanceof LauncherBlock
                || block instanceof PanelBlock
                || block instanceof ConsoleBlock
                || block instanceof SirenBlock
                || block instanceof IndustrialMachineBlock;
    }
}
