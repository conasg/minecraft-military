package com.conasg.modernwarfare.core.vehicle;

/**
 * What makes a vehicle a tail-sitter: it stands on its tail, rises on a fan in a ring, and then tips over and flies on
 * its wings. In vehicle space it stands, so its nose is +Y and its belly +Z. Speeds are blocks per second.
 *
 * @param lift    the most the fan pushes, 1 being as much as the machine weighs
 * @param slowest the wings alone hold it up from this speed
 * @param cruise  how fast it flies on its wings
 * @param lean    how far it leans to move about while it hovers, radians
 * @param turn    how hard it turns on its wings, blocks per second squared
 * @param drag    for each block of speed squared, nose first
 * @param spinUp  seconds to start the fan
 */
public record FanSpec(double lift, double slowest, double cruise, double lean, double turn, double drag, double spinUp) {

    /** The tightest circle it flies on its wings, as a radius in blocks. */
    public double tightest() {
        return cruise * cruise / turn;
    }
}
