package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.guidance.GuidancePhase;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.math.Geometry;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.motion.MotionModel;
import com.conasg.modernwarfare.core.opening.OpeningPhase;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.ImpactContext;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The missile's brain: a pure-Java perceive-decide-act loop and the launch/flight state
 * machine. Runs the {@link OpeningPhase} until ignition, then walks the ordered list of
 * {@link GuidancePhase}s, feeding each phase's command to the {@link MotionModel} and
 * advancing one substep. After every substep it runs termination checks — a swept proximity
 * test against the target (so fast movers can't tunnel through it), ground collision via the
 * heightmap, world-floor, and flight-time expiry.
 *
 * <p>Each {@link #step(double)} is one integration substep. Callers run several per game tick
 * (substepping), which is what keeps a fast missile from skipping over terrain or the target
 * between 20-Hz ticks.
 *
 * <p>Not thread-safe; one controller drives one missile.
 */
public final class FlightController implements Flight {

    /** Below this speed (blocks/s) at motor light the fins have nothing to work with. */
    private static final double SLOW_IGNITION_SPEED = 10.0;
    private static final double NOZZLE_SECONDS = 1.2;
    private static final double NOZZLE_TURN_RATE = 3.2;
    /** Anything that is not chasing something swings over at leisure. */
    private static final double CRUISE_TURN_RATE = 1.5;
    private static final double MIN_CLIMB_SINE = 0.5;
    /** An interceptor going this fast can hold its height, so it no longer has to climb before turning in. */
    private static final double LEVEL_FLIGHT_SPEED = 35.0;
    /** A coasting interceptor slower than this will never catch anything, so it destroys itself. */
    private static final double SPENT_SPEED = 40.0;
    /** Ground higher than this above the tube is a cliff beside it, not the mouth of a shaft. */
    private static final double DEEPEST_SHAFT = 64.0;
    /** How far above the tube, or the mouth of its shaft, before the tail is clear of it and of an open hatch. */
    private static final double TUBE_CLEARANCE = 4.0;

    private final MotionModel motion;
    private final OpeningPhase opening; // null => start directly in guidance
    private final List<GuidancePhase> phases;
    private final FlightContext ctx;
    private final Warhead warhead;
    private final double launchY;
    private final Vec3 launchPos;
    private final double shaftTop; // until it is above this, it is still leaving its tube or shaft
    private final InterceptorFuze fuze; // null => not an interceptor

    private MissileState state;
    private int phaseIndex;       // -1 => running the opening phase
    private double phaseTime;
    private double totalTime;
    private FlightStatus status = FlightStatus.FLYING;
    private Vec3 impactPoint;     // set when terminal
    private ImpactReport impactReport; // set when the missile strikes a surface
    private double maxAltitude;
    private String currentPhaseName;
    private double burned;        // seconds the motor has been lit
    private boolean inShaft;
    private double leanFrom;      // time into the opening at which it was free to lean over
    private LaunchAttitude attitude; // null => the nose follows the direction of flight
    private RailLaunch rail;      // null => not on a launch rail, or its booster is spent
    private GentleTurn gentleTurn; // null => guidance steers directly
    /** How it turns on a route, or null if it flies straight to its target. */
    private SteadyHand hand;
    private FlightRoute route;     // null => straight to the target
    private boolean slowIgnition; // lit while nearly hanging still, so the nozzle has to do the steering

    /** Convenience constructor using the v1 default warhead (inert — no explosion). */
    public FlightController(MotionModel motion, OpeningPhase opening, List<GuidancePhase> phases,
                            FlightContext ctx, MissileState initial) {
        this(motion, opening, phases, ctx, initial, WarheadRegistry.defaultWarhead());
    }

    public FlightController(MotionModel motion, OpeningPhase opening, List<GuidancePhase> phases,
                            FlightContext ctx, MissileState initial, Warhead warhead) {
        this(motion, opening, phases, ctx, initial, warhead, null);
    }

    public FlightController(MotionModel motion, OpeningPhase opening, List<GuidancePhase> phases,
                            FlightContext ctx, MissileState initial, Warhead warhead, InterceptorFuze fuze) {
        this.fuze = fuze;
        this.launchPos = initial.position();
        this.motion = Objects.requireNonNull(motion, "motion");
        this.opening = opening;
        this.phases = List.copyOf(Objects.requireNonNull(phases, "phases"));
        if (this.phases.isEmpty()) {
            throw new IllegalArgumentException("at least one guidance phase is required");
        }
        this.ctx = warhead.burstsOverhead() ? ctx.above(warhead.fuzeHeight()) : ctx;
        this.warhead = Objects.requireNonNull(warhead, "warhead");
        this.state = Objects.requireNonNull(initial, "initial");
        this.launchY = initial.position().y();
        this.shaftTop = shaftTop(ctx.terrain(), launchPos);
        this.maxAltitude = initial.position().y();
        this.phaseIndex = opening != null ? -1 : 0;
        this.currentPhaseName = opening != null ? opening.name() : this.phases.get(0).name();
        this.inShaft = opening != null;
        this.attitude = opening != null ? new LaunchAttitude(ctx.horizontalBearingTo(launchPos)) : null;
    }

    /** Starts this flight from a launch rail. Call before the first step. */
    public void startOnRail(RailLaunch start) {
        rail = start;
        state = start.at(totalTime);
        currentPhaseName = "RailLaunch";
    }

    /** Starts it off in the air, facing the way it goes: it turns onto its course in a wide curve. Call before the first step. */
    public void startInFlight() {
        gentleTurn = new GentleTurn(state.forward());
    }

    /** Sends it round by these places before it goes for the target. Call before the first step. */
    public void follow(List<Vec3> corners) {
        if (corners.isEmpty()) {
            return;
        }
        List<Vec3> all = new ArrayList<>();
        all.add(launchPos);
        all.addAll(corners);
        all.add(ctx.targetPos());
        route = new FlightRoute(all, ctx.config());
        hand = new SteadyHand(FlightRoute.fastestTurn(ctx.config()));
        if (attitude != null) {
            attitude = new LaunchAttitude(heading().horizontalBearingTo(launchPos));
        }
    }

    /** Puts it back on a route it was already flying, so far along. */
    public void resume(List<Vec3> corners, double along) {
        route = new FlightRoute(corners, ctx.config());
        hand = new SteadyHand(FlightRoute.fastestTurn(ctx.config()));
        route.resumeAt(along);
    }

    /** The route it still follows, or null. */
    public FlightRoute route() {
        return route;
    }

    /** What guidance should head for now: the next stretch of the route, or else the target. */
    private FlightContext heading() {
        return route == null ? ctx : new FlightContext(TargetSource.fixed(route.next(state.position())), ctx.terrain(), ctx.config());
    }

    /** The launch it is still on, or null. */
    public RailLaunch rail() {
        return rail;
    }

    /**
     * Resume a controller mid-flight from a persisted snapshot: overwrite the running state and
     * clocks so the state machine continues exactly where it left off, instead of restarting the
     * opening/acquisition sequence. The controller must have been built with the same phase list
     * (i.e. via the same {@link com.conasg.modernwarfare.core.sim.LaunchScenario} factory) the snapshot
     * came from. Used by the integration layer to restore a missile after a save/reload.
     */
    public void restore(MissileState restored, int phaseIndex, double phaseTime,
                        double totalTime, double maxAltitude) {
        this.state = Objects.requireNonNull(restored, "restored");
        this.phaseIndex = Math.max(-1, Math.min(phaseIndex, phases.size() - 1));
        this.phaseTime = phaseTime;
        this.totalTime = totalTime;
        this.inShaft = false;
        this.attitude = null;
        this.maxAltitude = maxAltitude;
        this.currentPhaseName = this.phaseIndex < 0
                ? (opening != null ? opening.name() : phases.get(0).name())
                : phases.get(this.phaseIndex).name();
    }

    /** Advance one integration substep of duration {@code dt} seconds. No-op once terminal. */
    @Override
    public void step(double dt) {
        if (status.isTerminal()) {
            return;
        }

        if (rail != null) {
            stepAlongRail(rail, dt);
            return;
        }
        if (fuze != null) {
            Vec3 at = state.position();
            if (fuze.update(at.distance(ctx.targetPos()), ctx.target().isValid(),
                    at.y() - ctx.terrain().groundHeight(at.x(), at.z()), dt)) {
                status = FlightStatus.EXPIRED;
                impactPoint = at;
                return;
            }
        }

        GuidanceCommand cmd = decideAndMaybeAdvancePhase();
        if (gentleTurn != null) {
            cmd = new GuidanceCommand(gentleTurn.step(cmd.desiredDirection(), dt), cmd.throttle());
            if (gentleTurn.isDone()) {
                gentleTurn = null;
            }
        }
        if (hand != null) {
            // Not while it still climbs out of its tube, and not in the dive, where only hitting counts
            boolean flying = phaseIndex >= (attitude == null ? 0 : phases.size() - 3) && phaseIndex < phases.size() - 1;
            if (flying && gentleTurn == null) {
                cmd = new GuidanceCommand(hand.step(state.velocity(), cmd.desiredDirection(), dt), cmd.throttle());
            } else {
                hand.watch(state.velocity(), dt);
            }
        }
        if (phaseIndex >= 0) {
            burned += dt;
            if (burned > ctx.config().burnTime()) {
                cmd = GuidanceCommand.coast(cmd.desiredDirection());
                if (fuze != null && state.speed() < SPENT_SPEED) {
                    status = FlightStatus.EXPIRED;
                    impactPoint = state.position();
                    return;
                }
            }
        }
        if (attitude != null) {
            attitude.step(state.velocity(), cmd.desiredDirection(), dt);
        }
        MissileState next = motion.integrate(state, cmd, ctx.config(), dt);

        if (checkTermination(state, next, dt)) {
            return;
        }

        // Survived the substep: commit and tick the clocks.
        state = next;
        maxAltitude = Math.max(maxAltitude, state.position().y());
        totalTime += dt;
        phaseTime += dt;

        if (totalTime >= ctx.config().maxFlightTime()) {
            status = FlightStatus.EXPIRED;
            impactPoint = state.position();
        }
    }

    private void stepAlongRail(RailLaunch start, double dt) {
        MissileState next = start.at(totalTime + dt);
        if (start.isLit(totalTime) && checkTermination(state, next, dt)) {
            return;
        }
        state = next;
        maxAltitude = Math.max(maxAltitude, state.position().y());
        totalTime += dt;
        if (start.isSpent(totalTime)) {
            rail = null;
            gentleTurn = new GentleTurn(start.direction());
            currentPhaseName = phases.get(phaseIndex).name();
        }
    }

    /** Choose this substep's command and transition phases when conditions are met. */
    private GuidanceCommand decideAndMaybeAdvancePhase() {
        FlightContext way = heading();
        if (route != null && route.isDone()) {
            route = null;
        }
        if (inShaft && state.position().y() >= shaftTop) {
            inShaft = false;
            leanFrom = phaseTime;
        }
        if (phaseIndex < 0) {
            GuidanceCommand cmd = inShaft ? GuidanceCommand.coast(Vec3.UP)
                    : opening.update(state, way, phaseTime - leanFrom);
            if (opening.ignitionReady(state, ctx, phaseTime, launchY)) {
                phaseIndex = 0;
                phaseTime = 0;
                currentPhaseName = phases.get(0).name();
                slowIgnition = state.speed() < SLOW_IGNITION_SPEED;
            }
            return cmd;
        }
        if (fuze != null && fuze.abandoned()) {
            return GuidanceCommand.full(state.forward().add(0.0, 2.0, 0.0).normalize());
        }
        if (inShaft) {
            phaseTime = 0; // turning onto its course starts once it is out
            return GuidanceCommand.full(Vec3.UP);
        }
        GuidancePhase phase = phases.get(phaseIndex);
        GuidanceCommand cmd = phase.guide(state, way, phaseTime);
        // On a route it goes on cruising, even if that takes it past the target
        boolean cruising = route != null && phaseIndex >= phases.size() - 3;
        if (!cruising && phase.isComplete(state, phaseIndex == 0 ? way : ctx, phaseTime) && phaseIndex < phases.size() - 1) {
            phaseIndex++;
            phaseTime = 0;
            currentPhaseName = phases.get(phaseIndex).name();
        }
        return slowIgnition && phaseIndex == 0 && phaseTime < NOZZLE_SECONDS ? swingRound(cmd) : cmd;
    }

    /** How high a missile launched here must climb to be clear of its tube and of the ground around it. */
    private static double shaftTop(TerrainSampler terrain, Vec3 tube) {
        double top = tube.y() + TUBE_CLEARANCE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                double ground = terrain.groundHeight(tube.x() + dx, tube.z() + dz);
                if (ground > tube.y() && ground <= tube.y() + DEEPEST_SHAFT) {
                    top = Math.max(top, ground + TUBE_CLEARANCE);
                }
            }
        }
        return top;
    }

    /** Just after a cold launch: swing towards the course on the nozzle, but keep climbing meanwhile. */
    private GuidanceCommand swingRound(GuidanceCommand cmd) {
        // An interceptor may have to come down on something low and close, so its climb fades as it speeds up.
        double climb = fuze == null ? MIN_CLIMB_SINE
                : MIN_CLIMB_SINE * Vec3.clamp(1.0 - state.speed() / LEVEL_FLIGHT_SPEED, 0.0, 1.0);
        Vec3 wanted = cmd.desiredDirection();
        if (climb > 0.0 && wanted.y() < climb) {
            Vec3 flat = wanted.horizontalUnit();
            wanted = flat.scale(Math.sqrt(1.0 - climb * climb)).add(0.0, climb, 0.0);
        }
        return new GuidanceCommand(wanted, cmd.throttle(), fuze == null ? CRUISE_TURN_RATE : NOZZLE_TURN_RATE);
    }

    /** Returns true (and sets a terminal status) if the missile's flight ends this substep. */
    private boolean checkTermination(MissileState from, MissileState to, double dt) {
        MissileConfig config = ctx.config();
        Vec3 a = from.position();
        Vec3 b = to.position();

        // 0) Proximity fuze: a fuzed warhead (airburst, cluster, …) bursts at height above the
        //    ground instead of striking the surface. Armed only in the final guidance phase and
        //    only while descending near the target, so a terrain-hugging cruise leg (which flies
        //    below fuze height by design) can never trigger it en route.
        double burstHeight = warhead.fuzeHeight();
        if (burstHeight > 0 && phaseIndex == phases.size() - 1) {
            Vec3 target = ctx.targetPos();
            double horizontalToTarget = Math.hypot(b.x() - target.x(), b.z() - target.z());
            Vec3 vel = to.velocity();
            if (vel.y() < 0 && horizontalToTarget <= config.commitRange() + burstHeight
                    && b.y() - ctx.terrain().groundHeight(b.x(), b.z()) <= burstHeight) {
                // The payload carries forward ballistically — judge the burst by where the
                // footprint lands, not by where the airframe happened to be when the fuze fired.
                double miss = Geometry.projectedHorizontalMiss(b, vel, target);
                FlightStatus result = miss <= config.hitRadius() * 2 ? FlightStatus.HIT : FlightStatus.CRASHED;
                finish(result, b, to, dt, true);
                return true;
            }
        }

        // 1) Swept proximity to the target — the long body is purely visual, so collision is
        //    a distance test against the travel segment, not a rotated hitbox.
        Geometry.Closest closest = Geometry.closestPointOnSegment(ctx.targetPos(), a, b);
        boolean live = fuze == null || (!fuze.abandoned() && fuze.armed(launchPos, b));
        if (live && closest.distance() <= config.hitRadius()) {
            finish(FlightStatus.HIT, closest.point(), to, dt, true);
            return true;
        }

        // 2) Ground collision (heightmap at the destination column).
        double ground = ctx.terrain().groundHeight(b.x(), b.z());
        if (b.y() <= ground) {
            Vec3 impact = b.withY(ground);
            FlightStatus result = live && impact.distance(ctx.targetPos()) <= config.hitRadius()
                    ? FlightStatus.HIT : FlightStatus.CRASHED;
            finish(result, impact, new MissileState(impact, to.velocity()), dt, true);
            return true;
        }

        // 3) Below the world — lost, no surface to detonate against.
        if (b.y() < config.minWorldY()) {
            finish(FlightStatus.CRASHED, b, to, dt, false);
            return true;
        }

        return false;
    }

    /**
     * Commit a terminal outcome. When {@code detonate} is true (a surface impact) the warhead
     * is fired and its {@link ImpactReport} recorded; the warhead itself decides whether that
     * produces any effect (the default inert one does not).
     */
    private void finish(FlightStatus result, Vec3 impact, MissileState finalState, double dt, boolean detonate) {
        this.status = result;
        this.impactPoint = impact;
        this.state = finalState;
        this.maxAltitude = Math.max(maxAltitude, finalState.position().y());
        this.totalTime += dt;
        this.phaseTime += dt;
        if (detonate) {
            this.impactReport = warhead.detonate(
                    new ImpactContext(impact, finalState.velocity(), result == FlightStatus.HIT, ctx.config()));
        }
    }

    // --- accessors (read-only view for the harness / integration layer) ---

    @Override
    public MissileState state() {
        return state;
    }

    @Override
    public FlightStatus status() {
        return status;
    }

    @Override
    public Vec3 impactPoint() {
        return impactPoint;
    }

    /** The effect requested at impact, or {@code null} if the missile didn't strike a surface. */
    @Override
    public ImpactReport impactReport() {
        return impactReport;
    }

    @Override
    public double totalTime() {
        return totalTime;
    }

    @Override
    public double maxAltitude() {
        return maxAltitude;
    }

    @Override
    public boolean motorBurning() {
        return rail != null ? rail.isLit(totalTime) : phaseIndex >= 0 && burned <= ctx.config().burnTime();
    }

    @Override
    public Vec3 attitude() {
        if (rail != null) {
            return rail.direction();
        }
        Vec3 nose = attitude != null ? attitude.nose() : null;
        return nose != null ? nose : state.forward();
    }

    @Override
    public boolean clearOfTube() {
        return !inShaft && (rail == null || rail.isOffRail(totalTime));
    }

    /** Current state-machine position: -1 = the opening phase, else an index into the guidance phases. */
    public int phaseIndex() {
        return phaseIndex;
    }

    /** Seconds elapsed within the current phase (for snapshot/restore). */
    public double phaseTime() {
        return phaseTime;
    }

    @Override
    public String currentPhaseName() {
        return currentPhaseName;
    }

    /** Whether it is on its way and nothing is happening: not starting, not turning onto its course and not attacking. */
    public boolean isCruising() {
        return fuze == null && rail == null && gentleTurn == null && !inShaft && phases.size() >= 3 && phaseIndex == phases.size() - 3
                && !status.isTerminal();
    }

    /** Where it is after so many seconds at this speed, as far as its target. */
    public Vec3 whereabouts(double seconds) {
        double far = state.speed() * seconds;
        if (route != null) {
            return route.further(far);
        }
        Vec3 from = state.position();
        double left = from.horizontalDistance(ctx.targetPos());
        return from.add(ctx.horizontalBearingTo(from).scale(Math.min(far, left)));
    }

    /** Puts it at least this high, flying level or climbing. Only for when nobody can see it. */
    public void lift(double height) {
        if (state.position().y() < height) {
            Vec3 v = state.velocity();
            state = new MissileState(state.position().withY(height), v.withY(Math.max(0, v.y())));
        }
    }

    public Vec3 target() {
        return ctx.targetPos();
    }

    public MissileConfig config() {
        return ctx.config();
    }
}
