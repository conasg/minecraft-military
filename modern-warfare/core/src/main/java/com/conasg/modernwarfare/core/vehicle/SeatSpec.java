package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A place to sit.
 *
 * @param hips  where the occupant's hips rest, in the vehicle's space
 * @param eyes  where they see from
 * @param exit  where they stand after getting out, at ground level
 * @param facing which way the seat looks, in degrees to the right of straight ahead
 * @param drives whether this seat has controls. Where two have, only one of them flies at a time
 */
public record SeatSpec(Vec3 hips, Vec3 eyes, Vec3 exit, double facing, boolean drives) {
}
