package com.conasg.modernwarfare.core;

/** Terminal (and in-progress) outcome of a flight. */
public enum FlightStatus {
    /** Still airborne and under control. */
    FLYING,
    /** Reached the target within the hit radius. */
    HIT,
    /** Flew into terrain (or below the world) short of the target — a failed launch/flight. */
    CRASHED,
    /** Ran out of flight time without hitting — fuel/endurance exhausted. */
    EXPIRED;

    public boolean isTerminal() {
        return this != FLYING;
    }
}
