package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/**
 * A control panel inside a vehicle. Things on it are placed by x to the right and y upwards from its middle, as whoever
 * works it sees them.
 *
 * @param onTurret whether it turns with the turret or turntable. {@code at} is then where it is with that facing forwards
 * @param at       its middle, in the vehicle's space
 * @param yaw      which way somebody faces to read it, in degrees left of the vehicle's nose
 * @param tilt     how far its top leans away from them, in degrees
 */
public record PanelSpec(String id, List<Integer> seats, boolean onTurret, Vec3 at, double yaw, double tilt,
                        double width, double height, List<Screen> screens, List<Dial> dials, List<Light> lights,
                        List<Switch> switches) {

    /** What a screen shows. */
    public enum View { DRIVER, GUNNER, COMMANDER, LOADER, MAP, LAUNCHER, GEARS, FLIGHT, JET, HOWITZER, RADAR }

    /** What a needle shows. */
    public enum Reading { SPEED, REVS, FUEL, ENGINE, OIL, TEMP, VOLTS, AIR }

    /** What a small lamp tells. */
    public enum Telltale {
        HEADLIGHTS(false), FUEL(true), ENGINE(true), TRACKS(true), TURRET(true), LOADED(false), SMOKE(false), BRAKES(true),
        /** The wheels of a plane are down and locked. */
        WHEELS(false),
        /** The ramp at the back is down. */
        RAMP(true);

        private final boolean warns;

        Telltale(boolean warns) {
            this.warns = warns;
        }

        /** Whether it lights up for something bad. */
        public boolean warns() {
            return warns;
        }
    }

    /** What a switch does. */
    public enum Job { HEADLIGHTS, WINDOW, SMOKE, SHELLS, STOW, HORN, LAY, CRANE, FIRE, JACKS, GEAR, RADAR, RAMP, FLAK_MODE }

    /** What a switch looks like. */
    public enum Shape { TOGGLE, KNOB, BUTTON, CRANK }

    public record Screen(View view, double x, double y, double width, double height) {
    }

    public record Dial(Reading reading, double x, double y, double radius) {
    }

    public record Light(Telltale tells, double x, double y) {
    }

    public record Switch(Job job, Shape shape, double x, double y) {
    }

    public PanelSpec {
        seats = List.copyOf(seats);
        screens = List.copyOf(screens);
        dials = List.copyOf(dials);
        lights = List.copyOf(lights);
        switches = List.copyOf(switches);
    }

    /** Where something on it is, in the vehicle's space. */
    public Vec3 place(double x, double y) {
        double lean = Math.toRadians(tilt);
        Vec3 up = new Vec3(0, Math.cos(lean), Math.sin(lean));
        return at.add(TurretSpec.turned(new Vec3(-x, 0, 0).add(up.scale(y)), yaw));
    }

    /** Which way it faces: toward whoever works it. */
    public Vec3 facing() {
        double lean = Math.toRadians(tilt);
        return TurretSpec.turned(new Vec3(0, Math.sin(lean), -Math.cos(lean)), yaw);
    }
}
