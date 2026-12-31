package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamDirectory;
import com.conasg.modernwarfare.core.team.TeamRecord;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Silently mirrors {@link TeamDirectory} membership and colors one-way into vanilla Minecraft
 * {@link PlayerTeam}s without touching any scoreboard display slot (so no scoreboard HUD appears).
 * Provides free interoperability with {@code @a[team=...]}, nameplate colors, and friendly-fire flags.
 */
public final class VanillaTeamMirror {

    private static final String PREFIX = "mw_";

    private VanillaTeamMirror() {
    }

    public static void syncAll(MinecraftServer server, TeamDirectory directory) {
        ServerScoreboard scoreboard = server.getScoreboard();
        Set<String> activeVanillaNames = new HashSet<>();
        boolean moved = false;

        for (TeamRecord rec : directory.allTeams()) {
            String vanillaName = rec.vanillaScoreboardName();
            activeVanillaNames.add(vanillaName);
            PlayerTeam pt = scoreboard.getPlayerTeam(vanillaName);
            if (pt == null) {
                pt = scoreboard.addPlayerTeam(vanillaName);
            }
            // Each of these tells every player, even if nothing changed, and this runs whenever somebody joins
            update(pt.getDisplayName(), Component.literal(rec.name()), pt::setDisplayName);
            update(pt.getColor(), Optional.of(vanillaTeamColor(rec.color())), pt::setColor);
            update(pt.isAllowFriendlyFire(), rec.friendlyFire(), pt::setAllowFriendlyFire);
            // Nobody ever sees the name of somebody who is not in their team
            update(pt.getNameTagVisibility(), rec.nameTags() ? Team.Visibility.HIDE_FOR_OTHER_TEAMS : Team.Visibility.NEVER,
                    pt::setNameTagVisibility);
            update(pt.getPlayerPrefix(), rec.solo()
                    ? Component.empty()
                    : Component.literal("[" + rec.callsign() + "] ").withStyle(chatColor(rec.color())), pt::setPlayerPrefix);

            Set<String> desiredNames = new HashSet<>();
            for (UUID memberId : rec.members().keySet()) {
                String playerName = rec.nameOf(memberId);
                if (!playerName.isEmpty()) {
                    desiredNames.add(playerName);
                    if (!pt.getPlayers().contains(playerName)) {
                        scoreboard.addPlayerToTeam(playerName, pt);
                        moved = true;
                    }
                }
            }
            for (String existing : Set.copyOf(pt.getPlayers())) {
                if (!desiredNames.contains(existing)) {
                    scoreboard.removePlayerFromTeam(existing, pt);
                    moved = true;
                }
            }
        }

        // Remove stale mw_* scoreboard teams that no longer exist in TeamDirectory.
        for (PlayerTeam pt : Set.copyOf(scoreboard.getPlayerTeams())) {
            if (pt.getName().startsWith(PREFIX) && !activeVanillaNames.contains(pt.getName())) {
                scoreboard.removePlayerTeam(pt);
                moved = true;
            }
        }
        if (moved) {
            // The game only renews who sees somebody that changed team, not whom they see themselves
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.level().getWaypointManager().remakeConnections(player);
            }
        }
    }

    public static boolean areTeammates(Player a, Player b) {
        PlayerTeam team = a.getTeam();
        return team != null && team == b.getTeam();
    }

    private static <T> void update(T now, T wanted, Consumer<T> set) {
        if (!now.equals(wanted)) {
            set.accept(wanted);
        }
    }

    public static net.minecraft.world.scores.TeamColor vanillaTeamColor(TeamColor color) {
        if (color == null) {
            return net.minecraft.world.scores.TeamColor.AQUA;
        }
        return switch (color) {
            case CYAN -> net.minecraft.world.scores.TeamColor.AQUA;
            case GREEN -> net.minecraft.world.scores.TeamColor.GREEN;
            case AMBER -> net.minecraft.world.scores.TeamColor.GOLD;
            case RED -> net.minecraft.world.scores.TeamColor.RED;
            case BLUE -> net.minecraft.world.scores.TeamColor.BLUE;
            case PURPLE -> net.minecraft.world.scores.TeamColor.LIGHT_PURPLE;
            case WHITE -> net.minecraft.world.scores.TeamColor.WHITE;
            case YELLOW -> net.minecraft.world.scores.TeamColor.YELLOW;
        };
    }

    public static ChatFormatting chatColor(TeamColor color) {
        if (color == null) {
            return ChatFormatting.AQUA;
        }
        return switch (color) {
            case CYAN -> ChatFormatting.AQUA;
            case GREEN -> ChatFormatting.GREEN;
            case AMBER -> ChatFormatting.GOLD;
            case RED -> ChatFormatting.RED;
            case BLUE -> ChatFormatting.BLUE;
            case PURPLE -> ChatFormatting.LIGHT_PURPLE;
            case WHITE -> ChatFormatting.WHITE;
            case YELLOW -> ChatFormatting.YELLOW;
        };
    }
}
