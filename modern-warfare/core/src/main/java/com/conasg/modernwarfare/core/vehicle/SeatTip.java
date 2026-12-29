package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/** What somebody in a vehicle can be told about its keys, the most pressing first. */
public enum SeatTip {
    SMOKE, LIGHTS, GET_OUT, THROTTLE, LOOK, BRAKES, WHEELS_UP, CLIMB, FLY, TURN, SINK, DRIVE,
    SIGHT, FIRE, CHANGE_WEAPON, SECOND_TRIGGER, JACKS, RAMP, AIM_LAUNCHER, FIRE_LAUNCHER, TABLET,
    THERMAL, ZOOM, SLIDE, HANDBRAKE, LOOK_AROUND, RADAR, DECOYS, SEAT, WINDOW, EJECT, TAKE_CONTROLS;

    /** Slower than this, in blocks per second, it stands. */
    private static final double STANDS = 0.5;
    /** An aircraft this high has left the ground for good, and its crew have a moment to read. */
    private static final double HIGH = 30;
    /** A plane faster than this, with its throttle open, is not about to land. */
    private static final double FAST = 38;

    public enum Kind { GROUND, HELICOPTER, PLANE, BOAT }

    /**
     * How things stand for one person aboard.
     *
     * @param running  its engine, and rotor, are ready to go
     * @param rolls    a plane is fast enough to take off
     * @param arrived  it has been somewhere since they sat down
     * @param throttle a plane's throttle lever
     * @param wheels   a plane's wheels are down
     * @param dark     they could do with lamps, and these are off
     * @param hurt     something has just hit it
     */
    public record Now(Kind kind, boolean drives, boolean running, boolean flying, boolean rolls, boolean arrived, double speed, double height,
                      double throttle, boolean wheels, boolean dark, boolean hurt, Weapons weapons, Extras extras) {
    }

    /**
     * What there is to fight with from this seat.
     *
     * @param armed    an aircraft's weapons
     * @param sight    a turret's sight, or null if it has none
     * @param launcher whether they work a rocket launcher, and whether it stands on its jacks
     * @param beside   there is a machine gun beside the cannon
     * @param reaches  it can fire at places on the map
     */
    public record Weapons(boolean armed, Sight sight, Launcher launcher, boolean beside, boolean reaches) {
    }

    public enum Sight { NONE, CLOSED, OPEN, WATCHING }

    public enum Launcher { NONE, JACKS_UP, JACKS_DOWN }

    /** Which other things there are: a ramp, more seats, a window to shut, smoke grenades, a radar that is off, and controls that somebody else has. */
    public record Extras(boolean ramp, boolean seats, boolean window, boolean smoke, boolean silentRadar, boolean night, boolean copilot) {
    }

    /** Everything worth knowing at this moment, the most pressing first. */
    public static List<SeatTip> of(Now now) {
        List<SeatTip> tips = new ArrayList<>();
        boolean stands = !now.flying && now.speed < STANDS;
        boolean settled = now.flying && now.height > HIGH;
        add(tips, GET_OUT, stands && now.arrived);
        if (now.drives) {
            switch (now.kind) {
                case PLANE -> {
                    add(tips, THROTTLE, stands && now.running && !now.arrived);
                    add(tips, LOOK, !now.flying && now.rolls && now.throttle > 0);
                    add(tips, BRAKES, !now.flying && !stands && now.throttle <= 0);
                    add(tips, WHEELS_UP, now.flying && now.wheels && now.speed > FAST && now.throttle > 0.5);
                    add(tips, LOOK_AROUND, settled && !now.wheels);
                    add(tips, RADAR, settled && !now.wheels && now.extras.silentRadar);
                    add(tips, EJECT, settled && !now.wheels && !now.extras.ramp);
                }
                case HELICOPTER -> {
                    add(tips, CLIMB, !now.flying && now.running && !now.arrived);
                    add(tips, FLY, now.flying);
                    add(tips, TURN, now.flying);
                    add(tips, SINK, now.flying);
                    add(tips, SLIDE, settled);
                }
                case BOAT -> add(tips, DRIVE, stands && now.running && !now.arrived);
                case GROUND -> {
                    add(tips, DRIVE, stands && now.running && !now.arrived);
                    add(tips, HANDBRAKE, now.speed > 8);
                }
            }
        }
        weapons(tips, now, settled);
        add(tips, TAKE_CONTROLS, now.extras.copilot);
        add(tips, LIGHTS, now.dark);
        add(tips, SMOKE, now.hurt && now.extras.smoke);
        if ((now.kind == Kind.GROUND || now.kind == Kind.BOAT) && stands && now.weapons.sight != Sight.OPEN && now.weapons.sight != Sight.WATCHING) {
            add(tips, RAMP, now.extras.ramp);
            add(tips, SEAT, now.extras.seats);
            add(tips, WINDOW, now.extras.window);
        }
        tips.sort(null);
        return tips;
    }

    private static void weapons(List<SeatTip> tips, Now now, boolean settled) {
        Weapons has = now.weapons;
        // A plane's pilot has enough to read until its wheels are up
        if (has.armed && settled && !now.wheels) {
            tips.addAll(List.of(SIGHT, FIRE, CHANGE_WEAPON, DECOYS));
        }
        switch (has.sight) {
            case CLOSED -> {
                tips.add(SIGHT);
                add(tips, RADAR, now.extras.silentRadar);
            }
            case OPEN -> {
                add(tips, RADAR, now.extras.silentRadar);
                tips.addAll(List.of(FIRE, CHANGE_WEAPON, ZOOM));
                add(tips, SECOND_TRIGGER, has.beside);
                add(tips, THERMAL, now.extras.night);
            }
            case WATCHING -> tips.add(ZOOM);
            case NONE -> {
            }
        }
        switch (has.launcher) {
            case JACKS_UP -> add(tips, JACKS, now.speed < STANDS);
            case JACKS_DOWN -> tips.addAll(List.of(AIM_LAUNCHER, FIRE_LAUNCHER));
            case NONE -> {
            }
        }
        add(tips, TABLET, has.reaches && now.speed < STANDS && has.launcher != Launcher.JACKS_UP);
    }

    private static void add(List<SeatTip> tips, SeatTip tip, boolean wanted) {
        if (wanted) {
            tips.add(tip);
        }
    }
}
