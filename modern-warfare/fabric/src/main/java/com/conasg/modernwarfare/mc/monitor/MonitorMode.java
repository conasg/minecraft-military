package com.conasg.modernwarfare.mc.monitor;

import java.util.Locale;

/** Selectable tactical applications running on a wall-mounted ModernWarfare monitor. */
public enum MonitorMode {
    RADAR("radar", "AIR DEFENCE"),
    STRIKE("strike", "STRIKE FC"),
    UAV("uav", "UAV OPS");

    private final String id;
    private final String shortLabel;

    MonitorMode(String id, String shortLabel) {
        this.id = id;
        this.shortLabel = shortLabel;
    }

    public String id() {
        return id;
    }

    public String shortLabel() {
        return shortLabel;
    }

    public static MonitorMode byId(String id) {
        if (id == null) {
            return RADAR;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        for (MonitorMode mode : values()) {
            if (mode.id.equals(normalized)) {
                return mode;
            }
        }
        return RADAR;
    }

    public static MonitorMode byOrdinal(int ordinal) {
        MonitorMode[] all = values();
        return (ordinal >= 0 && ordinal < all.length) ? all[ordinal] : RADAR;
    }
}
