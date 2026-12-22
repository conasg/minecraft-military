package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Live camera feeds being watched right now. While a player watches one, the server treats the land in
 * the camera's view as if the player were there: it stays loaded and running, and its blocks, light,
 * creatures, particles and explosions reach the player through the game's normal packets. Anything a mod
 * sends to nearby players therefore shows up on the feed without knowing about cameras.
 *
 * <p>Nothing is loaded for a camera that no one is watching: tickets are renewed here and lapse within
 * two seconds.
 */
public final class FeedSessions {

    public static final double DEFAULT_RANGE = 96.0;
    private static final double VIEWING_DISTANCE_SQ = 64.0 * 64.0;
    /** 2 makes entities in the chunk itself tick, as they do near a player. */
    private static final int TICKET_RADIUS = 2;
    private static final int TICKET_INTERVAL = 20;
    /** How often to look for creatures that have come into view. */
    private static final int ENTITY_INTERVAL = 10;

    private static final TicketType TICKET = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("camera_feed"), new TicketType(40L,
                    TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED));

    private record Feed(int id, BlockPos screen, CameraView view) {
    }

    /** One player and every feed they are watching. */
    private static final class Viewer {
        final ServerLevel level;
        final Map<BlockPos, Feed> feeds = new HashMap<>();
        /** Chunks any of the feeds needs. */
        final Set<Long> wanted = new HashSet<>();
        /** Those the player has been sent for a feed, beyond the ones they get for being near. */
        final Set<Long> sent = new HashSet<>();
        int age;

        Viewer(ServerLevel level) {
            this.level = level;
        }

        void refreshWanted() {
            wanted.clear();
            for (Feed feed : feeds.values()) {
                for (CameraView.Chunk c : feed.view.chunks(level.getMinY(), level.getMaxY())) {
                    wanted.add(ChunkPos.pack(c.x(), c.z()));
                }
            }
            age = 0;
        }
    }

    private static final Map<UUID, Viewer> VIEWERS = new HashMap<>();
    private static int nextId = 1;

    private FeedSessions() {
    }

    public static void register() {
        FeedPayloads.register();
        RemoteViews.register(FeedSessions::cameraPositions);
        ServerTickEvents.END_SERVER_TICK.register(FeedSessions::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VIEWERS.remove(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> VIEWERS.clear());
    }

    /** Shows a camera on a screen for one viewer, or re-aims the camera already there. */
    public static void show(ServerPlayer player, BlockPos screen, CameraView view) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        if (viewer == null || viewer.level != player.level()) {
            closeAll(player);
            viewer = new Viewer(player.level());
            VIEWERS.put(player.getUUID(), viewer);
        }
        BlockPos at = screen.immutable();
        Feed old = viewer.feeds.get(at);
        boolean sameCamera = old != null && old.view.pos().equals(view.pos());
        if (old != null && !sameCamera) {
            ServerPlayNetworking.send(player, new FeedPayloads.Close(old.id));
        }
        Feed feed = new Feed(sameCamera ? old.id : nextId++, at, view);
        viewer.feeds.put(at, feed);
        viewer.refreshWanted();
        ServerPlayNetworking.send(player, new FeedPayloads.View(feed.id, at, view));
    }

    public static boolean close(ServerPlayer player, BlockPos screen) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        Feed feed = viewer == null ? null : viewer.feeds.remove(screen);
        if (feed == null) {
            return false;
        }
        ServerPlayNetworking.send(player, new FeedPayloads.Close(feed.id));
        viewer.refreshWanted();
        syncLand(player, viewer);
        if (viewer.feeds.isEmpty()) {
            VIEWERS.remove(player.getUUID());
        }
        return true;
    }

    private static void closeAll(ServerPlayer player) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        if (viewer != null) {
            for (BlockPos screen : List.copyOf(viewer.feeds.keySet())) {
                close(player, screen);
            }
        }
    }

    /** Whether one of the player's feeds shows this chunk. */
    public static boolean watches(ServerPlayer player, int chunkX, int chunkZ) {
        Viewer viewer = viewer(player);
        return viewer != null && viewer.wanted.contains(ChunkPos.pack(chunkX, chunkZ));
    }

    public static boolean watches(ServerPlayer player, double x, double z) {
        return !VIEWERS.isEmpty() && watches(player, Mth.floor(x) >> 4, Mth.floor(z) >> 4);
    }

    /** Whether the player already has this chunk because of a feed. */
    public static boolean hasSent(ServerPlayer player, int chunkX, int chunkZ) {
        Viewer viewer = viewer(player);
        return viewer != null && viewer.sent.contains(ChunkPos.pack(chunkX, chunkZ));
    }

    /** The player walked away from a chunk and is being told to forget it. If a feed needs it, send it again. */
    public static void onChunkForgotten(ServerPlayer player, ChunkPos pos) {
        Viewer viewer = viewer(player);
        if (viewer != null) {
            viewer.sent.remove(pos.pack());
        }
    }

    @Nullable
    private static Viewer viewer(ServerPlayer player) {
        if (VIEWERS.isEmpty()) {
            return null;
        }
        Viewer viewer = VIEWERS.get(player.getUUID());
        return viewer != null && viewer.level == player.level() ? viewer : null;
    }

    private static List<Vec3> cameraPositions(ServerPlayer player) {
        Viewer viewer = viewer(player);
        return viewer == null ? List.of() : viewer.feeds.values().stream()
                .map(f -> new Vec3(f.view.pos().x(), f.view.pos().y(), f.view.pos().z())).toList();
    }

    private static void tick(MinecraftServer server) {
        for (UUID id : List.copyOf(VIEWERS.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            Viewer viewer = VIEWERS.get(id);
            if (player == null) {
                VIEWERS.remove(id);
                continue;
            }
            if (viewer.level != player.level()) {
                // The client dropped the old world with everything in it.
                viewer.feeds.values().forEach(f -> ServerPlayNetworking.send(player, new FeedPayloads.Close(f.id)));
                VIEWERS.remove(id);
                continue;
            }
            for (BlockPos screen : List.copyOf(viewer.feeds.keySet())) {
                if (player.distanceToSqr(Vec3.atCenterOf(screen)) > VIEWING_DISTANCE_SQ) {
                    close(player, screen);
                }
            }
            if (!viewer.feeds.isEmpty()) {
                tickViewer(player, viewer);
            }
        }
    }

    private static void tickViewer(ServerPlayer player, Viewer viewer) {
        if (viewer.age % TICKET_INTERVAL == 0) {
            for (long key : viewer.wanted) {
                viewer.level.getChunkSource().addTicketWithRadius(TICKET, ChunkPos.unpack(key), TICKET_RADIUS);
            }
        }
        syncLand(player, viewer);
        if (viewer.age % ENTITY_INTERVAL == 0) {
            viewer.level.getChunkSource().move(player);
        }
        viewer.age++;
    }

    /** Sends chunks that have loaded and are not sent yet, and takes back those no feed needs. */
    private static void syncLand(ServerPlayer player, Viewer viewer) {
        for (Iterator<Long> it = viewer.sent.iterator(); it.hasNext(); ) {
            long key = it.next();
            if (!viewer.wanted.contains(key)) {
                it.remove();
                ChunkPos pos = ChunkPos.unpack(key);
                if (!player.getChunkTrackingView().contains(pos)) {
                    player.connection.chunkSender.dropChunk(player, pos);
                }
            }
        }
        for (long key : viewer.wanted) {
            if (viewer.sent.contains(key) || player.getChunkTrackingView().contains(ChunkPos.unpack(key))) {
                continue;
            }
            LevelChunk chunk = viewer.level.getChunkSource().chunkMap.getChunkToSend(key);
            if (chunk != null) {
                player.connection.chunkSender.markChunkPendingToSend(chunk);
                viewer.sent.add(key);
            }
        }
    }
}
