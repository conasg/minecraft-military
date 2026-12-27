package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The shape of a boat's bottom, for {@link Boat}. Its origin is the lowest point of the keel.
 *
 * @param stern     where the bottom ends at the back
 * @param bow       and at the front
 * @param chine     half the width of the hard bottom
 * @param chineUp   how much higher its edges are than the keel
 * @param tube      how far the tubes are from the middle
 * @param tubeUp    how high their undersides are
 * @param rises     how far the bottom has come up by the bow
 * @param draught   how deep it sits, floating at rest
 * @param propeller where its propellers are, on average
 * @param turning   how sharply it turns, radians per second
 * @param trim      how far its nose comes up when it planes, radians
 */
public record BoatSpec(double stern, double bow, double chine, double chineUp, double tube, double tubeUp, double rises,
                       double draught, Vec3 propeller, double turning, double trim) {
}
