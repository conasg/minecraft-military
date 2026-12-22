package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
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
public class BatteryBlockEntity extends WireTerminalBlockEntity implements ExtendedMenuProvider<BlockPos> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MissileConfig INTERCEPTOR_CONFIG = MissileConfig.builder()
            .gravity(20).maxThrustAccel(110).dragCoeff(0.010) // terminal speed ~105 blocks/s (catches 80 b/s Storm Shadows)
            .aeroTurnCoeff(0.35).maxLateralG(16)              // high-G agile terminal lead pulls
            .hitRadius(3.5).maxFlightTime(75).minWorldY(-64)  // extended engagement reach
            .build();

    /** Loaded-rocket capacity (also the natural engagement cap — you can't fire more than you carry). */
    public static final int CAPACITY = 4;
    /** Maximum threats engaged at once (one live interceptor each) — bounded by loaded ammo. */
    protected static final int MAX_ENGAGEMENTS = CAPACITY;
    /** Minimum ticks between launches, so a fresh contact doesn't trigger a salvo. */
    protected static final int RELOAD_TICKS = 20;
    /** Spawn the interceptor this far above the battery so it clears the block. */
    protected static final double LAUNCH_HEIGHT = 1.5;
    /** Initial boost speed (blocks/s) toward the intercept point; it accelerates to terminal from there. */
    protected static final double BOOST_SPEED = 48.0;
    /** Upward bias added to the boost so the interceptor leaves the tube before pulling lead. */
    protected static final double BOOST_LIFT = 8.0;
    private static final int RELINK_INTERVAL = 20;
    /** FE drawn from the installation's buffer per interceptor launch (only when power is required). */
    protected static final int LAUNCH_COST = 2000;

    private final RadarLinks radarLinks;
    private final InterceptorFlights flights = new InterceptorFlights();
    private final WarfareMagazine ammo;
    private final BatteryInstallation installation;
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
                this::readyToEngage, this::muzzlePosition);
    }

    /** Test seam for scenarios whose synthetic flight terrain differs from the GameTest structure. */
    public void setInterceptorTerrainForTesting(TerrainSampler terrain) {
        interceptorTerrainOverride = terrain;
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
        return siteMode.shortLabel() + "  " + loadedCount() + "/" + CAPACITY + " RKTS";
    }

    @Override
    public boolean bridgesTouchingSameBlock() {
        return true;
    }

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
    }

    /** The interceptor airframe: faster and far more agile than the cruise missile it kills.
     * Long-legged (60 s ≈ 3900 blocks of reach at terminal speed) so the RADAR's range — not the
     * rocket's fuel — is what bounds the engagement envelope; a long-range array radar therefore
     * genuinely extends the defended bubble. */
    public static MissileConfig interceptorConfig() {
        return INTERCEPTOR_CONFIG;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BatteryBlockEntity be) {
        if (level instanceof ServerLevel server) {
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
                SamTargeting.select(level, radars, muzzle, cfg, installation);
        if (selected.isEmpty()) {
            return;
        }
        SamTargeting.Engagement engagement = selected.get();
        if (!drawLaunchPower(engagement.radar())) {
            return; // installation hasn't the energy to launch right now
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
        Optional<InterceptSolver.Solution> sol = InterceptSolver.solve(
                Conv.core(muzzlePosition()), cfg.terminalSpeed(), Conv.core(threat.position()),
                Conv.core(threat.getDeltaMovement().scale(20.0)));
        if (sol.isEmpty() || sol.get().time() > cfg.maxFlightTime()) {
            return Double.POSITIVE_INFINITY;
        }
        return sol.get().time();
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
        Optional<InterceptSolver.Solution> sol = InterceptSolver.solve(
                Conv.core(muzzle), cfg.terminalSpeed(), Conv.core(threat.position()),
                Conv.core(threat.getDeltaMovement().scale(20.0)));
        if (sol.isEmpty() || sol.get().time() > cfg.maxFlightTime() || !drawLaunchPower(powerRadar)) {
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
        Vec3 boost = boostTowards(muzzle, Conv.mc(sol.point()));
        CruiseMissileEntity interceptor = InterceptorLaunches.againstEntity(
                level, muzzle, threat, boost, cfg, interceptorTerrain(level), iffCode);
        recordLaunch(level, interceptor);

        // Muzzle flash, launch roar, and a broadcast so the defender sees the battery react.
        level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 24, 0.2, 0.2, 0.2, 0.06);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 16, 0.2, 0.2, 0.2, 0.02);
        level.playSound(null, getBlockPos(), ModernWarfareSounds.INTERCEPTOR_LAUNCH, SoundSource.BLOCKS,
                ModernWarfareSounds.LAUNCH_VOLUME, ModernWarfareSounds.INTERCEPTOR_LAUNCH_PITCH);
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
        return flights.ready(MAX_ENGAGEMENTS, loadedCount() > 0);
    }

    public boolean hasManualChannel() {
        return flights.hasChannel(MAX_ENGAGEMENTS, loadedCount() > 0);
    }

    protected final Vec3 muzzlePosition() {
        return Vec3.atCenterOf(getBlockPos()).add(0, LAUNCH_HEIGHT, 0);
    }

    protected final Vec3 boostTowards(Vec3 muzzle, Vec3 interceptPoint) {
        Vec3 direction = interceptPoint.subtract(muzzle);
        if (direction.lengthSqr() < 1.0E-6) {
            direction = new Vec3(0, 1, 0);
        }
        return direction.normalize().scale(BOOST_SPEED).add(0, BOOST_LIFT, 0);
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
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        radarLinks.load(in);
        flights.restoreLaunchCount(in.getIntOr("LaunchCount", 0));
        siteMode = com.conasg.modernwarfare.mc.airdefense.LayerMode.byId(
                in.getStringOr("SiteMode", com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO.id()));
        in.child("Ammo").ifPresent(ammo::load);
    }
}
