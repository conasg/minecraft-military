package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A missile steered along a gunner's line of sight by a wire it trails behind it. It never looks at the target: the
 * sight sees how far it is off the line, and the wire tells it which way to go. Once the wire is gone it only falls.
 *
 * <p>Real ones reach 280 m/s. This is slowed by as much as the shells are, so that there is something to steer.
 */
public final class TowFlight {

    /** Blocks per second as it leaves the tube, and at its fastest. */
    public static final double EJECTED = 25;
    public static final double FASTEST = 110;
    /** How much wire there is. */
    public static final double WIRE = 400;
    /** It cannot go off before it has come this far. */
    public static final double ARMS_AFTER = 20;

    private static final double TICK = 0.05;
    /** The motor lights once it is clear of whoever fired it. */
    private static final double LIGHTS_AT = 0.15;
    private static final double BURNS = 1.1;
    /** The share of its speed that the air takes each second. */
    private static final double DRAG = 0.08;
    /** How eagerly it goes back to the line: blocks per second for each block it is off. */
    private static final double EAGER = 4;
    /** The steepest it cuts in toward the line, as a share of its speed. */
    private static final double STEEPEST = 0.45;
    /** How hard it can turn, in blocks per second each second. */
    private static final double TURNS = 110;
    /** How much of the line's own movement it takes in each tick. Hands shake. */
    private static final double SMOOTH = 0.35;
    /** The sight loses it further from the cross than this, as a cosine. Close by it may be anywhere. */
    private static final double IN_VIEW = Math.cos(Math.toRadians(25));
    private static final double CLOSE_BY = 14;

    private Vec3 position;
    private Vec3 velocity;
    private Vec3 lineBefore;
    private Vec3 drift = Vec3.ZERO;
    private double age;
    private double flown;
    private boolean steered = true;

    /** @param way one block long */
    public TowFlight(Vec3 mouth, Vec3 way) {
        position = mouth;
        velocity = way.scale(EJECTED);
    }

    public Vec3 position() {
        return position;
    }

    /** Blocks per second. */
    public Vec3 velocity() {
        return velocity;
    }

    /** Whether the wire is whole. */
    public boolean isSteered() {
        return steered;
    }

    public void cutWire() {
        steered = false;
    }

    public boolean isBurning() {
        return age > LIGHTS_AT && age < LIGHTS_AT + BURNS;
    }

    public boolean isArmed() {
        return flown >= ARMS_AFTER;
    }

    /**
     * One tick.
     *
     * @param eye  where the sight looks out
     * @param look which way it looks, one block long
     */
    public void step(Vec3 eye, Vec3 look) {
        age += TICK;
        double speed = velocity.length();
        Vec3 way = velocity.scale(1 / speed);
        if (isBurning()) {
            speed = Math.min(FASTEST, speed + (FASTEST - EJECTED) / BURNS * TICK * 1.05);
        } else if (age > LIGHTS_AT) {
            speed *= 1 - DRAG * TICK;
        }
        if (steered) {
            Vec3 from = position.sub(eye);
            double away = from.length();
            if (away > WIRE || (away > CLOSE_BY && from.dot(look) < away * IN_VIEW)) {
                steered = false;
            } else {
                way = steer(way, speed, eye, look, Math.max(0, from.dot(look)));
            }
        }
        velocity = way.scale(speed);
        if (!steered) {
            velocity = velocity.add(0, -ShellKind.GRAVITY * TICK, 0);
        }
        position = position.add(velocity.scale(TICK));
        flown += velocity.length() * TICK;
    }

    private Vec3 steer(Vec3 way, double speed, Vec3 eye, Vec3 look, double along) {
        // Where the line is, this far out. As it sweeps along, the missile has to sweep with it
        Vec3 line = eye.add(look.scale(along));
        Vec3 before = lineBefore == null ? line : lineBefore;
        Vec3 moved = line.sub(before);
        moved = moved.sub(look.scale(moved.dot(look))).scale(1 / TICK);
        drift = drift.lerp(moved, SMOOTH);
        lineBefore = line.add(look.scale(speed * TICK));

        Vec3 across = line.sub(position).scale(EAGER).add(drift);
        double most = STEEPEST * speed;
        double wanted = across.length();
        if (wanted > most) {
            across = across.scale(most / wanted);
            wanted = most;
        }
        Vec3 want = look.scale(Math.sqrt(speed * speed - wanted * wanted)).add(across).normalize();
        double off = Math.acos(Vec3.clamp(way.dot(want), -1, 1));
        double turn = TURNS / speed * TICK;
        return off <= turn ? want : way.lerp(want, turn / off).normalize();
    }
}
