package com.conasg.modernwarfare.core.vehicle;

/**
 * Who has the gun when a gunner and a commander share one sight. The commander watches while the gunner works it, takes
 * it by holding the trigger down, and gives it back by leaving the sight. With no gunner there it is the commander's at once.
 */
public final class SightControl {

    /** Whose hands the gun is in. */
    public enum Hands { NOBODY, GUNNER, COMMANDER }

    /** Long enough not to happen by accident. */
    public static final int HOLD_TICKS = 8;

    private Hands hands = Hands.NOBODY;
    private int held;
    private boolean safe;

    /**
     * @param gunner        whether the gunner is at the sight
     * @param commander     whether the commander is
     * @param takes         whether the commander holds the trigger
     * @param gunnerPulls   whether the gunner holds a trigger, for either gun
     * @param commanderPulls whether the commander does
     */
    public void tick(boolean gunner, boolean commander, boolean takes, boolean gunnerPulls, boolean commanderPulls) {
        held = commander && takes ? held + 1 : 0;
        Hands before = hands;
        if (commander && (before == Hands.COMMANDER || !gunner || held >= HOLD_TICKS)) {
            hands = Hands.COMMANDER;
        } else {
            hands = gunner ? Hands.GUNNER : Hands.NOBODY;
        }
        if (hands != before) {
            // Somebody else's gun does not go off because the trigger was already down
            safe = before != Hands.NOBODY;
        }
        if (!(hands == Hands.COMMANDER ? commanderPulls : gunnerPulls)) {
            safe = false;
        }
    }

    public Hands hands() {
        return hands;
    }

    /** Whether the triggers work: after the gun changes hands they must first be let go. */
    public boolean mayFire() {
        return hands != Hands.NOBODY && !safe;
    }
}
