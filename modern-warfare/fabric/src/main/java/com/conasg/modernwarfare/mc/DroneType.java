package com.conasg.modernwarfare.mc;

/**
 * The three FPV airframes. Surveillance is just the camera; strike carries a built-in charge and
 * detonates on a <b>front-on</b> impact; the bomber releases a single impact-fuzed bomblet from
 * its belly, after which it's a surveillance drone with a story.
 */
public enum DroneType {
    SURVEILLANCE,
    STRIKE,
    BOMBER;

    public static DroneType byId(int id) {
        DroneType[] values = values();
        return id >= 0 && id < values.length ? values[id] : SURVEILLANCE;
    }
}
