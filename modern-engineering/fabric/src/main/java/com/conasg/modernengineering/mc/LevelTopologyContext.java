package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import com.conasg.modernengineering.api.display.AbstractWallDisplayBlock;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import team.reborn.energy.api.EnergyStorage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/**
 * Bridges a Minecraft {@link Level} (server or client) into {@link CircuitGraph.TopologyContext}
 * with full support for Junction Hubs, Insulators, Cable Racks, stackable Conduit Glands,
 * toggleable Breaker Panels, multi-block monitors, touching machine/equipment banks (auto-sharing
 * Power &amp; Data when bolted side-by-side), and encrypted Wireless Data Transceivers.
 */
public final class LevelTopologyContext implements CircuitGraph.TopologyContext {

    private static final int MAX_STACK_BRIDGE = 64;

    private final Level level;
    private final boolean allowWireless;

    public LevelTopologyContext(Level level) {
        this(level, true);
    }

    public LevelTopologyContext(Level level, boolean allowWireless) {
        this.level = level;
        this.allowWireless = allowWireless;
    }

    @Override
    public boolean isMultiPortConnector(BlockCoord coord) {
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof JunctionHubBlock
                || block instanceof PoleTransformerBlock
                || block instanceof SubstationTransformerBlock
                || block instanceof HvBushingBlock
                || block instanceof InsulatorBlock
                || block instanceof AbstractWallDisplayBlock
                || block instanceof WirelessTransceiverBlock
                || block instanceof SolarPanelBlock
                || block instanceof BatteryBankBlock
                || block instanceof CoalGeneratorBlock
                || block instanceof IndustrialMachineBlock
                || block instanceof LightFixtureBlock
                || block instanceof LightSwitchBlock
                || block instanceof BlastDoorBlock
                || block instanceof HeavyBlastDoorBlock
                || block instanceof BreakerPanelBlock) {
            return true;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof NetworkDevice || be instanceof PowerTelemetry;
    }

    @Override
    public boolean isHardOpenSwitch(BlockCoord coord, CableDomain domain) {
        if (domain != CableDomain.POWER) {
            return false;
        }
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof LightSwitchBlock && !state.getValue(LightSwitchBlock.ON);
    }

    @Override
    public boolean isOpenBreaker(BlockCoord coord, CableDomain domain) {
        if (domain != CableDomain.POWER) {
            return false;
        }
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof BreakerPanelBlock && !state.getValue(BreakerPanelBlock.CLOSED)) {
            return true;
        }
        return state.getBlock() instanceof LightSwitchBlock && !state.getValue(LightSwitchBlock.ON);
    }

    @Override
    public List<BlockCoord> conduitGlandChain(BlockCoord coord) {
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunkAt(pos)) {
            return List.of();
        }
        if (!(level.getBlockState(pos).getBlock() instanceof ConduitGlandBlock)) {
            return List.of();
        }
        return ConduitGlandBlock.findChainCoords(level, pos);
    }

    @Override
    public List<BlockCoord> wirelessDataPeers(BlockCoord coord) {
        if (!allowWireless || !(level instanceof ServerLevel serverLevel)) {
            return List.of();
        }
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunkAt(pos)) {
            return List.of();
        }
        return WirelessLinkRegistry.activePeers(serverLevel, pos);
    }

    @Override
    public List<BlockCoord> adjacentBridges(BlockCoord coord, CableDomain domain) {
        BlockPos origin = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunkAt(origin)) {
            return List.of();
        }
        List<BlockCoord> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        seen.add(origin);

        // 1. Multi-block NetworkDevices (e.g. Modern Engineering & Modern Warfare wall monitors)
        BlockEntity be = level.getBlockEntity(origin);
        if (be instanceof NetworkDevice dev) {
            List<BlockPos> tiles = dev.networkMultiblockTiles(origin);
            if (tiles.size() > 1) {
                for (BlockPos t : tiles) {
                    if (seen.add(t)) {
                        out.add(new BlockCoord(t.getX(), t.getY(), t.getZ()));
                    }
                }
            }
        }

        // 2. Touching machines & networked equipment auto-share Power & Data when bolted side-by-side!
        //    (BreakerPanelBlock is explicitly excluded so open breakers never get bypassed by adjacency.)
        if (isAutoBridgeDevice(origin)) {
            Queue<BlockPos> q = new ArrayDeque<>();
            q.add(origin);
            int budget = MAX_STACK_BRIDGE;
            while (!q.isEmpty() && budget-- > 0) {
                BlockPos cur = q.poll();
                for (Direction d : Direction.values()) {
                    BlockPos next = cur.relative(d);
                    if (!level.hasChunkAt(next) || seen.contains(next)) {
                        continue;
                    }
                    if (isAutoBridgeDevice(next)) {
                        seen.add(next);
                        q.add(next);
                        out.add(new BlockCoord(next.getX(), next.getY(), next.getZ()));
                    }
                }
            }
        }

        return out;
    }

    private boolean isAutoBridgeDevice(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof BreakerPanelBlock
                || block instanceof LightSwitchBlock
                || block instanceof InsulatorBlock
                || block instanceof JunctionHubBlock
                || block instanceof CableRackBlock
                || block instanceof ConduitGlandBlock) {
            return false;
        }
        if (block instanceof BatteryBankBlock
                || block instanceof SolarPanelBlock
                || block instanceof CoalGeneratorBlock
                || block instanceof IndustrialMachineBlock
                || block instanceof WirelessTransceiverBlock
                || block instanceof AbstractWallDisplayBlock) {
            return true;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof NetworkDevice || be instanceof PowerTelemetry) {
            return true;
        }
        return EnergyStorage.SIDED.find(level, pos, null) != null;
    }
}
