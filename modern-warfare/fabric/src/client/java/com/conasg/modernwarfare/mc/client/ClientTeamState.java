package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.team.TeamSyncPayload;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Client-side cache of the local player's team, pending invites, and online invite candidates. */
public final class ClientTeamState {

    @Nullable
    private static TeamRecord team;
    private static String fallbackTeamId = "";
    private static List<TeamInvite> invites = List.of();
    private static List<TeamSyncPayload.Candidate> candidates = List.of();
    private static String statusMessage = "";
    private static boolean statusError;
    private static long statusTimestampMs;

    private ClientTeamState() {
    }

    public static void apply(TeamSyncPayload payload) {
        team = payload.team();
        if (team != null && !team.id().isEmpty()) {
            fallbackTeamId = team.id();
        }
        invites = List.copyOf(payload.invites());
        candidates = List.copyOf(payload.onlineCandidates());
        if (payload.statusMessage() != null && !payload.statusMessage().isEmpty()) {
            statusMessage = payload.statusMessage();
            statusError = payload.statusError();
            statusTimestampMs = System.currentTimeMillis();
        }
    }

    /** Shows a message on the team page that this game has thought of itself. */
    public static void say(String message, boolean error) {
        statusMessage = message;
        statusError = error;
        statusTimestampMs = System.currentTimeMillis();
    }

    /** Records teamId observed on incoming map/overlay packets so rendering never stalls before TeamSync arrives. */
    public static void observeTeamId(String observedTeamId) {
        if (observedTeamId != null && !observedTeamId.isEmpty() && team == null) {
            fallbackTeamId = observedTeamId;
        }
    }

    public static void clear() {
        team = null;
        fallbackTeamId = "";
        invites = List.of();
        candidates = List.of();
        statusMessage = "";
        statusError = false;
        statusTimestampMs = 0L;
    }

    @Nullable
    public static TeamRecord team() {
        return team;
    }

    public static String teamId() {
        if (team != null && !team.id().isEmpty()) {
            return team.id();
        }
        return fallbackTeamId;
    }

    public static List<TeamInvite> invites() {
        return invites;
    }

    public static List<TeamSyncPayload.Candidate> candidates() {
        return candidates;
    }

    public static String statusMessage() {
        if (System.currentTimeMillis() - statusTimestampMs > 8000L) {
            return "";
        }
        return statusMessage;
    }

    public static boolean statusError() {
        return statusError;
    }
}
