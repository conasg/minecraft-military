package com.conasg.modernwarfare.core.vehicle;

/**
 * A piece of a vehicle that can be hurt by itself.
 *
 * @param id        what the model and the messages call it
 * @param box       where it is, in the vehicle's space
 * @param toughness how much damage breaks it
 * @param wheel     which wheel it is, or for a track, wing or tube 0 for the left and 1 for the right, or -1
 */
public record PartSpec(String id, Kind kind, Box box, double toughness, int wheel) {

    public enum Kind { ENGINE, FUEL_TANK, WHEEL, WINDOW, LAUNCHER, TRACK, TURRET, ROTOR, TAIL_ROTOR, WING, TUBE }

    public PartSpec(String id, Kind kind, Box box, double toughness) {
        this(id, kind, box, toughness, -1);
    }
}
