package com.conasg.modernwarfare.core.team;

import java.util.Locale;

/**
 * Tactical team colors aligned with the CRT phosphor palette and vanilla scoreboard colors.
 */
public enum TeamColor {
    CYAN("cyan", 0xFF33DDFF, "aqua"),
    GREEN("green", 0xFF33FF66, "green"),
    AMBER("amber", 0xFFFFB020, "gold"),
    RED("red", 0xFFFF4848, "red"),
    BLUE("blue", 0xFF4D94FF, "blue"),
    PURPLE("purple", 0xFFC866FF, "light_purple"),
    WHITE("white", 0xFFE6F4EA, "white"),
    YELLOW("yellow", 0xFFFFE04D, "yellow");

    private final String id;
    private final int argb;
    private final String vanillaName;

    TeamColor(String id, int argb, String vanillaName) {
        this.id = id;
        this.argb = argb;
        this.vanillaName = vanillaName;
    }

    public String id() {
        return id;
    }

    public int argb() {
        return argb;
    }

    /** Vanilla {@code ChatFormatting} color name for silent {@code PlayerTeam} mirroring. */
    public String vanillaName() {
        return vanillaName;
    }

    public TeamColor next() {
        TeamColor[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static TeamColor byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return CYAN;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (TeamColor c : values()) {
            if (c.id.equals(norm) || c.vanillaName.equals(norm)) {
                return c;
            }
        }
        return CYAN;
    }
}
