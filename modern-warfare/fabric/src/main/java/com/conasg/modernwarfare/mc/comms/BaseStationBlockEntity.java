package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernengineering.mc.LongRangeAntennaBlock;
import com.conasg.modernengineering.mc.SatelliteDishBlock;
import com.conasg.modernengineering.mc.ShortRangeAntennaBlock;
import com.conasg.modernwarfare.core.comms.BaseLink;
import com.conasg.modernwarfare.core.comms.CommsNode;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the antennas wired to it, keeps its battery, and tells {@link RadioRegistry} how it stands, so that tablets keep
 * their link while its land is not loaded.
 */
public final class BaseStationBlockEntity extends WireTerminalBlockEntity {

    private static final int CHECKS = 20;
    private static final long DRAW_PER_TICK = 8;
    /** Five minutes without the cable. */
    private static final long CAPACITY = DRAW_PER_TICK * 20 * 60 * 5;
    private static final long MOST_IN = 128;

    private static final class Energy extends ThrottledEnergyStorage {
        Energy(BaseStationBlockEntity owner) {
            super(owner, CAPACITY, MOST_IN, 0);
        }

        boolean consume(long much) {
            if (amount < much) {
                return false;
            }
            amount -= much;
            markEnergyChanged();
            return true;
        }
    }

    private final Energy energy = new Energy(this);
    private List<RadioRegistry.Receiver> antennas = List.of();
    private boolean powered;
    private int knockedOut;

    public BaseStationBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.BASE_STATION_BE, pos, state);
    }

    public EnergyStorage energy() {
        return energy;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BaseStationBlockEntity station) {
        if (level instanceof ServerLevel server && (server.getGameTime() + pos.asLong()) % CHECKS == 0) {
            station.check(server);
        }
    }

    /** Once a second: uses its power and looks for its antennas. */
    public void check(ServerLevel server) {
        knockedOut = Math.max(0, knockedOut - CHECKS);
        // With its power line in land that is not running, nobody can tell, so it stays as it was
        powered = !ModernWarfareConfig.requirePower() || energy.consume(DRAW_PER_TICK * CHECKS) || (powered && isSupplyOutOfSight(server));
        antennas = findAntennas(server);
        publish(server);
    }

    private boolean isSupplyOutOfSight(ServerLevel server) {
        return EngineeringNetworkApi.reachablePowerNodes(server, getBlockPos()).stream().anyMatch(node -> !server.isLoaded(node));
    }

    private List<RadioRegistry.Receiver> findAntennas(ServerLevel server) {
        BlockPos self = getBlockPos();
        if (!EngineeringNetworkApi.isDeviceDataEnabled(server, self)) {
            return List.of();
        }
        Map<BlockPos, RadioRegistry.Receiver> found = new HashMap<>();
        for (BlockPos node : EngineeringNetworkApi.reachableDataNodes(server, self)) {
            if (server.isLoaded(node)) {
                RadioRegistry.Receiver one = antennaAt(server, node);
                if (one != null) {
                    found.put(one.pos(), one);
                }
            } else {
                // Where the land has gone, what was there before still counts
                antennas.stream().filter(a -> !server.isLoaded(a.pos())).forEach(a -> found.put(a.pos(), a));
            }
        }
        List<RadioRegistry.Receiver> all = new ArrayList<>(found.values());
        all.sort(Comparator.comparingLong(a -> a.pos().asLong()));
        return List.copyOf(all);
    }

    @Nullable
    private RadioRegistry.Receiver antennaAt(ServerLevel server, BlockPos node) {
        BlockState state = server.getBlockState(node);
        Block block = state.getBlock();
        CommsNode.NodeKind kind = block instanceof SatelliteDishBlock ? CommsNode.NodeKind.SATCOM : block instanceof LongRangeAntennaBlock ? CommsNode.NodeKind.LONG_ANTENNA
                : block instanceof ShortRangeAntennaBlock ? CommsNode.NodeKind.SHORT_ANTENNA : null;
        if (kind == null) {
            return null;
        }
        BlockPos tip = (kind == CommsNode.NodeKind.LONG_ANTENNA ? LongRangeAntennaBlock.tipPosFromBase(LongRangeAntennaBlock.basePosOf(node, state)) : node).immutable();
        return new RadioRegistry.Receiver(tip, teamId(), kind.defaultRange(), CommsWorldRegistry.sampleOverburden(server, tip));
    }

    private boolean isRunning() {
        return powered && knockedOut == 0 && !DimensionInterference.isScrambled(level);
    }

    private void publish(ServerLevel server) {
        RadioRegistry.get(server).put(new RadioRegistry.Base(getBlockPos().immutable(), teamId(), isRunning(), percent(), antennas));
        boolean lit = isRunning() && !antennas.isEmpty();
        if (getBlockState().getValue(BaseStationBlock.LIT) != lit) {
            server.setBlock(getBlockPos(), getBlockState().setValue(BaseStationBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
    }

    private int percent() {
        return ModernWarfareConfig.requirePower() ? (int) (energy.getAmount() * 100 / CAPACITY) : -1;
    }

    /** It works for the team of whoever last had their hands on it. */
    void use(ServerLevel server, ServerPlayer player) {
        boolean taken = !teamId().equals(TeamManager.teamIdOf(player));
        if (taken) {
            setTeamId(TeamManager.teamIdOf(player));
        }
        check(server);
        double range = antennas.stream().mapToDouble(RadioRegistry.Receiver::range).max().orElse(0);
        String how = !isRunning() ? knockedOut > 0 || powered ? "disrupted" : "no_power" : range <= 0 ? "no_antenna" : Double.isInfinite(range) ? "everywhere" : "running";
        Component says = Component.translatable("message.modern_warfare.base_station." + how, Math.round(BaseLink.reach(range) / 10) * 10);
        player.sendOverlayMessage(taken ? Component.translatable("message.modern_warfare.base_station.taken", says) : says);
    }

    public void applyEmpDisable(int ticks) {
        knockedOut = Math.max(knockedOut, ticks);
        if (level instanceof ServerLevel server) {
            publish(server);
        }
    }

    @Override
    public String networkDeviceType() {
        return "BASE STATION";
    }

    @Override
    public DeviceStatus networkStatus() {
        return DimensionInterference.isScrambled(level) || knockedOut > 0 ? DeviceStatus.JAMMED : !powered ? DeviceStatus.LOW_POWER
                : antennas.isEmpty() ? DeviceStatus.OFFLINE : DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        return antennas.isEmpty() ? "NO ANTENNA" : antennas.size() + " ANT" + (percent() >= 0 ? " " + percent() + "%" : "");
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            RadioRegistry.get(server).removeBase(pos);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putLong("Energy", energy.getAmount());
        out.putBoolean("Powered", powered);
        out.putInt("KnockedOut", knockedOut);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        energy.setStored(in.getLongOr("Energy", 0));
        powered = in.getBooleanOr("Powered", false);
        knockedOut = in.getIntOr("KnockedOut", 0);
    }
}
