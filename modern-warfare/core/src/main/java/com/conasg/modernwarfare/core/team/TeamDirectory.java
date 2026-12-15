package com.conasg.modernwarfare.core.team;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure-Java authoritative directory for persistent teams, roles, invitations, and solo fallbacks.
 * Zero Minecraft dependencies so all membership, authority, and lifecycle rules are unit-tested
 * directly in {@code :modern-warfare:core}.
 */
public final class TeamDirectory {

    /** Default invite lifetime: 10 real-time minutes (12,000 game ticks). */
    public static final long DEFAULT_INVITE_TTL_TICKS = 12_000L;

    /** Result of a mutating team operation. */
    public record OpResult<T>(boolean ok, T value, String error, String replacedSoloTeamId) {
        public static <T> OpResult<T> success(T value) {
            return new OpResult<>(true, value, "", "");
        }

        public static <T> OpResult<T> success(T value, String replacedSoloTeamId) {
            return new OpResult<>(true, value, "", replacedSoloTeamId == null ? "" : replacedSoloTeamId);
        }

        public static <T> OpResult<T> failure(String error) {
            return new OpResult<>(false, null, error == null ? "Failed" : error, "");
        }
    }

    private final Map<String, MutableTeam> teamsById = new LinkedHashMap<>();
    private final Map<UUID, String> playerToTeam = new LinkedHashMap<>();
    private final List<TeamInvite> invites = new ArrayList<>();

    public Collection<TeamRecord> allTeams() {
        List<TeamRecord> out = new ArrayList<>(teamsById.size());
        for (MutableTeam t : teamsById.values()) {
            out.add(t.snapshot());
        }
        return Collections.unmodifiableList(out);
    }

    public List<TeamInvite> allInvites() {
        return Collections.unmodifiableList(new ArrayList<>(invites));
    }

    public Optional<TeamRecord> teamById(String teamId) {
        if (teamId == null || teamId.isBlank()) {
            return Optional.empty();
        }
        MutableTeam t = teamsById.get(teamId);
        return t == null ? Optional.empty() : Optional.of(t.snapshot());
    }

    public Optional<TeamRecord> teamOf(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        String tid = playerToTeam.get(playerId);
        return tid == null ? Optional.empty() : teamById(tid);
    }

    public String teamIdOf(UUID playerId) {
        return playerId == null ? "" : playerToTeam.getOrDefault(playerId, "");
    }

    public boolean sameTeam(UUID a, UUID b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        String ta = playerToTeam.get(a);
        return ta != null && ta.equals(playerToTeam.get(b));
    }

    public Optional<TeamRecord> findByNameOrCallsign(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        String norm = query.trim().toLowerCase(Locale.ROOT);
        for (MutableTeam t : teamsById.values()) {
            if (t.id.equalsIgnoreCase(norm)
                    || t.name.toLowerCase(Locale.ROOT).equals(norm)
                    || t.callsign.toLowerCase(Locale.ROOT).equals(norm)) {
                return Optional.of(t.snapshot());
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the player's current team, creating a persistent personal solo team if they have
     * none yet so singleplayer and fresh players can place devices and survey immediately.
     */
    public TeamRecord ensurePlayerTeam(UUID playerId, String playerName, long gameTick) {
        String existingId = playerToTeam.get(playerId);
        if (existingId != null) {
            MutableTeam existing = teamsById.get(existingId);
            if (existing != null) {
                if (playerName != null && !playerName.isBlank()) {
                    existing.memberNames.put(playerId, playerName);
                }
                return existing.snapshot();
            }
        }
        String id = newTeamId();
        String safeName = (playerName == null || playerName.isBlank()) ? "SOLO" : playerName.trim();
        MutableTeam solo = new MutableTeam(
                id,
                TeamRecord.sanitizeName(safeName),
                TeamRecord.sanitizeCallsign(safeName, "SOLO"),
                TeamColor.CYAN,
                true,
                true,
                gameTick);
        solo.members.put(playerId, TeamRole.LEADER);
        solo.memberNames.put(playerId, safeName);
        teamsById.put(id, solo);
        playerToTeam.put(playerId, id);
        return solo.snapshot();
    }

    /** Refreshes a player's cached display name inside their team record if present. */
    public boolean updatePlayerName(UUID playerId, String playerName) {
        if (playerId == null || playerName == null || playerName.isBlank()) {
            return false;
        }
        String tid = playerToTeam.get(playerId);
        if (tid == null) {
            return false;
        }
        MutableTeam t = teamsById.get(tid);
        if (t == null) {
            return false;
        }
        String prev = t.memberNames.put(playerId, playerName);
        return !playerName.equals(prev);
    }

    /**
     * Creates a named multi-player team. If the creator is currently in their personal solo team,
     * the solo team is replaced and its ID is returned in {@link OpResult#replacedSoloTeamId()} so
     * the caller can migrate any solo-owned devices/maps if desired.
     */
    public OpResult<TeamRecord> createTeam(UUID creatorId, String creatorName, String rawName,
                                           String rawCallsign, TeamColor color, long gameTick) {
        if (creatorId == null) {
            return OpResult.failure("Invalid player");
        }
        String cleanName = TeamRecord.sanitizeName(rawName);
        if (rawName == null || rawName.isBlank()) {
            return OpResult.failure("Team name cannot be empty");
        }
        for (MutableTeam existing : teamsById.values()) {
            if (!existing.solo && existing.name.equalsIgnoreCase(cleanName)) {
                return OpResult.failure("A team named '" + cleanName + "' already exists");
            }
        }

        String currentId = playerToTeam.get(creatorId);
        String replacedSoloId = "";
        if (currentId != null) {
            MutableTeam current = teamsById.get(currentId);
            if (current != null && !current.solo) {
                return OpResult.failure("Leave your current team before creating a new one");
            }
            if (current != null) {
                replacedSoloId = current.id;
                removeMemberInternal(current, creatorId);
            }
        }

        String id = newTeamId();
        String callsign = TeamRecord.sanitizeCallsign(rawCallsign, cleanName);
        MutableTeam created = new MutableTeam(
                id, cleanName, callsign, color == null ? TeamColor.CYAN : color, false, true, gameTick);
        created.members.put(creatorId, TeamRole.LEADER);
        created.memberNames.put(creatorId,
                (creatorName == null || creatorName.isBlank()) ? creatorId.toString().substring(0, 8) : creatorName);
        teamsById.put(id, created);
        playerToTeam.put(creatorId, id);
        return OpResult.success(created.snapshot(), replacedSoloId);
    }

    public OpResult<TeamInvite> invitePlayer(UUID inviterId, String inviterName, UUID targetId, long gameTick) {
        pruneExpiredInvites(gameTick);
        if (inviterId == null || targetId == null) {
            return OpResult.failure("Invalid player");
        }
        if (inviterId.equals(targetId)) {
            return OpResult.failure("You cannot invite yourself");
        }
        String tid = playerToTeam.get(inviterId);
        MutableTeam team = tid == null ? null : teamsById.get(tid);
        if (team == null || team.solo) {
            return OpResult.failure("Create a team first before inviting players");
        }
        TeamRole role = team.members.get(inviterId);
        if (role == null || !role.canInvite()) {
            return OpResult.failure("Only officers and leaders can invite players");
        }
        if (team.members.containsKey(targetId)) {
            return OpResult.failure("That player is already on your team");
        }
        // Replace any existing invite from the same team to the same player.
        invites.removeIf(i -> i.teamId().equals(team.id) && i.targetPlayer().equals(targetId));
        TeamInvite invite = new TeamInvite(
                team.id,
                team.name,
                team.callsign,
                targetId,
                inviterId,
                (inviterName == null || inviterName.isBlank()) ? team.nameOf(inviterId) : inviterName,
                gameTick,
                gameTick + DEFAULT_INVITE_TTL_TICKS);
        invites.add(invite);
        return OpResult.success(invite);
    }

    public List<TeamInvite> pendingInvitesFor(UUID playerId, long gameTick) {
        pruneExpiredInvites(gameTick);
        if (playerId == null) {
            return List.of();
        }
        List<TeamInvite> out = new ArrayList<>();
        for (TeamInvite inv : invites) {
            if (inv.targetPlayer().equals(playerId) && teamsById.containsKey(inv.teamId())) {
                out.add(inv);
            }
        }
        return out;
    }

    public OpResult<TeamRecord> acceptInvite(UUID playerId, String playerName, String teamQuery, long gameTick) {
        pruneExpiredInvites(gameTick);
        if (playerId == null) {
            return OpResult.failure("Invalid player");
        }
        TeamInvite match = findInvite(playerId, teamQuery);
        if (match == null) {
            return OpResult.failure("No pending invite found");
        }
        MutableTeam targetTeam = teamsById.get(match.teamId());
        if (targetTeam == null) {
            invites.remove(match);
            return OpResult.failure("That team no longer exists");
        }

        String currentId = playerToTeam.get(playerId);
        String replacedSoloId = "";
        if (currentId != null) {
            MutableTeam current = teamsById.get(currentId);
            if (current != null && current.id.equals(targetTeam.id)) {
                invites.remove(match);
                return OpResult.failure("Already in that team");
            }
            if (current != null && !current.solo) {
                return OpResult.failure("Leave your current team before accepting an invite");
            }
            if (current != null) {
                replacedSoloId = current.id;
                removeMemberInternal(current, playerId);
            }
        }

        invites.removeIf(i -> i.targetPlayer().equals(playerId) && i.teamId().equals(targetTeam.id));
        targetTeam.members.put(playerId, TeamRole.MEMBER);
        targetTeam.memberNames.put(playerId,
                (playerName == null || playerName.isBlank()) ? playerId.toString().substring(0, 8) : playerName);
        playerToTeam.put(playerId, targetTeam.id);
        return OpResult.success(targetTeam.snapshot(), replacedSoloId);
    }

    public OpResult<Void> declineInvite(UUID playerId, String teamQuery, long gameTick) {
        pruneExpiredInvites(gameTick);
        TeamInvite match = findInvite(playerId, teamQuery);
        if (match == null) {
            return OpResult.failure("No pending invite found");
        }
        invites.remove(match);
        return OpResult.success(null);
    }

    public OpResult<TeamRecord> leaveTeam(UUID playerId, String playerName, long gameTick) {
        if (playerId == null) {
            return OpResult.failure("Invalid player");
        }
        String tid = playerToTeam.get(playerId);
        MutableTeam team = tid == null ? null : teamsById.get(tid);
        if (team == null || team.solo) {
            return OpResult.failure("You are not in a multi-player team");
        }
        removeMemberInternal(team, playerId);
        TeamRecord solo = ensurePlayerTeam(playerId, playerName, gameTick);
        return OpResult.success(solo);
    }

    public OpResult<TeamRecord> kickMember(UUID actorId, UUID targetId, String targetName, long gameTick) {
        if (actorId == null || targetId == null) {
            return OpResult.failure("Invalid player");
        }
        if (actorId.equals(targetId)) {
            return OpResult.failure("Use leave to exit your own team");
        }
        String tid = playerToTeam.get(actorId);
        MutableTeam team = tid == null ? null : teamsById.get(tid);
        if (team == null || team.solo) {
            return OpResult.failure("You are not in a team");
        }
        TeamRole actorRole = team.members.get(actorId);
        TeamRole targetRole = team.members.get(targetId);
        if (targetRole == null) {
            return OpResult.failure("Player is not on your team");
        }
        if (actorRole == null || !actorRole.canKick(targetRole)) {
            return OpResult.failure("Insufficient rank to kick that member");
        }
        String cachedName = targetName != null && !targetName.isBlank() ? targetName : team.nameOf(targetId);
        removeMemberInternal(team, targetId);
        ensurePlayerTeam(targetId, cachedName, gameTick);
        return OpResult.success(team.snapshot());
    }

    public OpResult<TeamRecord> setRole(UUID actorId, UUID targetId, TeamRole newRole) {
        if (actorId == null || targetId == null || newRole == null) {
            return OpResult.failure("Invalid arguments");
        }
        String tid = playerToTeam.get(actorId);
        MutableTeam team = tid == null ? null : teamsById.get(tid);
        if (team == null || team.solo) {
            return OpResult.failure("You are not in a team");
        }
        TeamRole actorRole = team.members.get(actorId);
        if (actorRole == null || !actorRole.canChangeRoles()) {
            return OpResult.failure("Only the team leader can change roles");
        }
        if (!team.members.containsKey(targetId)) {
            return OpResult.failure("Player is not on your team");
        }
        if (actorId.equals(targetId)) {
            return OpResult.failure("Transfer leadership to another member instead");
        }
        if (newRole == TeamRole.LEADER) {
            team.members.put(actorId, TeamRole.OFFICER);
            team.members.put(targetId, TeamRole.LEADER);
        } else {
            team.members.put(targetId, newRole);
        }
        return OpResult.success(team.snapshot());
    }

    public OpResult<TeamRecord> updateSettings(UUID actorId, String name, String callsign,
                                               TeamColor color, boolean friendlyFire) {
        String tid = playerToTeam.get(actorId);
        MutableTeam team = tid == null ? null : teamsById.get(tid);
        if (team == null) {
            return OpResult.failure("You are not in a team");
        }
        TeamRole role = team.members.get(actorId);
        if (role == null || !role.canManageSettings()) {
            return OpResult.failure("Only the team leader can edit team settings");
        }
        if (name != null && !name.isBlank()) {
            String cleanName = TeamRecord.sanitizeName(name);
            for (MutableTeam other : teamsById.values()) {
                if (other != team && !other.solo && other.name.equalsIgnoreCase(cleanName)) {
                    return OpResult.failure("A team named '" + cleanName + "' already exists");
                }
            }
            team.name = cleanName;
        }
        if (callsign != null && !callsign.isBlank()) {
            team.callsign = TeamRecord.sanitizeCallsign(callsign, team.name);
        }
        if (color != null) {
            team.color = color;
        }
        team.friendlyFire = friendlyFire;
        return OpResult.success(team.snapshot());
    }

    /** Restores persisted teams and invites (used by {@code TeamSavedData}). */
    public void loadAll(Collection<TeamRecord> records, Collection<TeamInvite> savedInvites) {
        teamsById.clear();
        playerToTeam.clear();
        invites.clear();
        if (records != null) {
            for (TeamRecord rec : records) {
                MutableTeam mt = new MutableTeam(
                        rec.id(), rec.name(), rec.callsign(), rec.color(),
                        rec.solo(), rec.friendlyFire(), rec.createdTick());
                mt.members.putAll(rec.members());
                mt.memberNames.putAll(rec.memberNames());
                teamsById.put(mt.id, mt);
                for (UUID member : mt.members.keySet()) {
                    playerToTeam.put(member, mt.id);
                }
            }
        }
        if (savedInvites != null) {
            for (TeamInvite inv : savedInvites) {
                if (teamsById.containsKey(inv.teamId())) {
                    invites.add(inv);
                }
            }
        }
    }

    public boolean pruneExpiredInvites(long gameTick) {
        return invites.removeIf(inv -> inv.isExpired(gameTick) || !teamsById.containsKey(inv.teamId()));
    }

    private TeamInvite findInvite(UUID playerId, String teamQuery) {
        if (teamQuery == null || teamQuery.isBlank()) {
            // If omitted, return the most recent invite for convenience.
            TeamInvite latest = null;
            for (TeamInvite inv : invites) {
                if (inv.targetPlayer().equals(playerId)) {
                    if (latest == null || inv.createdTick() >= latest.createdTick()) {
                        latest = inv;
                    }
                }
            }
            return latest;
        }
        String norm = teamQuery.trim().toLowerCase(Locale.ROOT);
        for (TeamInvite inv : invites) {
            if (inv.targetPlayer().equals(playerId)
                    && (inv.teamId().equalsIgnoreCase(norm)
                    || inv.teamName().toLowerCase(Locale.ROOT).equals(norm)
                    || inv.teamCallsign().toLowerCase(Locale.ROOT).equals(norm))) {
                return inv;
            }
        }
        return null;
    }

    private void removeMemberInternal(MutableTeam team, UUID memberId) {
        TeamRole removedRole = team.members.remove(memberId);
        team.memberNames.remove(memberId);
        playerToTeam.remove(memberId);
        if (team.members.isEmpty()) {
            teamsById.remove(team.id);
            invites.removeIf(inv -> inv.teamId().equals(team.id));
            return;
        }
        if (removedRole == TeamRole.LEADER) {
            // Auto-promote highest-ranking remaining member (OFFICER before MEMBER).
            UUID successor = team.members.entrySet().stream()
                    .max(Comparator.comparingInt(e -> e.getValue().rank()))
                    .map(Map.Entry::getKey)
                    .orElse(null);
            if (successor != null) {
                team.members.put(successor, TeamRole.LEADER);
            }
        }
    }

    private static String newTeamId() {
        return "t_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private static final class MutableTeam {
        final String id;
        String name;
        String callsign;
        TeamColor color;
        final boolean solo;
        boolean friendlyFire;
        final long createdTick;
        final Map<UUID, TeamRole> members = new LinkedHashMap<>();
        final Map<UUID, String> memberNames = new LinkedHashMap<>();

        MutableTeam(String id, String name, String callsign, TeamColor color,
                    boolean solo, boolean friendlyFire, long createdTick) {
            this.id = id;
            this.name = name;
            this.callsign = callsign;
            this.color = color;
            this.solo = solo;
            this.friendlyFire = friendlyFire;
            this.createdTick = createdTick;
        }

        String nameOf(UUID pid) {
            return memberNames.getOrDefault(pid, pid.toString().substring(0, 8));
        }

        TeamRecord snapshot() {
            return new TeamRecord(id, name, callsign, color, solo, friendlyFire, members, memberNames, createdTick);
        }
    }
}
