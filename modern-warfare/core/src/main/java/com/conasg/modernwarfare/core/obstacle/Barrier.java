package com.conasg.modernwarfare.core.obstacle;

/** What a block in a tank's way is worth. */
public enum Barrier {
    /** Wood, glass, bars, furniture: it gives as soon as the tank leans on it. */
    LIGHT(1.5, 0),
    /** Cobblestone and the like, one block thick. It takes a run-up. */
    WALL(14, 3.5);

    /** A wall takes most of the speed but never all of it, or the tank would be left standing inside. */
    private static final double SLOWEST = 1.2;

    private final double energy;
    private final double needs;

    Barrier(double energy, double needs) {
        this.energy = energy;
        this.needs = needs;
    }

    /** What breaking one block of it takes out of a tank, as the square of its speed. */
    public double energy() {
        return energy;
    }

    /** @param speed in blocks per second */
    public boolean gives(double speed) {
        return speed >= needs;
    }

    /**
     * The share of its speed that a tank keeps.
     *
     * @param energy that of all blocks it broke in this moment together
     */
    public static double keeps(double speed, double energy) {
        if (speed <= SLOWEST) {
            return 1;
        }
        return Math.max(SLOWEST, Math.sqrt(Math.max(0, speed * speed - energy))) / speed;
    }
}
