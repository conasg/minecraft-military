package com.conasg.modernwarfare.mc.emblem;

import com.conasg.modernengineering.core.PacketRateLimiter;
import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemBook;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.team.TeamSavedData;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The server's side of flags and symbols: only a General changes their team's, everybody hears of it, and a game that does
 * not know a picture yet asks for it. Whatever shows a flag must remember the team and not the picture.
 */
public final class Emblems {
    private static final Logger LOGGER = LoggerFactory.getLogger(Emblems.class);
    private static final int MOST_OFFERS = 200;
    /** Changing one is rare, asking for many is what every game does once. */
    private static final PacketRateLimiter<UUID> CHANGES = new PacketRateLimiter<>(3, 60L);
    private static final PacketRateLimiter<UUID> QUESTIONS = new PacketRateLimiter<>(40, 20L);

    private Emblems() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(EmblemPayloads.Looks.TYPE, EmblemPayloads.Looks.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EmblemPayloads.Dots.TYPE, EmblemPayloads.Dots.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EmblemPayloads.Ask.TYPE, EmblemPayloads.Ask.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EmblemPayloads.Choose.TYPE, EmblemPayloads.Choose.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EmblemPayloads.Send.TYPE, EmblemPayloads.Send.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(EmblemPayloads.Ask.TYPE, (payload, ctx) -> answer(ctx.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(EmblemPayloads.Choose.TYPE, (payload, ctx) -> {
            if (mayChange(ctx.player())) {
                choose(ctx.player(), payload.kind(), Emblem.parse(payload.kind(), payload.emblem()));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(EmblemPayloads.Send.TYPE, (payload, ctx) -> {
            if (mayChange(ctx.player())) {
                send(ctx.player(), payload.kind(), payload.bytes());
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(Emblems::reload);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            CHANGES.remove(handler.getPlayer().getUUID());
            QUESTIONS.remove(handler.getPlayer().getUUID());
        });
    }

    private static boolean mayChange(ServerPlayer player) {
        return CHANGES.tryAcquire(player.getUUID(), player.level().getGameTime());
    }

    /** Reads the setting and the server's folder again, and tells everybody. */
    public static void reload(MinecraftServer server) {
        EmblemBook book = EmblemSavedData.get(server).book();
        book.allowOwn(ModernWarfareConfig.playersOwnPictures());
        Path folder = FabricLoader.getInstance().getConfigDir().resolve(ModernWarfare.MOD_ID);
        Map<EmblemBook.Offer, Picture> offers = new LinkedHashMap<>();
        readFolder(folder.resolve("flags"), EmblemKind.FLAG, offers);
        readFolder(folder.resolve("symbols"), EmblemKind.SYMBOL, offers);
        book.offer(offers);
        tellAll(server);
    }

    private static void readFolder(Path folder, EmblemKind kind, Map<EmblemBook.Offer, Picture> into) {
        List<Path> files;
        try {
            Files.createDirectories(folder); // So that whoever runs the server finds it
            try (Stream<Path> all = Files.list(folder)) {
                files = all.filter(file -> !title(file).startsWith(".")).sorted().limit(MOST_OFFERS).toList();
            }
        } catch (IOException e) {
            LOGGER.warn("Cannot read the pictures in {}", folder, e);
            return;
        }
        for (Path file : files) {
            try {
                Picture picture = PictureFiles.read(file).fit(kind, 1, 0.5, 0.5);
                into.put(new EmblemBook.Offer(kind, title(file), picture.fingerprint()), picture);
            } catch (IOException e) {
                LOGGER.warn("Cannot offer {}: {}", file, e.getMessage());
            }
        }
    }

    private static String title(Path file) {
        String name = Objects.toString(file.getFileName(), "");
        int dot = name.lastIndexOf('.');
        String title = (dot > 0 ? name.substring(0, dot) : name).replace('_', ' ');
        return title.substring(0, Math.min(title.length(), 40));
    }

    public static void choose(ServerPlayer player, EmblemKind kind, Emblem emblem) {
        TeamRecord team = commandedBy(player);
        if (team != null) {
            finish(player, kind, EmblemSavedData.get(player.level().getServer()).book().choose(team.id(), kind, emblem) ? null
                    : "That picture is not available any more");
        }
    }

    public static void send(ServerPlayer player, EmblemKind kind, byte[] bytes) {
        TeamRecord team = commandedBy(player);
        if (team != null) {
            String wrong = EmblemSavedData.get(player.level().getServer()).book().send(team.id(), kind, bytes);
            if (wrong == null) {
                LOGGER.info("{} gave the team {} a new {} of their own", player.getName().getString(), team.name(), kind.id());
            }
            finish(player, kind, wrong);
        }
    }

    private static TeamRecord commandedBy(ServerPlayer player) {
        TeamRecord team = TeamManager.ensurePlayerTeam(player);
        if (!team.solo() && team.isCommander(player.getUUID())) {
            return team;
        }
        TeamManager.syncPlayer(player.level().getServer(), player, "Only the General can change the flag and symbol", true);
        return null;
    }

    private static void finish(ServerPlayer player, EmblemKind kind, String wrong) {
        MinecraftServer server = player.level().getServer();
        if (wrong == null) {
            EmblemSavedData.get(server).setDirty();
            tellAll(server);
        }
        TeamManager.syncPlayer(server, player, wrong != null ? wrong : kind == EmblemKind.FLAG ? "New flag" : "New air force symbol",
                wrong != null);
    }

    /** For operators. Pictures somebody sent may not come back. @return whether the team had chosen anything */
    public static boolean takeAway(MinecraftServer server, String team) {
        EmblemSavedData data = EmblemSavedData.get(server);
        boolean had = data.book().takeAway(team);
        if (had) {
            data.setDirty();
            tellAll(server);
        }
        return had;
    }

    private static void answer(ServerPlayer player, EmblemPayloads.Ask question) {
        if (!QUESTIONS.tryAcquire(player.getUUID(), player.level().getGameTime())) {
            return;
        }
        Picture picture = EmblemSavedData.get(player.level().getServer()).book().picture(question.kind(), question.fingerprint());
        if (picture != null) {
            ModernWarfareNetwork.sendToPlayer(player, new EmblemPayloads.Dots(question.kind(), question.fingerprint(), picture.toBytes()));
        }
    }

    /** What a team shows. */
    public static Emblem of(MinecraftServer server, TeamRecord team, EmblemKind kind) {
        return EmblemSavedData.get(server).book().shown(team.id(), kind, team.color().argb());
    }

    public static void tellAll(MinecraftServer server) {
        EmblemPayloads.Looks looks = looks(server);
        server.getPlayerList().getPlayers().forEach(player -> ModernWarfareNetwork.sendToPlayer(player, looks));
    }

    public static void tell(MinecraftServer server, ServerPlayer player) {
        ModernWarfareNetwork.sendToPlayer(player, looks(server));
    }

    private static EmblemPayloads.Looks looks(MinecraftServer server) {
        EmblemSavedData data = EmblemSavedData.get(server);
        List<TeamRecord> teams = TeamSavedData.get(server).directory().allTeams().stream().filter(team -> !team.solo()).toList();
        if (data.book().keepOnly(teams.stream().map(TeamRecord::id).toList())) {
            data.setDirty();
        }
        List<EmblemPayloads.Look> looks = new ArrayList<>();
        for (TeamRecord team : teams) {
            looks.add(new EmblemPayloads.Look(team.id(), of(server, team, EmblemKind.FLAG).toText(), of(server, team, EmblemKind.SYMBOL).toText()));
        }
        return new EmblemPayloads.Looks(data.book().isOwnAllowed(), looks, data.book().offers());
    }
}
