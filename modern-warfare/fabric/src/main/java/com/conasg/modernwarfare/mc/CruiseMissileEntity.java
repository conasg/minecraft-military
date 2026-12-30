package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.flight.Flight;
import com.conasg.modernwarfare.core.flight.FlightController;
import com.conasg.modernwarfare.core.flight.RailLaunch;
import com.conasg.modernwarfare.core.flight.SeenFlight;
import com.conasg.modernwarfare.core.intercept.DecoyCloud;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.flight.BombFall;
import com.conasg.modernwarfare.core.intercept.AirShot;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.warhead.ImpactContext;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.mc.flight.CruiseFlightPersistence;
import com.conasg.modernwarfare.mc.flight.CruiseTerrain;
import com.conasg.modernwarfare.mc.flight.EntityTargetSource;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.flight.FlightTickRunner;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.item.Item;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * The flying cruise missile. A thin Minecraft adapter around the pure-Java
 * {@link FlightController}: on the server it ticks the controller (substepped), copies the
 * resulting position/orientation onto the entity, and fires the warhead at impact.
 *
 * <p>Client-side rendering uses 26.3's {@link LinearInterpolationHandler} and smooths yaw/pitch
 * from the interpolated displacement so fast missiles glide smoothly instead of stepping at 20 Hz.
 */
public class CruiseMissileEntity extends Entity {

    /**
     * Self-expiring region-ticket radius. A ticket sets the center chunk's level to (33 - radius) and each ring
     * out adds 1; a chunk is entity-ticking only at level <= 31, i.e. out to (radius - 2) chunks.
     * So radius 4 gives a 5x5 entity-ticking region (the center stays solidly ticking as the
     * missile crosses chunk boundaries), with loaded/full terrain out to ~64 blocks for sampling.
     * (Radius 2 would entity-tick ONLY the exact center chunk — the missile froze on the first
     * boundary crossing past a player's simulation bubble.)
     */
    private static final int TICKET_RADIUS = 4;
    /** Where on its way land is asked for, in seconds from here. */
    private static final double[] LAND_AHEAD = {1.5, 3, 4.5};

    /** Synced so the client knows which flight-loop sound to attach (cruise roar vs interceptor scream). */
    private static final EntityDataAccessor<Boolean> DATA_INTERCEPTOR =
            SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.BOOLEAN);
    /** Synced so the client draws the big two-stage ABM rather than the SAM. */
    private static final EntityDataAccessor<Boolean> DATA_ANTI_BALLISTIC =
            SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.BOOLEAN);
    /** Synced so the client shows flame, smoke and sound only while the motor is lit. */
    private static final EntityDataAccessor<Boolean> DATA_MOTOR =
            SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.BOOLEAN);
    /** Synced when control/propulsion is shot out and the missile is arcing down to crash. */
    private static final EntityDataAccessor<Boolean> DATA_IN_TUBE =
            SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.BOOLEAN);
    /** Where the nose points while that is not the direction of flight, otherwise zero. */
    private static final EntityDataAccessor<Vector3fc> DATA_NOSE =
            SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> DATA_CRIPPLED =
            SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.BOOLEAN);

    private static final double CRIPPLED_GRAVITY = 20.0;
    private static final int MAX_CRIPPLED_TICKS = 200;

    // Server-side flight authority (null until launched, and on the client). Either the guided
    // FlightController (cruise / interceptor) or a ballistic arc — the entity doesn't care.
    @Nullable
    private Flight controller;
    protected MissileConfig config = MissileConfig.defaults();
    protected Warhead warhead = WarheadRegistry.defaultWarhead();
    private float airframeHealth = maxAirframeHealth();

    private static final float UNFOLD_STEP = 0.14f;
    private static final float EMERGE_TICKS = 9.0f;
    private boolean fromTube;
    private float unfolded = 1.0f;
    private float lastUnfolded = 1.0f;

    private boolean crippled;
    private Vec3 crippledVelocity = Vec3.ZERO;
    private int crippledTicks;

    // Modular airframe configuration (Stealth, ECCM, Chaff, MaRV)
    protected MunitionConfig munitionConfig = MunitionConfig.EMPTY;
    private int chaffCharges;
    private int chaffCooldownTicks;
    private double midpointChaffTriggerDist = -1.0;
    private int scheduledTestChaffBursts;
    private int scheduledTestChaffDelay;
    private boolean jamSpoofed;
    private Vec3 spoofVelocity = Vec3.ZERO;
    private int spoofTicks;

    // Interceptor chaff-confusion state: when decoyed by a chaff cloud, the SAM breaks lock and veers downward
    private final java.util.Set<Integer> rolledChaffClouds = new java.util.HashSet<>();
    private boolean chaffDecoyed;
    private Vec3 chaffChaseVelocity = Vec3.ZERO;
    private int chaffDecoyTicks;

    // Recorded outcome (read by GameTests and for telemetry).
    private FlightStatus terminalStatus = FlightStatus.FLYING;
    @Nullable
    private Vec3 recordedImpact;
    @Nullable
    private Vec3 launchOrigin;

    // Interceptor mode: one mutually exclusive target, either a live entity or a ballistic mission.
    @Nullable
    private InterceptionTarget interceptionTarget;

    // The fire-control console that launched this missile (if any) — gets the outcome reported back.
    @Nullable
    private net.minecraft.core.BlockPos originConsole;

    // IFF: the code this missile squawks (set at launch from the firing tube / battery's radar).
    // A radar whose installation code matches reads it as friendly and won't engage it.
    private String iffCode = "";

    private final CruiseFlightPersistence persistence = new CruiseFlightPersistence();

    public CruiseMissileEntity(EntityType<? extends CruiseMissileEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;      // we drive position ourselves; no vanilla collision response
        this.setNoGravity(true);    // gravity is modelled in the core, not by the engine
    }

    /**
     * Begin a cold-eject cruise flight toward {@code target}. Must be called server-side after
     * the entity is positioned at the launch point.
     */
    public void launch(Vec3 target, MissileConfig config, Warhead warhead) {
        // A point inside the ground can't be flown to — the missile would strike the surface above
        // it and "miss" by the burial depth. Resolve a sub-surface target up to the ground column
        // above it, so it cleanly strikes where you aimed (with the steep terminal dive intact).
        launch(onSurface(target, new LevelTerrainSampler(level())), config, warhead, ground());
    }

    /** The ground it flies over, or null if a test made that up. */
    @Nullable
    private CruiseTerrain land;

    private TerrainSampler ground() {
        if (!(level() instanceof ServerLevel server)) {
            return new LevelTerrainSampler(level());
        }
        CruiseTerrain now = new CruiseTerrain(server, getY());
        land = now;
        return now;
    }

    private static Vec3 onSurface(Vec3 target, LevelTerrainSampler sampler) {
        double surface = sampler.groundHeight(target.x, target.z);
        return target.y < surface ? new Vec3(target.x, surface, target.z) : target;
    }

    /** Launch up an inclined rail. Position the entity on the rail first. */
    public void launchFromRail(Vec3 direction, Vec3 target, MissileConfig config, Warhead warhead) {
        TerrainSampler sampler = ground();
        var targetPoint = Conv.core(onSurface(target, new LevelTerrainSampler(level())));
        persistence.setTarget(targetPoint);
        beginConfiguredFlight(LaunchScenario.railLaunch(
                new RailLaunch(Conv.core(position()), Conv.core(direction)), targetPoint, sampler, config, warhead),
                config, warhead);
    }

    /** Sends it round by these places first. Call right after launching it; a missile that flies an arc cannot. */
    public void follow(List<com.conasg.modernwarfare.core.math.Vec3> corners) {
        if (controller instanceof FlightController flight && !isInterceptor()) {
            flight.follow(corners);
        }
    }

    /** Let go by a plane that flies this fast, in blocks per second. It turns onto its course from there. */
    public void launchFromAir(Vec3 velocity, Vec3 target, MissileConfig config, Warhead warhead) {
        TerrainSampler sampler = ground();
        var targetPoint = Conv.core(onSurface(target, new LevelTerrainSampler(level())));
        persistence.setTarget(targetPoint);
        beginConfiguredFlight(LaunchScenario.dropped(new MissileState(Conv.core(position()), Conv.core(velocity)), targetPoint, sampler,
                config, warhead), config, warhead);
    }

    /** Let go by a plane to chase another aircraft. */
    public void interceptFromAir(Vec3 velocity, Entity threat) {
        Warhead none = new MarkerWarhead();
        MissileConfig config = InterceptorProfiles.ANTI_AIR;
        beginInterceptorFlight(LaunchScenario.airToAir(new MissileState(Conv.core(position()), Conv.core(velocity)), new EntityTargetSource(threat),
                new LevelTerrainSampler(level()), config, none, new InterceptorFuze(AirShot.ARMS_AFTER)), InterceptionTarget.entity(threat), config, none);
    }

    /** Launched from a shoulder-fired MANPADS (Stinger) against an airborne heat source. */
    public void interceptFromShoulder(Vec3 velocity, Entity threat) {
        Warhead none = new MarkerWarhead();
        MissileConfig config = InterceptorProfiles.MANPADS;
        beginInterceptorFlight(LaunchScenario.airToAir(new MissileState(Conv.core(position()), Conv.core(velocity)), new EntityTargetSource(threat),
                new LevelTerrainSampler(level()), config, none, new InterceptorFuze(InterceptorProfiles.MANPADS_ARMS_AFTER)), InterceptionTarget.entity(threat), config, none);
    }

    /** Let go by a plane to fall wherever it falls. */
    public void fall(MissileState from, Warhead warhead) {
        beginConfiguredFlight(new BombFall(from, new LevelTerrainSampler(level()), warhead), MissileConfig.defaults(), warhead);
    }

    /** Still in its tube or on its rail, as seen by either side. */
    public boolean isLeavingLauncher() {
        return entityData.get(DATA_IN_TUBE);
    }

    /** Launch with an explicit terrain sampler — used by GameTests to fly over a synthetic, world-independent ground. */
    public void launch(Vec3 target, MissileConfig config, Warhead warhead,
                       com.conasg.modernwarfare.core.terrain.TerrainSampler terrain) {
        var targetPoint = Conv.core(target);
        persistence.setTarget(targetPoint);
        beginConfiguredFlight(LaunchScenario.coldLaunch(
                Conv.core(position()), targetPoint, terrain, config, warhead), config, warhead);
    }

    public void launch(Vec3 target) {
        launch(target, MissileConfig.defaults(), WarheadRegistry.defaultWarhead());
    }

    /**
     * Launch this missile as a SAM. It is thrown straight up out of the tube, lights its motor as it slows,
     * then homes (via {@code ProNav}) on a live threat, re-solving the lead each tick. Must be called
     * server-side after the entity is positioned at the muzzle.
     */
    public void launchInterceptor(Entity threat, MissileConfig config, Warhead warhead,
                                  com.conasg.modernwarfare.core.terrain.TerrainSampler terrain,
                                  InterceptorFuze fuze) {
        beginInterceptorFlight(LaunchScenario.coldInterceptor(
                Conv.core(position()), new EntityTargetSource(threat), terrain, config, warhead, fuze),
                InterceptionTarget.entity(threat), config, warhead);
    }

    /**
     * Launch as an ABM: home on a ballistic MISSION (which may be a virtual midcourse arc — no
     * entity at all) via a {@link com.conasg.modernwarfare.core.TargetSource} that reads the flight
     * manager. On HIT the airburst fires and the mission is closed as intercepted.
     */
    public void launchMissionInterceptor(int missionId, com.conasg.modernwarfare.core.TargetSource source,
                                         MissileConfig config, Warhead warhead,
                                         com.conasg.modernwarfare.core.terrain.TerrainSampler terrain,
                                         InterceptorFuze fuze) {
        beginInterceptorFlight(LaunchScenario.coldInterceptor(
                Conv.core(position()), source, terrain, config, warhead, fuze),
                InterceptionTarget.mission(missionId), config, warhead);
    }

    private void beginConfiguredFlight(Flight flight, MissileConfig config, Warhead warhead) {
        this.config = config;
        this.warhead = warhead;
        beginFlight(flight);
    }

    private void beginInterceptorFlight(Flight flight, InterceptionTarget target,
                                        MissileConfig config, Warhead warhead) {
        this.interceptionTarget = target;
        showAsInterceptor(target.entity() == null);
        beginConfiguredFlight(flight, config, warhead);
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 2);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            double prevX = getX();
            double prevY = getY();
            double prevZ = getZ();
            if (getInterpolation().hasActiveInterpolation()) {
                getInterpolation().interpolate();
            } else {
                Vec3 v = getDeltaMovement();
                if (v.lengthSqr() > 1.0E-8) {
                    setPos(prevX + v.x, prevY + v.y, prevZ + v.z);
                }
            }
            var velocity = Conv.core(getDeltaMovement());
            var moved = Conv.core(position().subtract(prevX, prevY, prevZ));
            if (SeenFlight.slipsBack(moved, velocity)) {
                setPos(prevX, prevY, prevZ);
            }
            var course = SeenFlight.course(moved, velocity);
            Vector3fc nose = entityData.get(DATA_NOSE);
            if (nose.lengthSquared() > 0.5f) {
                applyVelocityOrientation(nose.x(), nose.y(), nose.z());
            } else if (course.length() > 1.0E-3) {
                applyVelocityOrientation(course.x(), course.y(), course.z());
            }
            tickUnfolding();
            return;
        }
        if (crippled) {
            if (level() instanceof ServerLevel server) {
                tickCrippled(server);
            }
            return;
        }
        if (chaffDecoyed) {
            if (level() instanceof ServerLevel server) {
                tickChaffDecoyed(server);
            }
            return;
        }
        if (jamSpoofed) {
            if (level() instanceof ServerLevel server) {
                tickJamSpoofed(server);
            }
            return;
        }
        if (controller == null) {
            // A reloaded cruise/OWA flight that couldn't resume (an interceptor, or a pre-feature
            // save) shouldn't hang inert in the air — clean it up. Ballistic entities are left to
            // the BallisticFlightManager, whose midcourse mission persists virtually.
            if (persistence.wasLoadedFromDisk() && !(this instanceof BallisticMissileEntity)) {
                discard();
            }
            return;
        }
        if (controller.status().isTerminal()) {
            return; // already finished (awaiting removal next line below in normal flow)
        }
        if (isGuided() && level() instanceof ServerLevel server && DimensionInterference.isScrambled(server)) {
            if (!applyJamDisruption(server, true)) {
                discard();
            }
            return;
        }

        FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);

        Flight activeController = this.controller;
        if (activeController == null) {
            return;
        }
        FlightTickRunner.advance(activeController);
        entityData.set(DATA_MOTOR, activeController.motorBurning());

        var s = activeController.state();
        setPos(s.position().x(), s.position().y(), s.position().z());
        // Per-tick delta (blocks/tick) so the entity tracker reports motion for client smoothing.
        var v = s.velocity();
        setDeltaMovement(v.x() * FlightTickRunner.TICK_SECONDS,
                v.y() * FlightTickRunner.TICK_SECONDS,
                v.z() * FlightTickRunner.TICK_SECONDS);
        showAttitude(activeController);

        if (level() instanceof ServerLevel server) {
            if (!isInterceptor()) {
                prewarmTargetIfImminent(server, activeController, false);
                tickChaffDispenser(server);
            } else if (checkInterceptorChaffSpoof(server)) {
                return;
            } else if (interceptionThreat() instanceof VehicleEntity aircraft) {
                aircraft.warn(Threat.Kind.MISSILE, this, Conv.mc(v));
            }
        }

        if (handOffMidcourse()) {
            return; // the flight continues virtually (ballistic midcourse) — this entity is done
        }
        if (land != null && level() instanceof ServerLevel server && !activeController.status().isTerminal()) {
            if (tickCount % 5 == 0) {
                QuietFlights.wakeSites(server, this);
            }
            if (mayGoQuiet() && QuietFlights.take(server, this)) {
                return;
            }
            prepareLand(server);
        }

        if (activeController.status().isTerminal()) {
            onImpact(activeController);
        }
    }

    /**
     * Asynchronously pre-warms the target blast footprint ~5 seconds ahead of impact for heavy-HE
     * and nuclear warheads (covering both cruise missiles and descending ballistic RVs) so distant
     * detonations arrive to already-loaded terrain with zero main-thread stall.
     */
    private void prewarmTargetIfImminent(ServerLevel server, Flight activeController, boolean immediate) {
        if (!immediate && (server.getGameTime() % 10L) != 0L) {
            return;
        }
        if (FlightChunkTickets.expectedBlastRadiusBlocks(warhead) <= 48.0) {
            return;
        }
        com.conasg.modernwarfare.core.math.Vec3 target;
        if (activeController instanceof FlightController fc) {
            target = fc.target();
        } else if (activeController instanceof com.conasg.modernwarfare.core.ballistic.BallisticMissile bm) {
            target = bm.target();
        } else {
            return;
        }
        var state = activeController.state();
        double dist = state.position().distance(target);
        double speed = Math.max(10.0, state.velocity().length());
        if (dist / speed <= 5.0) {
            FlightChunkTickets.prewarmTargetForWarhead(server, target, warhead);
        }
    }

    /**
     * Subclass hook: a flight that leaves entity airspace (the ballistic midcourse) may hand its
     * state to a virtual flight manager and discard this entity. Returns true if it did.
     */
    protected boolean handOffMidcourse() {
        return false;
    }

    // --- Out of sight ------------------------------------------------------------------------------

    /** Its flight, while it is one that may go on without it being in the world. */
    Optional<FlightController> cruise() {
        return land != null && controller instanceof FlightController flight ? Optional.of(flight) : Optional.empty();
    }

    private boolean mayGoQuiet() {
        return scheduledTestChaffBursts == 0 && midpointChaffTriggerDist < 0 && cruise().filter(FlightController::isCruising).isPresent();
    }

    void setUnseen(boolean unseen) {
        CruiseTerrain ground = land;
        if (ground != null) {
            ground.setUnseen(unseen);
        }
    }

    /** One tick with nobody near. Returns whether its flight is over. */
    boolean flyUnseen(ServerLevel server) {
        Flight flight = controller;
        if (flight == null) {
            return true;
        }
        FlightTickRunner.advance(flight);
        tickCount++;
        setPos(Conv.mc(flight.state().position()));
        if (flight.status().isTerminal()) {
            onImpact(flight);
            return true;
        }
        return false;
    }

    /** Back into the world, if its land is ready. */
    boolean comeBack(ServerLevel server, double sees) {
        CruiseTerrain ground = land;
        if (ground == null || !(controller instanceof FlightController flight) || !server.isPositionEntityTicking(blockPosition())) {
            return false;
        }
        var from = flight.state().position();
        double highest = ground.highest(from, flight.state().velocity().horizontalUnit(), Math.min(sees, from.horizontalDistance(flight.target())));
        if (Double.isNaN(highest)) {
            return false;
        }
        ground.setUnseen(false);
        flight.lift(highest + flight.config().cruiseClearance());
        setPos(Conv.mc(flight.state().position()));
        setDeltaMovement(Conv.mc(flight.state().velocity()).scale(FlightTickRunner.TICK_SECONDS));
        showAttitude(flight);
        yRotO = getYRot();
        xRotO = getXRot();
        unsetRemoved();
        FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);
        return server.addFreshEntity(this);
    }

    /** Asks for the land a little further on, so that it knows the hills there in time. */
    private void prepareLand(ServerLevel server) {
        if (tickCount % 5 == 0) {
            cruise().filter(FlightController::isCruising).ifPresent(flight -> {
                for (double seconds : LAND_AHEAD) {
                    var at = flight.whereabouts(seconds);
                    server.getChunkSource().addTicketWithRadius(FlightChunkTickets.PLANE, ChunkPos.containing(BlockPos.containing(at.x(), 0, at.z())), 2);
                }
            });
        }
    }

    /** Whether it is a rocket on its way to this. */
    public boolean isAfter(Entity other) {
        return interceptionThreat() == other;
    }

    /** Install the flight brain (server-side); records the launch origin and claims its chunk ticket immediately. */
    protected void beginFlight(Flight flight) {
        this.controller = flight;
        this.launchOrigin = position();
        // Seed the entity transform so the first rendered frame already points the way it is going.
        Vec3 velocity = Conv.mc(flight.state().velocity());
        setDeltaMovement(velocity.scale(FlightTickRunner.TICK_SECONDS));
        showAttitude(flight);
        this.yRotO = getYRot();
        this.xRotO = getXRot();
        entityData.set(DATA_MOTOR, flight.motorBurning());
        FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);
        if (!isInterceptor() && level() instanceof ServerLevel server) {
            prewarmTargetIfImminent(server, flight, true);
        }
    }

    /** The server-side flight brain, or null before launch / on the client. */
    @Nullable
    protected Flight flight() {
        return controller;
    }

    /**
     * The id this missile reports to its fire-control console. Cruise shots use the entity id;
     * a ballistic shot uses its (negative) mission id, which survives the midcourse despawn.
     */
    public int reportId() {
        return getId();
    }

    /** The console that launched this missile, or null (redstone/command shots). */
    @Nullable
    protected net.minecraft.core.BlockPos originConsole() {
        return originConsole;
    }

    @Nullable
    Entity interceptionThreat() {
        return interceptionTarget != null ? interceptionTarget.entity() : null;
    }

    @Nullable
    Vec3 launchOrigin() {
        return launchOrigin;
    }

    /** Weapon name used in the impact broadcast. */
    protected String broadcastName() {
        return "Cruise missile";
    }

    /** The packet that adds an entity rounds its angles, so take the exact ones before it is first drawn. */
    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_NOSE.equals(key) && tickCount == 0 && level().isClientSide()) {
            Vector3fc nose = entityData.get(DATA_NOSE);
            if (nose.lengthSquared() > 0.5f) {
                applyVelocityOrientation(nose.x(), nose.y(), nose.z());
                this.yRotO = getYRot();
                this.xRotO = getXRot();
            }
        }
    }

    /** Points the nose where the flight says, and tells clients when that is not simply the way it is going. */
    private void showAttitude(Flight flight) {
        var nose = flight.attitude();
        applyVelocityOrientation(nose.x(), nose.y(), nose.z());
        boolean inTube = !flight.clearOfTube();
        boolean leading = inTube || nose.dot(flight.state().forward()) < 0.99999;
        entityData.set(DATA_IN_TUBE, inTube);
        entityData.set(DATA_NOSE, leading
                ? new Vector3f((float) nose.x(), (float) nose.y(), (float) nose.z()) : new Vector3f());
    }

    // --- Leaving the tube, as seen by the client ---

    private void tickUnfolding() {
        if (tickCount <= 1) {
            fromTube = entityData.get(DATA_IN_TUBE);
            unfolded = fromTube ? 0.0f : 1.0f;
        }
        lastUnfolded = unfolded;
        if (!entityData.get(DATA_IN_TUBE)) {
            unfolded = Math.min(1.0f, unfolded + UNFOLD_STEP);
        }
    }

    /** How far wings and fins have opened: 0 folded in the tube, 1 in flight. */
    public float unfolded(float partialTick) {
        if (tickCount == 0) {
            return entityData.get(DATA_IN_TUBE) ? 0.0f : 1.0f;
        }
        return Mth.lerp(partialTick, lastUnfolded, unfolded);
    }

    /** How much of the missile is still down in the tube: 1 as it appears, 0 a moment later. */
    public float emerging(float partialTick) {
        if (tickCount == 0 ? !entityData.get(DATA_IN_TUBE) : !fromTube) {
            return 0.0f;
        }
        float left = Mth.clamp(1.0f - (tickCount + partialTick) / EMERGE_TICKS, 0.0f, 1.0f);
        return left * left;
    }

    /** The way the nose points, which just after launch is not the way it is moving. */
    public Vec3 nose(float partialTick) {
        double yaw = Math.toRadians(Mth.rotLerp(partialTick, yRotO, getYRot()));
        double pitch = Math.toRadians(Mth.lerp(partialTick, xRotO, getXRot()));
        return new Vec3(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    /** Point the nose along a direction (vanilla projectile convention). */
    private void applyVelocityOrientation(double vx, double vy, double vz) {
        double horiz = Math.sqrt(vx * vx + vz * vz);
        if (horiz < 1e-4 && Math.abs(vy) < 1e-4) {
            return;
        }
        this.yRotO = getYRot();
        this.xRotO = getXRot();
        if (horiz > Math.abs(vy) * 1.0e-3) { // straight up or down has no heading, so keep the last one
            setYRot((float) (Mth.atan2(vx, vz) * (180.0 / Math.PI)));
        }
        setXRot((float) (Mth.atan2(vy, horiz) * (180.0 / Math.PI)));
    }

    private void onImpact(Flight activeController) {
        this.terminalStatus = activeController.status();
        var ip = activeController.impactPoint();
        if (ip != null) {
            this.recordedImpact = new Vec3(ip.x(), ip.y(), ip.z());
        }
        if (level() instanceof ServerLevel server) {
            MissileOutcomeReporter.completeEntity(server, this, activeController, terminalStatus, recordedImpact);
        }
        discard(); // stops refreshing FLIGHT_TICKET -> chunks release themselves ~2s later
    }

    /**
     * Detonate this missile's loaded warhead in place — e.g. when an interceptor's blast cooks it off
     * mid-air — then remove the missile. See {@code ImpactReport.shotDown} for how that tames the warhead.
     */
    public void cookOff(ServerLevel server) {
        ImpactContext ctx = new ImpactContext(
                Conv.core(position()), Conv.core(getDeltaMovement().scale(20.0)), false, config);
        double height = getY() - server.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                getBlockX(), getBlockZ());
        ImpactEffects.apply(server, warhead.detonate(ctx).shotDown(height), this);
        discard();
    }

    /** Airframe structural health before point-defence (HEL / CIWS) brings it down. */
    public float maxAirframeHealth() {
        return 20.0f;
    }

    public float airframeHealth() {
        return airframeHealth;
    }

    public boolean isCrippled() {
        return level().isClientSide() ? entityData.get(DATA_CRIPPLED) : crippled;
    }

    /**
     * Apply continuous/point-defence thermal or kinetic damage. Spawns visible ablation sparks/smoke
     * and, upon lethal damage, rolls between a mid-air cook-off and a crippled ballistic crash.
     */
    public boolean applyPointDefenseDamage(ServerLevel server, float amount, double tumbleChance) {
        if (isRemoved() || isInterceptor() || amount <= 0f) {
            return false;
        }
        Vec3 pos = position();
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                pos.x, pos.y, pos.z, 2, 0.18, 0.18, 0.18, 0.03);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                pos.x, pos.y, pos.z, 3, 0.2, 0.2, 0.2, 0.02);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                pos.x, pos.y, pos.z, 2, 0.25, 0.25, 0.25, 0.08);

        airframeHealth -= amount;
        if (crippled) {
            if (airframeHealth <= -6.0f) {
                cookOff(server);
            }
            return true;
        }
        if (airframeHealth <= 0f) {
            if (server.getRandom().nextDouble() < tumbleChance) {
                cripple(server);
            } else {
                MissileOutcomeReporter.reportConsole(server, originConsole, reportId(), FlightStatus.CRASHED);
                cookOff(server);
            }
        }
        return true;
    }

    /** Kill propulsion/guidance so the crippled airframe arcs ballistically down and crashes ahead. */
    public void cripple(ServerLevel server) {
        if (crippled || isRemoved() || terminalStatus != FlightStatus.FLYING) { // its own blast must not undo a hit
            return;
        }
        this.crippled = true;
        this.entityData.set(DATA_CRIPPLED, true);
        this.entityData.set(DATA_MOTOR, false);
        this.controller = null;
        this.terminalStatus = FlightStatus.CRASHED;
        MissileOutcomeReporter.reportConsole(server, originConsole, reportId(), FlightStatus.CRASHED);

        Vec3 currentVel = getDeltaMovement().scale(20.0);
        double lurchX = (server.getRandom().nextDouble() - 0.5) * 4.5;
        double lurchZ = (server.getRandom().nextDouble() - 0.5) * 4.5;
        double dropY = Math.min(currentVel.y, -2.5) - server.getRandom().nextDouble() * 3.0;
        this.crippledVelocity = new Vec3(currentVel.x + lurchX, dropY, currentVel.z + lurchZ);

        Vec3 pos = position();
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,
                pos.x, pos.y, pos.z, 1, 0.1, 0.1, 0.1, 0.0);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                pos.x, pos.y, pos.z, 10, 0.3, 0.3, 0.3, 0.05);
        server.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.IRON_GOLEM_DAMAGE,
                net.minecraft.sounds.SoundSource.HOSTILE, 1.4f, 0.65f);
    }

    private void tickCrippled(ServerLevel server) {
        FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);
        crippledTicks++;

        double dt = FlightTickRunner.TICK_SECONDS;
        crippledVelocity = crippledVelocity.scale(0.992).add(0.0, -CRIPPLED_GRAVITY * dt, 0.0);
        Vec3 from = position();
        Vec3 step = crippledVelocity.scale(dt);
        Vec3 to = from.add(step);

        // Smoke & fire trail as the crippled missile plunges
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                from.x, from.y, from.z, 2, 0.18, 0.18, 0.18, 0.01);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                from.x, from.y, from.z, 2, 0.14, 0.14, 0.14, 0.02);

        net.minecraft.world.phys.BlockHitResult hit = server.clip(new net.minecraft.world.level.ClipContext(
                from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, this));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                || to.y <= server.getMinY()
                || crippledTicks >= MAX_CRIPPLED_TICKS) {
            Vec3 crash = hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS ? hit.getLocation() : to;
            setPos(crash.x, crash.y, crash.z);
            this.recordedImpact = crash;
            cookOff(server);
            return;
        }

        setPos(to.x, to.y, to.z);
        setDeltaMovement(step);
        applyVelocityOrientation(crippledVelocity.x, crippledVelocity.y, crippledVelocity.z);
    }

    // --- telemetry / test hooks ---

    public FlightStatus flightStatus() {
        return controller != null ? controller.status() : terminalStatus;
    }

    @Nullable
    public Vec3 recordedImpact() {
        return recordedImpact;
    }

    /** The game would hide anything this small after a few dozen blocks. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 520.0 * 520.0;
    }

    public boolean isLaunched() {
        return controller != null;
    }

    /** True if this missile was launched as an interceptor (homes on a threat) rather than a cruise strike.
     * Valid on both sides — the flag is synced so the client can pick the right flight sound. */
    public boolean isInterceptor() {
        return level().isClientSide() ? entityData.get(DATA_INTERCEPTOR) : interceptionTarget != null;
    }

    /** True for the ABM battery's interceptor, false for the SAM battery's. */
    public boolean isAntiBallistic() {
        return entityData.get(DATA_ANTI_BALLISTIC);
    }

    /** Whether the motor is lit; false while coasting out of the tube and after burnout. */
    public boolean isMotorBurning() {
        return entityData.get(DATA_MOTOR);
    }

    void showAsInterceptor(boolean antiBallistic) {
        entityData.set(DATA_INTERCEPTOR, true);
        entityData.set(DATA_ANTI_BALLISTIC, antiBallistic);
    }

    /** The entity id of the threat this interceptor is engaging, or -1 if none. */
    public int interceptTargetId() {
        Entity target = interceptionTarget != null ? interceptionTarget.entity() : null;
        return target != null ? target.getId() : -1;
    }

    /** The ballistic mission this ABM is engaging, or 0 if none. */
    public int interceptMissionId() {
        return interceptionTarget != null ? interceptionTarget.missionId() : 0;
    }

    /** Tag this missile with the fire-control console that launched it, so it reports its outcome back. */
    public void setOriginConsole(net.minecraft.core.BlockPos console) {
        this.originConsole = console;
    }

    /** The round this missile was fired from — persisted so a reloaded flight recovers its warhead. */
    public void setRoundItem(Item round) {
        persistence.setRound(round);
    }

    /** The IFF code this missile squawks ({@code ""} = nothing — reads as unknown to every radar). */
    public String iffCode() {
        return iffCode;
    }

    public void setIffCode(String code) {
        this.iffCode = code == null ? "" : code;
    }

    public Warhead warhead() {
        return warhead;
    }

    public MunitionConfig munitionConfig() {
        return munitionConfig;
    }

    public void setMunitionConfig(MunitionConfig cfg) {
        this.munitionConfig = cfg != null ? cfg : MunitionConfig.EMPTY;
        this.chaffCharges = Math.max(this.chaffCharges, this.munitionConfig.chaff() ? 6 : 0);
    }

    /** Enables built-in Storm Shadow countermeasure chaff dispensers (4 automatic defensive bursts). */
    public void enableBuiltInChaff() {
        this.chaffCharges = Math.max(this.chaffCharges, 4);
    }

    /**
     * Schedules a test chaff cascade halfway through the flight (used by {@code /modern_warfare fire ... chaff})
     * so you can visually inspect the chaff dump right overhead.
     */
    public void scheduleMidpointChaff(Vec3 launch, Vec3 target) {
        double dx = target.x - launch.x;
        double dz = target.z - launch.z;
        this.midpointChaffTriggerDist = Math.max(12.0, Math.hypot(dx, dz) * 0.5);
        this.scheduledTestChaffBursts = 3;
        this.scheduledTestChaffDelay = 0;
    }

    public double stealthSignatureMultiplier() {
        return munitionConfig.stealthSignatureMultiplier(this instanceof OwaDroneEntity);
    }

    public boolean isEccmHardened() {
        return munitionConfig.eccm();
    }

    public boolean hasChaff() {
        return munitionConfig.chaff() || chaffCharges > 0;
    }

    public boolean hasMarv() {
        return munitionConfig.marv();
    }

    public boolean isJamSpoofed() {
        return jamSpoofed;
    }

    /** Whether there is anything in it that could be jammed. */
    protected boolean isGuided() {
        return true;
    }

    /**
     * Triggered by an active EM Jammer when this cruise missile or OWA drone fails its EW check:
     * either spoofs guidance into a wild off-course veer or fries guidance into a tumbling crash.
     */
    public boolean applyJamDisruption(ServerLevel server, boolean hardKill) {
        if (!isGuided() || isRemoved() || terminalStatus != FlightStatus.FLYING || isInterceptor() || crippled || jamSpoofed || this instanceof BallisticMissileEntity) {
            return false;
        }
        Vec3 pos = position();
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH,
                pos.x, pos.y, pos.z, 10, 0.4, 0.4, 0.4, 0.06);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                pos.x, pos.y, pos.z, 12, 0.5, 0.5, 0.5, 0.12);
        if (hardKill) {
            cripple(server);
            return true;
        }
        // Spoofed guidance: motor stays alive while heading veers 30-60 deg off-course into a shallow crash
        this.jamSpoofed = true;
        this.controller = null;
        this.terminalStatus = FlightStatus.CRASHED;
        MissileOutcomeReporter.reportConsole(server, originConsole, reportId(), FlightStatus.CRASHED);
        Vec3 vel = getDeltaMovement().scale(20.0);
        if (vel.lengthSqr() < 4.0) {
            vel = new Vec3(22.0, -2.0, 0.0);
        }
        double yawOffset = (server.getRandom().nextBoolean() ? 1.0 : -1.0)
                * Math.toRadians(32.0 + server.getRandom().nextDouble() * 28.0);
        double cos = Math.cos(yawOffset);
        double sin = Math.sin(yawOffset);
        double nx = vel.x * cos - vel.z * sin;
        double nz = vel.x * sin + vel.z * cos;
        this.spoofVelocity = new Vec3(nx, Math.min(vel.y, -1.8), nz);
        return true;
    }

    private void tickJamSpoofed(ServerLevel server) {
        FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);
        spoofTicks++;
        double dt = FlightTickRunner.TICK_SECONDS;
        // Wandering S-turn off course while losing altitude
        double turn = Math.sin(spoofTicks * 0.25) * 0.06;
        double c = Math.cos(turn), s = Math.sin(turn);
        spoofVelocity = new Vec3(
                spoofVelocity.x * c - spoofVelocity.z * s,
                Math.max(-22.0, spoofVelocity.y - 3.5 * dt),
                spoofVelocity.x * s + spoofVelocity.z * c);
        Vec3 from = position();
        Vec3 to = from.add(spoofVelocity.scale(dt));
        if (spoofTicks % 2 == 0) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH,
                    from.x, from.y, from.z, 2, 0.2, 0.2, 0.2, 0.02);
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                    from.x, from.y, from.z, 2, 0.15, 0.15, 0.15, 0.01);
        }
        var hit = server.clip(new net.minecraft.world.level.ClipContext(
                from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, this));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                || to.y <= server.getMinY() || spoofTicks >= MAX_CRIPPLED_TICKS) {
            Vec3 crashAt = hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS ? hit.getLocation() : to;
            setPos(crashAt.x, crashAt.y, crashAt.z);
            this.recordedImpact = crashAt;
            cookOff(server);
            return;
        }
        setPos(to.x, to.y, to.z);
        setDeltaMovement(spoofVelocity.scale(dt));
        applyVelocityOrientation(spoofVelocity.x, spoofVelocity.y, spoofVelocity.z);
    }

    private void tickChaffDispenser(ServerLevel server) {
        // Optional test-command midpoint chaff cascade (drops 3 rapid puffs right around 50% range)
        Vec3 origin = this.launchOrigin;
        if (midpointChaffTriggerDist > 0.0 && origin != null) {
            double traveled = Math.hypot(getX() - origin.x, getZ() - origin.z);
            if (traveled >= midpointChaffTriggerDist) {
                midpointChaffTriggerDist = -1.0;
                scheduledTestChaffDelay = 0;
            }
        }
        if (midpointChaffTriggerDist < 0.0 && scheduledTestChaffBursts > 0) {
            if (scheduledTestChaffDelay <= 0) {
                ChaffDecoyManager.deployBurst(server, position(), getDeltaMovement().scale(20.0));
                scheduledTestChaffBursts--;
                scheduledTestChaffDelay = 5;
            } else {
                scheduledTestChaffDelay--;
            }
        }

        if (chaffCharges <= 0) {
            return;
        }
        if (chaffCooldownTicks > 0) {
            chaffCooldownTicks--;
            return;
        }
        // Pop chaff when an enemy SAM interceptor closes within 48 blocks
        var box = getBoundingBox().inflate(48.0);
        boolean threatened = !server.getEntitiesOfClass(CruiseMissileEntity.class, box,
                other -> other != this && other.isInterceptor() && !other.chaffDecoyed
                        && other.interceptionThreat() == this).isEmpty();
        if (threatened) {
            chaffCharges--;
            chaffCooldownTicks = 24;
            ChaffDecoyManager.deployBurst(server, position(), getDeltaMovement().scale(20.0));
        }
    }

    /**
     * When an incoming SAM interceptor passes close to an active chaff cloud, it has a chance to
     * lose lock on the cruise missile and veer downward chasing the falling chaff cloud instead.
     */
    private boolean checkInterceptorChaffSpoof(ServerLevel server) {
        if (chaffDecoyed || interceptionTarget == null || interceptionTarget.entity() == null) {
            return false;
        }
        var decoy = ChaffDecoyManager.rollInFlightDecoy(server, position(), DecoyCloud.REACH, rolledChaffClouds);
        if (decoy.isEmpty()) {
            return false;
        }
        Vec3 cloudPos = decoy.get();
        Vec3 currentVel = getDeltaMovement().scale(20.0);
        double speed = Math.max(35.0, currentVel.length());
        Vec3 toCloud = cloudPos.subtract(position()).add(0.0, -4.5, 0.0);
        Vec3 diveDir = toCloud.lengthSqr() > 1.0E-4 ? toCloud.normalize() : new Vec3(0.0, -1.0, 0.0);
        // Blend into a sharp downward veer chasing the falling chaff cloud
        Vec3 blended = currentVel.normalize().scale(0.35).add(diveDir.scale(0.65)).normalize();
        this.chaffChaseVelocity = blended.scale(speed * 0.92);
        this.chaffDecoyed = true;
        this.chaffDecoyTicks = 0;
        this.controller = null;
        this.interceptionTarget = null;
        this.terminalStatus = FlightStatus.CRASHED;

        server.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                getX(), getY(), getZ(), 14, 0.9, 0.7, 0.9, 0.12);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,
                getX(), getY(), getZ(), 8, 0.6, 0.5, 0.6, 0.05);
        Broadcasts.nearby(server, net.minecraft.network.chat.Component.literal("SAM decoyed by hostile chaff cloud!"),
                position(), launchOrigin != null ? launchOrigin : position());
        return true;
    }

    private void tickChaffDecoyed(ServerLevel server) {
        FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);
        chaffDecoyTicks++;
        double dt = FlightTickRunner.TICK_SECONDS;
        chaffChaseVelocity = chaffChaseVelocity.scale(0.985).add(0.0, -18.0 * dt, 0.0);
        Vec3 from = position();
        Vec3 step = chaffChaseVelocity.scale(dt);
        Vec3 to = from.add(step);

        server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                from.x, from.y, from.z, 2, 0.12, 0.12, 0.12, 0.01);

        var hit = server.clip(new net.minecraft.world.level.ClipContext(
                from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, this));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                || to.y <= server.getMinY()
                || chaffDecoyTicks >= 45) {
            Vec3 end = hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS ? hit.getLocation() : to;
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,
                    end.x, end.y, end.z, 1, 0.0, 0.0, 0.0, 0.0);
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,
                    end.x, end.y, end.z, 8, 0.6, 0.4, 0.6, 0.05);
            discard();
            return;
        }
        setPos(to.x, to.y, to.z);
        setDeltaMovement(step);
        applyVelocityOrientation(chaffChaseVelocity.x, chaffChaseVelocity.y, chaffChaseVelocity.z);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved() && !isInterceptor();
    }

    @Override
    public float getPickRadius() {
        return 0.15f;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isInterceptor() || isInvulnerableToBase(source) || amount <= 0f) {
            return false;
        }
        return applyPointDefenseDamage(level, amount, 0.45);
    }

    // --- Entity plumbing ---

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_INTERCEPTOR, false);
        builder.define(DATA_ANTI_BALLISTIC, false);
        builder.define(DATA_CRIPPLED, false);
        builder.define(DATA_MOTOR, false);
        builder.define(DATA_IN_TUBE, false);
        builder.define(DATA_NOSE, new Vector3f());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        CompoundTag flightTag = new CompoundTag();
        persistence.save(flightTag, controller, config, originConsole, iffCode, interceptionTarget != null);
        if (!flightTag.isEmpty()) {
            out.store("FlightData", CompoundTag.CODEC, flightTag);
        }
        if (!munitionConfig.isEmpty()) {
            out.store("MunitionConfig", MunitionConfig.CODEC, munitionConfig);
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        persistence.markLoadedFromDisk();
        if (level().isClientSide()) {
            return;
        }
        in.read("MunitionConfig", MunitionConfig.CODEC).ifPresent(this::setMunitionConfig);
        in.read("FlightData", CompoundTag.CODEC)
                .flatMap(tag -> persistence.restore(tag, ground(), munitionConfig))
                .ifPresent(restored -> {
                    this.config = restored.config();
                    this.iffCode = restored.iffCode();
                    this.originConsole = restored.originConsole();
                    this.warhead = restored.warhead();
                    this.controller = restored.controller();
                    FlightChunkTickets.keepMissileLoaded(this, TICKET_RADIUS);
                });
    }

    private record InterceptionTarget(@Nullable Entity entity, int missionId) {

        private static InterceptionTarget entity(Entity entity) {
            return new InterceptionTarget(entity, 0);
        }

        private static InterceptionTarget mission(int missionId) {
            return new InterceptionTarget(null, missionId);
        }
    }

}
