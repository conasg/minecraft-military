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
import java.util.function.Predicate;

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

    /** How long a feed outlives the last request for it, so a glance away does not unload the land. */
    private static final int LINGER_TICKS = 100;
    private static final int MOST_FEEDS = 24;
    /** Screens ask again every ten ticks. */
    private static final int SAME_LOOK_TICKS = 10;
    /** 2 makes entities in the chunk itself tick, as they do near a player. */
    private static final int TICKET_RADIUS = 2;
    private static final int TICKET_INTERVAL = 20;
    /** How often to look for creatures that have come into view. */
    private static final int ENTITY_INTERVAL = 10;

    private static final TicketType TICKET = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("camera_feed"), new TicketType(40L,
                    TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED));

    private record Feed(int id, BlockPos camera, CameraView view, FeedPayloads.Status status, int wantedUntil) {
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
            Set<Long> now = new HashSet<>();
            for (Feed feed : feeds.values()) {
                for (CameraView.Chunk c : feed.view.withMargin().chunks(level.getMinY(), level.getMaxY())) {
                    now.add(ChunkPos.pack(c.x(), c.z()));
                }
            }
            if (!now.equals(wanted)) {
                wanted.clear();
                wanted.addAll(now);
                age = 0;
            }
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

    /** Keeps a camera's feed going for a player who is looking at it. Call again before it lapses. */
    static void watch(ServerPlayer player, CameraRegistry.Entry camera, int signal) {
        Viewer viewer = viewer(player);
        Feed old = viewer == null ? null : viewer.feeds.get(camera.pos());
        int now = player.level().getServer().getTickCount();
        // Two screens in sight can get the same camera through different antennas: show the better picture.
        boolean better = old != null && now - (old.wantedUntil - LINGER_TICKS) < SAME_LOOK_TICKS
                && old.status.signal() > signal && signal != FeedPayloads.Status.NONE;
        watch(player, camera.pos(), camera.view(), status(player.level(), camera, better ? old.status.signal() : signal));
    }

    /** Whether anyone is watching this camera. */
    static boolean isWatched(ServerLevel level, BlockPos camera) {
        for (Viewer viewer : VIEWERS.values()) {
            if (viewer.level == level && viewer.feeds.containsKey(camera)) {
                return true;
            }
        }
        return false;
    }

    public static void watch(ServerPlayer player, BlockPos camera, CameraView view) {
        watch(player, camera, view, FeedPayloads.Status.IDLE);
    }

    private static FeedPayloads.Status status(ServerLevel level, CameraRegistry.Entry camera, int signal) {
        return new FeedPayloads.Status(camera.optics(), CameraControl.operatorOf(level, camera.pos()), signal,
                camera.field().isEmpty() ? FeedPayloads.Status.NONE : (int) Math.round(camera.battery(level) * 100.0));
    }

    /** Tells everyone watching a camera that it has turned, switched sensor or changed hands. */
    static void refresh(ServerLevel level, BlockPos camera) {
        CameraRegistry.Entry entry = VIEWERS.isEmpty() ? null : CameraRegistry.get(level).at(camera);
        if (entry == null) {
            return;
        }
        for (Map.Entry<UUID, Viewer> watching : VIEWERS.entrySet()) {
            Viewer viewer = watching.getValue();
            Feed old = viewer.level == level ? viewer.feeds.get(camera) : null;
            ServerPlayer player = old == null ? null : level.getServer().getPlayerList().getPlayer(watching.getKey());
            if (player != null) {
                update(player, viewer, old, new Feed(old.id, old.camera, entry.view(), status(level, entry, old.status.signal()), old.wantedUntil));
            }
        }
    }

    private static void update(ServerPlayer player, Viewer viewer, @Nullable Feed old, Feed feed) {
        viewer.feeds.put(feed.camera, feed);
        boolean aimed = old == null || !old.view.equals(feed.view);
        if (aimed) {
            viewer.refreshWanted();
        }
        if (aimed || !old.status.equals(feed.status)) {
            ServerPlayNetworking.send(player, new FeedPayloads.View(feed.id, feed.camera, feed.view, feed.status));
        }
    }

    public static void watch(ServerPlayer player, BlockPos camera, CameraView view, FeedPayloads.Status status) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        if (viewer == null || viewer.level != player.level()) {
            closeAll(player);
            viewer = new Viewer(player.level());
            VIEWERS.put(player.getUUID(), viewer);
        }
        BlockPos at = camera.immutable();
        Feed old = viewer.feeds.get(at);
        if (old == null && viewer.feeds.size() >= MOST_FEEDS) {
            return;
        }
        update(player, viewer, old, new Feed(old != null ? old.id : nextId++, at, view, status,
                player.level().getServer().getTickCount() + LINGER_TICKS));
    }

    private static void close(ServerPlayer player, BlockPos camera) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        Feed feed = viewer == null ? null : viewer.feeds.remove(camera);
        if (feed == null) {
            return;
        }
        ServerPlayNetworking.send(player, new FeedPayloads.Close(feed.id));
        viewer.refreshWanted();
        syncLand(player, viewer);
        if (viewer.feeds.isEmpty()) {
            VIEWERS.remove(player.getUUID());
        }
    }

    private static void closeAll(ServerPlayer player) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        if (viewer != null) {
            for (BlockPos camera : List.copyOf(viewer.feeds.keySet())) {
                close(player, camera);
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

    /** Whether one of the pictures the player is looking at shows something. */
    public static boolean shows(ServerPlayer player, Predicate<CameraView> what) {
        Viewer viewer = viewer(player);
        return viewer != null && viewer.feeds.values().stream().anyMatch(feed -> what.test(feed.view));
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

    /** Where the cameras are that somebody is looking through. */
    public static List<Vec3> camerasOf(ServerPlayer player) {
        return cameraPositions(player);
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
            for (Feed feed : List.copyOf(viewer.feeds.values())) {
                if (server.getTickCount() - feed.wantedUntil > 0) {
                    close(player, feed.camera);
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
