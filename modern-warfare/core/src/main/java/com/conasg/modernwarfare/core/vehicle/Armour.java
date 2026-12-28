package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * How thick a vehicle's steel is on each side, in millimetres. A turret has the same, counted from where it points.
 *
 * @param top the roof, and the belly
 */
public record Armour(double front, double side, double rear, double top) {

    /** A shot that comes in flatter than this skates along instead of digging in any deeper. */
    private static final double FLATTEST = 0.2;

    /** Steel in front from which on something is a tank. */
    private static final double TANK = 200;

    /** Whether it is built to be hit: its crew, its engine and its rounds are walled off from each other. */
    public boolean isTank() {
        return front >= TANK;
    }

    /** @param out which way the surface faces, along one axis */
    public double thickness(Vec3 out) {
        if (Math.abs(out.y()) > 0.5) {
            return top;
        }
        return Math.abs(out.x()) > 0.5 ? side : out.z() > 0 ? front : rear;
    }

    /**
     * How well a shot gets through. Coming in at a slant it has more steel to cross.
     *
     * @param out     which way the surface faces
     * @param toward  which way the shot goes, one block long
     * @param extra   millimetres of anything else in the way
     * @param pierces how much steel the shot can go through, in millimetres
     * @return from 0, stopped, to nearly 1
     */
    public double through(Vec3 out, Vec3 toward, double extra, double pierces) {
        double square = Math.max(FLATTEST, -out.dot(toward));
        return Math.max(0, 1 - (thickness(out) + extra) / square / pierces);
    }
}
