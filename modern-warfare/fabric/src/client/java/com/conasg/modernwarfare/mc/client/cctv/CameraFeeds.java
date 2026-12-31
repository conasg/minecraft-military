package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.CctvNetwork;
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

/** All camera feeds this player is being sent. */
public final class CameraFeeds {

    /** Security cameras run slower than the game, which also keeps several affordable at once. */
    private static final long FRAME_NANOS = 1_000_000_000L / 12;

    private static final long FLYING_FRAME_NANOS = 1_000_000_000L / 40;

    private static final Map<Integer, CameraFeed> FEEDS = new HashMap<>();
    /** A feed no screen has shown for this long is not redrawn until one does. */
    private static final long UNSEEN_NANOS = 300_000_000L;

    private static final Map<BlockPos, CameraFeed> BY_CAMERA = new HashMap<>();

    private CameraFeeds() {
    }

    public static void register() {
        CameraFeedRenderer.register();
        ClientPlayNetworking.registerGlobalReceiver(FeedPayloads.View.TYPE,
                (p, ctx) -> ctx.client().execute(() -> open(p)));
        ClientPlayNetworking.registerGlobalReceiver(FeedPayloads.Close.TYPE,
                (p, ctx) -> ctx.client().execute(() -> close(p.feedId())));
        ClientPlayNetworking.registerGlobalReceiver(CctvNetwork.OpenNaming.TYPE,
                (p, ctx) -> ctx.client().execute(() -> ctx.client().gui.setScreen(new CameraNamingScreen(p))));
        ClientPlayNetworking.registerGlobalReceiver(CctvNetwork.OpenScreen.TYPE,
                (p, ctx) -> ctx.client().execute(() -> ctx.client().gui.setScreen(new CctvScreen(p))));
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
            feed.aim(p);
            return;
        }
        feed = new CameraFeed(p, mc.level);
        FEEDS.put(feed.id, feed);
        BY_CAMERA.put(feed.camera, feed);
    }

    private static void close(int id) {
        CameraFeed feed = FEEDS.remove(id);
        if (feed != null) {
            BY_CAMERA.remove(feed.camera, feed);
            feed.close();
        }
    }

    private static void closeAll() {
        FEEDS.values().forEach(CameraFeed::close);
        FEEDS.clear();
        BY_CAMERA.clear();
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
            // Zoomed in, what it shows is far away, so spread the same effort along the view.
            double reach = feed.view.range() > 100 ? 20.0 + level.getRandom().nextDouble() * feed.view.range() * 0.7 : 20.0;
            var middle = feed.view.pos().add(feed.view.forward().scale(reach));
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

    /** A camera's live picture, or null while there is none. Asking keeps it being redrawn. */
    @Nullable
    public static Identifier pictureFrom(BlockPos camera) {
        CameraFeed feed = BY_CAMERA.get(camera);
        if (feed != null && !CameraFeedRenderer.isDrawing()) {
            feed.lastShown = System.nanoTime();
        }
        // A camera pointed at its own screen would be drawing to the picture it is reading.
        return feed != null && feed.hasPicture && !CameraFeedRenderer.isDrawing(feed) ? feed.textureId : null;
    }

    /** Where a camera looks and how closely, as last heard, or null without a feed from it. */
    @Nullable
    public static CameraView viewOf(BlockPos camera) {
        CameraFeed feed = BY_CAMERA.get(camera);
        return feed == null ? null : feed.view;
    }

    /** The same between two pieces of news, for drawing something over the picture of a camera that flies. */
    @Nullable
    public static CameraView viewNow(BlockPos camera) {
        CameraFeed feed = BY_CAMERA.get(camera);
        return feed == null ? null : feed.viewNow();
    }

    public static boolean isThermal(BlockPos camera) {
        CameraFeed feed = BY_CAMERA.get(camera);
        return feed != null && feed.status.optics() == CameraRegistry.Optics.THERMAL_ON;
    }

    @Nullable
    static CameraFeed feedOf(BlockPos camera) {
        return BY_CAMERA.get(camera);
    }

    /** Redraws the feed that has waited longest, if one is due. One per frame keeps frames even. */
    public static void drawDue() {
        long now = System.nanoTime();
        CameraFeed next = null;
        for (CameraFeed feed : FEEDS.values()) {
            feed.updateMeshes();
            if (now - feed.lastShown < UNSEEN_NANOS && now - feed.lastDrawn >= (feed.flies() ? FLYING_FRAME_NANOS : FRAME_NANOS)
                    && (next == null || feed.lastDrawn < next.lastDrawn)) {
                next = feed;
            }
        }
        if (next != null) {
            next.lastDrawn = now;
            CameraFeedRenderer.draw(next);
        }
    }

    /** How far the camera whose picture is being drawn right now shows creatures and vehicles, or -1 while none is. */
    public static double drawingRange() {
        return CameraFeedRenderer.drawingRange();
    }
}
