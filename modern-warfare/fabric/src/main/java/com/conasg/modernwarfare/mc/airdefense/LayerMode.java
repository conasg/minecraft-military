package com.conasg.modernwarfare.mc.airdefense;

import java.util.Locale;

/** Per-weapon-layer (and per-site override) fire authority mode. */
public enum LayerMode {
    /** Automatically fires under {@link FireDoctrine#FREE}, and obeys operator ENGAGE orders. */
    AUTO("auto", "AUTO"),
    /** Never fires automatically; only fires when explicitly ordered from the console. */
    MANUAL("manual", "MAN"),
    /** Disabled: will not fire automatically or on ENGAGE ALL. */
    OFF("off", "OFF");

    private final String id;
    private final String shortLabel;

    LayerMode(String id, String shortLabel) {
        this.id = id;
        this.shortLabel = shortLabel;
    }

    public String id() {
        return id;
    }

    public String shortLabel() {
        return shortLabel;
    }

    public LayerMode next() {
        LayerMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static LayerMode byId(String id) {
        if (id == null) {
            return AUTO;
        }
        String norm = id.toLowerCase(Locale.ROOT);
        for (LayerMode m : values()) {
            if (m.id.equals(norm)) {
                return m;
            }
        }
        return AUTO;
    }

    public static LayerMode byOrdinal(int ord) {
        LayerMode[] all = values();
        return (ord >= 0 && ord < all.length) ? all[ord] : AUTO;
    }
}
