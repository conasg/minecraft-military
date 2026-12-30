package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/** How a helicopter sounds from where somebody stands. */
public final class RotorVoice {

    /** Blocks per second. */
    private static final double SOUND = 343;
    private static final double BEHIND = 0.5;

    private RotorVoice() {
    }

    /**
     * How loud the blades slap, from 0 to 1. They do when they meet the whirls of the blades before them: hardest at
     * speed, sinking or in a turn, and hardly at all on the ground. It is thrown forward, so it announces the helicopter
     * long before it comes over.
     *
     * @param load how hard the rotor carries, from 0 to 1
     */
    public static double slap(VehicleState state, Vec3 listener, double load) {
        double fast = Math.min(1, state.velocity().horizontalLength() / 25);
        double sinks = Math.clamp(-state.velocity().y() / 8, 0, 1);
        double turns = Math.clamp((0.97 - state.up().y()) * 6, 0, 1);
        double works = Math.min(1, 0.15 + 0.4 * load + 0.35 * fast + 0.3 * sinks + 0.25 * turns);
        Vec3 way = listener.sub(state.position());
        double ahead = way.length() < 1 ? 0 : way.normalize().dot(state.forward());
        return works * (BEHIND + (1 - BEHIND) * Math.clamp((ahead + 0.6) / 1.2, 0, 1));
    }

    /** What its speed does to the pitch: higher on its way in, lower on its way out. */
    public static double doppler(Vec3 velocity, Vec3 from, Vec3 listener) {
        Vec3 way = listener.sub(from);
        double closing = way.length() < 1 ? 0 : velocity.dot(way.normalize());
        return SOUND / (SOUND - Math.clamp(closing, -120, 120));
    }
}
