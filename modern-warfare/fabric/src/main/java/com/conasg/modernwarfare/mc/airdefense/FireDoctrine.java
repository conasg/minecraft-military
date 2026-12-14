package com.conasg.modernwarfare.mc.airdefense;

import java.util.Locale;

/**
 * NATO-style global Weapons Control Status (WCS) governing how an air-defence installation
 * engages hostile tracks.
 */
public enum FireDoctrine {
    /** Automatic engagement by any weapon layer set to {@link LayerMode#AUTO}. */
    FREE("free", "WPN FREE"),
    /** Semi-automatic: track & warn, firing only when operator orders ENGAGE / ENGAGE ALL. */
    TIGHT("tight", "WPN TIGHT"),
    /** Safe: track only; no defensive launches permitted. */
    HOLD("hold", "WPN HOLD");

    private final String id;
    private final String label;

    FireDoctrine(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public static FireDoctrine byId(String id) {
        if (id == null) {
            return FREE;
        }
        String norm = id.toLowerCase(Locale.ROOT);
        for (FireDoctrine d : values()) {
            if (d.id.equals(norm)) {
                return d;
            }
        }
        return FREE;
    }

    public static FireDoctrine byOrdinal(int ord) {
        FireDoctrine[] all = values();
        return (ord >= 0 && ord < all.length) ? all[ord] : FREE;
    }
}
