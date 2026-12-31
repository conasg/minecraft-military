package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamDirectory;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.mc.emblem.Emblems;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-side facade over {@link TeamSavedData}, {@link VanillaTeamMirror}, and client team sync.
 */
public final class TeamManager {

    private TeamManager() {
    }

    public static void registerEvents() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            TeamSavedData data = TeamSavedData.get(server);
            VanillaTeamMirror.syncAll(server, data.directory());
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            TeamSavedData data = TeamSavedData.get(server);
            long tick = server.overworld().getGameTime();
            data.directory().ensurePlayerTeam(player.getUUID(), player.getName().getString(), tick);
            data.markDirty();
            VanillaTeamMirror.syncAll(server, data.directory());
            // Sync the joining player directly (getPlayers() may not contain them yet during JOIN)
            syncPlayer(server, player, "", false);
            syncAllOnline(server, "", false);
            // Also re-sync on the very next server tick once play connection is 100% settled
            server.execute(() -> {
                if (!player.hasDisconnected()) {
                    syncPlayer(server, player, "", false);
                }
            });
        });
    }

    public static TeamRecord ensurePlayerTeam(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        long tick = server.overworld().getGameTime();
        boolean hadTeam = data.directory().teamOf(player.getUUID()).isPresent();
        TeamRecord rec = data.directory().ensurePlayerTeam(player.getUUID(), player.getName().getString(), tick);
        if (!hadTeam) {
            data.markDirty();
            VanillaTeamMirror.syncAll(server, data.directory());
        }
        return rec;
    }

    public static String teamIdOf(Player player) {
        if (player instanceof ServerPlayer sp) {
            return ensurePlayerTeam(sp).id();
        }
        return "";
    }

    public static String teamIdOf(ServerLevel level, UUID playerId) {
        return TeamSavedData.get(level).directory().teamIdOf(playerId);
    }

    public static Optional<TeamRecord> teamById(ServerLevel level, String teamId) {
        return TeamSavedData.get(level).directory().teamById(teamId);
    }

    public static Optional<TeamRecord> teamOf(ServerLevel level, UUID playerId) {
        return TeamSavedData.get(level).directory().teamOf(playerId);
    }

    public static boolean sameTeam(ServerLevel level, UUID a, UUID b) {
        return TeamSavedData.get(level).directory().sameTeam(a, b);
    }

    public static String displayCallsign(ServerLevel level, String teamId) {
        if (teamId == null || teamId.isEmpty()) {
            return "";
        }
        return TeamSavedData.get(level).directory().teamById(teamId)
                .map(TeamRecord::callsign)
                .orElse(teamId);
    }

    public static void handleAction(ServerPlayer actor, TeamActionPayload payload) {
        MinecraftServer server = actor.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        TeamDirectory dir = data.directory();
        long tick = server.overworld().getGameTime();
        dir.ensurePlayerTeam(actor.getUUID(), actor.getName().getString(), tick);

        switch (payload.action()) {
            case TeamActionPayload.ACTION_REQUEST_SYNC -> syncPlayer(server, actor, "", false);

            case TeamActionPayload.ACTION_CREATE -> {
                var res = dir.createTeam(
                        actor.getUUID(), actor.getName().getString(),
                        payload.textA(), payload.textB(), TeamColor.byId(payload.textC()), tick);
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Created team [" + res.value().callsign() + "] " + res.value().name() : res.error());
            }

            case TeamActionPayload.ACTION_INVITE -> {
                ServerPlayer target = findOnlinePlayer(server, payload.textA());
                if (target == null) {
                    syncPlayer(server, actor, "Player not found online", true);
                    return;
                }
                var res = dir.invitePlayer(actor.getUUID(), actor.getName().getString(), target.getUUID(), tick);
                if (res.ok()) {
                    data.markDirty();
                    TeamInvite inv = res.value();
                    target.sendSystemMessage(Component.literal(
                            "[MW TEAM] " + inv.inviterName() + " invited you to [" + inv.teamCallsign() + "] "
                                    + inv.teamName() + " — press [")
                            .append(Component.keybind("key.modern_warfare.tactical_workspace"))
                            .append("] and open the TEAM tab, or run /mw team accept")
                            .withStyle(ChatFormatting.AQUA));
                    syncPlayer(server, target, "Invited to [" + inv.teamCallsign() + "] " + inv.teamName(), false);
                }
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Invited " + target.getName().getString() : res.error());
            }

            case TeamActionPayload.ACTION_ACCEPT -> {
                var res = dir.acceptInvite(actor.getUUID(), actor.getName().getString(), payload.textA(), tick);
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Joined [" + res.value().callsign() + "] " + res.value().name() : res.error());
            }

            case TeamActionPayload.ACTION_DECLINE -> {
                var res = dir.declineInvite(actor.getUUID(), payload.textA(), tick);
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Declined invitation" : res.error());
            }

            case TeamActionPayload.ACTION_LEAVE -> {
                var res = dir.leaveTeam(actor.getUUID(), actor.getName().getString(), tick);
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Left the team" : res.error());
            }

            case TeamActionPayload.ACTION_KICK -> {
                UUID targetId = parseUuid(payload.textA());
                if (targetId == null) {
                    syncPlayer(server, actor, "Invalid member", true);
                    return;
                }
                ServerPlayer onlineTarget = server.getPlayerList().getPlayer(targetId);
                String tName = onlineTarget != null ? onlineTarget.getName().getString() : "";
                var res = dir.kickMember(actor.getUUID(), targetId, tName, tick);
                if (res.ok() && onlineTarget != null) {
                    onlineTarget.sendSystemMessage(Component.literal("[MW TEAM] You were removed from your team.")
                            .withStyle(ChatFormatting.RED));
                }
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Removed member" : res.error());
            }

            case TeamActionPayload.ACTION_SET_RANK -> {
                UUID targetId = parseUuid(payload.textA());
                if (targetId == null) {
                    syncPlayer(server, actor, "Invalid member", true);
                    return;
                }
                setRank(actor, targetId, TeamRank.byName(payload.textB()));
            }

            case TeamActionPayload.ACTION_UPDATE_SETTINGS -> {
                var res = dir.updateSettings(
                        actor.getUUID(), payload.textA(), payload.textB(),
                        TeamColor.byId(payload.textC()), payload.flag(), payload.flagB());
                finishMutation(server, data, actor, res.ok(),
                        res.ok() ? "Updated team settings" : res.error());
            }

            default -> syncPlayer(server, actor, "", false);
        }
    }

    /** Gives a team member another rank and tells them. */
    public static TeamDirectory.OpResult<TeamRecord> setRank(ServerPlayer actor, UUID member, TeamRank rank) {
        var data = TeamSavedData.get(actor.level());
        var res = data.directory().setRank(actor.getUUID(), member, rank);
        finishMutation(actor.level().getServer(), data, actor, res.ok(),
                res.ok() ? res.value().nameOf(member) + " is now " + rank.title() : res.error());
        if (res.ok()) {
            tell(actor, member, "[MW TEAM] Your rank is now " + rank.title()
                    + (rank == TeamRank.GENERAL ? ". You command the team." : "."));
        }
        return res;
    }

    private static void tell(ServerPlayer actor, UUID member, String text) {
        ServerPlayer player = member.equals(actor.getUUID()) ? null : actor.level().getServer().getPlayerList().getPlayer(member);
        if (player != null) {
            player.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.AQUA));
        }
    }

    public static void finishMutation(MinecraftServer server, TeamSavedData data, ServerPlayer actor,
                                      boolean ok, String message) {
        if (ok) {
            data.markDirty();
            VanillaTeamMirror.syncAll(server, data.directory());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                boolean isActor = p.getUUID().equals(actor.getUUID());
                syncPlayer(server, p, isActor ? message : "", false);
            }
        } else {
            syncPlayer(server, actor, message, true);
        }
    }

    public static void syncAllOnline(MinecraftServer server, String statusMessage, boolean statusError) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            syncPlayer(server, p, statusMessage, statusError);
        }
    }

    public static void syncPlayer(MinecraftServer server, ServerPlayer player, String statusMessage, boolean statusError) {
        TeamSavedData data = TeamSavedData.get(server);
        TeamDirectory dir = data.directory();
        long tick = server.overworld().getGameTime();
        TeamRecord team = dir.ensurePlayerTeam(player.getUUID(), player.getName().getString(), tick);
        List<TeamInvite> invites = dir.pendingInvitesFor(player.getUUID(), tick);
        List<TeamSyncPayload.Candidate> candidates = new ArrayList<>();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (!other.getUUID().equals(player.getUUID()) && !team.hasMember(other.getUUID())) {
                String cs = dir.teamOf(other.getUUID())
                        .filter(t -> !t.solo())
                        .map(TeamRecord::callsign)
                        .orElse("SOLO");
                candidates.add(new TeamSyncPayload.Candidate(other.getUUID(), other.getName().getString(), cs));
            }
        }
        ModernWarfareNetwork.sendToPlayer(player,
                new TeamSyncPayload(team, invites, candidates, statusMessage, statusError));
        Emblems.tell(server, player);
    }

    private static ServerPlayer findOnlinePlayer(MinecraftServer server, String uuidOrName) {
        if (uuidOrName == null || uuidOrName.isBlank()) {
            return null;
        }
        UUID parsed = parseUuid(uuidOrName);
        if (parsed != null) {
            return server.getPlayerList().getPlayer(parsed);
        }
        return server.getPlayerList().getPlayerByName(uuidOrName.trim());
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
