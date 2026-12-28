package com.conasg.modernwarfare.core.gun;

/** The parts of a reload that can be heard, and when they come as a share of a reload with a round left in the gun. */
public enum ReloadStep {
    OUT(0.20),
    IN(0.70),
    /** Only after the last round. The bolt was held back, and now goes home. */
    BOLT(1.08);

    private final double share;

    ReloadStep(double share) {
        this.share = share;
    }

    public double share() {
        return share;
    }
}
