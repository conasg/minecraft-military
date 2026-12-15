package com.conasg.modernwarfare.core.team;

import java.util.Locale;

/** Command authority inside a team. */
public enum TeamRole {
    LEADER(2),
    OFFICER(1),
    MEMBER(0);

    private final int rank;

    TeamRole(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    public boolean canInvite() {
        return rank >= OFFICER.rank;
    }

    public boolean canKick(TeamRole target) {
        return target != null && this.rank > target.rank;
    }

    public boolean canManageSettings() {
        return this == LEADER;
    }

    public boolean canChangeRoles() {
        return this == LEADER;
    }

    public static TeamRole byName(String raw) {
        if (raw == null || raw.isBlank()) {
            return MEMBER;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return MEMBER;
        }
    }
}
