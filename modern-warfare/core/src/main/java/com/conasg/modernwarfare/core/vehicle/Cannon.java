package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * A turret's gun, and a machine gun beside it with its own belt. An automatic gun is fed from racks which the gunner
 * switches between. A bigger one takes one round at a time, by hand: see {@link LoaderSpec}. Missiles can be chosen like
 * shells, but do not come out of this.
 */
public final class Cannon {

    /** Changing over runs the old belt back out. */
    private static final int CHANGE_TICKS = 12;
    private static final int WHOLE = 1000;

    private final TurretSpec spec;
    private final int[] rounds;
    private ShellKind chosen;
    private int wait;
    private double beltWait;
    private double breech;

    public Cannon(TurretSpec spec) {
        this.spec = spec;
        this.rounds = new int[ShellKind.values().length];
        this.chosen = spec.choices().getFirst();
    }

    public ShellKind chosen() {
        return chosen;
    }

    /** How many are left, with the one in the breech. */
    public int rounds(ShellKind kind) {
        return rounds[kind.ordinal()];
    }

    public int room(ShellKind kind) {
        return spec.room(kind) - rounds(kind);
    }

    public void setRounds(ShellKind kind, int count) {
        rounds[kind.ordinal()] = Math.clamp(count, 0, spec.room(kind));
    }

    /** How far the next round has got toward being ready, from 0 to 1. Always 1 for a gun that loads itself. */
    public double loaded() {
        return spec.loader().isEmpty() ? 1 : rounds(chosen) == 0 ? 0 : breech;
    }

    public void choose(ShellKind kind) {
        if (kind != chosen && spec.choices().contains(kind)) {
            chosen = kind;
            wait = Math.max(wait, CHANGE_TICKS);
            breech = 0; // the old round has to come out again
        }
    }

    /** @return whether a shell leaves the barrel this tick */
    public boolean tick(boolean trigger) {
        return tick(trigger, 0);
    }

    /**
     * One tick.
     *
     * @param work how much of a round is loaded by hand this tick
     * @return whether a shell leaves the barrel
     */
    public boolean tick(boolean trigger, double work) {
        wait = Math.max(0, wait - 1);
        if (rounds(chosen) == 0 || chosen == ShellKind.MISSILE) {
            breech = 0;
            return false;
        }
        boolean ready = spec.loader().isPresent() ? breech >= 1 : wait == 0;
        if (trigger && ready) {
            rounds[chosen.ordinal()]--;
            wait = spec.ticksPerShot();
            breech = 0;
            return true;
        }
        breech = breech + work > 1 - 1e-9 ? 1 : breech + work;
        return false;
    }

    /** @return whether a bullet leaves the machine gun this tick */
    public boolean tickBeside(boolean trigger) {
        beltWait--;
        int belt = ShellKind.BULLET.ordinal();
        if (!trigger || rounds[belt] == 0) {
            beltWait = Math.max(0, beltWait);
            return false;
        }
        if (beltWait > 0) {
            return false;
        }
        rounds[belt]--;
        beltWait += spec.ticksPerBullet(); // what is left over keeps the average right
        return true;
    }

    /** What was chosen, how many there are of each kind, and how far the next round is in. */
    public List<Integer> packed() {
        List<Integer> out = new ArrayList<>(List.of(chosen.ordinal()));
        for (int count : rounds) {
            out.add(count);
        }
        out.add((int) (breech * WHOLE));
        return List.copyOf(out);
    }

    public void unpack(List<Integer> in) {
        ShellKind kind = ShellKind.values()[Math.clamp(in.get(0), 0, ShellKind.values().length - 1)];
        chosen = spec.choices().contains(kind) ? kind : spec.choices().getFirst();
        for (ShellKind each : ShellKind.values()) {
            setRounds(each, in.get(1 + each.ordinal()));
        }
        breech = Math.clamp(in.getLast() / (double) WHOLE, 0, 1);
    }
}
