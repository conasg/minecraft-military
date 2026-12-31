package com.conasg.modernwarfare.core.uniform;

import java.util.Locale;

/** The camouflage of uniforms and vehicles. {@code camo_kit.py} paints them, under the same names. */
public enum CamoPattern {
    WOODLAND,
    DESERT,
    ARCTIC;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Woodland for anything unknown. */
    public static CamoPattern byId(String id) {
        for (CamoPattern pattern : values()) {
            if (pattern.id().equals(id)) {
                return pattern;
            }
        }
        return WOODLAND;
    }
}
