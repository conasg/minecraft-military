package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.core.KeyHasher;
import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernengineering.mc.network.OpenTransceiverPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

import java.util.List;

/**
 * Indoor Radio Base Unit (Part 1 of the two-part wireless DATA system):
 * <ul>
 *   <li>Connect via a Data/Combined cable (e.g. up through a Conduit Gland) to an outdoor
 *       {@link ShortRangeAntennaBlock} (100m, 4 E/t) or 3-block {@link LongRangeAntennaBlock}
 *       (unlimited range, 16 E/t).</li>
 *   <li>Requires a mandatory write-only encryption key (SHA-256 hashed, never viewable after entry).</li>
 *   <li>Evaluates terrain line-of-sight, buried-antenna blocking, and EW jamming automatically.</li>
 * </ul>
 */
public final class WirelessTransceiverBlockEntity extends BlockEntity implements NetworkDevice, PowerTelemetry {

    public static final long CAPACITY = 12_000L;
    public static final long MAX_INSERT = 256L;

    private final class RadioBuffer extends SimpleEnergyStorage {
        RadioBuffer() {
            super(CAPACITY, MAX_INSERT, 0L);
        }

        @Override
        protected void onFinalCommit() {
            setChanged();
        }

        boolean consume(long cost) {
            if (cost <= 0L) {
                return true;
            }
            if (amount >= cost) {
                amount -= cost;
                setChanged();
                return true;
            }
            return false;
        }

        void setStored(long val) {
            this.amount = Math.max(0L, Math.min(capacity, val));
        }
    }

    private final RadioBuffer buffer = new RadioBuffer();
    private String label = "Radio Base";
    private String keyHash = "";
    private boolean hasPower = false;
    private boolean jammed = false;
    private RadioPropagation.AntennaTier antennaTier = RadioPropagation.AntennaTier.NONE;
    @Nullable
    private BlockPos antennaTipPos = null;
    private List<BlockCoord> cachedPeers = List.of();
    private int bestSignalPercent = 0;
    private String signalReason = "NO ANTENNA";
    private int scanTick = 0;
    private boolean registered = false;
    private int empDisabledTicks = 0;

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            this.empDisabledTicks = Math.max(this.empDisabledTicks, ticks);
            this.jammed = true;
            this.cachedPeers = List.of();
            this.bestSignalPercent = 0;
            this.signalReason = "EMP JAMMED";
            buffer.setStored(0L);
            this.hasPower = false;
            if (level instanceof ServerLevel sl && getBlockState().getBlock() instanceof WirelessTransceiverBlock) {
                BlockState next = getBlockState()
                        .setValue(WirelessTransceiverBlock.LINKED, false)
                        .setValue(WirelessTransceiverBlock.JAMMED, true);
                if (!next.equals(getBlockState())) {
                    sl.setBlock(worldPosition, next, 3);
                }
            }
            setChanged();
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public WirelessTransceiverBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.WIRELESS_TRANSCEIVER_BE, pos, state);
    }

    public EnergyStorage energyStorage() {
        return buffer;
    }

    public String label() {
        return label;
    }

    public String keyHash() {
        return keyHash;
    }

    public boolean hasKey() {
        return !keyHash.isEmpty();
    }

    public boolean isPowered() {
        return hasPower;
    }

    public boolean isJammed() {
        return jammed;
    }

    public RadioPropagation.AntennaTier antennaTier() {
        return antennaTier;
    }

    @Nullable
    public BlockPos antennaTipPos() {
        return antennaTipPos;
    }

    public List<BlockCoord> cachedPeers() {
        return cachedPeers;
    }

    public int bestSignalPercent() {
        return bestSignalPercent;
    }

    public String signalReason() {
        return signalReason;
    }

    public void configure(String newLabel, String rawKey, boolean updateKey) {
        if (newLabel != null && !newLabel.isBlank()) {
            this.label = newLabel.trim().substring(0, Math.min(28, newLabel.trim().length()));
        }
        if (updateKey) {
            this.keyHash = KeyHasher.hashKey(rawKey);
        }
        this.scanTick = 20; // force immediate re-evaluation
        setChanged();
    }

    public OpenTransceiverPayload toOpenPayload(ServerLevel level) {
        refreshAntennaAndLinks(level);
        String antName = switch (antennaTier) {
            case NONE -> "NONE (Wire Data cable to an Antenna!)";
            case SHORT -> "SHORT-RANGE DIPOLE (150m)";
            case LONG -> "LONG-RANGE MAST (850m)";
            case SATELLITE -> "SATCOM UPLINK DISH (GLOBAL)";
        };
        return new OpenTransceiverPayload(
                worldPosition,
                label,
                hasKey(),
                hasPower,
                jammed,
                antName,
                bestSignalPercent,
                signalReason,
                cachedPeers.size(),
                buffer.getAmount(),
                CAPACITY,
                antennaTier.powerDrawPerTick()
        );
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        WirelessLinkRegistry.unregister(this);
        registered = false;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WirelessTransceiverBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        be.tickServer(serverLevel, pos, state);
    }

    private void tickServer(ServerLevel level, BlockPos pos, BlockState state) {
        if (!registered) {
            WirelessLinkRegistry.register(this);
            registered = true;
        }
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            this.jammed = true;
            this.hasPower = false;
            this.cachedPeers = List.of();
            this.bestSignalPercent = 0;
            this.signalReason = "EMP JAMMED";
            if (empDisabledTicks % 10 == 0) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 3, 0.25, 0.15, 0.25, 0.03);
            }
            return;
        }

        long draw = antennaTier.powerDrawPerTick();
        if (hasKey() && antennaTier != RadioPropagation.AntennaTier.NONE) {
            this.hasPower = buffer.consume(draw);
        } else {
            this.hasPower = buffer.getAmount() >= Math.max(4L, draw);
        }

        if (++scanTick >= 20) {
            scanTick = 0;
            refreshAntennaAndLinks(level);

            if (state.getBlock() instanceof WirelessTransceiverBlock) {
                boolean linked = !cachedPeers.isEmpty() && !jammed && hasPower;
                BlockState next = state
                        .setValue(WirelessTransceiverBlock.LINKED, linked)
                        .setValue(WirelessTransceiverBlock.JAMMED, jammed);
                if (!next.equals(state)) {
                    level.setBlock(pos, next, 3);
                }
            }
        }
    }

    /** Forces an immediate antenna &amp; peer scan (used by GUI open and GameTests). */
    public void refreshNow(ServerLevel level) {
        if (!registered) {
            WirelessLinkRegistry.register(this);
            registered = true;
        }
        refreshAntennaAndLinks(level);
    }

    /** Consumes active uplink energy when serving a live UAV control session. */
    public boolean consumeUavUplinkPower() {
        long draw = antennaTier.powerDrawPerTick();
        if (draw <= 0L) {
            return false;
        }
        boolean ok = buffer.consume(draw);
        this.hasPower = ok || buffer.getAmount() >= draw;
        return ok;
    }

    /** Finds the highest-tier wired outdoor Antenna connected on our local wired DATA graph, then evaluates peers. */
    private void refreshAntennaAndLinks(ServerLevel level) {
        CableWorldManager manager = CableWorldManager.get(level);
        // Trace local wired DATA only (disable wireless hops during antenna discovery!)
        CircuitGraph.TopologyContext wiredOnly = new LevelTopologyContext(level, false);
        CircuitGraph.TraceResult localData = CircuitGraph.traceFromBlock(
                new BlockCoord(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()),
                CableDomain.DATA,
                manager.allCables(),
                wiredOnly
        );

        RadioPropagation.AntennaTier bestTier = RadioPropagation.AntennaTier.NONE;
        BlockPos bestTip = null;
        for (BlockCoord c : localData.anchorBlocks()) {
            BlockPos p = new BlockPos(c.x(), c.y(), c.z());
            if (!level.hasChunkAt(p)) {
                continue;
            }
            BlockState bs = level.getBlockState(p);
            Block b = bs.getBlock();
            if (b instanceof SatelliteDishBlock) {
                bestTier = RadioPropagation.AntennaTier.SATELLITE;
                bestTip = p;
                break; // Satellite dish is highest tier
            } else if (b instanceof LongRangeAntennaBlock && RadioPropagation.AntennaTier.LONG.isHigherThan(bestTier)) {
                BlockPos base = LongRangeAntennaBlock.basePosOf(p, bs);
                bestTier = RadioPropagation.AntennaTier.LONG;
                bestTip = LongRangeAntennaBlock.tipPosFromBase(base);
            } else if (b instanceof ShortRangeAntennaBlock && bestTier == RadioPropagation.AntennaTier.NONE) {
                bestTier = RadioPropagation.AntennaTier.SHORT;
                bestTip = p;
            }
        }

        this.antennaTier = bestTier;
        this.antennaTipPos = bestTip;
        if (DimensionInterference.isScrambled(level)) {
            this.jammed = true;
            this.cachedPeers = List.of();
            this.bestSignalPercent = 0;
            this.signalReason = DimensionInterference.SHORT_TAG;
            return;
        }
        double jamStrength = Math.max(
                EngineeringNetworkApi.jammingIntensity(level, worldPosition),
                bestTip != null ? EngineeringNetworkApi.jammingIntensity(level, bestTip) : 0.0);
        // SATCOM dishes resist up to 70% jamming intensity (only hard-jammed at point-blank > 0.70)
        this.jammed = bestTier == RadioPropagation.AntennaTier.SATELLITE
                ? jamStrength > RadioPropagation.SATCOM_JAM_RESISTANCE
                : jamStrength > 0.0;

        WirelessLinkRegistry.PeerEvaluation eval = WirelessLinkRegistry.evaluatePeers(level, this);
        this.cachedPeers = eval.peerBaseCoords();
        this.bestSignalPercent = eval.bestSignalPercent();
        this.signalReason = eval.statusReason();
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putLong("Energy", buffer.getAmount());
        out.putString("Label", label);
        out.putString("KeyHash", keyHash);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        buffer.setStored(in.getLongOr("Energy", 0L));
        this.label = in.getStringOr("Label", "Radio Base");
        this.keyHash = in.getStringOr("KeyHash", "");
    }

    @Override
    public String networkDeviceType() {
        return "radio";
    }

    @Override
    public String networkDisplayName() {
        return label;
    }

    @Override
    public DeviceStatus networkStatus() {
        if (empDisabledTicks > 0 || jammed || "JAMMED".equals(signalReason)) return DeviceStatus.JAMMED;
        if (antennaTier == RadioPropagation.AntennaTier.NONE || !hasKey()) return DeviceStatus.OFFLINE;
        if (!hasPower) return DeviceStatus.LOW_POWER;
        if (!cachedPeers.isEmpty() && bestSignalPercent < 50) return DeviceStatus.LOW_POWER;
        return DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        if (empDisabledTicks > 0) return "EMP JAMMED";
        if (jammed || "JAMMED".equals(signalReason)) return "JAMMED";
        if (antennaTier == RadioPropagation.AntennaTier.NONE) return "No Antenna";
        if (!hasKey()) return "No Key";
        if (!hasPower) return "No Power";
        if (!cachedPeers.isEmpty()) {
            return bestSignalPercent + "% (" + cachedPeers.size() + ")";
        }
        return signalReason;
    }

    @Override
    public Role powerRole() {
        return Role.CONSUMER;
    }

    @Override
    public long consumptionPerTick() {
        if (empDisabledTicks > 0 || !hasKey() || antennaTier == RadioPropagation.AntennaTier.NONE || !hasPower) {
            return 0L;
        }
        return antennaTier.powerDrawPerTick();
    }

    @Override
    public long powerStored() {
        return buffer.getAmount();
    }

    @Override
    public long powerCapacity() {
        return CAPACITY;
    }

    @Override
    public String powerStatusDetail() {
        if (empDisabledTicks > 0) return "EMP FAULT";
        long draw = consumptionPerTick();
        return draw > 0L ? ("-" + draw + " E/t") : "IDLE";
    }
}
