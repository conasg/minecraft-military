package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.NetworkDeviceSnapshot;
import com.conasg.modernengineering.api.PowerTelemetry;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernengineering.api.display.WallDisplayMultiblock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Multi-block wall-mounted tactical monitor block entity supporting both {@link MonitorKind#DATA}
 * (scrollable device list with per-device ON/OFF toggles + per-row DEL for missing nodes, and
 * simplified Data topology diagram) and {@link MonitorKind#POWER} (analog dial readouts +
 * 60-sample rolling trend graphs, and simplified Power grid diagram).
 */
public final class EngineeringMonitorBlockEntity extends BlockEntity implements NetworkDevice, WallDisplayTile {

    public static final int MAX_HISTORY = 60;
    public static final long POWER_CAPACITY = 2_000L;
    public static final long POWER_MAX_INSERT = 256L;
    public static final long POWER_DRAW_PER_TICK = 4L;
    private static final int SCAN_INTERVAL_TICKS = 20;

    private final class MonitorEnergy extends ThrottledEnergyStorage {
        MonitorEnergy() {
            super(EngineeringMonitorBlockEntity.this, POWER_CAPACITY, POWER_MAX_INSERT, 0L);
        }

        boolean consume(long delta) {
            if (amount < delta) {
                return false;
            }
            amount -= delta;
            markEnergyChanged();
            return true;
        }
    }

    /** Synchronized row for Data Monitor (List & Diagram modes). */
    public record DataRow(
            BlockPos pos,
            String deviceType,
            String displayName,
            String detail,
            int statusOrdinal,
            boolean online,
            boolean dataEnabled,
            boolean viaWireless,
            long lostSeconds
    ) {
        static final Codec<DataRow> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        BlockPos.CODEC.fieldOf("p").forGetter(DataRow::pos),
                        Codec.STRING.fieldOf("t").forGetter(DataRow::deviceType),
                        Codec.STRING.fieldOf("n").forGetter(DataRow::displayName),
                        Codec.STRING.fieldOf("d").forGetter(DataRow::detail),
                        Codec.INT.fieldOf("s").forGetter(DataRow::statusOrdinal),
                        Codec.BOOL.fieldOf("o").forGetter(DataRow::online),
                        Codec.BOOL.fieldOf("e").forGetter(DataRow::dataEnabled),
                        Codec.BOOL.fieldOf("w").forGetter(DataRow::viaWireless),
                        Codec.LONG.fieldOf("l").forGetter(DataRow::lostSeconds)
                ).apply(instance, DataRow::new));
    }

    /** Synchronized node row for Power Monitor (Grid Diagram mode). */
    public record PowerNodeRow(
            BlockPos pos,
            String role,   // "SRC", "BAT", "BRK", "LOAD"
            String name,
            String detail,
            boolean active
    ) {
        static final Codec<PowerNodeRow> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        BlockPos.CODEC.fieldOf("p").forGetter(PowerNodeRow::pos),
                        Codec.STRING.fieldOf("r").forGetter(PowerNodeRow::role),
                        Codec.STRING.fieldOf("n").forGetter(PowerNodeRow::name),
                        Codec.STRING.fieldOf("d").forGetter(PowerNodeRow::detail),
                        Codec.BOOL.fieldOf("a").forGetter(PowerNodeRow::active)
                ).apply(instance, PowerNodeRow::new));
    }

    private record KnownRecord(
            BlockPos pos,
            String deviceType,
            String displayName,
            long lastSeenGameTime,
            boolean lastViaWireless
    ) {
        static final Codec<KnownRecord> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        BlockPos.CODEC.fieldOf("pos").forGetter(KnownRecord::pos),
                        Codec.STRING.fieldOf("type").forGetter(KnownRecord::deviceType),
                        Codec.STRING.fieldOf("name").forGetter(KnownRecord::displayName),
                        Codec.LONG.fieldOf("last_seen").forGetter(KnownRecord::lastSeenGameTime),
                        Codec.BOOL.optionalFieldOf("wireless", false).forGetter(KnownRecord::lastViaWireless)
                ).apply(instance, KnownRecord::new));
    }

    // --- Multiblock geometry state ---
    private BlockPos masterPos;
    private int displayWidth = 1;
    private int displayHeight = 1;
    private boolean isolated = false;

    // --- Shared display mode (0 = primary List/Telemetry, 1 = simplified Diagram) ---
    private int displayMode = 0;

    // --- Data monitor state ---
    private String vlan = NetworkIdentity.DEFAULT_VLAN;
    private String networkKey = "";
    private boolean clientHasKey = false;
    private final Map<BlockPos, KnownRecord> knownDevices = new HashMap<>();
    private final Map<BlockPos, NetworkDeviceSnapshot> latestOnline = new HashMap<>();
    private final Set<BlockPos> disabledDevices = new HashSet<>();
    private List<DataRow> syncedDataRows = List.of();
    private int syncedGlandCount = 0;

    // --- Power monitor state ---
    private long powerGenRate = 0L;
    private long powerLoadRate = 0L;
    private long batteryStored = 0L;
    private long batteryCapacity = 0L;
    private int batteryPercent = 0;
    private List<Integer> genHistory = new ArrayList<>();
    private List<Integer> loadHistory = new ArrayList<>();
    private List<Integer> battHistory = new ArrayList<>();
    private List<PowerNodeRow> syncedPowerNodes = List.of();

    private final MonitorEnergy energy = new MonitorEnergy();
    private int scanTick = 0;
    private int empDisabledTicks = 0;
    private boolean clientEmpDisabled = false;
    private boolean powered = false;
    private boolean clientPowered = false;

    public EnergyStorage energyStorage() {
        EngineeringMonitorBlockEntity m = master();
        return (m != null && m != this) ? m.energy : energy;
    }

    public boolean isPowered() {
        EngineeringMonitorBlockEntity m = master();
        if (m != null && m != this) {
            return m.isPowered();
        }
        return (level != null && level.isClientSide()) ? clientPowered : powered;
    }

    public void applyEmpDisable(int ticks) {
        if (ticks <= 0) {
            return;
        }
        EngineeringMonitorBlockEntity m = master();
        if (m != null && m != this) {
            m.applyEmpDisable(ticks);
            return;
        }
        boolean wasEmp = this.empDisabledTicks > 0;
        this.empDisabledTicks = Math.max(this.empDisabledTicks, ticks);
        this.energy.setStored(0L);
        this.powered = false;
        if (!wasEmp) {
            syncToClient();
        }
    }

    public boolean isEmpDisabled() {
        EngineeringMonitorBlockEntity m = master();
        if (m != null && m != this) {
            return m.isEmpDisabled();
        }
        return (level != null && level.isClientSide()) ? clientEmpDisabled : empDisabledTicks > 0;
    }

    // --- NetworkDevice (canonical multiblock representation) ---

    @Override
    public String networkDeviceType() {
        return kind() == MonitorKind.POWER ? "power_monitor" : "data_monitor";
    }

    @Override
    public String networkDisplayName() {
        return kind() == MonitorKind.POWER ? "Power Monitor" : "Data Monitor";
    }

    @Override
    public DeviceStatus networkStatus() {
        if (DimensionInterference.isScrambled(level)) return DeviceStatus.JAMMED;
        if (isEmpDisabled()) return DeviceStatus.JAMMED;
        if (!isPowered()) return DeviceStatus.OFFLINE;
        return DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        if (DimensionInterference.isScrambled(level)) return "SCRAMBLED";
        if (isEmpDisabled()) return "EMP BLACKOUT";
        if (!isPowered()) return "NO POWER";
        EngineeringMonitorBlockEntity m = master();
        EngineeringMonitorBlockEntity src = m != null ? m : this;
        return src.displayWidth + "x" + src.displayHeight + " " + (kind() == MonitorKind.POWER ? "PWR" : "NET");
    }

    @Override
    public BlockPos networkCanonicalPos(BlockPos self) {
        return masterPos;
    }

    @Override
    public List<BlockPos> networkMultiblockTiles(BlockPos self) {
        EngineeringMonitorBlockEntity m = master();
        return m != null ? m.allMyTiles() : List.of(self);
    }

    public EngineeringMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.FLEX_MONITOR_BE, pos, state);
        this.masterPos = pos.immutable();
    }

    public MonitorKind kind() {
        if (getBlockState().getBlock() instanceof EngineeringMonitorBlock mb) {
            return mb.kind();
        }
        return MonitorKind.DATA;
    }

    @Override
    public boolean isMaster() {
        return worldPosition.equals(masterPos);
    }

    @Override
    public BlockPos masterPos() {
        return masterPos;
    }

    @Nullable
    public EngineeringMonitorBlockEntity master() {
        if (isMaster()) {
            return this;
        }
        if (level != null && level.getBlockEntity(masterPos) instanceof EngineeringMonitorBlockEntity be) {
            return be;
        }
        return null;
    }

    @Override
    public int displayWidth() {
        return displayWidth;
    }

    @Override
    public int displayHeight() {
        return displayHeight;
    }

    @Override
    public boolean isIsolated() {
        return isolated;
    }

    @Override
    public void setIsolated(boolean isolated) {
        this.isolated = isolated;
        setChanged();
        syncToClient();
    }

    @Override
    public void assignMultiblock(BlockPos masterPos, int w, int h) {
        this.masterPos = masterPos.immutable();
        this.displayWidth = Math.max(1, w);
        this.displayHeight = Math.max(1, h);
        setChanged();
        syncToClient();
    }

    @Override
    public void inheritDisplayState(WallDisplayTile donor) {
        if (donor instanceof EngineeringMonitorBlockEntity src) {
            inheritFrom(src);
        }
    }

    public void inheritFrom(EngineeringMonitorBlockEntity donor) {
        this.displayMode = donor.displayMode;
        this.vlan = donor.vlan;
        this.networkKey = donor.networkKey;
        this.knownDevices.clear();
        this.knownDevices.putAll(donor.knownDevices);
        this.disabledDevices.clear();
        this.disabledDevices.addAll(donor.disabledDevices);
        this.genHistory = new ArrayList<>(donor.genHistory);
        this.loadHistory = new ArrayList<>(donor.loadHistory);
        this.battHistory = new ArrayList<>(donor.battHistory);
        setChanged();
        syncToClient();
    }

    public int displayMode() {
        return displayMode;
    }

    public String vlan() {
        return vlan;
    }

    public boolean hasKey() {
        return (level != null && level.isClientSide()) ? clientHasKey : !networkKey.isEmpty();
    }

    public NetworkIdentity identity() {
        return new NetworkIdentity(vlan, networkKey);
    }

    public List<DataRow> dataRows() {
        return syncedDataRows;
    }

    public int glandCount() {
        return syncedGlandCount;
    }

    public long powerGenRate() {
        return powerGenRate;
    }

    public long powerLoadRate() {
        return powerLoadRate;
    }

    public long batteryStored() {
        return batteryStored;
    }

    public long batteryCapacity() {
        return batteryCapacity;
    }

    public int batteryPercent() {
        return batteryPercent;
    }

    public List<Integer> genHistory() {
        return genHistory;
    }

    public List<Integer> loadHistory() {
        return loadHistory;
    }

    public List<Integer> battHistory() {
        return battHistory;
    }

    public List<PowerNodeRow> powerNodes() {
        return syncedPowerNodes;
    }

    public boolean isDeviceDisabled(BlockPos pos) {
        return disabledDevices.contains(pos);
    }

    // --- Interactive commands from Focus Screen ---

    public void setDisplayMode(int mode) {
        this.displayMode = (mode == 1) ? 1 : 0;
        setChanged();
        syncToClient();
    }

    public void toggleDeviceEnabled(ServerLevel level, BlockPos devicePos) {
        CableWorldManager.get(level).toggleDeviceDataEnabled(devicePos);
        scanDataNow(level);
        setChanged();
        syncToClient();
    }

    public void deleteLostDevice(ServerLevel level, BlockPos devicePos) {
        if (!latestOnline.containsKey(devicePos)) {
            knownDevices.remove(devicePos);
            disabledDevices.remove(devicePos);
            scanDataNow(level);
            setChanged();
            syncToClient();
        }
    }

    public void clearAllLost(ServerLevel level) {
        knownDevices.keySet().retainAll(latestOnline.keySet());
        scanDataNow(level);
        setChanged();
        syncToClient();
    }

    public void updateVlanAndKey(ServerLevel level, String newVlan, String newKey) {
        this.vlan = (newVlan == null || newVlan.isBlank()) ? NetworkIdentity.DEFAULT_VLAN : newVlan.trim();
        if (newKey != null && !"__KEEP__".equals(newKey)) {
            this.networkKey = newKey.trim();
        }
        CableWorldManager.get(level).setDeviceIdentity(worldPosition, identity());
        if (kind() == MonitorKind.POWER) {
            scanPowerNow(level);
        } else {
            scanDataNow(level);
        }
        setChanged();
        syncToClient();
    }

    // --- Server tick ---

    public static void serverTick(Level level, BlockPos pos, BlockState state, EngineeringMonitorBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || !be.isMaster()) {
            return;
        }
        if (be.empDisabledTicks > 0) {
            be.empDisabledTicks--;
            if (be.empDisabledTicks % 12 == 0) {
                serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
            }
            if (be.empDisabledTicks == 0) {
                be.syncToClient();
            }
            return;
        }
        boolean wasPowered = be.powered;
        be.powered = be.energy.consume(POWER_DRAW_PER_TICK);
        if (be.powered != wasPowered) {
            be.syncToClient();
        }
        if (!be.powered) {
            return;
        }
        if (DimensionInterference.isScrambled(serverLevel)) {
            if (!be.syncedDataRows.isEmpty() || !be.syncedPowerNodes.isEmpty()) {
                be.syncedDataRows = List.of();
                be.syncedPowerNodes = List.of();
                be.latestOnline.clear();
                be.syncToClient();
            }
            return;
        }
        if (++be.scanTick >= SCAN_INTERVAL_TICKS) {
            be.scanTick = 0;
            if (be.kind() == MonitorKind.POWER) {
                be.scanPowerNow(serverLevel);
            } else {
                be.scanDataNow(serverLevel);
            }
        }
    }

    private List<BlockPos> allMyTiles() {
        Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        return WallDisplayMultiblock.tilePositions(worldPosition, facing, displayWidth, displayHeight);
    }

    public void scanDataNow(ServerLevel level) {
        CableWorldManager manager = CableWorldManager.get(level);
        LevelTopologyContext topo = new LevelTopologyContext(level);
        List<BlockPos> tiles = allMyTiles();
        Set<BlockPos> myTileSet = new HashSet<>(tiles);

        Map<BlockPos, NetworkDeviceSnapshot> found = new HashMap<>();
        Set<BlockCoord> foundGlands = new HashSet<>();

        for (BlockPos tile : tiles) {
            for (NetworkDeviceSnapshot snap : EngineeringNetworkApi.queryDevices(level, tile, manager.effectiveIdentity(worldPosition, identity()))) {
                if (!myTileSet.contains(snap.pos())) {
                    found.putIfAbsent(snap.pos(), snap);
                }
            }
            CircuitGraph.TraceResult tr = CircuitGraph.traceFromBlock(
                    new BlockCoord(tile.getX(), tile.getY(), tile.getZ()),
                    CableDomain.DATA, manager.allCables(), topo);
            foundGlands.addAll(tr.glandBlocks());
        }

        latestOnline.clear();
        latestOnline.putAll(found);
        this.syncedGlandCount = foundGlands.size();

        long now = level.getGameTime();
        boolean persistChanged = false;
        for (NetworkDeviceSnapshot snap : found.values()) {
            KnownRecord prev = knownDevices.get(snap.pos());
            KnownRecord next = new KnownRecord(snap.pos(), snap.deviceType(), snap.displayName(), now, snap.viaWireless());
            if (prev == null || !prev.displayName().equals(next.displayName()) || !prev.deviceType().equals(next.deviceType())) {
                persistChanged = true;
            }
            knownDevices.put(snap.pos(), next);
        }

        List<DataRow> nextRows = new ArrayList<>();
        Set<BlockPos> all = new HashSet<>(knownDevices.keySet());
        all.addAll(latestOnline.keySet());
        for (BlockPos dp : all) {
            NetworkDeviceSnapshot live = latestOnline.get(dp);
            if (live != null) {
                boolean enabled = manager.isDeviceDataEnabled(dp);
                String detail = enabled ? live.detail() : "DATA OFF";
                int stOrd = enabled ? live.status().ordinal() : DeviceStatus.LOW_POWER.ordinal();
                nextRows.add(new DataRow(dp, live.deviceType(), live.displayName(),
                        detail, stOrd, true, enabled, live.viaWireless(), 0L));
            } else {
                KnownRecord rec = knownDevices.get(dp);
                if (rec != null) {
                    long lostSec = Math.max(0L, (now - rec.lastSeenGameTime()) / 20L);
                    nextRows.add(new DataRow(dp, rec.deviceType(), rec.displayName(),
                            "SIGNAL LOST", DeviceStatus.OFFLINE.ordinal(), false, true, rec.lastViaWireless(), lostSec));
                }
            }
        }
        // Offline / SIGNAL LOST pinned at top, then Online alphabetically
        nextRows.sort(Comparator.comparing(DataRow::online).thenComparing(DataRow::displayName));

        this.syncedDataRows = nextRows;
        if (persistChanged) {
            setChanged();
        }
        syncToClient();
    }

    /**
     * Scans power sources, storage banks, breakers, and loads over the {@link CableDomain#DATA}
     * telemetry network (Data &amp; Combined cables + encrypted Wireless Radio Bridges).
     */
    public void scanPowerNow(ServerLevel level) {
        CableWorldManager manager = CableWorldManager.get(level);
        LevelTopologyContext topo = new LevelTopologyContext(level);
        List<BlockPos> tiles = allMyTiles();
        Set<BlockPos> myTileSet = new HashSet<>(tiles);
        NetworkIdentity myId = manager.effectiveIdentity(worldPosition, identity());

        Set<BlockCoord> dataBlocks = new HashSet<>();
        for (BlockPos tile : tiles) {
            CircuitGraph.TraceResult tr = CircuitGraph.traceFromBlock(
                    new BlockCoord(tile.getX(), tile.getY(), tile.getZ()),
                    CableDomain.DATA, manager.allCables(), topo);
            dataBlocks.addAll(tr.anchorBlocks());
        }

        long gen = 0L;
        long load = 0L;
        long stored = 0L;
        long cap = 0L;
        List<PowerNodeRow> nodes = new ArrayList<>();
        Set<BlockPos> seenCanonical = new HashSet<>();

        for (BlockCoord c : dataBlocks) {
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (myTileSet.contains(pos) || !level.hasChunkAt(pos)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            BlockPos canonical = (be instanceof NetworkDevice nd)
                    ? nd.networkCanonicalPos(pos).immutable()
                    : pos.immutable();
            if (myTileSet.contains(canonical) || !seenCanonical.add(canonical)) {
                continue;
            }
            if (!canonical.equals(pos) && level.hasChunkAt(canonical)) {
                be = level.getBlockEntity(canonical);
            }
            if (be instanceof NetworkDevice nd) {
                NetworkIdentity devId = manager.effectiveIdentity(canonical, nd.networkIdentity());
                if (!myId.canCommunicateWith(devId)) {
                    continue;
                }
            }

            BlockState bs = level.getBlockState(canonical);
            if (bs.getBlock() instanceof BreakerPanelBlock) {
                boolean closed = bs.getValue(BreakerPanelBlock.CLOSED);
                String custom = manager.customLabel(canonical);
                String bName = (custom != null && !custom.isBlank()) ? custom : "Breaker";
                nodes.add(new PowerNodeRow(canonical, "BRK", trimName(bName), closed ? "ON" : "OFF", closed));
                continue;
            }

            String custom = manager.customLabel(canonical);
            if (be instanceof PowerTelemetry pt) {
                String fallback = (be instanceof NetworkDevice nd) ? nd.networkDisplayName() : bs.getBlock().getName().getString();
                String name = trimName((custom != null && !custom.isBlank()) ? custom : fallback);
                String detail = pt.powerStatusDetail();
                switch (pt.powerRole()) {
                    case SOURCE -> {
                        long g = pt.generationPerTick();
                        gen += g;
                        String d = !detail.isEmpty() ? detail : ("+" + g + " E/t");
                        nodes.add(new PowerNodeRow(canonical, "SRC", name, d, g > 0L));
                    }
                    case BATTERY -> {
                        stored += pt.powerStored();
                        cap += pt.powerCapacity();
                        int pct = pt.powerCapacity() > 0L ? (int) Math.round((pt.powerStored() * 100.0) / pt.powerCapacity()) : 0;
                        String d = !detail.isEmpty() ? detail : (pct + "%");
                        nodes.add(new PowerNodeRow(canonical, "BAT", name, d, pt.powerStored() > 0L));
                    }
                    case CONSUMER -> {
                        long dRate = pt.consumptionPerTick();
                        load += dRate;
                        String d = !detail.isEmpty() ? detail : (dRate > 0L ? ("-" + dRate + " E/t") : "IDLE");
                        nodes.add(new PowerNodeRow(canonical, "LOAD", name, d, dRate > 0L || pt.powerStored() > 0L));
                    }
                }
            } else {
                // External third-party Team Reborn Energy block: use real measured transfer rates!
                EnergyStorage es = EnergyStorage.SIDED.find(level, canonical, null);
                if (es != null) {
                    String name = trimName((custom != null && !custom.isBlank()) ? custom : bs.getBlock().getName().getString());
                    long measuredOut = PowerGridRouter.measuredExtractPerTick(level, canonical);
                    long measuredIn = PowerGridRouter.measuredInsertPerTick(level, canonical);
                    if (es.supportsExtraction() && !es.supportsInsertion()) {
                        gen += measuredOut;
                        String d = measuredOut > 0L ? ("+" + measuredOut + " E/t") : (es.getAmount() > 0L ? "STANDBY" : "IDLE");
                        nodes.add(new PowerNodeRow(canonical, "SRC", name, d, measuredOut > 0L || es.getAmount() > 0L));
                    } else if (es.supportsInsertion() && !es.supportsExtraction()) {
                        load += measuredIn;
                        long pct = es.getCapacity() > 0 ? (es.getAmount() * 100L) / es.getCapacity() : 0L;
                        String d = measuredIn > 0L ? ("-" + measuredIn + " E/t") : (pct + "%");
                        nodes.add(new PowerNodeRow(canonical, "LOAD", name, d, measuredIn > 0L || es.getAmount() > 0L));
                    } else if (es.supportsExtraction() && es.supportsInsertion()) {
                        stored += es.getAmount();
                        cap += es.getCapacity();
                        long pct = es.getCapacity() > 0 ? (es.getAmount() * 100L) / es.getCapacity() : 0L;
                        nodes.add(new PowerNodeRow(canonical, "BAT", name, pct + "%", es.getAmount() > 0L));
                    }
                }
            }
        }

        nodes.sort(Comparator.comparing(PowerNodeRow::role).thenComparing(PowerNodeRow::name));

        this.powerGenRate = gen;
        this.powerLoadRate = load;
        this.batteryStored = stored;
        this.batteryCapacity = cap;
        this.batteryPercent = cap > 0 ? (int) Math.round((stored * 100.0) / cap) : 0;
        this.syncedPowerNodes = nodes;

        appendHistory(genHistory, (int) Math.min(9999, gen));
        appendHistory(loadHistory, (int) Math.min(9999, load));
        appendHistory(battHistory, batteryPercent);

        syncToClient();
    }

    private static String trimName(String name) {
        return name.length() > 14 ? name.substring(0, 14) : name;
    }

    private static void appendHistory(List<Integer> list, int value) {
        list.add(value);
        while (list.size() > MAX_HISTORY) {
            list.removeFirst();
        }
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide()) {
            BlockState s = getBlockState();
            level.sendBlockUpdated(worldPosition, s, s, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    // --- Serialization & Client Sync ---

    private void writeClientData(ValueOutput out) {
        out.store("Master", BlockPos.CODEC, masterPos);
        out.putInt("W", displayWidth);
        out.putInt("H", displayHeight);
        out.putBoolean("Iso", isolated);
        out.putInt("Mode", displayMode);
        out.putBoolean("Emp", empDisabledTicks > 0);
        out.putBoolean("Pwr", isPowered());
        if (isMaster()) {
            if (kind() == MonitorKind.POWER) {
                out.putLong("Gen", powerGenRate);
                out.putLong("Load", powerLoadRate);
                out.putLong("BStored", batteryStored);
                out.putLong("BCap", batteryCapacity);
                out.putInt("BPct", batteryPercent);
                out.store("GenH", Codec.INT.listOf(), genHistory);
                out.store("LoadH", Codec.INT.listOf(), loadHistory);
                out.store("BattH", Codec.INT.listOf(), battHistory);
                out.store("PNodes", PowerNodeRow.CODEC.listOf(), syncedPowerNodes);
            } else {
                out.putString("Vlan", vlan);
                out.putBoolean("HasKey", !networkKey.isEmpty());
                out.putInt("Glands", syncedGlandCount);
                out.store("DRows", DataRow.CODEC.listOf(), syncedDataRows);
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        writeClientData(out);
        return out.buildResult();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("Master", BlockPos.CODEC, masterPos);
        out.putInt("W", displayWidth);
        out.putInt("H", displayHeight);
        out.putBoolean("Iso", isolated);
        out.putInt("Mode", displayMode);
        out.putString("Vlan", vlan);
        out.putString("Key", networkKey);
        out.putLong("Energy", energy.getAmount());
        out.store("Known", KnownRecord.CODEC.listOf(), new ArrayList<>(knownDevices.values()));
        out.store("Disabled", BlockPos.CODEC.listOf(), new ArrayList<>(disabledDevices));
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        this.masterPos = in.read("Master", BlockPos.CODEC).orElse(worldPosition).immutable();
        this.displayWidth = Math.max(1, in.getIntOr("W", 1));
        this.displayHeight = Math.max(1, in.getIntOr("H", 1));
        this.isolated = in.getBooleanOr("Iso", false);
        this.displayMode = in.getIntOr("Mode", 0);

        boolean isClientPacket = (level != null && level.isClientSide())
                || (level == null && in.getBooleanOr("Pwr", false));
        if (isClientPacket) {
            this.clientEmpDisabled = in.getBooleanOr("Emp", false);
            this.clientPowered = in.getBooleanOr("Pwr", true);
            this.vlan = in.getStringOr("Vlan", NetworkIdentity.DEFAULT_VLAN);
            this.clientHasKey = in.getBooleanOr("HasKey", false);
            this.syncedGlandCount = in.getIntOr("Glands", 0);
            this.syncedDataRows = in.read("DRows", DataRow.CODEC.listOf()).orElse(List.of());
            this.powerGenRate = in.getLongOr("Gen", 0L);
            this.powerLoadRate = in.getLongOr("Load", 0L);
            this.batteryStored = in.getLongOr("BStored", 0L);
            this.batteryCapacity = in.getLongOr("BCap", 0L);
            this.batteryPercent = in.getIntOr("BPct", 0);
            this.genHistory = new ArrayList<>(in.read("GenH", Codec.INT.listOf()).orElse(List.of()));
            this.loadHistory = new ArrayList<>(in.read("LoadH", Codec.INT.listOf()).orElse(List.of()));
            this.battHistory = new ArrayList<>(in.read("BattH", Codec.INT.listOf()).orElse(List.of()));
            this.syncedPowerNodes = in.read("PNodes", PowerNodeRow.CODEC.listOf()).orElse(List.of());
            if (level != null && level.isClientSide()) {
                return;
            }
        }

        this.vlan = in.getStringOr("Vlan", NetworkIdentity.DEFAULT_VLAN);
        this.networkKey = in.getStringOr("Key", "");
        this.energy.setStored(in.getLongOr("Energy", 0L));
        this.powered = this.energy.getAmount() >= POWER_DRAW_PER_TICK;
        knownDevices.clear();
        in.read("Known", KnownRecord.CODEC.listOf()).ifPresent(list -> {
            for (KnownRecord rec : list) {
                knownDevices.put(rec.pos(), rec);
            }
        });
        disabledDevices.clear();
        in.read("Disabled", BlockPos.CODEC.listOf()).ifPresent(disabledDevices::addAll);
    }
}
