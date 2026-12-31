package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamDirectory;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

/**
 * Player-accessible team commands: {@code /mw team <info|create|invite|accept|decline|leave|kick|promote|demote|list>}.
 */
public final class TeamCommand {

    private TeamCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> teamBranch = buildTeamBranch();
            dispatcher.register(Commands.literal("mw").then(teamBranch));
        });
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildTeamBranch() {
        return Commands.literal("team")
                .executes(TeamCommand::info)
                .then(Commands.literal("info").executes(TeamCommand::info))
                .then(Commands.literal("list").executes(TeamCommand::listTeams))
                .then(Commands.literal("create")
                        .then(Commands.argument("name", StringArgumentType.string())
                                .executes(ctx -> create(ctx,
                                        StringArgumentType.getString(ctx, "name"), "", "cyan"))
                                .then(Commands.argument("callsign", StringArgumentType.word())
                                        .executes(ctx -> create(ctx,
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "callsign"), "cyan"))
                                        .then(Commands.argument("color", StringArgumentType.word())
                                                .executes(ctx -> create(ctx,
                                                        StringArgumentType.getString(ctx, "name"),
                                                        StringArgumentType.getString(ctx, "callsign"),
                                                        StringArgumentType.getString(ctx, "color")))))))
                .then(Commands.literal("invite")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(TeamCommand::invite)))
                .then(Commands.literal("accept")
                        .executes(ctx -> accept(ctx, ""))
                        .then(Commands.argument("team", StringArgumentType.greedyString())
                                .executes(ctx -> accept(ctx, StringArgumentType.getString(ctx, "team")))))
                .then(Commands.literal("decline")
                        .executes(ctx -> decline(ctx, ""))
                        .then(Commands.argument("team", StringArgumentType.greedyString())
                                .executes(ctx -> decline(ctx, StringArgumentType.getString(ctx, "team")))))
                .then(Commands.literal("leave").executes(TeamCommand::leave))
                .then(Commands.literal("kick")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(TeamCommand::kick)))
                .then(Commands.literal("promote")
                        .then(member().executes(ctx -> changeRank(ctx, TeamRank::above))))
                .then(Commands.literal("demote")
                        .then(member().executes(ctx -> changeRank(ctx, TeamRank::below))))
                .then(Commands.literal("rank")
                        .then(member().then(Commands.argument("rank", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(TeamRank.values()).map(r -> r.name().toLowerCase(Locale.ROOT)), builder))
                                .executes(TeamCommand::giveRank))));
    }

    /** Anybody in the team, also those who are offline. */
    private static RequiredArgumentBuilder<CommandSourceStack, String> member() {
        return Commands.argument("player", StringArgumentType.word()).suggests((ctx, builder) -> {
            ServerPlayer player = ctx.getSource().getPlayer();
            return player == null ? builder.buildFuture()
                    : SharedSuggestionProvider.suggest(TeamManager.ensurePlayerTeam(player).memberNames().values(), builder);
        });
    }

    private static int info(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = player.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        TeamDirectory dir = data.directory();
        long tick = server.overworld().getGameTime();
        TeamRecord team = TeamManager.ensurePlayerTeam(player);
        ChatFormatting col = VanillaTeamMirror.chatColor(team.color());

        ctx.getSource().sendSuccess(() -> Component.literal(
                (team.solo() ? "[SOLO] " : "[" + team.callsign() + "] ") + team.name()
                        + " (" + team.memberCount() + " member" + (team.memberCount() == 1 ? "" : "s")
                        + ", FF: " + (team.friendlyFire() ? "ON" : "OFF") + ")").withStyle(col), false);
        for (var entry : team.members().entrySet()) {
            String line = "  - " + entry.getValue().title() + " " + team.nameOf(entry.getKey());
            ctx.getSource().sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.GRAY), false);
        }
        List<TeamInvite> pending = dir.pendingInvitesFor(player.getUUID(), tick);
        if (!pending.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "Pending invites (" + pending.size() + "): "
                            + pending.stream().map(i -> "[" + i.teamCallsign() + "] " + i.teamName())
                            .reduce((a, b) -> a + ", " + b).orElse("")).withStyle(ChatFormatting.YELLOW), false);
        }
        return 1;
    }

    private static int listTeams(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        TeamDirectory dir = TeamSavedData.get(server).directory();
        List<TeamRecord> teams = dir.allTeams().stream().filter(t -> !t.solo()).toList();
        if (teams.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("No multi-player teams formed yet.")
                    .withStyle(ChatFormatting.GRAY), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Active Teams (" + teams.size() + "):"), false);
        for (TeamRecord t : teams) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "  [" + t.callsign() + "] " + t.name() + " — " + t.memberCount() + " member(s)")
                    .withStyle(VanillaTeamMirror.chatColor(t.color())), false);
        }
        return teams.size();
    }

    private static int create(CommandContext<CommandSourceStack> ctx, String name, String callsign, String colorId)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = player.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        var res = data.directory().createTeam(
                player.getUUID(), player.getName().getString(), name, callsign, TeamColor.byId(colorId),
                server.overworld().getGameTime());
        TeamManager.finishMutation(server, data, player, res.ok(),
                res.ok() ? "Created team [" + res.value().callsign() + "] " + res.value().name() : res.error());
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Created team [" + res.value().callsign() + "] " + res.value().name())
                .withStyle(VanillaTeamMirror.chatColor(res.value().color())), false);
        return 1;
    }

    private static int invite(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer actor = ctx.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        MinecraftServer server = actor.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        var res = data.directory().invitePlayer(
                actor.getUUID(), actor.getName().getString(), target.getUUID(), server.overworld().getGameTime());
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        TeamInvite inv = res.value();
        target.sendSystemMessage(Component.literal(
                "[MW TEAM] " + inv.inviterName() + " invited you to [" + inv.teamCallsign() + "] "
                        + inv.teamName() + " — press [")
                .append(Component.keybind("key.modern_warfare.tactical_workspace"))
                .append("] and open the TEAM tab, or run /mw team accept")
                .withStyle(ChatFormatting.AQUA));
        TeamManager.finishMutation(server, data, actor, true, "Invited " + target.getName().getString());
        ctx.getSource().sendSuccess(() -> Component.literal("Invited " + target.getName().getString()), false);
        return 1;
    }

    private static int accept(CommandContext<CommandSourceStack> ctx, String query) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = player.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        var res = data.directory().acceptInvite(
                player.getUUID(), player.getName().getString(), query, server.overworld().getGameTime());
        TeamManager.finishMutation(server, data, player, res.ok(),
                res.ok() ? "Joined [" + res.value().callsign() + "] " + res.value().name() : res.error());
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Joined [" + res.value().callsign() + "] " + res.value().name())
                .withStyle(VanillaTeamMirror.chatColor(res.value().color())), false);
        return 1;
    }

    private static int decline(CommandContext<CommandSourceStack> ctx, String query) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = player.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        var res = data.directory().declineInvite(player.getUUID(), query, server.overworld().getGameTime());
        TeamManager.finishMutation(server, data, player, res.ok(),
                res.ok() ? "Declined invitation" : res.error());
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Declined invitation."), false);
        return 1;
    }

    private static int leave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = player.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        var res = data.directory().leaveTeam(
                player.getUUID(), player.getName().getString(), server.overworld().getGameTime());
        TeamManager.finishMutation(server, data, player, res.ok(),
                res.ok() ? "Left team" : res.error());
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Left the team."), false);
        return 1;
    }

    private static int kick(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer actor = ctx.getSource().getPlayerOrException();
        String targetName = StringArgumentType.getString(ctx, "player");
        MinecraftServer server = actor.level().getServer();
        TeamSavedData data = TeamSavedData.get(server);
        TeamRecord team = TeamManager.ensurePlayerTeam(actor);
        UUID targetId = resolveMemberByName(team, targetName);
        if (targetId == null) {
            ctx.getSource().sendFailure(Component.literal("No teammate named '" + targetName + "'"));
            return 0;
        }
        var res = data.directory().kickMember(actor.getUUID(), targetId, targetName, server.overworld().getGameTime());
        TeamManager.finishMutation(server, data, actor, res.ok(),
                res.ok() ? "Removed " + targetName : res.error());
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Removed " + targetName + " from team."), false);
        return 1;
    }

    private static int changeRank(CommandContext<CommandSourceStack> ctx, UnaryOperator<TeamRank> change)
            throws CommandSyntaxException {
        ServerPlayer actor = ctx.getSource().getPlayerOrException();
        return withMember(ctx, id -> {
            TeamRank before = TeamManager.ensurePlayerTeam(actor).rankOf(id);
            TeamRank rank = change.apply(before);
            if (rank == before || rank == TeamRank.GENERAL) { // Nobody should give the team away with a "promote"
                ctx.getSource().sendFailure(Component.literal(rank == before ? "Already a " + rank.title()
                        : "To hand over command, use /mw team rank <player> general"));
                return 0;
            }
            return report(ctx, TeamManager.setRank(actor, id, rank), team -> team.nameOf(id) + " is now " + rank.title() + ".");
        });
    }

    private static int giveRank(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer actor = ctx.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(ctx, "rank");
        TeamRank rank = TeamRank.byName(name);
        if (!rank.name().equalsIgnoreCase(name) && !rank.abbreviation().equalsIgnoreCase(name)) {
            ctx.getSource().sendFailure(Component.literal("There is no rank '" + name + "'"));
            return 0;
        }
        return withMember(ctx, id -> report(ctx, TeamManager.setRank(actor, id, rank),
                team -> team.nameOf(id) + " is now " + rank.title() + "."));
    }

    private static int withMember(CommandContext<CommandSourceStack> ctx, ToIntFunction<UUID> what) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "player");
        UUID id = resolveMemberByName(TeamManager.ensurePlayerTeam(ctx.getSource().getPlayerOrException()), name);
        if (id == null) {
            ctx.getSource().sendFailure(Component.literal("No teammate named '" + name + "'"));
            return 0;
        }
        return what.applyAsInt(id);
    }

    private static int report(CommandContext<CommandSourceStack> ctx, TeamDirectory.OpResult<TeamRecord> res,
                              Function<TeamRecord, String> done) {
        if (!res.ok()) {
            ctx.getSource().sendFailure(Component.literal(res.error()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(done.apply(res.value())), false);
        return 1;
    }

    private static UUID resolveMemberByName(TeamRecord team, String name) {
        for (UUID pid : team.members().keySet()) {
            if (team.nameOf(pid).equalsIgnoreCase(name)) {
                return pid;
            }
        }
        return null;
    }
}
