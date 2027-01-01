package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.TungstenWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;

import java.util.List;

/**
 * What a launch pod for the HIMARS holds. All kinds are the same size on the outside, and all find their own way to
 * the target by satellite. Saves and packets use the order. Must match {@code pod(...)} in {@code blender/build_himars.py}.
 */
public enum PodKind {

    /** Six 227 mm guided rockets (GMLRS), each with a 90 kg warhead. */
    ROCKETS("rocket_pod", List.of(tube(0.34, 0.2), tube(-0.34, -0.2), tube(0, 0.2), tube(0, -0.2), tube(-0.34, 0.2),
            tube(0.34, -0.2)), 90, 0.22, 5.0, 7.5, 1.5, 150, flight(112, 2.5)),
    /** One ATACMS missile with a 214 kg warhead. */
    MISSILE("missile_pod", List.of(tube(0, 0)), 90, 0.45, 8.0, 11.0, 2.5, 300, flight(82, 4.6)),
    /** The same six rockets, which burst above the target and throw out tungsten balls. */
    TUNGSTEN("tungsten_pod", ROCKETS.tubes, 90, 0.22, 5.0, 7.5, 1.5, 150, ROCKETS.flight);

    /** From the middle of a pod to its end. */
    public static final double HALF_LENGTH = 2.03;
    public static final double HALF_WIDTH = 0.53;
    public static final double HALF_HEIGHT = 0.42;
    /** How steeply it leaves, in degrees. A steep climb and dive clears hills and walls. */
    static final double LOFT = 50;

    private final String id;
    private final List<Vec3> tubes;
    private final int apart;
    private final double kick;
    private final double power;
    private final double radius;
    private final double scatter;
    private final double nearest;
    private final BallisticConfig flight;

    PodKind(String id, List<Vec3> tubes, int apart, double kick, double power, double radius, double scatter,
            double nearest, BallisticConfig flight) {
        this.id = id;
        this.tubes = tubes;
        this.apart = apart;
        this.kick = kick;
        this.power = power;
        this.radius = radius;
        this.scatter = scatter;
        this.nearest = nearest;
        this.flight = flight;
    }

    private static Vec3 tube(double x, double y) {
        return new Vec3(x, y, 2.03);
    }

    private static BallisticConfig flight(double push, double burn) {
        return BallisticConfig.builder().boostAccel(push).burnTime(burn).ejectSpeed(25).railLaunch(true).steering(30)
                .minLoftDeg(LOFT).maxLoftDeg(LOFT).hitRadius(4).maxFlightTime(90).reentryHandoff(120).build();
    }

    public Warhead warhead() {
        return this == TUNGSTEN ? TungstenWarhead.ROCKET : new HighExplosiveWarhead(power, radius, true);
    }

    /** How much its rockets count for when they go up in the launcher, each. */
    public int cooksOff() {
        return this == MISSILE ? 6 : 2;
    }

    /** What its model and its item are called. */
    public String id() {
        return id;
    }

    /** The mouth of each tube from the middle of the pod, in the order they fire. */
    public List<Vec3> tubes() {
        return tubes;
    }

    /** Ticks between one and the next. The real one takes about half a minute for all six. */
    public int apart() {
        return apart;
    }

    /** How hard it shoves the vehicle, as a change of speed. */
    public double kick() {
        return kick;
    }

    public double power() {
        return power;
    }

    public double radius() {
        return radius;
    }

    /** They land within this many blocks of where they are told to. */
    public double scatter() {
        return scatter;
    }

    /** They cannot be used on anything closer. */
    public double nearest() {
        return nearest;
    }

    /** How it flies with its motor burning for as long as it can. */
    public BallisticConfig flight() {
        return flight;
    }

    /** Every tube full. */
    public int full() {
        return (1 << tubes.size()) - 1;
    }
}
