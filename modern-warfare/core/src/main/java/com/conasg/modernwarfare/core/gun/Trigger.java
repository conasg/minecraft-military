package com.conasg.modernwarfare.core.gun;

/** A finger on a trigger: one shot for each pull, or one after another while it is held. */
public final class Trigger {

    /** A pull this many ticks too early still counts once the gun is ready. */
    private static final int EARLY = 2;

    private int wait;
    private int pulled;

    /**
     * Call it every tick.
     *
     * @param held   whether the button is down
     * @param tapped whether it went down since the last tick
     * @param ready  whether there is a round to fire
     * @return whether a shot goes off now
     */
    public boolean tick(GunKind gun, boolean automatic, boolean held, boolean tapped, boolean ready) {
        wait = Math.max(0, wait - 1);
        pulled = tapped ? EARLY + 1 : Math.max(0, pulled - 1);
        if (wait > 0 || !ready || !(pulled > 0 || (automatic && gun.automatic() && held))) {
            return false;
        }
        pulled = 0;
        wait = gun.between();
        return true;
    }

    public void release() {
        pulled = 0;
    }
}
