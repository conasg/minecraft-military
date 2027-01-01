package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.MineWarhead;
import com.conasg.modernwarfare.core.warhead.ThermiteWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;

/** What is in an artillery shell, or in a rocket that is loaded by hand. Saves and packets use the order. */
public enum Filling {
    EXPLOSIVE(new HighExplosiveWarhead(3.0, 4.5, true)),
    INCENDIARY(ThermiteWarhead.ROCKET),
    MINES(MineWarhead.ROCKET);

    private static final Filling[] ALL = values();

    private final Warhead rocket;

    Filling(Warhead rocket) {
        this.rocket = rocket;
    }

    /** The warhead of a rocket with this in it. There are 36 on a truck, so each holds less than a shell. */
    public Warhead rocket() {
        return rocket;
    }

    public Filling next() {
        return ALL[(ordinal() + 1) % ALL.length];
    }

    /** The one with this number, or the first if there is none. */
    public static Filling of(int number) {
        return number >= 0 && number < ALL.length ? ALL[number] : EXPLOSIVE;
    }
}
