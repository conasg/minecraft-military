package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.vehicle.PanelSpec.Reading;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Telltale;

/**
 * What a vehicle's dials and lamps have to show.
 *
 * @param speed  blocks per second, forwards or backwards
 * @param top    the fastest it goes
 * @param revs   the engine's, from 0 to 1
 * @param gear   counted from 1
 * @param fuel   the share of the tank that is full
 * @param engine how whole the engine is, from 0 to 1
 * @param tracks whether both tracks, or all wheels, are whole
 * @param turn   how far the turret or launcher points to the left of the nose, in degrees
 * @param loaded whether the gun or launcher can fire
 * @param smoke  how many smoke grenades are ready
 * @param parked whether the parking brake is on
 * @param wheels whether a plane's wheels are down and locked
 * @param ramp   whether the ramp at the back is down
 */
public record Instruments(double speed, double top, double revs, int gear, boolean running, double fuel, double engine,
                          boolean tracks, double turn, boolean loaded, int smoke, boolean headlights,
                          boolean parked, boolean wheels, boolean ramp) {

    /** For something whose wheels stay down, and that has no ramp. */
    public Instruments(double speed, double top, double revs, int gear, boolean running, double fuel, double engine,
                       boolean tracks, double turn, boolean loaded, int smoke, boolean headlights, boolean parked) {
        this(speed, top, revs, gear, running, fuel, engine, tracks, turn, loaded, smoke, headlights, parked, true, false);
    }

    private static final double LOW_FUEL = 0.15;
    private static final double WORN = 0.5;
    /** The turret counts as facing forwards within this many degrees. */
    private static final double AHEAD = 3;
    private static final double STANDING = 0.15;

    /** Where a needle points, from 0 to 1. */
    public double read(Reading what) {
        double at = switch (what) {
            case SPEED -> Math.abs(speed) / top;
            case REVS -> running ? revs : 0;
            case FUEL -> fuel;
            case ENGINE -> engine;
            case OIL -> running ? engine * (0.35 + 0.4 * revs) : 0;
            case TEMP -> running ? 0.95 - 0.45 * engine : 0.1;
            case VOLTS -> running ? 0.7 : 0.45;
            // The same air keeps the tyres hard, and a flat one lets it out
            case AIR -> (running ? 0.85 : 0.6) * (tracks ? 1 : 0.4);
        };
        return Math.clamp(at, 0.0, 1.0);
    }

    public boolean isLit(Telltale what) {
        return switch (what) {
            case HEADLIGHTS -> headlights;
            case FUEL -> fuel < LOW_FUEL;
            case ENGINE -> engine < WORN;
            case TRACKS -> !tracks;
            case TURRET -> Math.abs(Turret.wrap(turn)) > AHEAD;
            case LOADED -> loaded;
            case SMOKE -> smoke > 0;
            case BRAKES -> parked;
            case WHEELS -> wheels;
            case RAMP -> ramp;
        };
    }

    /** What the gear lever is in: D and a number, R, or N. */
    public String gearName() {
        return !running || Math.abs(speed) < STANDING ? "N" : speed < 0 ? "R" : "D" + gear;
    }
}
