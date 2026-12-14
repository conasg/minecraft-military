package com.conasg.modernengineering.core;

/**
 * Physical tension presets for cables (controlled automatically on placement and adjusted in-place
 * with the dedicated Cable Tensioner tool).
 */
public enum CableTension {
    TAUT("taut", 0.0),
    NORMAL("normal", 1.0),
    SLACK("slack", 3.2);

    private final String id;
    private final double slackScale;

    CableTension(String id, double slackScale) {
        this.id = id;
        this.slackScale = slackScale;
    }

    public String id() {
        return id;
    }

    /** Scales the cable's excess slack fraction {@code (defaultSlackFactor - 1.0)}. */
    public double effectiveSlackFactor(CableSpec spec) {
        double excess = Math.max(0.0, spec.defaultSlackFactor() - 1.0);
        return 1.0 + excess * slackScale;
    }

    /** Steps one notch tighter ({@code SLACK -> NORMAL -> TAUT}). */
    public CableTension tighter() {
        return switch (this) {
            case SLACK -> NORMAL;
            case NORMAL, TAUT -> TAUT;
        };
    }

    /** Steps one notch looser ({@code TAUT -> NORMAL -> SLACK}). */
    public CableTension looser() {
        return switch (this) {
            case TAUT -> NORMAL;
            case NORMAL, SLACK -> SLACK;
        };
    }

    public CableTension next() {
        return switch (this) {
            case TAUT -> NORMAL;
            case NORMAL -> SLACK;
            case SLACK -> TAUT;
        };
    }

    /** Estimates the closest preset matching {@code state}'s current nominal rest length. */
    public static CableTension estimate(CableState state) {
        if (!state.isIntactLink()) {
            return NORMAL;
        }
        double straight = state.start().pinPoint().distanceTo(state.end().pinPoint());
        if (straight < 1.0e-4) {
            return NORMAL;
        }
        double ratio = state.nominalRestLength() / straight;
        CableTension best = NORMAL;
        double bestErr = Double.MAX_VALUE;
        for (CableTension t : values()) {
            double err = Math.abs(ratio - t.effectiveSlackFactor(state.spec()));
            if (err < bestErr) {
                bestErr = err;
                best = t;
            }
        }
        return best;
    }

    public static CableTension byId(String id) {
        for (CableTension t : values()) {
            if (t.id.equals(id)) {
                return t;
            }
        }
        return NORMAL;
    }
}
