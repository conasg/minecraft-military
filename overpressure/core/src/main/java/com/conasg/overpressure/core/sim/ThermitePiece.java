package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.Vec3;

import java.util.Optional;

/**
 * One burning piece of magnesium thermite, a tick at a time: it flies, comes to rest on whatever it meets and burns on
 * there. Thermite needs no air, so not even water puts it out. The server and every game that sees it work it out for
 * themselves, from the same seed and the same blocks.
 */
public final class ThermitePiece {

    private static final double TICK = 0.05;
    /** How often a piece at rest looks whether the ground is still there. */
    private static final int LOOKS = 10;
    private static final double BELOW = 0.3;

    /** What it can run into. */
    public interface Surroundings {
        /** The first thing in the way, if there is any. */
        Optional<Hit> hit(Vec3 from, Vec3 to);
    }

    /** @param isGround whether something can lie there, unlike on a wall or under a ceiling */
    public record Hit(Vec3 at, boolean isGround) {
    }

    private final IncendiaryPlanner.ThermiteStreamer plan;
    private Vec3 before;
    private Vec3 at;
    private Vec3 velocity;
    private boolean lying;
    private boolean slides;
    private boolean out;
    private int age;
    private int burnt;

    public ThermitePiece(IncendiaryPlanner.ThermiteStreamer plan) {
        this.plan = plan;
        this.at = plan.origin();
        this.before = at;
        this.velocity = plan.initialVelocity();
    }

    public void tick(Surroundings around) {
        before = at;
        if (out) {
            return;
        }
        age++;
        if (!lying) {
            fly(around);
        } else if (age % LOOKS == 0 && around.hit(at.add(0, 0.05, 0), at.add(0, -BELOW, 0)).isEmpty()) {
            lying = false;
            velocity = Vec3.ZERO;
        }
        if (lying) {
            out = ++burnt > plan.burnTicks();
        } else if (age > plan.lifetimeTicks()) {
            out = true;
        }
    }

    private void fly(Surroundings around) {
        double k = Math.max(0.05, plan.dragPerSecond());
        double left = Math.exp(-k * TICK);
        double far = (1.0 - left) / k;
        double sink = -Math.abs(plan.terminalFallSpeed());
        Vec3 wind = slides ? Vec3.ZERO : plan.windDriftPerSecond();
        Vec3 to = at.add(velocity.x() * far + wind.x() * TICK, sink * TICK + (velocity.y() - sink) * far, velocity.z() * far + wind.z() * TICK);
        velocity = new Vec3(velocity.x() * left, sink + (velocity.y() - sink) * left, velocity.z() * left);
        Optional<Hit> met = around.hit(at, to);
        if (met.isEmpty()) {
            at = to;
        } else if (met.get().isGround()) {
            at = met.get().at();
            lying = true;
        } else { // it stops there and drops down
            Vec3 back = at.subtract(met.get().at());
            double length = back.length();
            at = length < 0.05 ? at : met.get().at().add(back.scale(0.05 / length));
            velocity = new Vec3(0, Math.min(0, velocity.y()), 0);
            slides = true;
        }
    }

    /** It struck somebody, and falls to the ground there. */
    public void strike() {
        velocity = new Vec3(0, Math.min(0, velocity.y()), 0);
        slides = true;
    }

    public Vec3 at() {
        return at;
    }

    public Vec3 at(double partialTick) {
        return before.add(at.subtract(before).scale(partialTick));
    }

    public boolean isLying() {
        return lying;
    }

    public boolean isBurning() {
        return !out;
    }

    public boolean isOut() {
        return out;
    }

    public int age() {
        return age;
    }

    /** From 1 as it lands to 0 as the last of it burns away. */
    public double left() {
        return 1.0 - Math.min(1.0, (double) burnt / Math.max(1, plan.burnTicks()));
    }
}
