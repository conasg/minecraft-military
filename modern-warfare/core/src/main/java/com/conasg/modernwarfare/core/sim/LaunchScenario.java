package com.conasg.modernwarfare.core.sim;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.flight.FlightController;
import com.conasg.modernwarfare.core.flight.RailLaunch;
import com.conasg.modernwarfare.core.guidance.Acquisition;
import com.conasg.modernwarfare.core.guidance.GuidancePhase;
import com.conasg.modernwarfare.core.guidance.ProNav;
import com.conasg.modernwarfare.core.guidance.TerrainFollowingCruise;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.guidance.TerminalDive;
import com.conasg.modernwarfare.core.guidance.TerminalPopUp;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.motion.ScriptedMotionModel;
import com.conasg.modernwarfare.core.opening.ColdEject;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;

import java.util.List;

/** Convenience builders for the standard cruise-missile flight plan used in tests. */
public final class LaunchScenario {

    private LaunchScenario() {
    }

    /** The full v1 flight plan: Acquisition → TerrainFollowingCruise → TerminalPopUp → TerminalDive. */
    public static List<GuidancePhase> cruisePlan() {
        return List.of(new Acquisition(), new TerrainFollowingCruise(), new TerminalPopUp(), new TerminalDive());
    }

    /**
     * A complete cold-eject cruise launch: the missile starts at {@code launchPos} with the
     * eject impulse (upward muzzle velocity), coasts clear, ignites, and flies the cruise plan
     * to {@code target} over {@code terrain}.
     */
    public static FlightController coldLaunch(Vec3 launchPos, Vec3 target, TerrainSampler terrain,
                                              MissileConfig config) {
        return coldLaunch(launchPos, target, terrain, config, WarheadRegistry.defaultWarhead());
    }

    /** As {@link #coldLaunch(Vec3, Vec3, TerrainSampler, MissileConfig)}, with a chosen warhead. */
    public static FlightController coldLaunch(Vec3 launchPos, Vec3 target, TerrainSampler terrain,
                                              MissileConfig config, Warhead warhead) {
        MissileState initial = new MissileState(launchPos, new Vec3(0, config.ejectSpeed(), 0));
        FlightContext ctx = new FlightContext(TargetSource.fixed(target), terrain, config);
        return new FlightController(new ScriptedMotionModel(), new ColdEject(), cruisePlan(), ctx, initial, warhead);
    }

    /** A drone pushed off an inclined rail by a booster, which then flies the cruise plan to {@code target}. */
    public static FlightController railLaunch(RailLaunch rail, Vec3 target, TerrainSampler terrain,
                                              MissileConfig config, Warhead warhead) {
        FlightContext ctx = new FlightContext(TargetSource.fixed(target), terrain, config);
        FlightController flight = new FlightController(new ScriptedMotionModel(), null, cruisePlan(), ctx,
                rail.at(0.0), warhead);
        flight.startOnRail(rail);
        return flight;
    }

    /**
     * An already-airborne missile handed a specific position and velocity, with no opening
     * phase — it starts in Acquisition. Used to probe the recover-vs-crash envelope across a
     * grid of launch attitudes.
     */
    public static FlightController airborne(Vec3 pos, Vec3 velocity, Vec3 target, TerrainSampler terrain,
                                            MissileConfig config) {
        MissileState initial = new MissileState(pos, velocity);
        FlightContext ctx = new FlightContext(TargetSource.fixed(target), terrain, config);
        return new FlightController(new ScriptedMotionModel(), null, cruisePlan(), ctx, initial);
    }

    /**
     * An interceptor thrown straight up out of its tube. It slows, lights its motor, swings round towards
     * the threat and homes via {@link ProNav}.
     */
    public static FlightController coldInterceptor(Vec3 tube, TargetSource target, TerrainSampler terrain,
                                                   MissileConfig config, Warhead warhead, InterceptorFuze fuze) {
        MissileState initial = new MissileState(tube, new Vec3(0, config.ejectSpeed(), 0));
        FlightContext ctx = new FlightContext(target, terrain, config);
        return new FlightController(new ScriptedMotionModel(), new ColdEject(), List.of(new ProNav()), ctx,
                initial, warhead, fuze);
    }

    /** A cruise missile let go by a plane: the same flight plan, from wherever it is and however fast it goes. */
    public static FlightController dropped(MissileState from, Vec3 target, TerrainSampler terrain, MissileConfig config,
                                           Warhead warhead) {
        FlightContext ctx = new FlightContext(TargetSource.fixed(target), terrain, config);
        FlightController flight = new FlightController(new ScriptedMotionModel(), null, cruisePlan(), ctx, from, warhead);
        flight.startInFlight();
        return flight;
    }

    /** An interceptor let go by a plane, which cannot burst until it is well clear. */
    public static FlightController airToAir(MissileState from, TargetSource target, TerrainSampler terrain,
                                            MissileConfig config, Warhead warhead, InterceptorFuze fuze) {
        FlightContext ctx = new FlightContext(target, terrain, config);
        return new FlightController(new ScriptedMotionModel(), null, List.of(new ProNav()), ctx, from, warhead, fuze);
    }

    /**
     * An interceptor launched airborne with the given velocity, homing on a (moving) target via
     * {@link ProNav}. No opening phase — a battery launches it already moving toward the threat.
     */
    public static FlightController interceptor(Vec3 pos, Vec3 velocity, TargetSource target,
                                               TerrainSampler terrain, MissileConfig config, Warhead warhead) {
        MissileState initial = new MissileState(pos, velocity);
        FlightContext ctx = new FlightContext(target, terrain, config);
        return new FlightController(new ScriptedMotionModel(), null, List.of(new ProNav()), ctx, initial, warhead);
    }
}
