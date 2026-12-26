package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.ImpactContext;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.Warhead;

import java.util.Optional;

/**
 * A bomb with no motor and nothing that steers it. It keeps the speed of the plane that let it go and falls, so where it
 * lands can be known beforehand: {@link #landing} is what the pilot's sight shows, worked out in the same steps.
 */
public final class BombFall implements Flight {

    /** As hard as planes and helicopters fall, so that it does not land further ahead than anyone can see. */
    public static final double GRAVITY = 18;
    /** It cannot go off sooner than this after it is let go, or it would take the plane with it. */
    public static final double ARMS_AFTER = 1.0;

    private static final double PUSHED = 3;
    private static final double DRAG = 0.0004;
    private static final double STEP = 0.05;
    private static final double LONGEST = 40;
    private static final double LOWEST = -64;

    private final TerrainSampler terrain;
    private final Warhead warhead;
    private MissileState state;
    private double time;
    private double highest;
    private double carry;
    private FlightStatus status = FlightStatus.FLYING;
    private Vec3 impact;
    private ImpactReport report;

    /**
     * Where and when a bomb would land.
     *
     * @param speed what it hits the ground with
     */
    public record Landing(Vec3 at, double seconds, double speed) {

        /** Whether it would have had time to become dangerous. */
        public boolean isArmed() {
            return seconds > ARMS_AFTER;
        }
    }

    public BombFall(MissileState from, TerrainSampler terrain, Warhead warhead) {
        this.state = from;
        this.terrain = terrain;
        this.warhead = warhead;
        this.highest = from.position().y();
    }

    /** How something leaves a plane: as fast as that goes, with a push away from its belly. */
    public static Vec3 letGo(Quat plane, Vec3 velocity) {
        return velocity.add(plane.rotate(new Vec3(0, -PUSHED, 0)));
    }

    private static MissileState fall(MissileState now) {
        Vec3 v = now.velocity();
        Vec3 pulled = v.add(v.scale(-DRAG * v.length() * STEP)).add(0, -GRAVITY * STEP, 0);
        return new MissileState(now.position().add(v.add(pulled).scale(STEP / 2)), pulled);
    }

    /** Where a bomb would land if it were let go now, or nothing if it falls for too long. */
    public static Optional<Landing> landing(MissileState from, TerrainSampler terrain) {
        MissileState now = from;
        for (int i = 0; i * STEP < LONGEST; i++) {
            MissileState next = fall(now);
            double ground = terrain.groundHeight(next.position().x(), next.position().z());
            if (next.position().y() <= ground) {
                double share = share(now.position().y(), next.position().y(), ground);
                return Optional.of(new Landing(now.position().lerp(next.position(), share).withY(ground), (i + share) * STEP, next.speed()));
            }
            now = next;
        }
        return Optional.empty();
    }

    /** What part of a step down it takes to reach a height. */
    private static double share(double from, double to, double height) {
        return from - to < 1e-9 ? 1 : Vec3.clamp((from - height) / (from - to), 0, 1);
    }

    @Override
    public void step(double dt) {
        // In whole steps of its own, so that it falls exactly as the sight said, however often this is called
        carry += dt;
        while (carry >= STEP - 1e-9 && !status.isTerminal()) {
            carry -= STEP;
            advance();
        }
    }

    private void advance() {
        MissileState next = fall(state);
        Vec3 at = next.position();
        time += STEP;
        double ground = terrain.groundHeight(at.x(), at.z());
        double burst = ground + Math.max(0, warhead.fuzeHeight());
        boolean armed = time > ARMS_AFTER;
        if (at.y() <= ground || (armed && at.y() <= burst && next.velocity().y() < 0)) {
            // Let go below the height where it should burst, it bursts where it is
            double stop = armed ? Math.min(Math.max(burst, ground), state.position().y()) : ground;
            impact = state.position().lerp(at, share(state.position().y(), at.y(), stop)).withY(Math.max(ground, stop));
            state = new MissileState(impact, next.velocity());
            status = armed ? FlightStatus.HIT : FlightStatus.CRASHED;
            if (armed) {
                report = warhead.detonate(new ImpactContext(impact, next.velocity(), true, MissileConfig.defaults()));
            }
            return;
        }
        state = next;
        highest = Math.max(highest, at.y());
        if (time > LONGEST || at.y() < LOWEST) {
            status = FlightStatus.EXPIRED;
            impact = at;
        }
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
        return impact;
    }

    @Override
    public ImpactReport impactReport() {
        return report;
    }

    @Override
    public boolean motorBurning() {
        return false;
    }

    @Override
    public double totalTime() {
        return time;
    }

    @Override
    public double maxAltitude() {
        return highest;
    }

    @Override
    public String currentPhaseName() {
        return "Falling";
    }
}
