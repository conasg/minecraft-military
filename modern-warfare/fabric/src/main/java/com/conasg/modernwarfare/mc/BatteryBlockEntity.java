package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.launch.TubeDoors;
import com.conasg.modernwarfare.mc.launch.LaunchTubeBlock;
import com.conasg.modernwarfare.mc.launch.LaunchTube;
import com.conasg.modernwarfare.core.launch.LaunchGate;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.ColdLaunch;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.mc.airdefense.BatteryInstallation;
import com.conasg.modernwarfare.mc.airdefense.InterceptorFlights;
import com.conasg.modernwarfare.mc.airdefense.InterceptorLaunches;
import com.conasg.modernwarfare.mc.airdefense.SamTargeting;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;
import com.conasg.modernwarfare.mc.wiring.RadarLinks;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * An auto-engaging surface-to-air interceptor battery — the answer to "the cruise missile is too
 * fast to fire at by hand". On placement it links the nearest radar; every server tick it reads that
 * radar's {@link Track}s, classifies cruise missiles as threats, runs the pure-Java
 * {@link InterceptSolver} from the battery at the interceptor's terminal speed, and — if a solution
 * exists, the threat isn't already engaged, and it has a free channel — launches an interceptor
 * (a {@link CruiseMissileEntity} in interceptor mode) toward the predicted intercept point. No manual
 * input: the maths runs faster than any human could react.
 *
 * <p>Simultaneous engagements are capped (the scarce-channel idea, design note D7) and a short reload
 * gates launches, so one battery doesn't empty itself at a single contact.
 */
public class BatteryBlockEntity extends WireTerminalBlockEntity
        implements ExtendedMenuProvider<BlockPos>, LaunchTube {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Loaded-rocket capacity (also the natural engagement cap — you can't fire more than you carry). */
    public static final int CAPACITY = 4;
    /** Maximum threats engaged at once (one live interceptor each) — bounded by loaded ammo. */
    protected static final int MAX_ENGAGEMENTS = CAPACITY;
    /** Minimum ticks between launches, so a fresh contact doesn't trigger a salvo. */
    protected static final int RELOAD_TICKS = 20;
    /** Spawn the interceptor this far above the battery so it clears the block. */
    protected static final double LAUNCH_HEIGHT = 1.5;
    /** Closer threats are left to the CIWS and laser: this burst would rain down on the base it protects. */
    private static final double MINIMUM_RANGE = 60.0;
    /** The warhead goes live this fraction of the minimum range from the tube. */
    private static final double ARMING_FRACTION = 0.6;
    private static final int RELINK_INTERVAL = 20;
    /** FE drawn from the installation's buffer per interceptor launch (only when power is required). */
    protected static final int LAUNCH_COST = 2000;

    private final RadarLinks radarLinks;
    private final InterceptorFlights flights = new InterceptorFlights();
    private final WarfareMagazine ammo;
    private final BatteryInstallation installation;
    private final SamTargeting targeting = new SamTargeting();
    private final TubeDoors doors = new TubeDoors(this);
    /** An operator's order to fire that is waiting for the doors. */
    @Nullable
    private ManualOrder order;

    private record ManualOrder(int trackId, boolean explicitSingleSite) {
    }
    private com.conasg.modernwarfare.mc.airdefense.LayerMode siteMode = com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO;
    @Nullable
    private TerrainSampler interceptorTerrainOverride;

    public BatteryBlockEntity(BlockPos pos, BlockState state) {
        this(ModernWarfareRegistries.BATTERY_BE, pos, state);
    }

    protected BatteryBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                 BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.radarLinks = new RadarLinks(this, RELINK_INTERVAL, true, this::setChanged);
        this.ammo = new WarfareMagazine(CAPACITY, this::acceptsRocket, this::setChanged);
        this.installation = new BatteryInstallation(this, radarLinks,
                this::readyToEngage);
    }

    /**
     * Sets up a test range: flat ground of its own, and no minimum range, because GameTest arenas are far
     * smaller than a real engagement.
     */
    public void setInterceptorTerrainForTesting(TerrainSampler terrain) {
        interceptorTerrainOverride = terrain;
    }

    /** The closest to the tube this battery will meet a threat, in blocks. */
    public final double minimumRange() {
        return interceptorTerrainOverride != null ? 0.0 : engagementMinimum();
    }

    protected double engagementMinimum() {
        return MINIMUM_RANGE;
    }

    protected final InterceptorFuze newFuze() {
        return new InterceptorFuze(minimumRange() * ARMING_FRACTION);
    }

    protected final TerrainSampler interceptorTerrain(ServerLevel level) {
        return interceptorTerrainOverride != null ? interceptorTerrainOverride : new LevelTerrainSampler(level);
    }

    /** Which rockets this battery's tubes take — the ABM tier overrides with its own round. */
    protected boolean acceptsRocket(ItemStack stack) {
        return stack.is(ModernWarfareRegistries.INTERCEPTOR_ROCKET_ITEM);
    }

    @Override
    public String networkDeviceType() {
        return "SAM BATTERY";
    }

    @Override
    public com.conasg.modernengineering.api.DeviceStatus networkStatus() {
        if (siteMode == com.conasg.modernwarfare.mc.airdefense.LayerMode.OFF) {
            return com.conasg.modernengineering.api.DeviceStatus.OFFLINE;
        }
        return loadedCount() > 0
                ? com.conasg.modernengineering.api.DeviceStatus.ONLINE
                : com.conasg.modernengineering.api.DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        return siteMode.shortLabel() + "  " + loadedCount() + "/" + CAPACITY + " RKTS"
                + (doors.areStuck() ? "  COVERED" : "");
    }

    @Override
    public boolean bridgesTouchingSameBlock() {
        return true;
    }

    @Override
    public WarfareMagazine magazine() {
        return ammo;
    }

    public WarfareMagazine getItemHandler() {
        return ammo;
    }

    /** How many interceptor rockets are currently loaded. */
    public int loadedCount() {
        return ammo.loadedCount();
    }

    /** Remove one rocket from the first loaded tube; returns false if empty. */
    protected boolean consumeOneRocket() {
        return ammo.consumeOne();
    }

    /**
     * Threat ids currently engaged across this installation: this battery plus every sibling sharing
     * its radar that has a live interceptor in the air. Fire control consults this so one threat draws
     * exactly one rocket from the network, and spare batteries pick off <i>other</i> threats instead.
     */
    protected Set<Integer> networkEngagedThreats() {
        return installation.engagedThreats();
    }

    @Override
    protected void dropOwnedContents(Level level, BlockPos pos) {
        ammo.dropContents(level, pos);
        if (level instanceof ServerLevel server) {
            doors.shut(server);
        }
    }

    /** How this battery's rocket flies. */
    public static MissileConfig interceptorConfig() {
        return InterceptorProfiles.ANTI_AIR;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BatteryBlockEntity be) {
        if (level instanceof ServerLevel server) {
            be.tickTube(server);
            com.conasg.modernwarfare.mc.radar.SiteMemory.note(server, pos, 0);
            be.tickServer(server);
        }
    }

    public com.conasg.modernwarfare.mc.airdefense.LayerMode siteMode() {
        return siteMode;
    }

    public void setSiteMode(com.conasg.modernwarfare.mc.airdefense.LayerMode mode) {
        this.siteMode = mode != null ? mode : com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO;
        setChangedAndSync();
    }

    protected boolean allowsAutoFire(List<RadarBlockEntity> radars) {
        if (siteMode != com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        return primary.doctrine() == com.conasg.modernwarfare.mc.airdefense.FireDoctrine.FREE
                && primary.samMode() == com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO;
    }

    protected boolean allowsManualFire(List<RadarBlockEntity> radars, boolean explicitSingleSite) {
        if (siteMode == com.conasg.modernwarfare.mc.airdefense.LayerMode.OFF || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        if (primary.doctrine() == com.conasg.modernwarfare.mc.airdefense.FireDoctrine.HOLD) {
            return false;
        }
        return explicitSingleSite || primary.samMode() != com.conasg.modernwarfare.mc.airdefense.LayerMode.OFF;
    }

    /** Works the doors, shows the rounds, and carries out an order that was waiting. */
    protected final void tickTube(ServerLevel level) {
        doors.tick(level);
        LaunchTubeBlock.refresh(level, getBlockPos(), ammo);
        ManualOrder waiting = order;
        if (waiting != null) {
            order = null;
            engageTrackManually(level, resolveRadars(level), waiting.trackId, waiting.explicitSingleSite);
        }
    }

    /** Whether a rocket may leave now. If not, the doors have been told to open: ask again next tick. */
    protected final boolean isClearToFire(ServerLevel level) {
        return doors.ask(level) == LaunchGate.Answer.GO;
    }

    /** Remembers an operator's shot until the doors are open. False if they are not going to open. */
    protected final boolean fireWhenOpen(int trackId, boolean explicitSingleSite) {
        if (doors.areStuck()) {
            return false;
        }
        order = new ManualOrder(trackId, explicitSingleSite);
        return true;
    }

    @Override
    public TubeDoors doors() {
        return doors;
    }

    private void tickServer(ServerLevel level) {
        if (DimensionInterference.isScrambled(level)) {
            return;
        }
        List<RadarBlockEntity> radars = beginEngagementTick(level);
        if (radars.isEmpty() || !allowsAutoFire(radars)) {
            return;
        }

        MissileConfig cfg = interceptorConfig();
        Vec3 muzzle = muzzlePosition();

        Optional<SamTargeting.Engagement> selected =
                targeting.select(level, radars, this, cfg, installation);
        if (selected.isEmpty()) {
            return;
        }
        SamTargeting.Engagement engagement = selected.get();
        if (!isClearToFire(level) || !drawLaunchPower(engagement.radar())) {
            return; // doors still opening, or not enough energy to launch right now
        }
        fireInterceptor(level, muzzle, engagement.threat(), engagement.solution(),
                cfg, engagement.radar().iffCode());
        startReload();
    }

    /** Compute intercept time if this SAM battery can shoot {@code trackId} right now, else {@link Double#POSITIVE_INFINITY}. */
    public double manualInterceptTime(ServerLevel level, List<RadarBlockEntity> radars,
                                      int trackId, boolean explicitSingleSite) {
        if (trackId < 0 || !hasManualChannel() || !allowsManualFire(radars, explicitSingleSite)) {
            return Double.POSITIVE_INFINITY;
        }
        Entity threat = level.getEntity(trackId);
        if (threat == null || !threat.isAlive()
                || (threat instanceof CruiseMissileEntity m && (m.isInterceptor() || m.isCrippled()))
                || (threat instanceof DroneEntity d && d.isCrippled())) {
            return Double.POSITIVE_INFINITY;
        }
        MissileConfig cfg = interceptorConfig();
        Optional<InterceptSolver.Solution> sol = solveIntercept(threat, cfg);
        if (sol.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        return sol.get().time();
    }

    /** Where this battery's interceptor would meet {@code threat} if launched now. */
    public final Optional<InterceptSolver.Solution> solveIntercept(Entity threat, MissileConfig cfg) {
        return ColdLaunch.solve(Conv.core(muzzlePosition()), cfg, minimumRange(),
                Conv.core(threat.position()), Conv.core(threat.getDeltaMovement().scale(20.0)),
                com.conasg.modernwarfare.core.math.Vec3.ZERO);
    }

    /** Immediately fire an interceptor at {@code trackId} on operator command. */
    public boolean engageTrackManually(ServerLevel level, List<RadarBlockEntity> radars,
                                       int trackId, boolean explicitSingleSite) {
        if (DimensionInterference.isScrambled(level) || trackId < 0 || !hasManualChannel() || !allowsManualFire(radars, explicitSingleSite)) {
            return false;
        }
        Entity threat = level.getEntity(trackId);
        if (threat == null || !threat.isAlive()
                || (threat instanceof CruiseMissileEntity m && (m.isInterceptor() || m.isCrippled()))
                || (threat instanceof DroneEntity d && d.isCrippled())) {
            return false;
        }
        RadarBlockEntity powerRadar = radars.getFirst();
        MissileConfig cfg = interceptorConfig();
        Vec3 muzzle = muzzlePosition();
        Optional<InterceptSolver.Solution> sol = solveIntercept(threat, cfg);
        if (sol.isEmpty()) {
            return false;
        }
        if (!isClearToFire(level)) {
            return fireWhenOpen(trackId, explicitSingleSite);
        }
        if (!drawLaunchPower(powerRadar)) {
            return false;
        }
        fireInterceptor(level, muzzle, threat, sol.get(), cfg, powerRadar.iffCode());
        startReload();
        return true;
    }

    private void fireInterceptor(ServerLevel level, Vec3 muzzle, Entity threat,
                                 InterceptSolver.Solution sol, MissileConfig cfg, String iffCode) {
        if (!consumeOneRocket()) {
            return; // out of ammo (guarded by loadedCount() in tickServer, but stay safe)
        }
        CruiseMissileEntity interceptor = InterceptorLaunches.againstEntity(
                level, muzzle, threat, cfg, interceptorTerrain(level), newFuze(), iffCode);
        recordLaunch(level, interceptor);

        String msg = String.format("SAM battery: interceptor away on threat #%d (intercept in %.1fs)",
                threat.getId(), sol.time());
        LOGGER.info(msg);
        // The defenders at the site hear their battery fire; the attacker doesn't get a chat ping.
        Broadcasts.nearby(level, Component.translatable("message.modern_warfare.broadcast.sam_launch",
                threat.getId(), String.format("%.1f", sol.time())), muzzle);
    }

    /** Shared SAM/ABM housekeeping and readiness gate. */
    protected final List<RadarBlockEntity> beginEngagementTick(ServerLevel level) {
        flights.tick();
        List<RadarBlockEntity> radars = resolveRadars(level);
        if (radars.isEmpty() || !readyToEngage()) {
            return List.of();
        }
        return radars;
    }

    protected final void startReload() {
        flights.startCooldown(RELOAD_TICKS);
    }

    public boolean readyToEngage() {
        return !doors.areStuck() && flights.ready(MAX_ENGAGEMENTS, loadedCount() > 0);
    }

    public boolean hasManualChannel() {
        return !doors.areStuck() && flights.hasChannel(MAX_ENGAGEMENTS, loadedCount() > 0);
    }

    protected final Vec3 muzzlePosition() {
        return Vec3.atCenterOf(getBlockPos()).add(0, LAUNCH_HEIGHT, 0);
    }

    protected final boolean drawLaunchPower(RadarBlockEntity radar) {
        return !ModernWarfareConfig.requirePower() || radar.drainEnergy(LAUNCH_COST);
    }

    protected final void recordLaunch(ServerLevel level, CruiseMissileEntity interceptor) {
        flights.record(level, interceptor);
    }

    protected List<RadarBlockEntity> resolveRadars(ServerLevel level) {
        return radarLinks.tickAndResolve(level);
    }

    /** (Re)resolve every radar this battery is wired to through the cable network (server-side). */
    public void relinkRadar() {
        radarLinks.refresh();
    }

    /** The primary (nearest) wired radar, or null — kept for status displays and tests. */
    @Nullable
    public BlockPos linkedRadar() {
        return radarLinks.primary();
    }

    /** All wired radars, nearest first. */
    public List<BlockPos> linkedRadars() {
        return radarLinks.positions();
    }

    /** Whether this battery is wired to the radar at {@code pos} (its ammo counts on that scope). */
    public boolean isLinkedTo(BlockPos pos) {
        return radarLinks.contains(pos);
    }

    /** Total interceptors this battery has launched (telemetry / GameTest hook). */
    public int launchCount() {
        return flights.launchCount();
    }

    /** Threat entity-ids this battery currently has an interceptor in the air against (for the scope's lock boxes). */
    public Set<Integer> engagedTargetIds() {
        return flights.engagedTargetIds();
    }

    /** Immutable snapshot of loaded server-side batteries. */
    public static List<BatteryBlockEntity> activeBatteries() {
        return BatteryInstallation.activeBatteries();
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide()) {
            installation.connect();
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        installation.disconnect();
    }

    @Override
    public BlockPos getScreenOpeningData(ServerPlayer player) {
        return getBlockPos();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.battery");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new BatteryMenu(containerId, playerInventory, getBlockPos());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        radarLinks.save(out);
        out.putInt("LaunchCount", flights.launchCount());
        out.putString("SiteMode", siteMode.id());
        ammo.save(out.child("Ammo"));
        doors.save(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        radarLinks.load(in);
        flights.restoreLaunchCount(in.getIntOr("LaunchCount", 0));
        siteMode = com.conasg.modernwarfare.mc.airdefense.LayerMode.byId(
                in.getStringOr("SiteMode", com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO.id()));
        in.child("Ammo").ifPresent(ammo::load);
        doors.load(in);
    }
}
