package com.conasg.modernwarfare.core.launch;

/**
 * Holds a launch until whatever covers the tube is out of the way. A launch asks for the way out; the
 * covers are told to open while {@link #wantsOpen()}, and once the way has stayed clear for a moment the
 * round may go. A tube with nothing over it never waits.
 */
public final class LaunchGate {

    /** Once clear, the way must stay clear this long, so that a door has finished moving. */
    public static final int SETTLE_TICKS = 12;
    /** Covers are kept open this long after the last launch, so that they do not shut on the round. */
    public static final int HOLD_TICKS = 60;
    /** If the way is still blocked after this long, nothing is going to open it. */
    public static final int GIVE_UP_TICKS = 100;
    /** How long to wait after giving up before trying again. */
    public static final int RETRY_TICKS = 600;

    public enum Answer { GO, WAIT, STUCK }

    /** How likely a round gets out, best first. Whoever chooses between tubes takes the best of these before the quickest shot. */
    public enum Outlook {
        /** Nothing over it but doors that it opens itself. */
        FREE,
        /** Something else is over it. Redstone may move that, or nothing does. */
        COVERED,
        /** Covered, and the last time nothing moved it. */
        FAILED
    }

    private int hold;
    private int blockedFor;
    private int settling;
    private int retryIn;
    private boolean failed;

    /** Asks to launch now. */
    public Answer ask(boolean clear) {
        failed &= !clear;
        if (retryIn > 0) {
            if (!clear) {
                return Answer.STUCK;
            }
            retryIn = 0;
        }
        hold = HOLD_TICKS;
        if (!clear) {
            settling = SETTLE_TICKS;
            return Answer.WAIT;
        }
        return settling > 0 ? Answer.WAIT : Answer.GO;
    }

    /** Keeps the covers open for a round that is still on its way out. */
    public void keepOpen() {
        hold = HOLD_TICKS;
    }

    /** Call once a tick while {@link #isActive()}. */
    public void tick(boolean clear) {
        failed &= !clear;
        if (retryIn > 0) {
            retryIn = clear ? 0 : retryIn - 1;
            return;
        }
        if (hold == 0) {
            return;
        }
        hold--;
        if (clear) {
            blockedFor = 0;
            settling = Math.max(0, settling - 1);
        } else {
            settling = SETTLE_TICKS;
            if (++blockedFor >= GIVE_UP_TICKS) {
                retryIn = RETRY_TICKS;
                failed = true;
                hold = 0;
            }
        }
        if (hold == 0) {
            blockedFor = 0;
            settling = 0;
        }
    }

    /** Whether the covers should be open. */
    public boolean wantsOpen() {
        return hold > 0;
    }

    /** Whether the tube is known to be blocked, and has stopped trying for now. */
    public boolean isStuck() {
        return retryIn > 0;
    }

    public boolean isActive() {
        return hold > 0 || retryIn > 0;
    }

    /** @param covered whether there is anything over the tube that it cannot open itself */
    public Outlook outlook(boolean covered) {
        return !covered ? Outlook.FREE : failed ? Outlook.FAILED : Outlook.COVERED;
    }
}
