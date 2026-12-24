package com.conasg.modernwarfare.core.vehicle;

import java.util.List;

/**
 * A pair of tracks. The road wheels that carry the vehicle are its {@link WheelSpec}s, left and right in turn, front
 * first. A tracked vehicle steers by driving one side faster than the other.
 *
 * @param apart    from the vehicle's middle to the middle of a track
 * @param spin     how fast it can turn where it stands, radians per second
 * @param steady   speed at which half of that is left
 * @param softness how much of what soft ground does to a tyre a track feels, from 0 to 1
 * @param rollers  what holds the track up between the road wheels, from the front one backwards over the top
 * @param links    in one track
 * @param shoe     thickness of a link, which the radius of a road wheel includes
 */
public record TrackSpec(double apart, double spin, double steady, double softness, List<Roller> rollers, int links,
                        double shoe) {

    /** A wheel seen from the side. Its radius is without the track. */
    public record Roller(double z, double y, double radius) {
    }

    public TrackSpec {
        rollers = List.copyOf(rollers);
    }

    /** Which side a road wheel is on: 1 left, -1 right. */
    public static int side(int wheel) {
        return wheel % 2 == 0 ? 1 : -1;
    }
}
