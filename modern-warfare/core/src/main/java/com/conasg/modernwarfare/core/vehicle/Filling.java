package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.MineWarhead;
import com.conasg.modernwarfare.core.warhead.ThermiteWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** What is in an artillery shell, or in a rocket that is loaded by hand. Saves and packets use the order. */
public enum Filling {
    EXPLOSIVE(Optional.of(new HighExplosiveWarhead(3.0, 4.5, true))),
    INCENDIARY(Optional.of(ThermiteWarhead.ROCKET)),
    MINES(Optional.of(MineWarhead.ROCKET)),
    SMOKE(Optional.empty()),
    ILLUMINATION(Optional.empty());

    private static final Filling[] ALL = values();
    /** Those there are rockets with. They come first. */
    private static final List<Filling> ROCKETS = Arrays.stream(ALL).filter(one -> one.rocket.isPresent()).toList();

    private final Optional<Warhead> rocket;

    Filling(Optional<Warhead> rocket) {
        this.rocket = rocket;
    }

    /** The warhead of a rocket with this in it. There are 36 on a truck, so each holds less than a shell. */
    public Warhead rocket() {
        return rocket.orElseThrow();
    }

    public static List<Filling> rockets() {
        return ROCKETS;
    }

    /** The next kind of rocket. */
    public Filling next() {
        return ROCKETS.get((ordinal() + 1) % ROCKETS.size());
    }

    /** The one with this number, or the first if there is none. */
    public static Filling of(int number) {
        return number >= 0 && number < ALL.length ? ALL[number] : EXPLOSIVE;
    }
}
