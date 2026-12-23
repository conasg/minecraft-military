package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * One wheel, or one road wheel of a track.
 *
 * @param hub      centre of the wheel when it hangs free, in the vehicle's space
 * @param radius   tyre radius
 * @param steering how much of the steering angle it takes: 1 at the front, 0 for a fixed wheel, negative to
 *                 steer the other way
 * @param drive    its share of the engine's push
 */
public record WheelSpec(Vec3 hub, double radius, double steering, double drive) {
}
