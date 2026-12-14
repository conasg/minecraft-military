package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.core.spec.BlastSpec;

/** Handle returned to callers of {@link OverpressureEngine#detonate}. */
public final class BlastHandle {

    private final int blastId;
    private final BlastSpec spec;
    private volatile boolean complete;

    BlastHandle(int blastId, BlastSpec spec) {
        this.blastId = blastId;
        this.spec = spec;
    }

    public int blastId() {
        return blastId;
    }

    public BlastSpec spec() {
        return spec;
    }

    public boolean isComplete() {
        return complete;
    }

    void markComplete() {
        this.complete = true;
    }
}
