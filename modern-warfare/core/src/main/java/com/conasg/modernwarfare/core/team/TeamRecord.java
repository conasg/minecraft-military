package com.conasg.modernwarfare.core.team;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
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
        boolean nameTags,
        Map<UUID, TeamRank> members,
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

    /** Null for somebody who is not in the team. */
    public TeamRank rankOf(UUID playerId) {
        return members.get(playerId);
    }

    /** The one general of the team. */
    public boolean isCommander(UUID playerId) {
        return playerId != null && rankOf(playerId) == TeamRank.GENERAL;
    }

    /** Who takes over if the general leaves: the highest rank, and among equals whoever has been here longest. */
    public Optional<UUID> nextGeneral() {
        return members.entrySet().stream().filter(e -> e.getValue() != TeamRank.GENERAL)
                .reduce((a, b) -> b.getValue().outranks(a.getValue()) ? b : a).map(Map.Entry::getKey);
    }

    public boolean mayInvite(UUID playerId) {
        return !solo && hasMember(playerId) && rankOf(playerId).isOfficer();
    }

    public boolean mayRemove(UUID playerId, UUID other) {
        return hasMember(playerId) && hasMember(other) && rankOf(playerId).isOfficer() && rankOf(playerId).outranks(rankOf(other));
    }

    /** Only the commander gives ranks, and only to others. Making somebody else the general hands the team over to them. */
    public boolean mayRank(UUID playerId, UUID other) {
        return isCommander(playerId) && hasMember(other) && !playerId.equals(other);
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
        return cleaned.isEmpty() ? "TEAM" : cleaned;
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
