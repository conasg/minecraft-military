package com.conasg.modernwarfare.core.mortar;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ShellArc;
import com.conasg.modernwarfare.core.vehicle.ShellKind;

import java.util.OptionalDouble;

/**
 * How a round flies for each distance set on the sight. The tube always points steeply: the higher it is tipped, the
 * nearer the round comes down. The sight takes the land to be level, so a round for a hill falls short of its number and
 * one for a valley goes past it.
 *
 * <p>Its sizes must match {@code build_mortar.py}.
 */
public final class MortarArc {

    public static final int NEAREST = 40;
    public static final int FURTHEST = 600;
    /** How high above the ground the foot of the tube turns, and how far it is from there to the mouth. */
    public static final double PIVOT = 0.10;
    public static final double TUBE = 1.20;

    private static final double STEEPEST = Math.toRadians(80);
    private static final double FLATTEST = Math.toRadians(50);
    /** Blocks to either side of where the sight points, within which most rounds fall: some always, more with distance. */
    private static final double LONG = 1.0;
    private static final double LONG_SHARE = 0.012;
    private static final double WIDE = 0.6;
    private static final double WIDE_SHARE = 0.004;

    private MortarArc() {
    }

    /** How steeply the tube points for this distance, in radians. */
    public static double loft(double distance) {
        double share = Math.clamp((distance - NEAREST) / (FURTHEST - NEAREST), 0, 1);
        return STEEPEST + (FLATTEST - STEEPEST) * share;
    }

    /** The mouth of the tube, from the middle of the plate on the ground. */
    public static Vec3 muzzle(double heading, double distance) {
        double loft = loft(distance);
        double out = TUBE * Math.cos(loft);
        return new Vec3(Math.sin(heading) * out, PIVOT + TUBE * Math.sin(loft), Math.cos(heading) * out);
    }

    /** The flight that comes down at this distance on level ground. */
    public static ShellArc at(double distance) {
        double loft = loft(distance);
        return ShellArc.at(distance - TUBE * Math.cos(loft), -PIVOT - TUBE * Math.sin(loft), loft).orElseThrow();
    }

    /** The flight of a round that bursts this high above the ground, right over the place. */
    public static ShellArc over(double distance, double height) {
        return at(height > 0 ? dialFor(distance, height).orElse(distance) : distance);
    }

    /** How far away a round set for this distance really comes down, if the land there lies this much higher. NaN if it never gets so high. */
    public static double landsAt(double distance, double up) {
        ShellArc arc = at(distance);
        double climb = arc.speed() * Math.sin(arc.loft());
        double height = up - PIVOT - TUBE * Math.sin(arc.loft());
        double root = climb * climb - 2 * ShellKind.GRAVITY * height;
        if (root < 0) {
            return Double.NaN;
        }
        double seconds = (climb + Math.sqrt(root)) / ShellKind.GRAVITY;
        return TUBE * Math.cos(arc.loft()) + arc.speed() * Math.cos(arc.loft()) * seconds;
    }

    /** What to set on the sight to hit a place that lies higher or lower. Nothing if it is out of reach. */
    public static OptionalDouble dialFor(double across, double up) {
        double lo = NEAREST;
        double hi = FURTHEST;
        if (!(landsAt(hi, up) >= across) || landsAt(lo, up) > across) {
            return OptionalDouble.empty();
        }
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (landsAt(mid, up) >= across) { // false for NaN: too weak to get up there
                hi = mid;
            } else {
                lo = mid;
            }
        }
        return OptionalDouble.of((lo + hi) / 2);
    }

    /** How much too far or too near a round may go. Two in three stay within this. */
    public static double scatterAlong(double distance) {
        return LONG + LONG_SHARE * distance;
    }

    public static double scatterAcross(double distance) {
        return WIDE + WIDE_SHARE * distance;
    }
}
