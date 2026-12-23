package com.conasg.modernwarfare.core.vehicle;

/** One vehicle being built, or waiting to be. */
public final class BuildJob {

    /** What is stopping it, the most basic thing first. */
    public enum Snag {
        NONE, NO_ZONE, WRONG_PLACE, TOO_SMALL, NO_GROUND, BLOCKED, OCCUPIED, MATERIALS, NO_POWER;

        /** From a number saved or sent. */
        public static Snag of(int ordinal) {
            return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : NONE;
        }
    }

    private Blueprint blueprint;
    private int done;
    private boolean running;

    public BuildJob(Blueprint blueprint) {
        this.blueprint = blueprint;
    }

    public Blueprint blueprint() {
        return blueprint;
    }

    public boolean isRunning() {
        return running;
    }

    /** 0 to 1. */
    public double progress() {
        return running ? (double) done / blueprint.ticks() : 0;
    }

    public int done() {
        return done;
    }

    public int secondsLeft() {
        return (blueprint.ticks() - done + 19) / 20;
    }

    /** Picks what to build next. Not while something is being built. */
    public boolean choose(Blueprint next) {
        if (running) {
            return false;
        }
        blueprint = next;
        return true;
    }

    public void start() {
        running = true;
        done = 0;
    }

    /** One tick of work. True once, when there is a vehicle to roll out. */
    public boolean work() {
        if (running && done < blueprint.ticks()) {
            done++;
        }
        return isFinished();
    }

    public boolean isFinished() {
        return running && done >= blueprint.ticks();
    }

    public void stop() {
        running = false;
        done = 0;
    }

    /** From a save, or from the server. */
    public void restore(Blueprint what, boolean wasRunning, int ticksDone) {
        blueprint = what;
        running = wasRunning;
        done = wasRunning ? Math.clamp(ticksDone, 0, what.ticks()) : 0;
    }
}
