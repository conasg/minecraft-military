package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.world.LandChanges;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.network.ChangedLandPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tells players far away what the land looks like after an explosion, where another mod draws distant land for them. Such a
 * mod only knows what the player's own game has once seen, so without this a destroyed base would stand on the horizon until
 * they go there. Any explosion counts, also those of the game itself.
 */
public final class LandNews {

    /** Further off than this, nobody sees a crater. */
    private static final double REACH = 8192;
    private static final int LOOKS_EVERY = 10;
    /** For one player in each tick, so that a nuke does not fill their connection. */
    private static final int AT_ONCE = 2;
    /** Land that has to be loaded for somebody who was away, at one time. */
    private static final int MOST_LOADING = 4;

    private static final TicketType TICKET = Registry.register(BuiltInRegistries.TICKET_TYPE, Overpressure.id("land_news"),
            new TicketType(100, TicketType.FLAG_LOADING | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED));

    private static final Map<ServerLevel, LandChanges> CHANGES = new HashMap<>();
    /** What one player is about to be told, of the world they are in. */
    private record Waiting(ServerLevel level, List<ScarredLand.Scar> news) {}

    private static final Map<ServerPlayer, Waiting> WAITING = new HashMap<>();

    private LandNews() {}

    public static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(LandNews::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> server.getAllLevels().forEach(LandNews::keep));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CHANGES.clear();
            WAITING.clear();
        });
    }

    /** An explosion, or a fire that came of it, has changed this block. */
    public static void note(ServerLevel level, BlockPos pos) {
        CHANGES.computeIfAbsent(level, one -> new LandChanges()).note(pos.getX(), pos.getY(), pos.getZ(), level.getGameTime());
    }

    /** What has not settled when the server stops must not be lost. */
    private static void keep(ServerLevel level) {
        LandChanges changes = CHANGES.get(level);
        if (changes != null) {
            changes.settled(Long.MAX_VALUE / 2).forEach(ScarredLand.get(level)::add);
        }
    }

    private static void tick(ServerLevel level) {
        long now = level.getGameTime();
        LandChanges changes = CHANGES.get(level);
        if (changes != null && now % LOOKS_EVERY == 0) {
            List<LandChanges.Patch> settled = changes.settled(now);
            if (!settled.isEmpty()) {
                settled.forEach(ScarredLand.get(level)::add);
            }
        }
        if (now % LOOKS_EVERY == 0) {
            WAITING.keySet().removeIf(player -> player.isRemoved() || player.hasDisconnected());
            level.players().forEach(player -> look(level, player));
        }
        int loading = 0;
        for (ServerPlayer player : level.players()) {
            loading = send(level, player, loading);
        }
    }

    private static void look(ServerLevel level, ServerPlayer player) {
        WAITING.remove(player);
        if (!ServerPlayNetworking.canSend(player, ChangedLandPayload.TYPE)) {
            return;
        }
        ScarredLand land = ScarredLand.get(level);
        land.welcome(player.getUUID());
        List<ScarredLand.Scar> news = newsFor(land, player);
        if (!news.isEmpty()) {
            news.sort(Comparator.comparingDouble((ScarredLand.Scar scar) -> -distance(player, scar)));
            WAITING.put(player, new Waiting(level, news)); // the nearest last, where it is taken from
        }
    }

    private static List<ScarredLand.Scar> newsFor(ScarredLand land, ServerPlayer player) {
        List<ScarredLand.Scar> news = new ArrayList<>();
        for (ScarredLand.Scar scar : land.scars()) {
            if (!land.isNewsFor(scar, player.getUUID())) {
                continue;
            }
            if (player.getChunkTrackingView().contains(scar.chunk())) {
                land.tell(scar, player.getUUID()); // they see it for themselves
            } else if (distance(player, scar) < REACH) {
                news.add(scar);
            }
        }
        return news;
    }

    /** Whether this player still has to be told what the land there looks like now. */
    public static boolean isNews(ServerLevel level, ServerPlayer player, ChunkPos chunk) {
        return newsFor(ScarredLand.get(level), player).stream().anyMatch(scar -> scar.chunk().equals(chunk));
    }

    private static double distance(ServerPlayer player, ScarredLand.Scar scar) {
        return Math.hypot(scar.chunk().getMiddleBlockX() - player.getX(), scar.chunk().getMiddleBlockZ() - player.getZ());
    }

    private static int send(ServerLevel level, ServerPlayer player, int loading) {
        Waiting waiting = WAITING.get(player);
        if (waiting == null || waiting.level != level) {
            return loading;
        }
        List<ScarredLand.Scar> news = waiting.news;
        int sent = 0;
        for (int i = news.size() - 1; i >= 0 && sent < AT_ONCE; i--) {
            ScarredLand.Scar scar = news.get(i);
            LevelChunk chunk = level.getChunkSource().getChunkNow(scar.chunk().x(), scar.chunk().z());
            if (chunk == null) {
                if (loading >= MOST_LOADING) {
                    break;
                }
                loading++;
                level.getChunkSource().addTicketWithRadius(TICKET, scar.chunk(), 0);
                continue;
            }
            news.remove(i);
            ServerPlayNetworking.send(player, ChangedLandPayload.of(level, chunk, scar.lowest(), scar.highest()));
            ScarredLand.get(level).tell(scar, player.getUUID());
            sent++;
        }
        return loading;
    }
}
