package com.conasg.modernwarfare.core.vehicle;

import java.util.Locale;

/** What a vehicle is painted with. {@code finishes} in {@code vehicle_kit.py} makes a picture of every vehicle for each. */
public enum VehiclePaint {
    /** One plain coat, as it comes out of the Vehicle Bay. */
    FACTORY,
    WOODLAND,
    DESERT,
    ARCTIC;

    private static final VehiclePaint[] ALL = values();

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The name of the picture of a vehicle painted like this. */
    public String texture(String vehicle) {
        return this == FACTORY ? vehicle : vehicle + "_" + id();
    }

    /** The factory's for anything unknown. */
    public static VehiclePaint byId(String id) {
        for (VehiclePaint paint : ALL) {
            if (paint.id().equals(id)) {
                return paint;
            }
        }
        return FACTORY;
    }

    public static VehiclePaint of(int ordinal) {
        return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : FACTORY;
    }
}
