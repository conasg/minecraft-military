package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.flight.Flight;
import com.conasg.modernwarfare.core.math.Geometry;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.ImpactContext;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.Warhead;

import java.util.Objects;

/**
 * A boost–coast ballistic missile. Vertical eject, the motor lights and the attitude
 * program pitches the nose from vertical over to the solver's loft angle across the burn, then
 * burnout and a pure gravity+drag arc. Unless its config has {@code steering}, accuracy comes entirely from
 * {@link BallisticSolver} (which simulates this same physics, so what it predicts is what flies).
 *
 * <p>Termination mirrors {@code FlightController}: swept proximity to the target, ground collision,
 * world floor, flight-time expiry, and the warhead's proximity fuze (armed post-burnout while
 * descending near the target). State is restorable mid-flight — the constructor taking a
 * {@link MissileState} + elapsed time resumes deterministically, which is what lets the
 * integration layer despawn the entity for the long midcourse and re-materialise it on reentry.
 */
public final class BallisticMissile implements Flight {

    public enum Phase { BOOST, MIDCOURSE }

    private static final double TUBE_SECONDS = 0.35;
    private static final double THINK_SECONDS = 0.15;
    private static final double LOOK_STEP = 0.05;

    private final BallisticConfig cfg;
    private final Warhead warhead;
    private final TerrainSampler terrain;
    private final Vec3 target;
    private final double loftRad;
    private final double azimuthRad;
    // ImpactContext carries a MissileConfig; current warheads don't read it, so a minimal
    // stand-in built from the ballistic tunables keeps the warhead seam unchanged.
    private final MissileConfig warheadConfig;

    private MissileState state;
    private double totalTime;
    private FlightStatus status = FlightStatus.FLYING;
    private Vec3 impactPoint;
    private ImpactReport impactReport;
    private double maxAltitude;
    private boolean marvEnabled;
    private double marvSign = 1.0;
    private double marvStartAlt = -1.0;
    private Vec3 finAccel = Vec3.ZERO;
    private double thinkIn;

    /** Fresh launch: vertical tube eject, or along the rail for {@code railLaunch} artillery. */
    public BallisticMissile(BallisticConfig cfg, Warhead warhead, TerrainSampler terrain, Vec3 target,
                            double loftRad, double azimuthRad, Vec3 launchPos) {
        this(cfg, warhead, terrain, target, loftRad, azimuthRad,
                new MissileState(launchPos, initialVelocity(loftRad, azimuthRad, cfg)), 0.0);
    }

    /** Eject velocity: straight up from a tube, or along the loft attitude from a rail. */
    static Vec3 initialVelocity(double loftRad, double azimuthRad, BallisticConfig cfg) {
        if (!cfg.railLaunch()) {
            return Vec3.UP.scale(cfg.ejectSpeed());
        }
        return railAttitude(loftRad, azimuthRad).scale(cfg.ejectSpeed());
    }

    private static Vec3 railAttitude(double loftRad, double azimuthRad) {
        double cos = Math.cos(loftRad);
        return new Vec3(Math.sin(azimuthRad) * cos, Math.sin(loftRad), Math.cos(azimuthRad) * cos);
    }

    /** Restore mid-flight (the virtual-midcourse / reentry handoff path). */
    public BallisticMissile(BallisticConfig cfg, Warhead warhead, TerrainSampler terrain, Vec3 target,
                            double loftRad, double azimuthRad, MissileState state, double elapsed) {
        this.cfg = Objects.requireNonNull(cfg, "cfg");
        this.warhead = Objects.requireNonNull(warhead, "warhead");
        this.terrain = Objects.requireNonNull(terrain, "terrain");
        this.target = Objects.requireNonNull(target, "target");
        this.loftRad = loftRad;
        this.azimuthRad = azimuthRad;
        this.state = Objects.requireNonNull(state, "state");
        this.totalTime = elapsed;
        this.maxAltitude = state.position().y();
        this.warheadConfig = MissileConfig.builder()
                .gravity(cfg.gravity()).hitRadius(cfg.hitRadius()).maxFlightTime(cfg.maxFlightTime())
                .minWorldY(cfg.minWorldY()).build();
    }

    /**
     * Enables real aerodynamic MaRV (Maneuverable Reentry Vehicle) terminal evasion: during
     * atmospheric reentry descent, the warhead executes dramatic high-G lateral S-turns and a
     * mid-reentry aerodynamic pull-up inflection before snapping cleanly back onto its target.
     */
    public void enableMarv(long seed) {
        this.marvEnabled = true;
        long h = seed * 6364136223846793005L + 1442695040888963407L;
        this.marvSign = ((h >>> 32) & 1L) == 0L ? 1.0 : -1.0;
    }

    public boolean isMarvEnabled() {
        return marvEnabled;
    }

    @Override
    public void step(double dt) {
        if (status.isTerminal()) {
            return;
        }
        boolean thrusting = cfg.motorLit(totalTime);
        Vec3 attitude = thrusting ? boostAttitude(totalTime, loftRad, azimuthRad, cfg) : Vec3.ZERO;
        Vec3 extraAccel = thrusting ? Vec3.ZERO
                : marvEnabled && state.velocity().y() < 0.0 ? computeMarvAeroAccel()
                : cfg.steering() > 0 && totalTime >= cfg.burnoutTime() ? steer(dt)
                : Vec3.ZERO;
        MissileState next = integrate(state, attitude, thrusting, extraAccel, cfg, dt);

        if (checkTermination(next, dt)) {
            return;
        }

        state = next;
        maxAltitude = Math.max(maxAltitude, state.position().y());
        totalTime += dt;

        if (totalTime >= cfg.maxFlightTime()) {
            status = FlightStatus.EXPIRED;
            impactPoint = state.position();
        }
    }

    /**
     * The boost attitude program: vertical until {@code pitchOverStart}, then a linear pitch from
     * vertical to the loft angle, reaching it exactly at burnout. Shared with the solver's
     * simulation — one physics, no divergence.
     */
    static Vec3 boostAttitude(double t, double loftRad, double azimuthRad, BallisticConfig cfg) {
        if (cfg.railLaunch()) {
            return railAttitude(loftRad, azimuthRad); // the rail set the attitude; hold it
        }
        double burning = t - cfg.coastTime();
        if (burning <= cfg.pitchOverStart()) {
            return Vec3.UP;
        }
        double ramp = Math.min(1.0, (burning - cfg.pitchOverStart())
                / Math.max(1e-6, cfg.burnTime() - cfg.pitchOverStart()));
        double tilt = (Math.PI / 2 - loftRad) * ramp;
        Vec3 hdir = new Vec3(Math.sin(azimuthRad), 0, Math.cos(azimuthRad));
        return Vec3.UP.scale(Math.cos(tilt)).add(hdir.scale(Math.sin(tilt)));
    }

    /** One semi-implicit Euler substep of the ballistic physics: thrust + gravity + quadratic drag. */
    static MissileState integrate(MissileState s, Vec3 attitude, boolean thrusting,
                                  BallisticConfig cfg, double dt) {
        return integrate(s, attitude, thrusting, Vec3.ZERO, cfg, dt);
    }

    /** Substep with optional aerodynamic lift/steering acceleration (used by MaRV terminal evasion). */
    static MissileState integrate(MissileState s, Vec3 attitude, boolean thrusting,
                                  Vec3 aeroAccel, BallisticConfig cfg, double dt) {
        Vec3 v = s.velocity();
        Vec3 accel = new Vec3(0, -cfg.gravity(), 0);
        if (thrusting) {
            accel = accel.add(attitude.scale(cfg.boostAccel()));
        }
        if (aeroAccel != null) {
            accel = accel.add(aeroAccel);
        }
        double speed = v.length();
        if (speed > 1e-9) {
            accel = accel.add(v.scale(-cfg.dragCoeff() * speed)); // -c·|v|·v
        }
        Vec3 nv = v.add(accel.scale(dt));
        Vec3 np = s.position().add(nv.scale(dt));
        return new MissileState(np, nv);
    }

    /**
     * Satellite guidance: works out where it would come down by itself, and leans on its fins until that is the target.
     * It thinks a few times a second and holds its fins still in between.
     */
    private Vec3 steer(double dt) {
        thinkIn -= dt;
        if (thinkIn > 0) {
            return finAccel;
        }
        thinkIn = THINK_SECONDS;
        MissileState s = state;
        Vec3 before = s.position();
        double left = 0;
        while (s.position().y() > target.y() || s.velocity().y() > 0) {
            before = s.position();
            s = integrate(s, Vec3.ZERO, false, cfg, LOOK_STEP);
            left += LOOK_STEP;
            if (left > cfg.maxFlightTime()) {
                break;
            }
        }
        if (left < 2 * LOOK_STEP) {
            finAccel = Vec3.ZERO;
            return finAccel;
        }
        // The last step ends below the target: go back to where it crossed that height
        Vec3 down = s.position();
        if (before.y() > target.y() && down.y() < target.y()) {
            down = before.lerp(down, (before.y() - target.y()) / (before.y() - down.y()));
        }
        Vec3 miss = target.sub(down).withY(0);
        // The change of speed that would put it right, made over a second or in what time is left
        Vec3 wanted = miss.scale(1 / (left * Math.min(1, left * 0.6)));
        finAccel = wanted.scale(Math.min(1, cfg.steering() / Math.max(1e-6, wanted.length())));
        return finAccel;
    }

    /**
     * Computes MaRV atmospheric aerodynamic lift &amp; lateral S-turn steering acceleration during
     * terminal reentry descent. Produces a dramatic serpentine S-curve + brief mid-reentry pull-up
     * inflection that is unmistakable from hundreds of blocks away while converging cleanly back
     * onto {@link #target} before ground impact.
     */
    private Vec3 computeMarvAeroAccel() {
        double alt = state.position().y() - target.y();
        double entryAlt = Math.max(90.0, cfg.reentryHandoff() + 10.0);
        if (alt > entryAlt || alt <= 1.0) {
            return Vec3.ZERO;
        }
        if (marvStartAlt < 0.0) {
            marvStartAlt = Math.max(60.0, alt);
        }
        double snapAlt = 22.0;
        double span = Math.max(35.0, marvStartAlt - snapAlt);
        double u = Math.max(0.0, Math.min(1.0, (marvStartAlt - alt) / span));

        Vec3 pos = state.position();
        Vec3 vel = state.velocity();

        // Stable horizontal forward & lateral axes derived from launch azimuth
        double fwdX = Math.sin(azimuthRad);
        double fwdZ = Math.cos(azimuthRad);
        double latX = Math.cos(azimuthRad);
        double latZ = -Math.sin(azimuthRad);

        // Estimate remaining time-to-impact along vertical fall under gravity
        double vyDown = Math.max(8.0, -vel.y());
        double g = Math.max(1.0, cfg.gravity());
        double tGo = (-vyDown + Math.sqrt(vyDown * vyDown + 2.0 * g * alt)) / g;
        tGo = Math.max(0.08, tGo);

        // 1. Real MaRV aerodynamic pull-up & glide phase (u in 0.06..0.76): high angle-of-attack lift
        //    visibly checks the vertical plunge and flattens the dive angle while carving wide S-turns,
        //    then snaps nose-down (u > 0.78) into a steep, blistering terminal dive onto the target!
        double ay = 0.0;
        if (u > 0.06 && u < 0.76) {
            double targetGlideVy = 88.0;
            double liftEnv = Math.sin(Math.PI * (u - 0.06) / 0.70);
            double pullUp = g * 0.72 + Math.max(0.0, (vyDown - targetGlideVy) * 1.55);
            ay = Math.min(86.0, pullUp * liftEnv);
        } else if (u >= 0.78 && u < 0.98) {
            double plungeEnv = Math.sin(Math.PI * (u - 0.78) / 0.20);
            ay = -42.0 * plungeEnv; // abrupt pitch-over into steep terminal plunge!
        }

        // 2. Crisp full-wave serpentine S-turn (sin(πu) * sin(2πu): dramatic sweep left, sweep right,
        //    then smooth zero-offset snap onto the target by snapAlt!).
        double latAmp = Math.min(26.0, Math.max(15.0, marvStartAlt * 0.115));
        double sinPi = Math.sin(Math.PI * u);
        double cosPi = Math.cos(Math.PI * u);
        double sin2Pi = Math.sin(2.0 * Math.PI * u);
        double cos2Pi = Math.cos(2.0 * Math.PI * u);

        double desiredLat = marvSign * latAmp * sinPi * sin2Pi;
        double duDt = vyDown / span;
        double dLatDu = marvSign * latAmp * (Math.PI * cosPi * sin2Pi + 2.0 * Math.PI * sinPi * cos2Pi);
        double d2LatDu2 = marvSign * latAmp * (
                -5.0 * Math.PI * Math.PI * sinPi * sin2Pi
                + 4.0 * Math.PI * Math.PI * cosPi * cos2Pi);
        double desiredLatVel = dLatDu * duDt;
        double desiredLatAccel = d2LatDu2 * duDt * duDt;

        // Current lateral & forward state relative to target
        double rx = pos.x() - target.x();
        double rz = pos.z() - target.z();
        double curLat = rx * latX + rz * latZ;
        double curLatVel = vel.x() * latX + vel.z() * latZ;
        double curFwdRem = -(rx * fwdX + rz * fwdZ);
        double curFwdVel = vel.x() * fwdX + vel.z() * fwdZ;

        // Feedforward + critically-damped PD S-turn tracking (~28G hypersonic MaRV fin authority)
        // smoothly blended into terminal zero-miss homing over u in [0.80..0.96] (zero sudden kink!)
        double sTurnAccel = desiredLatAccel + 64.0 * (desiredLat - curLat) + 16.0 * (desiredLatVel - curLatVel);
        double reqLatVel = -curLat / tGo;
        double homeAccel = 4.6 * (reqLatVel - curLatVel) / Math.max(0.10, tGo);
        double homeBlend = Math.max(0.0, Math.min(1.0, (u - 0.80) / 0.16));
        homeBlend = homeBlend * homeBlend * (3.0 - 2.0 * homeBlend);
        double aLat = sTurnAccel * (1.0 - homeBlend) + homeAccel * homeBlend;
        aLat = Math.max(-560.0, Math.min(560.0, aLat));

        // Longitudinal homing compensates for the mid-reentry pull-up time extension so range stays dead-on!
        double reqFwdVel = curFwdRem / tGo;
        double aFwd = 3.6 * (reqFwdVel - curFwdVel) / Math.max(0.18, tGo);
        aFwd = Math.max(-220.0, Math.min(220.0, aFwd));

        return new Vec3(fwdX * aFwd + latX * aLat, ay, fwdZ * aFwd + latZ * aLat);
    }

    private boolean checkTermination(MissileState to, double dt) {
        Vec3 b = to.position();
        Vec3 vel = to.velocity();

        // 0) Proximity fuze (airburst/cluster payloads): armed post-burnout, descending, near the
        //    target — same footprint judgement as the cruise controller.
        double fuze = warhead.fuzeHeight();
        if (fuze > 0 && totalTime >= cfg.burnoutTime() && vel.y() < 0) {
            double horizontalToTarget = Math.hypot(b.x() - target.x(), b.z() - target.z());
            if (horizontalToTarget <= cfg.hitRadius() * 3 + fuze
                    && b.y() - terrain.groundHeight(b.x(), b.z()) <= fuze) {
                double miss = Geometry.projectedHorizontalMiss(b, vel, target);
                FlightStatus result = miss <= cfg.hitRadius() * 2 ? FlightStatus.HIT : FlightStatus.CRASHED;
                finish(result, b, to, dt, true);
                return true;
            }
        }

        // 1) Ground collision — the ONLY contact trigger. An unguided round must reach the
        //    actual surface under it (ground, a roof, whatever the heightmap says); it never
        //    bursts mid-air at a floating aim point (that's the fuzed payloads' job, above).
        //    Hit/crash is judged by the horizontal miss: target elevation is bookkeeping.
        double ground = terrain.groundHeight(b.x(), b.z());
        if (b.y() <= ground) {
            Vec3 impact = touchdown(b, ground);
            double horizontalMiss = Math.hypot(impact.x() - target.x(), impact.z() - target.z());
            FlightStatus result = horizontalMiss <= cfg.hitRadius()
                    ? FlightStatus.HIT : FlightStatus.CRASHED;
            finish(result, impact, new MissileState(impact, vel), dt, true);
            return true;
        }

        // 2) Below the world.
        if (b.y() < cfg.minWorldY()) {
            finish(FlightStatus.CRASHED, b, to, dt, false);
            return true;
        }

        return false;
    }

    /** Where it met the ground on its way here. A fast one is already a block or two beyond that. */
    private Vec3 touchdown(Vec3 now, double ground) {
        Vec3 before = state.position();
        if (before.y() > ground && now.y() < ground) {
            Vec3 crossing = before.lerp(now, (before.y() - ground) / (before.y() - now.y()));
            if (Math.abs(terrain.groundHeight(crossing.x(), crossing.z()) - ground) < 0.01) {
                return crossing.withY(ground);
            }
        }
        return now.withY(ground);
    }

    private void finish(FlightStatus result, Vec3 impact, MissileState finalState, double dt, boolean detonate) {
        this.status = result;
        this.impactPoint = impact;
        this.state = finalState;
        this.maxAltitude = Math.max(maxAltitude, finalState.position().y());
        this.totalTime += dt;
        if (detonate) {
            this.impactReport = warhead.detonate(
                    new ImpactContext(impact, finalState.velocity(), result == FlightStatus.HIT, warheadConfig));
        }
    }

    // --- accessors ---

    public Phase phase() {
        return totalTime < cfg.burnoutTime() ? Phase.BOOST : Phase.MIDCOURSE;
    }

    /** Descending into the reentry-handoff band above the target — terminal airspace. */
    public boolean inTerminalAirspace() {
        return status == FlightStatus.FLYING && state.velocity().y() < 0
                && state.position().y() <= target.y() + cfg.reentryHandoff();
    }

    public Vec3 target() {
        return target;
    }

    public double loftRad() {
        return loftRad;
    }

    public double azimuthRad() {
        return azimuthRad;
    }

    public BallisticConfig config() {
        return cfg;
    }

    public Warhead warhead() {
        return warhead;
    }

    /** Before it pitches over, it leans a hair towards its course so that it never has to roll to face it. */
    @Override
    public Vec3 attitude() {
        return state.velocity().normalize().add(new Vec3(Math.sin(azimuthRad), 0, Math.cos(azimuthRad)).scale(0.003))
                .normalize();
    }

    @Override
    public boolean clearOfTube() {
        return cfg.railLaunch() || totalTime >= TUBE_SECONDS;
    }

    @Override
    public boolean motorBurning() {
        return cfg.motorLit(totalTime);
    }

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
    public String currentPhaseName() {
        return phase() == Phase.BOOST ? "boost" : "midcourse";
    }
}
