package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What a sensor system <i>believes</i> about a contact — the maintained picture, distinct from a
 * raw {@link Detection}. A track persists between detections (so an intermittently-swept target
 * stays on the plot) and fades as its information ages.
 *
 * <p>Per the prior-art review (Aegis, design note D6): tracks are position-centric and
 * identity-stable so they can be shared between sensor nodes for multi-radar fusion, and
 * friend/foe is a classification layer applied on top — never baked into the track itself.
 *
 * @param id           stable identity of the contact
 * @param position     last observed position
 * @param velocity     last observed velocity (blocks/s)
 * @param lastSeenTime sensor-clock time of the most recent detection (seconds)
 * @param confidence   freshness in [0,1]; 1 just-seen, decaying toward 0 as it ages unrefreshed
 */
public record Track(long id, Vec3 position, Vec3 velocity, double lastSeenTime, double confidence) {

    /** Estimated current position by dead-reckoning the last velocity forward to {@code now}. */
    public Vec3 predictedPosition(double now) {
        double dt = now - lastSeenTime;
        return dt <= 0 ? position : position.add(velocity.scale(dt));
    }
}
