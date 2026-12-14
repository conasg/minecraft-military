package com.conasg.acoustics.core;

/**
 * Acoustic level-of-detail tier assigned on the server in {@code O(1)} per player with zero chunk
 * loading and used on the client to budget local occlusion probes and directional slap-back voices.
 */
public enum AcousticLod {
    /** Close-range high-fidelity arrival: full occlusion probe + up to 4 directional reflection taps. */
    HIGH(4, true),
    /** Mid-range arrival: lightweight occlusion probe + up to 2 directional reflection taps. */
    MEDIUM(2, true),
    /** Long-range (up to 3,000+ blocks) arrival: deep muffled boom + 1 primary ridge reflection tap. */
    LOW(1, false),
    /** Below audibility threshold — culled server-side before networking. */
    CULL(0, false);

    private final int maxReflectionTaps;
    private final boolean localOcclusionProbe;

    AcousticLod(int maxReflectionTaps, boolean localOcclusionProbe) {
        this.maxReflectionTaps = maxReflectionTaps;
        this.localOcclusionProbe = localOcclusionProbe;
    }

    /** Maximum number of directional slap-back echo taps budgeted for this tier. */
    public int maxReflectionTaps() {
        return maxReflectionTaps;
    }

    /** Whether the client should perform a short loaded-chunk line-of-sight occlusion raycast. */
    public boolean localOcclusionProbe() {
        return localOcclusionProbe;
    }

    /** Returns true if this tier should be transmitted and played for the listener. */
    public boolean isAudible() {
        return this != CULL;
    }

    /** Safe ordinal decoding for network payloads. */
    public static AcousticLod fromOrdinal(int ordinal) {
        AcousticLod[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return LOW;
        }
        return values[ordinal];
    }
}
