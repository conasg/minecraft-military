package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** All camera feeds this player is watching, and which wall screen shows each. */
public final class CameraFeeds {

    /** Security cameras run slower than the game, which also keeps several affordable at once. */
    private static final long FRAME_NANOS = 1_000_000_000L / 12;

    private static final Map<Integer, CameraFeed> FEEDS = new HashMap<>();
    private static final Map<BlockPos, CameraFeed> BY_SCREEN = new HashMap<>();

    private CameraFeeds() {
    }

    public static void register() {
        CameraFeedRenderer.register();
        ClientPlayNetworking.registerGlobalReceiver(FeedPayloads.View.TYPE,
                (p, ctx) -> ctx.client().execute(() -> open(p)));
        ClientPlayNetworking.registerGlobalReceiver(FeedPayloads.Close.TYPE,
                (p, ctx) -> ctx.client().execute(() -> close(p.feedId())));
        ClientTickEvents.END_CLIENT_TICK.register(CameraFeeds::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(CameraFeeds::closeAll));
    }

    private static void open(FeedPayloads.View p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        CameraFeed feed = FEEDS.get(p.feedId());
        if (feed != null) {
            feed.aim(p.view());
            return;
        }
        feed = new CameraFeed(p, mc.level);
        FEEDS.put(feed.id, feed);
        BY_SCREEN.put(feed.screen, feed);
    }

    private static void close(int id) {
        CameraFeed feed = FEEDS.remove(id);
        if (feed != null) {
            BY_SCREEN.remove(feed.screen, feed);
            feed.close();
        }
    }

    private static void closeAll() {
        FEEDS.values().forEach(CameraFeed::close);
        FEEDS.clear();
        BY_SCREEN.clear();
        FeedChunks.clear();
    }

    /** Whether to keep land from beyond the player's own range. The server alone decides what a feed needs. */
    public static boolean isWatching() {
        return !FEEDS.isEmpty();
    }

    /** Blocks or light changed in these sections, bounds included. */
    public static void onSectionsChanged(int x0, int y0, int z0, int x1, int y1, int z1) {
        for (CameraFeed feed : FEEDS.values()) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    if (feed.wantsChunk(x, z)) {
                        for (int y = y0; y <= y1; y++) {
                            feed.onSectionChanged(x, y, z);
                        }
                    }
                }
            }
        }
    }

    /** Whether particles here would show on a feed. */
    public static boolean isNearCamera(double x, double y, double z) {
        for (CameraFeed feed : FEEDS.values()) {
            if (feed.view.seesBox(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1)) {
                return true;
            }
        }
        return false;
    }

    /** Flames, smoke, drips and the like come from random blocks near the player; do the same near each camera. */
    private static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) {
            return;
        }
        if (FEEDS.isEmpty()) {
            return;
        }
        advanceArrivals(level);
        for (CameraFeed feed : FEEDS.values()) {
            var middle = feed.view.pos().add(feed.view.forward().scale(20.0));
            level.animateTick(Mth.floor(middle.x()), Mth.floor(middle.y()), Mth.floor(middle.z()));
        }
    }

    /**
     * A creature entering a feed is first reported where it was a moment ago, which can be on land we do
     * not hold. The game never advances creatures there, so it would hang in the air at the edge forever.
     */
    private static void advanceArrivals(ClientLevel level) {
        List<Entity> stuck = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            ChunkPos at = entity.chunkPosition();
            if (!level.isTickingEntity(entity) && !entity.isPassenger()
                    && level.getChunkSource().getChunkNow(at.x(), at.z()) == null) {
                stuck.add(entity);
            }
        }
        stuck.forEach(level::tickNonPassenger);
    }

    /** The camera standing in for the player's while a feed is drawn, or null. */
    @Nullable
    public static Camera standInCamera() {
        return CameraFeedRenderer.standInCamera();
    }

    /** The live picture for a wall screen, or null to show its normal contents. */
    @Nullable
    public static Identifier pictureOn(BlockPos screen) {
        CameraFeed feed = BY_SCREEN.get(screen);
        // A camera pointed at its own screen would be drawing to the picture it is reading.
        return feed != null && feed.hasPicture && !CameraFeedRenderer.isDrawing(feed) ? feed.textureId : null;
    }

    /** Redraws the feed that has waited longest, if one is due. One per frame keeps frames even. */
    public static void drawDue() {
        long now = System.nanoTime();
        CameraFeed next = null;
        for (CameraFeed feed : FEEDS.values()) {
            feed.updateMeshes();
            if (now - feed.lastDrawn >= FRAME_NANOS && (next == null || feed.lastDrawn < next.lastDrawn)) {
                next = feed;
            }
        }
        if (next != null) {
            next.lastDrawn = now;
            CameraFeedRenderer.draw(next);
        }
    }
}
