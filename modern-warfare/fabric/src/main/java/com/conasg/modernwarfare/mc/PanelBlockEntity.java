package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.display.WallDisplayMultiblock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.monitor.DroneTrack;
import com.conasg.modernwarfare.mc.monitor.MonitorMode;
import com.conasg.modernwarfare.mc.monitor.StrikeState;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.radar.CoastedBlip;
import com.conasg.modernwarfare.mc.radar.RadarInstallationSnapshot;
import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import com.conasg.modernwarfare.mc.radar.SiteAsset;
import com.conasg.modernwarfare.mc.wiring.CableNetwork;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tactical monitor block entity supporting auto-merged multi-block wall displays ({@code 1×1} to
 * {@code 6×4}) and multiple selectable command-post applications ({@link MonitorMode#RADAR},
 * {@link MonitorMode#STRIKE}, and {@link MonitorMode#UAV}).
 *
 * <p>The bottom-left tile is the master that aggregates cables across all tiles of the screen,
 * fuses every wired radar, tracks offensive launchers/salvos, scans nearby drones, and syncs
 * state to clients for both in-world and full-screen rendering.
 */
public class PanelBlockEntity extends WireTerminalBlockEntity implements WallDisplayTile {

    private static final int RELINK_INTERVAL = 20;
    private static final int SNAPSHOT_INTERVAL = 5;
    private static final int DRONE_SCAN_INTERVAL = 10;
    private static final int MAX_DRONE_TRACKS = 16;
    private static final int MAX_COASTED_TRACKS = 16;
    private static final double DRONE_MONITOR_RANGE = 256.0;
    public static final long POWER_CAPACITY = 2_000L;
    public static final long POWER_MAX_INSERT = 256L;
    public static final long POWER_DRAW_PER_TICK = 4L;

    private final class ScreenEnergy extends SimpleEnergyStorage {
        ScreenEnergy() {
            super(POWER_CAPACITY, POWER_MAX_INSERT, 0L);
        }

        @Override
        protected void onFinalCommit() {
            setChanged();
        }

        boolean consume(long delta) {
            if (amount < delta) {
                return false;
            }
            amount -= delta;
            setChanged();
            return true;
        }

        void setStored(long v) {
            this.amount = Math.max(0L, Math.min(capacity, v));
        }
    }

    private static final java.util.Set<PanelBlockEntity> ACTIVE =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    // Multi-block geometry (synced to clients).
    private BlockPos masterPos;
    private int displayWidth = 1;
    private int displayHeight = 1;
    private boolean isolated;
    private int empDisabledTicks;
    private boolean clientEmpDisabled;
    private final ScreenEnergy screenEnergy = new ScreenEnergy();
    private boolean screenPowered = true;
    private boolean clientScreenPowered = true;

    // Active application & subsystems (authoritative on master).
    private MonitorMode mode = MonitorMode.RADAR;
    private List<BlockPos> wiredRadars = List.of();
    private int relinkTimer = RELINK_INTERVAL;
    private int snapshotTimer;
    private int droneScanTimer = DRONE_SCAN_INTERVAL;

    private RadarInstallationSnapshot snapshot = RadarInstallationSnapshot.empty();
    private final java.util.Map<Long, CoastedRecord> coastMemory = new java.util.LinkedHashMap<>();
    private final StrikeState strikeState = new StrikeState();
    private List<DroneTrack> drones = List.of();

    // Local standby control preferences so Air Defence buttons respond immediately even before a radar is wired
    private boolean standbyActive = true;
    private int standbyCategoryMask = com.conasg.modernwarfare.mc.radar.TargetCategory.defaultMask();
    private FireDoctrine standbyDoctrine = FireDoctrine.FREE;
    private LayerMode standbySamMode = LayerMode.AUTO;
    private LayerMode standbyAbmMode = LayerMode.AUTO;
    private LayerMode standbyLaserMode = LayerMode.AUTO;
    private LayerMode standbyCiwsMode = LayerMode.AUTO;
    private boolean standbyJammerEnabled = true;

    public PanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.PANEL_BE, pos, state);
        this.masterPos = pos.immutable();
        this.mode = state.getBlock() instanceof PanelBlock pb ? pb.fixedMode() : MonitorMode.RADAR;
    }

    public static java.util.List<PanelBlockEntity> activePanels() {
        return java.util.List.copyOf(ACTIVE);
    }

    public EnergyStorage getScreenEnergy() {
        PanelBlockEntity m = master();
        return (m != null && m != this) ? m.screenEnergy : screenEnergy;
    }

    public boolean isScreenPowered() {
        PanelBlockEntity m = master();
        if (m != null && m != this) {
            return m.isScreenPowered();
        }
        return (level != null && level.isClientSide()) ? clientScreenPowered : screenPowered;
    }

    public void applyEmpDisable(int ticks) {
        if (ticks <= 0) {
            return;
        }
        PanelBlockEntity m = master();
        if (m != null && m != this) {
            m.applyEmpDisable(ticks);
            return;
        }
        boolean wasEmp = empDisabledTicks > 0;
        empDisabledTicks = Math.max(empDisabledTicks, ticks);
        screenEnergy.setStored(0L);
        if (ModernWarfareConfig.requirePower()) {
            screenPowered = false;
        }
        if (!wasEmp) {
            syncNow();
        }
    }

    public boolean isEmpDisabled() {
        PanelBlockEntity m = master();
        if (m != null && m != this) {
            return m.isEmpDisabled();
        }
        return (level != null && level.isClientSide()) ? clientEmpDisabled : empDisabledTicks > 0;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide()) {
            ACTIVE.add(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ACTIVE.remove(this);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PanelBlockEntity panel) {
        if (!(level instanceof ServerLevel server) || !panel.isMaster()) {
            return;
        }
        if (panel.empDisabledTicks > 0) {
            panel.empDisabledTicks--;
            if (panel.empDisabledTicks % 12 == 0) {
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
            }
            if (panel.empDisabledTicks == 0) {
                panel.syncVisualOnly();
            }
            return;
        }
        boolean wasPowered = panel.screenPowered;
        panel.screenPowered = !ModernWarfareConfig.requirePower() || panel.screenEnergy.consume(POWER_DRAW_PER_TICK);
        if (panel.screenPowered != wasPowered) {
            panel.syncVisualOnly();
        }
        if (!panel.screenPowered) {
            return;
        }
        if (DimensionInterference.isScrambled(server)) {
            if (!panel.drones.isEmpty() || !panel.coastMemory.isEmpty() || !panel.snapshot.blips().isEmpty()) {
                panel.drones = List.of();
                panel.coastMemory.clear();
                panel.snapshot = RadarInstallationSnapshot.empty();
                panel.syncVisualOnly();
            }
            return;
        }
        if (++panel.relinkTimer >= RELINK_INTERVAL) {
            panel.relinkTimer = 0;
            panel.refreshNetwork(server);
        }
        boolean dirty = false;
        if (++panel.snapshotTimer >= SNAPSHOT_INTERVAL) {
            panel.snapshotTimer = 0;
            panel.buildFusedSnapshot(server);
            dirty = true;
        }
        if (++panel.droneScanTimer >= DRONE_SCAN_INTERVAL) {
            panel.droneScanTimer = 0;
            panel.scanNearbyDrones(server);
            dirty = true;
        }
        if (panel.strikeState.tickShots(server)) {
            dirty = true;
        }
        if (dirty) {
            panel.syncVisualOnly();
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        boolean wasIsolated = isolated;
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide() && !wasIsolated) {
            WallDisplayMultiblock.reconfigureAround(level, pos, facing, pos);
        }
    }

    // --- Multi-block geometry ---

    public BlockPos masterPos() {
        return masterPos != null ? masterPos : getBlockPos();
    }

    public boolean isMaster() {
        return masterPos().equals(getBlockPos());
    }

    @Nullable
    public PanelBlockEntity master() {
        if (isMaster()) {
            return this;
        }
        if (level != null && level.getBlockEntity(masterPos()) instanceof PanelBlockEntity be) {
            return be;
        }
        return this;
    }

    public int displayWidth() {
        return Math.max(1, displayWidth);
    }

    public int displayHeight() {
        return Math.max(1, displayHeight);
    }

    public boolean isIsolated() {
        return isolated;
    }

    public void setIsolated(boolean isolated) {
        this.isolated = isolated;
        this.masterPos = getBlockPos().immutable();
        this.displayWidth = 1;
        this.displayHeight = 1;
        syncNow();
    }

    public void assignMultiblock(BlockPos newMaster, int width, int height) {
        this.masterPos = newMaster.immutable();
        this.displayWidth = Math.max(1, width);
        this.displayHeight = Math.max(1, height);
        this.relinkTimer = RELINK_INTERVAL; // re-scan cables on next tick
        syncNow();
    }

    @Override
    public void inheritDisplayState(WallDisplayTile donor) {
        if (donor instanceof PanelBlockEntity src) {
            inheritPresentationState(src.mode(), src.strikeState().target());
        }
    }

    public void inheritPresentationState(MonitorMode mode, @Nullable BlockPos strikeTarget) {
        this.mode = mode != null ? mode : MonitorMode.RADAR;
        if (strikeTarget != null && this.strikeState.target() == null) {
            this.strikeState.setTarget(strikeTarget);
        }
        syncNow();
    }

    public List<BlockPos> tilePositions() {
        Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        return WallDisplayMultiblock.tilePositions(masterPos(), facing, displayWidth(), displayHeight());
    }

    // --- Mode & network control ---

    public MonitorMode mode() {
        return mode;
    }

    @Override
    public String networkDeviceType() {
        PanelBlockEntity m = master();
        MonitorMode activeMode = m != null ? m.mode : mode;
        return switch (activeMode) {
            case RADAR -> "RADAR MONITOR";
            case STRIKE -> "STRIKE MONITOR";
            case UAV -> "UAV MONITOR";
        };
    }

    @Override
    public String networkDisplayName() {
        PanelBlockEntity m = master();
        if (m != null && m != this && !m.callsign().isEmpty()) {
            return m.callsign();
        }
        return super.networkDisplayName();
    }

    @Override
    public String networkStatusDetail() {
        PanelBlockEntity m = master();
        PanelBlockEntity src = m != null ? m : this;
        return src.displayWidth + "x" + src.displayHeight + "  " + src.mode.name();
    }

    @Override
    public BlockPos networkCanonicalPos(BlockPos self) {
        return masterPos();
    }

    @Override
    public List<BlockPos> networkMultiblockTiles(BlockPos self) {
        return tilePositions();
    }

    public void setMode(MonitorMode newMode) {
        if (newMode == null || this.mode == newMode || DimensionInterference.isScrambled(level)) {
            return;
        }
        this.mode = newMode;
        if (level != null && !level.isClientSide()) {
            level.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.8f, 1.15f);
            if (level instanceof ServerLevel server) {
                refreshNetwork(server);
                scanNearbyDrones(server);
            }
        }
        syncNow();
    }

    public StrikeState strikeState() {
        return strikeState;
    }

    public List<DroneTrack> drones() {
        return drones;
    }

    public void syncNow() {
        setChanged();
        syncVisualOnly();
    }

    /** Pushes transient radar/drone/strike telemetry to nearby clients without dirtying the chunk for disk save. */
    public void syncVisualOnly() {
        if (level != null && !level.isClientSide()) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(getBlockPos(), state, state, Block.UPDATE_CLIENTS);
        }
    }

    // --- Cable network discovery (spans every tile of a merged wall monitor) ---

    public void relinkRadar() {
        relinkTimer = RELINK_INTERVAL;
        if (level instanceof ServerLevel server && isMaster()) {
            refreshNetwork(server);
            buildFusedSnapshot(server);
            syncNow();
        }
    }

    public List<BlockPos> findAllWiredRadars(Level lvl) {
        Set<BlockPos> found = new LinkedHashSet<>();
        for (BlockPos tile : tilePositions()) {
            found.addAll(CableNetwork.findRadars(lvl, tile));
        }
        return List.copyOf(found);
    }

    public List<BlockPos> findAllWiredLaunchers(Level lvl) {
        Set<BlockPos> found = new LinkedHashSet<>();
        for (BlockPos tile : tilePositions()) {
            found.addAll(CableNetwork.findLaunchers(lvl, tile));
        }
        return List.copyOf(found);
    }

    private void refreshNetwork(ServerLevel server) {
        List<BlockPos> radars = findAllWiredRadars(server);
        if (!radars.equals(wiredRadars)) {
            wiredRadars = radars;
        }
        List<BlockPos> launchers = findAllWiredLaunchers(server);
        strikeState.refreshTubes(server, launchers);
    }

    @Nullable
    public BlockPos linkedRadar() {
        return wiredRadars.isEmpty() ? null : wiredRadars.getFirst();
    }

    /** Apply EMCON + target category filter switches to every radar on the installation. */
    public void applyConfigToAll(boolean active, int mask) {
        if (!(level instanceof ServerLevel server) || DimensionInterference.isScrambled(server)) {
            return;
        }
        this.standbyActive = active;
        this.standbyCategoryMask = mask;
        if (wiredRadars.isEmpty()) {
            wiredRadars = findAllWiredRadars(server);
        }
        for (RadarBlockEntity radar : resolveRadars(server)) {
            radar.applyConfig(active, mask);
        }
        server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.55f, 1.05f);
        buildFusedSnapshot(server);
        syncNow();
    }

    /** Apply NATO Weapons Control Status and per-weapon-layer modes to every wired radar. */
    public void applyDoctrineToAll(FireDoctrine doctrine, LayerMode samMode, LayerMode abmMode) {
        applyDoctrineToAll(doctrine, samMode, abmMode, laserMode(), ciwsMode(), jammerEnabled());
    }

    /** Apply NATO Weapons Control Status and per-weapon-layer modes to every wired radar. */
    public void applyDoctrineToAll(FireDoctrine doctrine, LayerMode samMode, LayerMode abmMode,
                                   LayerMode laserMode, LayerMode ciwsMode, boolean jammerEnabled) {
        if (!(level instanceof ServerLevel server) || DimensionInterference.isScrambled(server)) {
            return;
        }
        this.standbyDoctrine = doctrine != null ? doctrine : FireDoctrine.FREE;
        this.standbySamMode = samMode != null ? samMode : LayerMode.AUTO;
        this.standbyAbmMode = abmMode != null ? abmMode : LayerMode.AUTO;
        this.standbyLaserMode = laserMode != null ? laserMode : LayerMode.AUTO;
        this.standbyCiwsMode = ciwsMode != null ? ciwsMode : LayerMode.AUTO;
        this.standbyJammerEnabled = jammerEnabled;
        if (wiredRadars.isEmpty()) {
            wiredRadars = findAllWiredRadars(server);
        }
        for (RadarBlockEntity radar : resolveRadars(server)) {
            radar.applyDoctrine(this.standbyDoctrine, this.standbySamMode, this.standbyAbmMode,
                    this.standbyLaserMode, this.standbyCiwsMode, this.standbyJammerEnabled);
        }
        server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.55f, 1.05f);
        buildFusedSnapshot(server);
        syncNow();
    }

    /** Manually engage a single tracked contact, optionally forcing a specifically chosen battery, CIWS, or laser turret. */
    public boolean engageTrack(ServerLevel server, int trackId, @Nullable BlockPos preferredSite) {
        if (DimensionInterference.isScrambled(server)) {
            return false;
        }
        if (wiredRadars.isEmpty()) {
            wiredRadars = findAllWiredRadars(server);
        }
        List<RadarBlockEntity> radars = resolveRadars(server);
        if (radars.isEmpty()) {
            return false;
        }
        List<BatteryBlockEntity> batteries = linkedBatteries(server);
        List<CiwsBlockEntity> ciwsList = linkedCiws(server);
        List<LaserTurretBlockEntity> lasers = linkedLasers(server);
        boolean launched = false;
        if (preferredSite != null) {
            for (BatteryBlockEntity battery : batteries) {
                if (battery.getBlockPos().equals(preferredSite)) {
                    launched = battery.engageTrackManually(server, radars, trackId, true);
                    break;
                }
            }
            if (!launched) {
                for (CiwsBlockEntity ciws : ciwsList) {
                    if (ciws.getBlockPos().equals(preferredSite)) {
                        launched = ciws.engageTrackManually(server, radars, trackId, true);
                        break;
                    }
                }
            }
            if (!launched) {
                for (LaserTurretBlockEntity laser : lasers) {
                    if (laser.getBlockPos().equals(preferredSite)) {
                        launched = laser.engageTrackManually(server, radars, trackId, true);
                        break;
                    }
                }
            }
        } else {
            BatteryBlockEntity best = pickBestBattery(server, radars, batteries, trackId);
            if (best != null) {
                launched = best.engageTrackManually(server, radars, trackId, false);
            }
            if (!launched) {
                CiwsBlockEntity bestCiws = pickBestCiws(server, radars, ciwsList, trackId);
                if (bestCiws != null) {
                    launched = bestCiws.engageTrackManually(server, radars, trackId, false);
                }
            }
            if (!launched) {
                LaserTurretBlockEntity bestLaser = pickBestLaser(server, radars, lasers, trackId);
                if (bestLaser != null) {
                    launched = bestLaser.engageTrackManually(server, radars, trackId, false);
                }
            }
        }
        if (launched) {
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.9f, 1.35f);
            buildFusedSnapshot(server);
            syncNow();
        }
        return launched;
    }

    /**
     * Saturation Weapon-Target Assignment (WTA): rank all unengaged hostile tracks by urgency/TTI
     * and spread available batteries, CIWS, and laser turrets across them without double-targeting.
     */
    public int engageAllHostiles(ServerLevel server) {
        if (DimensionInterference.isScrambled(server)) {
            return 0;
        }
        if (wiredRadars.isEmpty()) {
            wiredRadars = findAllWiredRadars(server);
        }
        List<RadarBlockEntity> radars = resolveRadars(server);
        if (radars.isEmpty()) {
            return 0;
        }
        buildFusedSnapshot(server);
        List<BatteryBlockEntity> batteries = linkedBatteries(server);
        List<CiwsBlockEntity> ciwsList = linkedCiws(server);
        List<LaserTurretBlockEntity> lasers = linkedLasers(server);
        Set<Integer> engaged = new java.util.HashSet<>();
        for (BatteryBlockEntity battery : batteries) {
            engaged.addAll(battery.engagedTargetIds());
        }

        List<ScopeBlip> hostiles = new ArrayList<>();
        for (ScopeBlip blip : snapshot.blips()) {
            int id = (int) blip.id();
            if (!blip.friendly() && !blip.interceptor() && !blip.engaged() && !engaged.contains(id)) {
                hostiles.add(blip);
            }
        }
        hostiles.sort(java.util.Comparator.comparingDouble(PanelBlockEntity::threatUrgencyScore));

        int launched = 0;
        for (ScopeBlip blip : hostiles) {
            int trackId = (int) blip.id();
            if (engaged.contains(trackId)) {
                continue;
            }
            BatteryBlockEntity best = pickBestBattery(server, radars, batteries, trackId);
            if (best != null && best.engageTrackManually(server, radars, trackId, false)) {
                engaged.add(trackId);
                launched++;
                continue;
            }
            CiwsBlockEntity bestCiws = pickBestCiws(server, radars, ciwsList, trackId);
            if (bestCiws != null && bestCiws.engageTrackManually(server, radars, trackId, false)) {
                engaged.add(trackId);
                launched++;
                continue;
            }
            LaserTurretBlockEntity bestLaser = pickBestLaser(server, radars, lasers, trackId);
            if (bestLaser != null && bestLaser.engageTrackManually(server, radars, trackId, false)) {
                engaged.add(trackId);
                launched++;
            }
        }
        if (launched > 0) {
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 1.45f);
            buildFusedSnapshot(server);
            syncNow();
        }
        return launched;
    }

    /** Rename a radar, battery, CIWS, or laser turret wired into this installation directly from the Air Defence Monitor. */
    public boolean renameAsset(ServerLevel server, BlockPos assetPos, String callsign) {
        if (assetPos == null) {
            return false;
        }
        if (wiredRadars.isEmpty()) {
            wiredRadars = findAllWiredRadars(server);
        }
        if (wiredRadars.contains(assetPos) && server.getBlockEntity(assetPos) instanceof RadarBlockEntity radar) {
            radar.setCallsign(callsign);
            buildFusedSnapshot(server);
            syncNow();
            return true;
        }
        for (BatteryBlockEntity battery : linkedBatteries(server)) {
            if (battery.getBlockPos().equals(assetPos)) {
                battery.setCallsign(callsign);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        for (CiwsBlockEntity ciws : linkedCiws(server)) {
            if (ciws.getBlockPos().equals(assetPos)) {
                ciws.setCallsign(callsign);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        for (LaserTurretBlockEntity laser : linkedLasers(server)) {
            if (laser.getBlockPos().equals(assetPos)) {
                laser.setCallsign(callsign);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        for (JammerBlockEntity jammer : linkedJammers(server)) {
            if (jammer.getBlockPos().equals(assetPos)) {
                jammer.setCallsign(callsign);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        return false;
    }

    /** Cycle a specific wired weapon or EW site's local mode override (AUTO -> MAN -> OFF). */
    public boolean cycleSiteMode(ServerLevel server, BlockPos assetPos) {
        if (assetPos == null) {
            return false;
        }
        if (wiredRadars.isEmpty()) {
            wiredRadars = findAllWiredRadars(server);
        }
        for (BatteryBlockEntity battery : linkedBatteries(server)) {
            if (battery.getBlockPos().equals(assetPos)) {
                battery.setSiteMode(battery.siteMode().next());
                server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.8f, 1.1f);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        for (CiwsBlockEntity ciws : linkedCiws(server)) {
            if (ciws.getBlockPos().equals(assetPos)) {
                ciws.setSiteMode(ciws.siteMode().next());
                server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.8f, 1.1f);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        for (LaserTurretBlockEntity laser : linkedLasers(server)) {
            if (laser.getBlockPos().equals(assetPos)) {
                laser.setSiteMode(laser.siteMode().next());
                server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.8f, 1.1f);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        for (JammerBlockEntity jammer : linkedJammers(server)) {
            if (jammer.getBlockPos().equals(assetPos)) {
                jammer.setSiteMode(jammer.siteMode().next());
                server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 0.8f, 1.1f);
                buildFusedSnapshot(server);
                syncNow();
                return true;
            }
        }
        return false;
    }

    private List<BatteryBlockEntity> linkedBatteries(ServerLevel server) {
        List<BatteryBlockEntity> linked = new ArrayList<>();
        for (BatteryBlockEntity battery : BatteryBlockEntity.activeBatteries()) {
            if (battery.getLevel() == server && wiredRadars.stream().anyMatch(battery::isLinkedTo)) {
                linked.add(battery);
            }
        }
        return linked;
    }

    private List<CiwsBlockEntity> linkedCiws(ServerLevel server) {
        List<CiwsBlockEntity> linked = new ArrayList<>();
        for (CiwsBlockEntity ciws : CiwsBlockEntity.activeCiws()) {
            if (ciws.getLevel() == server && wiredRadars.stream().anyMatch(ciws::isLinkedTo)) {
                linked.add(ciws);
            }
        }
        return linked;
    }

    private List<LaserTurretBlockEntity> linkedLasers(ServerLevel server) {
        List<LaserTurretBlockEntity> linked = new ArrayList<>();
        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.activeLasers()) {
            if (laser.getLevel() == server && wiredRadars.stream().anyMatch(laser::isLinkedTo)) {
                linked.add(laser);
            }
        }
        return linked;
    }

    private List<JammerBlockEntity> linkedJammers(ServerLevel server) {
        List<JammerBlockEntity> linked = new ArrayList<>();
        for (JammerBlockEntity jammer : JammerBlockEntity.activeJammers()) {
            if (jammer.getLevel() == server && wiredRadars.stream().anyMatch(jammer::isLinkedTo)) {
                linked.add(jammer);
            }
        }
        return linked;
    }

    @Nullable
    private static CiwsBlockEntity pickBestCiws(ServerLevel server, List<RadarBlockEntity> radars,
                                                List<CiwsBlockEntity> ciwsList, int trackId) {
        CiwsBlockEntity best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (CiwsBlockEntity ciws : ciwsList) {
            double d = ciws.manualEngagementScore(server, radars, trackId, false);
            if (d < bestDist) {
                bestDist = d;
                best = ciws;
            }
        }
        return best;
    }

    @Nullable
    private static LaserTurretBlockEntity pickBestLaser(ServerLevel server, List<RadarBlockEntity> radars,
                                                        List<LaserTurretBlockEntity> lasers, int trackId) {
        LaserTurretBlockEntity best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (LaserTurretBlockEntity laser : lasers) {
            double d = laser.manualEngagementScore(server, radars, trackId, false);
            if (d < bestDist) {
                bestDist = d;
                best = laser;
            }
        }
        return best;
    }

    @Nullable
    private static BatteryBlockEntity pickBestBattery(ServerLevel server, List<RadarBlockEntity> radars,
                                                      List<BatteryBlockEntity> batteries, int trackId) {
        BatteryBlockEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (BatteryBlockEntity battery : batteries) {
            double t = battery.manualInterceptTime(server, radars, trackId, false);
            if (!Double.isFinite(t)) {
                continue;
            }
            // Prefer batteries not currently on reload cooldown so ENGAGE ALL spreads evenly across sites.
            double score = t + (battery.readyToEngage() ? 0.0 : 12.0);
            if (score < bestScore) {
                bestScore = score;
                best = battery;
            }
        }
        return best;
    }

    /** Lower score = higher priority: closing speed / TTI first, with ballistic tracks weighted urgently. */
    private static double threatUrgencyScore(ScopeBlip blip) {
        double dist = Math.hypot(blip.dx(), blip.dz());
        double closing = dist > 1.0 ? -(blip.dx() * blip.vx() + blip.dz() * blip.vz()) / dist : 0.0;
        double base = closing > 2.0 ? (dist / closing) : (1000.0 + dist);
        return blip.id() < 0 ? base * 0.75 : base;
    }

    /** Program the Strike app's target coordinates from a Focus Mode click or Target Designator. */
    public void setStrikeTarget(BlockPos target) {
        if (DimensionInterference.isScrambled(level)) {
            return;
        }
        strikeState.setTarget(target);
        if (level != null && !level.isClientSide()) {
            level.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 1.0f);
        }
        syncNow();
    }

    /** Push coordinates (from Radar track or UAV recon) to every Strike Monitor on the command network. */
    public void relayTargetToStrikeMonitors(ServerLevel server, BlockPos target) {
        setStrikeTarget(target);
        for (BlockPos pos : CableNetwork.findDataEndpoints(server, tilePositions())) {
            if (server.getBlockEntity(pos) instanceof PanelBlockEntity other) {
                PanelBlockEntity otherMaster = other.master();
                if (otherMaster != null && otherMaster != this && otherMaster.mode() == MonitorMode.STRIKE) {
                    otherMaster.setStrikeTarget(target);
                }
            } else if (server.getBlockEntity(pos) instanceof ConsoleBlockEntity console) {
                console.setTarget(target);
            }
        }
    }

    /** Launch a staggered ripple salvo from every wired launcher on the monitor's cable network. */
    public int launchStrikeSalvo(ServerLevel server) {
        if (DimensionInterference.isScrambled(server)) {
            return 0;
        }
        List<BlockPos> launchers = findAllWiredLaunchers(server);
        int scheduled = strikeState.launchAll(server, getBlockPos(), launchers);
        strikeState.refreshTubes(server, launchers);
        syncNow();
        return scheduled;
    }

    /** Record terminal outcome of a missile launched from this monitor's Strike app. */
    public void reportShot(int shotId, ShotStatus outcome) {
        if (strikeState.reportShot(shotId, outcome)) {
            syncNow();
        }
    }

    /** Link a command-post operator straight into a live drone's FPV camera from the UAV monitor app. */
    public boolean connectFpv(ServerPlayer player, int droneEntityId) {
        if (!(level instanceof ServerLevel server) || DimensionInterference.isScrambled(server)) {
            return false;
        }
        if (!(server.getEntity(droneEntityId) instanceof DroneEntity drone) || drone.isRemoved()) {
            return false;
        }
        double range = DRONE_MONITOR_RANGE;
        if (drone.position().distanceToSqr(Vec3.atCenterOf(getBlockPos())) > range * range) {
            return false;
        }
        return FpvSessions.start(player, drone);
    }

    private List<RadarBlockEntity> resolveRadars(ServerLevel server) {
        List<RadarBlockEntity> list = new ArrayList<>(wiredRadars.size());
        for (BlockPos p : wiredRadars) {
            if (server.getBlockEntity(p) instanceof RadarBlockEntity r) {
                list.add(r);
            }
        }
        return list;
    }

    private void buildFusedSnapshot(ServerLevel server) {
        List<RadarBlockEntity> radars = resolveRadars(server);
        RadarInstallationSnapshot raw = RadarInstallationSnapshot.capture(server, getBlockPos(), radars, wiredRadars);
        long nowTick = server.getGameTime();

        if (radars.isEmpty()) {
            coastMemory.clear();
            snapshot = new RadarInstallationSnapshot(
                    List.of(), raw.displayRange(), 0, false,
                    standbyActive, standbyCategoryMask,
                    raw.iffCode(), raw.ammoLoaded(), raw.ammoCapacity(),
                    raw.requiresPower(), raw.energyStored(), raw.energyCapacity(),
                    standbyDoctrine, standbySamMode, standbyAbmMode,
                    standbyLaserMode, standbyCiwsMode, standbyJammerEnabled,
                    raw.assets(), List.of());
            return;
        }

        Set<Long> liveIds = new java.util.HashSet<>();
        for (ScopeBlip blip : raw.blips()) {
            if (blip.interceptor()) {
                continue;
            }
            liveIds.add(blip.id());
            coastMemory.put(blip.id(), new CoastedRecord(
                    blip.id(), blip.dx(), blip.dz(), blip.vx(), blip.vz(), blip.friendly(), nowTick));
        }

        List<CoastedBlip> coasted = new ArrayList<>();
        var it = coastMemory.entrySet().iterator();
        while (it.hasNext()) {
            CoastedRecord rec = it.next().getValue();
            if (liveIds.contains(rec.id)) {
                continue;
            }
            float ageSec = Math.max(0f, (nowTick - rec.lastSeenTick) / 20.0f);
            if (ageSec > CoastedBlip.COAST_DURATION_SECONDS) {
                it.remove();
                continue;
            }
            coasted.add(new CoastedBlip(rec.id, rec.dx, rec.dz, rec.vx, rec.vz, ageSec, rec.friendly));
        }
        coasted.sort(java.util.Comparator.comparingDouble(CoastedBlip::ageSeconds));
        if (coasted.size() > MAX_COASTED_TRACKS) {
            coasted = new ArrayList<>(coasted.subList(0, MAX_COASTED_TRACKS));
        }
        snapshot = raw.withCoasted(coasted);
    }

    private record CoastedRecord(long id, float dx, float dz, float vx, float vz,
                                 boolean friendly, long lastSeenTick) {
    }

    private void scanNearbyDrones(ServerLevel server) {
        double range = DRONE_MONITOR_RANGE;
        Vec3 center = Vec3.atCenterOf(getBlockPos());
        AABB box = new AABB(center, center).inflate(range);
        List<DroneEntity> found = server.getEntitiesOfClass(DroneEntity.class, box, d -> !d.isRemoved());
        String siteIff = snapshot.iffCode();
        List<DroneTrack> rows = new ArrayList<>(Math.min(found.size(), MAX_DRONE_TRACKS));
        for (DroneEntity d : found) {
            if (rows.size() >= MAX_DRONE_TRACKS) {
                break;
            }
            String pilotName = "";
            if (d.operator() != null) {
                ServerPlayer pilot = server.getServer().getPlayerList().getPlayer(d.operator());
                pilotName = pilot != null ? pilot.getName().getString() : "LINKED";
            }
            boolean friendly = !siteIff.isEmpty() && siteIff.equals(d.iffCode());
            rows.add(new DroneTrack(
                    d.getId(),
                    d.droneType(),
                    (int) Math.round(d.getX()),
                    (int) Math.round(d.getY()),
                    (int) Math.round(d.getZ()),
                    d.batteryCharge(),
                    d.signal(),
                    d.hasPayload(),
                    friendly,
                    pilotName
            ));
        }
        this.drones = rows;
    }

    // --- Synced radar accessors (preserved for existing UI & GameTests) ---

    public List<ScopeBlip> scopeBlips() {
        return snapshot.blips();
    }

    public double displayRange() {
        return snapshot.displayRange();
    }

    public int radarCount() {
        return snapshot.radarCount();
    }

    public boolean anyOperational() {
        return snapshot.anyOperational();
    }

    public boolean primaryActive() {
        return snapshot.primaryActive();
    }

    public int categoryMask() {
        return snapshot.categoryMask();
    }

    public String iffCode() {
        return snapshot.iffCode();
    }

    public int ammoLoaded() {
        return snapshot.ammoLoaded();
    }

    public int ammoCapacity() {
        return snapshot.ammoCapacity();
    }

    public boolean requiresPower() {
        return snapshot.requiresPower();
    }

    public int energyStored() {
        return snapshot.energyStored();
    }

    public int energyCapacity() {
        return snapshot.energyCapacity();
    }

    public FireDoctrine doctrine() {
        return snapshot.doctrine();
    }

    public LayerMode samMode() {
        return snapshot.samMode();
    }

    public LayerMode abmMode() {
        return snapshot.abmMode();
    }

    public LayerMode laserMode() {
        return snapshot.laserMode();
    }

    public LayerMode ciwsMode() {
        return snapshot.ciwsMode();
    }

    public boolean jammerEnabled() {
        return snapshot.jammerEnabled();
    }

    public List<SiteAsset> siteAssets() {
        return snapshot.assets();
    }

    public List<CoastedBlip> coastedBlips() {
        return snapshot.coasted();
    }

    // --- Persistence & client sync ---

    private void writeSync(ValueOutput out) {
        out.putLong("MasterPos", masterPos().asLong());
        out.putInt("DisplayW", displayWidth());
        out.putInt("DisplayH", displayHeight());
        out.putBoolean("Isolated", isolated);
        out.putBoolean("Emp", empDisabledTicks > 0);
        out.putBoolean("ScrPwr", isScreenPowered());
        out.putLong("ScrEnergy", screenEnergy.getAmount());
        out.putString("MonitorMode", mode.id());
        if (isMaster()) {
            out.store("Radars", BlockPos.CODEC.listOf(), wiredRadars);
            snapshot.save(out);
            strikeState.save(out);
            out.store("DroneTracks", DroneTrack.CODEC.listOf(), drones);
        }
    }

    private void readSync(ValueInput in) {
        masterPos = in.getLong("MasterPos").map(BlockPos::of).orElse(getBlockPos().immutable());
        displayWidth = Math.max(1, in.getIntOr("DisplayW", 1));
        displayHeight = Math.max(1, in.getIntOr("DisplayH", 1));
        isolated = in.getBooleanOr("Isolated", false);
        clientEmpDisabled = in.getBooleanOr("Emp", false);
        clientScreenPowered = in.getBooleanOr("ScrPwr", true);
        screenEnergy.setStored(in.getLongOr("ScrEnergy", 0L));
        if (level == null || !level.isClientSide()) {
            screenPowered = !ModernWarfareConfig.requirePower() || screenEnergy.getAmount() >= POWER_DRAW_PER_TICK;
        }
        mode = MonitorMode.byId(in.getStringOr("MonitorMode", MonitorMode.RADAR.id()));
        wiredRadars = in.read("Radars", BlockPos.CODEC.listOf()).orElse(List.of());
        snapshot = RadarInstallationSnapshot.load(in);
        strikeState.load(in);
        drones = in.read("DroneTracks", DroneTrack.CODEC.listOf()).orElse(List.of());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        writeSync(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        readSync(in);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        writeSync(out);
    }
}
