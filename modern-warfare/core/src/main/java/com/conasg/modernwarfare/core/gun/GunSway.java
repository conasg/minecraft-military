package com.conasg.modernwarfare.core.gun;

/**
 * How the weight of a gun follows the person who carries it: it leans into a sidestep, sinks as they land and swings with
 * each step of a run. Every tick moves it on, and the values between two ticks are for drawing.
 */
public final class GunSway {

    /** Turns of the swing for each block run: one stride is two steps. */
    private static final double STRIDE = 0.30;
    private static final double EASES = 0.28;
    private static final double PULL = 0.34;
    private static final double DAMPING = 0.62;
    private static final double DEEPEST = 1.0;

    private double lean;
    private double leanBefore;
    private double sink;
    private double sinkBefore;
    private double sinking;
    private double stride;
    private double strideBefore;
    private double falling;

    /**
     * @param sideways how fast to the right, in blocks per tick
     * @param along    how far over the ground this tick
     * @param up       how fast upwards, in blocks per tick
     */
    public void tick(double sideways, double along, double up, boolean onGround) {
        leanBefore = lean;
        sinkBefore = sink;
        strideBefore = stride;
        lean += (Math.clamp(sideways / 0.2, -1.0, 1.0) - lean) * EASES;
        stride += onGround ? Math.min(along, 1) * STRIDE : 0;
        if (onGround && falling < -0.12) {
            sinking += Math.min(0.75, -falling * 0.8); // the arms give as the feet stop
        }
        falling = onGround ? 0 : up;
        sinking = (sinking - sink * PULL) * DAMPING;
        sink = Math.clamp(sink + sinking, -DEEPEST, DEEPEST);
    }

    public void settle() {
        lean = 0;
        leanBefore = 0;
        sink = 0;
        sinkBefore = 0;
        sinking = 0;
    }

    /** From -1, stepping left, to 1, stepping right. */
    public double lean(double partialTick) {
        return leanBefore + (lean - leanBefore) * partialTick;
    }

    /** How far it has sunk after a landing, up to 1. */
    public double sink(double partialTick) {
        return sinkBefore + (sink - sinkBefore) * partialTick;
    }

    /** Where in the stride they are, as an angle. */
    public double stride(double partialTick) {
        return (strideBefore + (stride - strideBefore) * partialTick) * Math.TAU;
    }
}
