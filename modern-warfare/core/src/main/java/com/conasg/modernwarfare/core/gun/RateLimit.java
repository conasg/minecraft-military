package com.conasg.modernwarfare.core.gun;

/**
 * Whether a player's game may fire as often as it says it does. News of several shots can arrive at once after a hitch on
 * the line, so some may come early, but never more than the gun could have fired in all.
 */
public final class RateLimit {

    /** How far ahead of the gun the news may be, in ticks. */
    private static final double SLACK = 10;

    private double next = Double.NEGATIVE_INFINITY;

    public boolean allows(long now, GunKind gun) {
        if (next > now + SLACK) {
            return false;
        }
        next = Math.max(next, (double) now) + gun.between();
        return true;
    }
}
