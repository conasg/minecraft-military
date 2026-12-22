package com.conasg.modernwarfare.core;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What guidance asks the airframe to do this step: point the nose {@code desiredDirection}
 * and run the motor at {@code throttle} (0 = coast, 1 = full).
 *
 * <p>Deliberately minimal. Guidance expresses intent as a direction + throttle; the
 * {@code MotionModel} decides how much of that is physically achievable (turn-rate limit,
 * thrust vs drag, gravity). Guidance never sets velocity directly — that separation is
 * what lets a bad launch fail on its own instead of being special-cased.
 *
 * @param nozzleTurnRate how fast (rad/s at full throttle) a swivelling nozzle can swing the missile round,
 *                       however slowly it is flying; 0 = fins only
 */
public record GuidanceCommand(Vec3 desiredDirection, double throttle, double nozzleTurnRate) {

    public GuidanceCommand {
        throttle = Vec3.clamp(throttle, 0.0, 1.0);
    }

    public GuidanceCommand(Vec3 desiredDirection, double throttle) {
        this(desiredDirection, throttle, 0.0);
    }

    public GuidanceCommand withNozzle(double turnRate) {
        return new GuidanceCommand(desiredDirection, throttle, turnRate);
    }

    public static GuidanceCommand coast(Vec3 desiredDirection) {
        return new GuidanceCommand(desiredDirection, 0.0);
    }

    public static GuidanceCommand full(Vec3 desiredDirection) {
        return new GuidanceCommand(desiredDirection, 1.0);
    }
}
