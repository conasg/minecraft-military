package com.conasg.modernwarfare.core.team;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable snapshot of a persistent Modern Warfare team.
 */
public record TeamRecord(
        String id,
        String name,
        String callsign,
        TeamColor color,
        boolean solo,
        boolean friendlyFire,
        Map<UUID, TeamRole> members,
        Map<UUID, String> memberNames,
        long createdTick
) {
    public static final int MAX_NAME_LEN = 24;
    public static final int MAX_CALLSIGN_LEN = 6;

    public TeamRecord {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Team id cannot be blank");
        }
        name = sanitizeName(name);
        callsign = sanitizeCallsign(callsign, name);
        color = color == null ? TeamColor.CYAN : color;
        members = members == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(members));
        memberNames = memberNames == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(memberNames));
    }

    public boolean hasMember(UUID playerId) {
        return playerId != null && members.containsKey(playerId);
    }

    public TeamRole roleOf(UUID playerId) {
        return members.get(playerId);
    }

    public String nameOf(UUID playerId) {
        return memberNames.getOrDefault(playerId, playerId.toString().substring(0, 8));
    }

    public int memberCount() {
        return members.size();
    }

    /** Deterministic vanilla scoreboard team name (max 16 chars in older protocols, safe & unique). */
    public String vanillaScoreboardName() {
        String clean = id.replaceAll("[^a-zA-Z0-9_]", "");
        String suffix = clean.length() > 12 ? clean.substring(0, 12) : clean;
        return "mw_" + suffix;
    }

    public static String sanitizeName(String raw) {
        String cleaned = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (cleaned.length() > MAX_NAME_LEN) {
            cleaned = cleaned.substring(0, MAX_NAME_LEN).trim();
        }
        return cleaned.isEmpty() ? "TASK FORCE" : cleaned;
    }

    public static String sanitizeCallsign(String raw, String fallbackName) {
        String base = (raw == null || raw.isBlank()) ? fallbackName : raw;
        StringBuilder sb = new StringBuilder();
        if (base != null) {
            for (int i = 0; i < base.length() && sb.length() < MAX_CALLSIGN_LEN; i++) {
                char ch = base.charAt(i);
                if (Character.isLetterOrDigit(ch) || ch == '-') {
                    sb.append(Character.toUpperCase(ch));
                }
            }
        }
        return sb.isEmpty() ? "UNIT" : sb.toString();
    }
}
