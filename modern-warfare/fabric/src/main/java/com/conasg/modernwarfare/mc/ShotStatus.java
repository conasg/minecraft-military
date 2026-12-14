package com.conasg.modernwarfare.mc;

/**
 * What a fire-control console knows about a missile it launched — deliberately coarse. It never says
 * what actually happened on the ground; just the link state: still flying, a clean hit, or contact
 * lost (crashed, expired, or shot down — the console can't tell which).
 */
public enum ShotStatus {

    IN_FLIGHT,
    HIT,
    LOST;

    public String translationKey() {
        return "status.modern_warfare.shot." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public static ShotStatus byId(int id) {
        ShotStatus[] values = values();
        return id >= 0 && id < values.length ? values[id] : IN_FLIGHT;
    }
}
