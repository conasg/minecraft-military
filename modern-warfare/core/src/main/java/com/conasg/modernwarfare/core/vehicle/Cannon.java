package com.conasg.modernwarfare.core.vehicle;

import java.util.List;

/**
 * An automatic gun fed from two racks, which the gunner switches between, and a machine gun beside it with its own belt.
 * Missiles can be chosen like shells, but do not come out of this.
 */
public final class Cannon {

    /** Changing over runs the old belt back out. */
    private static final int CHANGE_TICKS = 12;

    private final TurretSpec spec;
    private final int[] rounds;
    private ShellKind chosen = ShellKind.EXPLOSIVE;
    private int wait;
    private double beltWait;

    public Cannon(TurretSpec spec) {
        this.spec = spec;
        this.rounds = new int[ShellKind.values().length];
    }

    public ShellKind chosen() {
        return chosen;
    }

    public int rounds(ShellKind kind) {
        return rounds[kind.ordinal()];
    }

    public int room(ShellKind kind) {
        return spec.racks().get(kind.ordinal()) - rounds(kind);
    }

    public void setRounds(ShellKind kind, int count) {
        rounds[kind.ordinal()] = Math.clamp(count, 0, spec.racks().get(kind.ordinal()));
    }

    public void choose(ShellKind kind) {
        if (kind != chosen && kind != ShellKind.BULLET && (kind != ShellKind.MISSILE || spec.tow().isPresent())) {
            chosen = kind;
            wait = Math.max(wait, CHANGE_TICKS);
        }
    }

    /** @return whether a shell leaves the barrel this tick */
    public boolean tick(boolean trigger) {
        wait = Math.max(0, wait - 1);
        if (!trigger || wait > 0 || rounds(chosen) == 0 || chosen == ShellKind.MISSILE) {
            return false;
        }
        rounds[chosen.ordinal()]--;
        wait = spec.ticksPerShot();
        return true;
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

    public List<Integer> packed() {
        return List.of(chosen.ordinal(), rounds[0], rounds[1], rounds[2], rounds[3]);
    }

    public void unpack(List<Integer> in) {
        chosen = ShellKind.values()[Math.clamp(in.get(0), 0, ShellKind.values().length - 1)];
        for (ShellKind kind : ShellKind.values()) {
            setRounds(kind, in.get(1 + kind.ordinal()));
        }
    }
}
