package com.conasg.modernwarfare.core.sensing;

/** What something in the air looks like from so far away that only its outline counts. */
public enum FarShape {
    GRIPEN("gripen", 14, 5000),
    A400M("a400m", 36, 6000),
    APACHE("apache", 14, 3000),
    CHINOOK("chinook", 16, 3500),
    TB2("tb2", 9.6, 2500),
    VBAT("vbat", 4, 1200),
    CRUISE("storm_shadow", 5, 1500),
    ATTACK_DRONE("kamikaze_drone", 4, 1500),
    BALLISTIC("ballistic_missile", 6, 2000),
    REENTRY("reentry_vehicle", 2, 1200),
    SAM("sam_interceptor", 4.5, 1500),
    ABM("abm_interceptor", 6, 2000),
    ROCKET("artillery_rocket", 3, 1200),
    GUIDED_ROCKET("guided_rocket", 4, 1500),
    TACTICAL_MISSILE("tactical_missile", 4, 2000);

    /** A flame shows long after what it drives has shrunk to nothing. */
    private static final double FLAME = 5000;

    private final String model;
    private final double length;
    private final double reach;

    FarShape(String model, double length, double reach) {
        this.model = model;
        this.length = length;
        this.reach = reach;
    }

    /** The name of its model, which for an aircraft is also the id of the vehicle. */
    public String model() {
        return model;
    }

    /** In blocks, along its longest side. */
    public double length() {
        return length;
    }

    /** How far off somebody can still make it out, in blocks. */
    public double reach(boolean burning) {
        return burning ? Math.max(FLAME, reach) : reach;
    }

    /** The aircraft with this id, or null if it has no far shape. */
    public static FarShape ofVehicle(String id) {
        for (FarShape shape : values()) {
            if (shape.model.equals(id)) {
                return shape;
            }
        }
        return null;
    }
}
