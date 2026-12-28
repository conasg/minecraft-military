package com.conasg.modernwarfare.core.gun;

/**
 * What a missile in its tube knows of its target. Its owner has to keep that in the middle of the sight for a while. A glance away
 * or a moment behind a tree does no harm, but smoke in between makes it forget.
 */
public final class SeekerLock {

    /** Ticks until it knows a target well enough to be let go. */
    public static final int TAKES = 44;
    /** Ticks for which it remembers one that is out of sight. */
    private static final int REMEMBERS = 9;

    private int held;
    private int astray;

    /** The target is in view for another tick. */
    public void hold() {
        astray = 0;
        held = Math.min(TAKES, held + 1);
    }

    /**
     * The target is not to be seen.
     *
     * @return whether it has been forgotten
     */
    public boolean lose() {
        if (++astray <= REMEMBERS) {
            return false;
        }
        forget();
        return true;
    }

    public void forget() {
        held = 0;
        astray = 0;
    }

    /** Ticks so far, up to {@link #TAKES}. */
    public int held() {
        return held;
    }

    /** Whether the missile can go. */
    public boolean isLocked() {
        return held >= TAKES;
    }
}
