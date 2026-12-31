package com.conasg.modernwarfare.core.uniform;

/** When somebody in a respirator hears themselves breathe in and out: slowly at rest, quick and louder after a run. */
public final class MaskBreath {

    /** What starts in a tick. */
    public enum Sound {NONE, IN, OUT}

    private static final double RESTED = 88;
    private static final double SPENT = 36;
    /** How long a run takes to get somebody out of breath, and how long they need to get it back, in ticks. */
    private static final double TIRES = 160;
    private static final double RECOVERS = 260;
    /** The part of a breath that goes in. */
    private static final double IN = 0.42;

    private double effort;
    private double phase;

    /** One tick later. */
    public Sound advance(boolean worn, boolean running) {
        effort = Math.clamp(effort + (running ? 1 / TIRES : -1 / RECOVERS), 0, 1);
        if (!worn) {
            phase = IN; // whoever puts it on breathes out first
            return Sound.NONE;
        }
        double before = phase;
        phase += 1 / (RESTED + (SPENT - RESTED) * effort);
        if (phase >= 1) {
            phase -= 1;
            return Sound.IN;
        }
        return before <= IN && phase > IN ? Sound.OUT : Sound.NONE;
    }

    public double volume() {
        return 0.16 + 0.26 * effort;
    }

    public double pitch() {
        return 1 + 0.3 * effort;
    }
}
