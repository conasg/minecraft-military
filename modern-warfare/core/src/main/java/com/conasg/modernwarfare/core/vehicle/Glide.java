package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Moves a vehicle that somebody else drives. There is one report for every tick of its movement, but they come in
 * unevenly: none for a while, then several at once. This stays just behind the newest and runs a little faster or
 * slower to keep that distance. When none come it carries on in the same direction for a moment.
 */
public final class Glide {

    /** How far behind the newest report to stay, in ticks. */
    private static final double BEHIND = 1.25;
    /** Further behind than this, it jumps. */
    private static final double TOO_FAR = 8;
    private static final double AHEAD = 3;
    private static final double CATCHES_UP = 0.12;
    private static final double SLOWEST = 0.75;
    private static final double FASTEST = 1.5;
    private static final double TICK = 0.05;
    private static final double STILL = 0.05;

    /** The reports still needed, oldest first. */
    private final Deque<VehicleState> reports = new ArrayDeque<>();
    /** How far past the oldest of them it is, in ticks. */
    private double at;
    private boolean waiting = true;

    public void add(VehicleState state) {
        reports.add(state);
    }

    public void clear() {
        reports.clear();
        at = 0;
        waiting = true;
    }

    /** Whether it has come to the end of what was reported. */
    public boolean isIdle() {
        return waiting && reports.isEmpty();
    }

    /** @return where the vehicle is a tick later than {@code now} */
    public VehicleState tick(VehicleState now) {
        if (waiting) {
            if (reports.isEmpty()) {
                return now;
            }
            reports.addFirst(now);
            at = 0;
            waiting = false;
        }
        double behind = reports.size() - 1 - at;
        if (behind > TOO_FAR) {
            at += behind - BEHIND;
        } else {
            at += Math.clamp(1 + (behind - 1 - BEHIND) * CATCHES_UP, SLOWEST, FASTEST);
        }
        while (reports.size() > 1 && at >= 1) {
            reports.remove();
            at--;
        }
        VehicleState last = reports.getFirst();
        if (reports.size() > 1) {
            return last.lerp(next(last), at);
        }
        if (at <= 0) {
            return last;
        }
        if (at >= AHEAD || last.velocity().length() < STILL) {
            VehicleState stop = last.velocity().length() < STILL ? last : now;
            clear();
            return stop;
        }
        return onward(last, at * TICK);
    }

    private VehicleState next(VehicleState last) {
        return reports.stream().skip(1).findFirst().orElse(last);
    }

    private static VehicleState onward(VehicleState from, double seconds) {
        return new VehicleState(from.position().add(from.velocity().scale(seconds)), from.rotation().spun(from.spin(), seconds),
                from.velocity(), from.spin(), from.steer(), from.throttle());
    }
}
