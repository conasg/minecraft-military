package com.conasg.modernwarfare.core.jammer;

/**
 * How far a drone's radio link has been worn down by handheld jammers. It gives way bit by bit while a jammer is kept on the
 * drone, and recovers when it is not. Whoever flies the drone sees the picture break up and has a moment to get away.
 */
public final class LinkStrain {

    /** Ticks until the link of an ordinary drone breaks in the middle of the beam. */
    public static final int BREAKS_AFTER = 60;
    /** Ticks until a link that was about to break is as good as new. */
    public static final int RECOVERS_IN = 80;
    /** A broken link comes back once it has recovered to here. */
    private static final double COMES_BACK = 0.5;

    private double strain;
    private double felt;
    private boolean broken;

    /**
     * A jammer is on the drone in this tick. Two of them do it faster than one.
     *
     * @param strength   what {@link JammerBeam} says
     * @param resistance from 0 for an ordinary radio to 1 for one that nothing disturbs
     */
    public void feel(double strength, double resistance) {
        felt += Math.clamp(strength, 0.0, 1.0) * (1 - Math.clamp(resistance, 0.0, 1.0));
    }

    /** Called once in each tick, after the jammers. */
    public void tick() {
        strain = Math.clamp(strain + (felt > 0 ? felt / BREAKS_AFTER : -1.0 / RECOVERS_IN), 0.0, 1.0);
        felt = 0;
        broken = strain >= 1 - 1e-9 || (broken && strain > COMES_BACK);
    }

    /** From 0 for a clear link to 1 for a broken one. */
    public double strain() {
        return strain;
    }

    public boolean isBroken() {
        return broken;
    }

    /** Whether there is nothing left of it to remember. */
    public boolean isOver() {
        return strain <= 0;
    }

    /** How much of the signal is lost, from 0 to 1. The picture suffers well before the link breaks. */
    public double interference() {
        return broken ? 1 : 1 - Math.pow(1 - strain, 1.8);
    }
}
