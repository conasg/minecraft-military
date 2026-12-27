package com.conasg.modernwarfare.mc.map;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.comms.CommsMesh;
import com.conasg.modernwarfare.core.comms.CommsNode;
import com.conasg.modernwarfare.core.comms.RfAttenuation;
import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.ReconBuffer;
import com.conasg.modernwarfare.core.map.RegionCodec;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.map.TeamMapIndex;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import com.conasg.modernwarfare.mc.comms.FieldRelayBlockEntity;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.radar.ActiveRadars;
import com.conasg.modernwarfare.mc.team.PlayerCommsAccess;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side orchestrator for per-team surface reconnaissance, store-and-forward scout buffers,
 * live transponder player tracking, viewport delta streaming, and NATO POI synchronization.
 */
public final class ReconServerManager {

    private static final int PLAYER_SURVEY_INTERVAL_TICKS = 8;
    private static final int DRONE_SURVEY_INTERVAL_TICKS = 16;
    private static final int SITE_SURVEY_INTERVAL_TICKS = 100;
    private static final int OVERLAY_SYNC_INTERVAL_TICKS = 15;
    private static final int FLUSH_DISK_INTERVAL_TICKS = 600;
    private static final long CHUNK_RESAMPLE_COOLDOWN_TICKS = 100L;
    private static final int MAX_VIEWPORT_BATCH = 64;
    private static final double LOCAL_BASE_LINK_RANGE = 180.0;

    private static final TeamMapStorage STORAGE = new TeamMapStorage();
    private static final Map<PlayerDimKey, ReconBuffer> PLAYER_BUFFERS = new ConcurrentHashMap<>();
    private static final java.util.Set<PlayerDimKey> DIRTY_BUFFERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Map<Long, Long>> PLAYER_RECENT_CHUNKS = new ConcurrentHashMap<>();
    private static final Map<UUID, TrackedPlayer> PLAYER_TRACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> RADIO_TX_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_SIGNAL_PCT = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> LAST_JAM_DOM = new ConcurrentHashMap<>();

    private static int tickCounter;

    private record PlayerDimKey(UUID playerId, String dimId) {
    }

    private record TrackedPlayer(
            UUID uuid,
            String teamId,
            String dimensionId,
            String name,
            double x,
            double z,
            float yawDeg,
            boolean live,
            long lastSeenTick
    ) {
    }

    private ReconServerManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(ReconServerManager::onServerTick);
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> {
            STORAGE.flushAll(server);
            flushDirtyPlayerBuffers(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            STORAGE.flushAll(server);
            flushDirtyPlayerBuffers(server);
            STORAGE.clear();
            PLAYER_BUFFERS.clear();
            DIRTY_BUFFERS.clear();
            PLAYER_RECENT_CHUNKS.clear();
            PLAYER_TRACKS.clear();
            RADIO_TX_UNTIL.clear();
            LAST_SIGNAL_PCT.clear();
            LAST_JAM_DOM.clear();
        });

        // Unsynced scout recon is lost ONLY on death (survives logout / world reload!)
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayer player) {
                UUID pid = player.getUUID();
                PLAYER_RECENT_CHUNKS.remove(pid);
                int lost = 0;
                for (Map.Entry<PlayerDimKey, ReconBuffer> e : PLAYER_BUFFERS.entrySet()) {
                    if (e.getKey().playerId().equals(pid)) {
                        lost += e.getValue().size();
                        e.getValue().clearOnDeath();
                        DIRTY_BUFFERS.remove(e.getKey());
                    }
                }
                if (player.level().getServer() != null) {
                    STORAGE.deleteAllPlayerBuffers(player.level().getServer(), pid);
                }
                if (lost > 0) {
                    player.sendSystemMessage(Component.literal(
                            "[RECON] Lost " + lost + " unsynced map tile" + (lost == 1 ? "" : "s") + " on death.")
                            .withStyle(ChatFormatting.RED));
                }
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            server.execute(() -> {
                if (!player.hasDisconnected()) {
                    long tick = server.overworld().getGameTime();
                    String tid = TeamManager.teamIdOf(player);
                    String dimId = player.level().dimension().identifier().toString();
                    // Restore persisted offline recon buffer to the returning player's client (Overworld only)!
                    if (!DimensionInterference.isScrambled(player.level())) {
                        ReconBuffer restored = getOrLoadBuffer(server, player.getUUID(), dimId);
                        if (!restored.isEmpty() && !tid.isEmpty()) {
                            sendBufferedTilesChunked(player, tid, dimId, restored, tick);
                        }
                    }
                    tickSinglePlayerRecon(server, player, tick);
                    if (!tid.isEmpty()) {
                        sendOverlayToPlayer(player, player.level(), tid, tick);
                    }
                }
            });
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID pid = handler.player.getUUID();
            // Persist any unsynced offline recon tiles across logouts
            for (Map.Entry<PlayerDimKey, ReconBuffer> e : PLAYER_BUFFERS.entrySet()) {
                if (e.getKey().playerId().equals(pid)) {
                    STORAGE.savePlayerBuffer(server, pid, e.getKey().dimId(), e.getValue());
                    DIRTY_BUFFERS.remove(e.getKey());
                }
            }
            PLAYER_RECENT_CHUNKS.remove(pid);
            RADIO_TX_UNTIL.remove(pid);
            LAST_SIGNAL_PCT.remove(pid);
            LAST_JAM_DOM.remove(pid);
            TrackedPlayer existing = PLAYER_TRACKS.get(pid);
            if (existing != null) {
                PLAYER_TRACKS.put(pid, new TrackedPlayer(
                        existing.uuid, existing.teamId, existing.dimensionId, existing.name,
                        existing.x, existing.z, existing.yawDeg, false, existing.lastSeenTick));
            }
        });
    }

    public static TeamMapIndex mapOf(ServerLevel level, String teamId) {
        return STORAGE.getOrLoad(level, teamId);
    }

    /** Marks a player as actively transmitting on voice radio so their map marker pulses. */
    public static void markRadioTransmitting(UUID playerId, long untilTick) {
        RADIO_TX_UNTIL.put(playerId, untilTick);
    }

    /** Looks up surveyed surface Y for 2D targeting, or falls back to {@code fallbackY} on fog-of-war. */
    public static int resolveTargetY(ServerLevel level, String teamId, int x, int z, int fallbackY) {
        if (teamId != null && !teamId.isEmpty()) {
            Optional<Integer> surveyed = STORAGE.getOrLoad(level, teamId).surveyedSurfaceY(x, z);
            if (surveyed.isPresent()) {
                return surveyed.get();
            }
        }
        return fallbackY;
    }

    public static ReconBuffer bufferOf(UUID playerId) {
        return PLAYER_BUFFERS.computeIfAbsent(new PlayerDimKey(playerId, "minecraft:overworld"), k -> new ReconBuffer());
    }

    private static ReconBuffer getOrLoadBuffer(MinecraftServer server, UUID playerId, String dimId) {
        PlayerDimKey key = new PlayerDimKey(playerId, dimId);
        return PLAYER_BUFFERS.computeIfAbsent(key, k -> server != null
                ? STORAGE.loadPlayerBuffer(server, playerId, dimId)
                : new ReconBuffer());
    }

    private static void flushDirtyPlayerBuffers(MinecraftServer server) {
        if (DIRTY_BUFFERS.isEmpty()) {
            return;
        }
        List<PlayerDimKey> keys = List.copyOf(DIRTY_BUFFERS);
        DIRTY_BUFFERS.clear();
        for (PlayerDimKey key : keys) {
            STORAGE.savePlayerBuffer(server, key.playerId(), key.dimId(), PLAYER_BUFFERS.get(key));
        }
    }

    private static void sendBufferedTilesChunked(ServerPlayer player, String teamId, String dimId,
                                                 ReconBuffer buf, long gameTick) {
        List<ChunkTile> all = new ArrayList<>(buf.peekTiles());
        for (int i = 0; i < all.size(); i += MAX_VIEWPORT_BATCH) {
            int end = Math.min(all.size(), i + MAX_VIEWPORT_BATCH);
            sendTileBatch(player, teamId, dimId, all.subList(i, end), true, gameTick);
        }
    }

    public static int lastSignalPercent(UUID playerId) {
        return LAST_SIGNAL_PCT.getOrDefault(playerId, 0);
    }

    private static void onServerTick(MinecraftServer server) {
        var profiler = net.minecraft.util.profiling.Profiler.get();
        profiler.push("modern_warfare:recon");
        try {
            tickCounter++;
            long gameTick = server.overworld().getGameTime();

            if (tickCounter % PLAYER_SURVEY_INTERVAL_TICKS == 0) {
                tickPlayerReconAndTracking(server, gameTick);
            }
            if (tickCounter % DRONE_SURVEY_INTERVAL_TICKS == 0) {
                tickDroneRecon(server, gameTick);
            }
            if (tickCounter % SITE_SURVEY_INTERVAL_TICKS == 0) {
                tickStationarySites(server, gameTick);
            }
            if (tickCounter % OVERLAY_SYNC_INTERVAL_TICKS == 0) {
                broadcastOverlays(server, gameTick);
            }
            if (tickCounter % FLUSH_DISK_INTERVAL_TICKS == 0) {
                STORAGE.flushAll(server);
                flushDirtyPlayerBuffers(server);
            }
        } finally {
            profiler.pop();
        }
    }

    private static void tickPlayerReconAndTracking(MinecraftServer server, long gameTick) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickSinglePlayerRecon(server, player, gameTick);
        }
    }

    private static void tickSinglePlayerRecon(MinecraftServer server, ServerPlayer player, long gameTick) {
        {
            if (!player.isAlive() || player.isSpectator()) {
                return;
            }
            ServerLevel level = player.level();
            if (DimensionInterference.isScrambled(level)) {
                LAST_SIGNAL_PCT.put(player.getUUID(), 0);
                LAST_JAM_DOM.put(player.getUUID(), true);
                TrackedPlayer prev = PLAYER_TRACKS.get(player.getUUID());
                if (prev != null && prev.live) {
                    PLAYER_TRACKS.put(player.getUUID(), new TrackedPlayer(
                            prev.uuid, prev.teamId, prev.dimensionId, prev.name,
                            prev.x, prev.z, prev.yawDeg, false, prev.lastSeenTick));
                }
                return;
            }
            String teamId = TeamManager.teamIdOf(player);
            if (teamId.isEmpty()) {
                return;
            }
            String dimId = level.dimension().identifier().toString();
            boolean hasTransponder = PlayerCommsAccess.hasActiveTransponder(player);
            boolean hasTablet = TacticalTabletItem.hasEquippedTablet(player);

            // Evaluate comms link to team relay mesh OR nearby base infrastructure.
            CommsMesh.MeshLink link = evaluatePlayerCommsLink(level, player, teamId);
            int sigPct = link.signal().percent();
            LAST_SIGNAL_PCT.put(player.getUUID(), sigPct);
            LAST_JAM_DOM.put(player.getUUID(), link.signal().jamDominated());

            if (!hasTransponder) {
                // Dark / stealth: do not broadcast live IFF dot to teammates.
                TrackedPlayer prev = PLAYER_TRACKS.get(player.getUUID());
                if (prev != null && prev.live) {
                    PLAYER_TRACKS.put(player.getUUID(), new TrackedPlayer(
                            prev.uuid, prev.teamId, prev.dimensionId, prev.name,
                            prev.x, prev.z, prev.yawDeg, false, prev.lastSeenTick));
                }
                if (!hasTablet) {
                    return;
                }
            }

            boolean linked = hasTransponder && link.connected();
            if (linked) {
                // Update live player transponder track
                PLAYER_TRACKS.put(player.getUUID(), new TrackedPlayer(
                        player.getUUID(), teamId, dimId, player.getName().getString(),
                        player.getX(), player.getZ(), player.getYRot(), true, gameTick));

                // Flush any store-and-forward local recon buffer to team master map!
                PlayerDimKey bufKey = new PlayerDimKey(player.getUUID(), dimId);
                ReconBuffer buf = getOrLoadBuffer(server, player.getUUID(), dimId);
                if (!buf.isEmpty()) {
                    List<ChunkTile> flushed = buf.drainAll();
                    DIRTY_BUFFERS.add(bufKey);
                    STORAGE.savePlayerBuffer(server, player.getUUID(), dimId, buf);
                    TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
                    for (ChunkTile tile : flushed) {
                        index.putTile(tile, true);
                    }
                    pushTilesToTeam(server, level, teamId, flushed, false, gameTick);
                    player.sendOverlayMessage(Component.literal(
                            "[RECON] Synced " + flushed.size() + " buffered map tile"
                                    + (flushed.size() == 1 ? "" : "s") + " to team map")
                            .withStyle(ChatFormatting.GREEN));
                }
            } else if (hasTransponder) {
                // Out of relay coverage or jammed -> freeze dot as LAST KNOWN
                TrackedPlayer prev = PLAYER_TRACKS.get(player.getUUID());
                if (prev != null && prev.live) {
                    PLAYER_TRACKS.put(player.getUUID(), new TrackedPlayer(
                            prev.uuid, prev.teamId, prev.dimensionId, prev.name,
                            prev.x, prev.z, prev.yawDeg, false, prev.lastSeenTick));
                }
            }

            // Survey surface chunks around sky-exposed / near-surface player (skipping very recently surveyed chunks)
            if (LevelChunkSampler.isSurfaceExposed(level, player.blockPosition())) {
                BlockPos bp = player.blockPosition();
                int pcx = bp.getX() >> 4;
                int pcz = bp.getZ() >> 4;
                int groundY = level.getHeight(Heightmap.Types.WORLD_SURFACE, bp.getX(), bp.getZ());
                double agl = Math.max(0.0, player.getY() - groundY);
                int radius = Math.min(5, Math.max(ReconBuffer.playerOnFootRadius(), ReconBuffer.droneRadiusForAgl(agl)));
                Map<Long, Long> recent = PLAYER_RECENT_CHUNKS.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
                List<ChunkTile> fresh = sampleRadiusWithCooldown(level, pcx, pcz, radius, gameTick, recent);
                if (!fresh.isEmpty()) {
                    if (linked) {
                        TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
                        for (ChunkTile t : fresh) {
                            index.putTile(t, true);
                        }
                        pushTilesToTeam(server, level, teamId, fresh, false, gameTick);
                    } else {
                        // Store-and-forward local buffer (survives logout/reload, lost ONLY on death)
                        PlayerDimKey bufKey = new PlayerDimKey(player.getUUID(), dimId);
                        ReconBuffer buf = getOrLoadBuffer(server, player.getUUID(), dimId);
                        for (ChunkTile t : fresh) {
                            buf.stage(t);
                        }
                        DIRTY_BUFFERS.add(bufKey);
                        sendTileBatch(player, teamId, dimId, fresh, true, gameTick);
                    }
                }
            }
        }
    }

    private static CommsMesh.MeshLink evaluatePlayerCommsLink(ServerLevel level, ServerPlayer player, String teamId) {
        CommsMesh.MeshLink mesh = CommsWorldRegistry.evaluateToMesh(
                level, teamId, player.position(), CommsMesh.HANDHELD_DIRECT_RANGE, 0.0);
        if (mesh.connected()) {
            return mesh;
        }
        // Check proximity to any operational friendly radar or wall monitor (local TOC coverage)
        BlockPos pPos = player.blockPosition();
        double ob = CommsWorldRegistry.sampleOverburden(level, pPos);
        double jam = CommsWorldRegistry.sampleJamming(level, pPos, teamId);
        double bestLocalSnr = 0.0;
        boolean jamDom = false;

        for (RadarBlockEntity radar : ActiveRadars.allIn(level)) {
            if (!radar.isRemoved() && teamId.equals(radar.teamId()) && radar.operational()) {
                var sig = RfAttenuation.evaluate(
                        com.conasg.modernwarfare.mc.flight.Conv.core(player.position()),
                        com.conasg.modernwarfare.mc.flight.Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(radar.getBlockPos())),
                        LOCAL_BASE_LINK_RANGE, ob, jam, 0.0);
                if (sig.snr() > bestLocalSnr) {
                    bestLocalSnr = sig.snr();
                    jamDom = sig.jamDominated();
                }
            }
        }
        for (PanelBlockEntity panel : PanelBlockEntity.activePanels()) {
            if (!panel.isRemoved() && panel.getLevel() == level && panel.isMaster()
                    && teamId.equals(panel.teamId())) {
                var sig = RfAttenuation.evaluate(
                        com.conasg.modernwarfare.mc.flight.Conv.core(player.position()),
                        com.conasg.modernwarfare.mc.flight.Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(panel.getBlockPos())),
                        LOCAL_BASE_LINK_RANGE, ob, jam, 0.0);
                if (sig.snr() > bestLocalSnr) {
                    bestLocalSnr = sig.snr();
                    jamDom = sig.jamDominated();
                }
            }
        }
        if (bestLocalSnr >= RfAttenuation.SQUELCH_CUTOFF) {
            return new CommsMesh.MeshLink(
                    new RfAttenuation.RfSignal(bestLocalSnr, bestLocalSnr, 1.0, jam, jamDom),
                    true, 1, "toc:local");
        }
        return mesh;
    }

    private static void tickDroneRecon(MinecraftServer server, long gameTick) {
        for (DroneEntity drone : DroneEntity.activeDrones()) {
            if (drone.isRemoved() || !(drone.level() instanceof ServerLevel level)
                    || DimensionInterference.isScrambled(level)) {
                continue;
            }
            String teamId = drone.ownerTeamId();
            if (teamId.isEmpty() || drone.hasLostLink() || drone.signal() < RfAttenuation.SQUELCH_CUTOFF) {
                continue; // Jammed or lost datalink pauses drone recon
            }
            if (drone.operator() == null && drone.getDeltaMovement().lengthSqr() < 1e-4) {
                continue;
            }
            BlockPos bp = drone.blockPosition();
            int groundY = level.getHeight(Heightmap.Types.WORLD_SURFACE, bp.getX(), bp.getZ());
            double agl = Math.max(0.0, drone.getY() - groundY);
            int radius = ReconBuffer.droneRadiusForAgl(agl);
            List<ChunkTile> fresh = sampleRadius(level, bp.getX() >> 4, bp.getZ() >> 4, radius, gameTick);
            if (!fresh.isEmpty()) {
                TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
                for (ChunkTile t : fresh) {
                    index.putTile(t, true);
                }
                pushTilesToTeam(server, level, teamId, fresh, false, gameTick);
            }
        }
    }

    /**
     * Land seen by something that flies about by itself.
     *
     * @param source tells its tiles apart from everybody else's while it has nobody to send them to
     */
    public static void survey(ServerLevel level, UUID source, String teamId, BlockPos at, int radius, boolean linked) {
        if (teamId.isEmpty() || DimensionInterference.isScrambled(level)) {
            return;
        }
        long gameTick = level.getServer().overworld().getGameTime();
        String dimId = level.dimension().identifier().toString();
        PlayerDimKey key = new PlayerDimKey(source, dimId);
        ReconBuffer buffer = getOrLoadBuffer(level.getServer(), source, dimId);
        List<ChunkTile> fresh = sampleRadiusWithCooldown(level, at.getX() >> 4, at.getZ() >> 4, radius, gameTick,
                PLAYER_RECENT_CHUNKS.computeIfAbsent(source, k -> new HashMap<>()));
        if (!linked) {
            fresh.forEach(buffer::stage);
            if (!fresh.isEmpty()) {
                DIRTY_BUFFERS.add(key);
            }
            return;
        }
        List<ChunkTile> send = new ArrayList<>(fresh);
        if (!buffer.isEmpty()) {
            send.addAll(0, buffer.drainAll());
            DIRTY_BUFFERS.add(key);
        }
        TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
        send.forEach(tile -> index.putTile(tile, true));
        for (int i = 0; i < send.size(); i += MAX_VIEWPORT_BATCH) {
            pushTilesToTeam(level.getServer(), level, teamId, send.subList(i, Math.min(send.size(), i + MAX_VIEWPORT_BATCH)), false, gameTick);
        }
    }

    /** How many tiles it is carrying that nobody has seen. */
    public static int unsent(ServerLevel level, UUID source) {
        return getOrLoadBuffer(level.getServer(), source, level.dimension().identifier().toString()).size();
    }

    /** It is gone, with whatever it had not sent. */
    public static void forget(ServerLevel level, UUID source) {
        PLAYER_RECENT_CHUNKS.remove(source);
        PLAYER_BUFFERS.keySet().removeIf(key -> key.playerId().equals(source));
        DIRTY_BUFFERS.removeIf(key -> key.playerId().equals(source));
        STORAGE.deleteAllPlayerBuffers(level.getServer(), source);
    }

    private static void tickStationarySites(MinecraftServer server, long gameTick) {
        int r = ReconBuffer.stationarySiteRadius();
        for (ServerLevel level : server.getAllLevels()) {
            if (DimensionInterference.isScrambled(level)) {
                continue;
            }
            for (RadarBlockEntity radar : ActiveRadars.allIn(level)) {
                if (radar.isRemoved() || !radar.operational() || radar.teamId().isEmpty()) {
                    continue;
                }
                List<ChunkTile> fresh = sampleRadius(
                        level, radar.getBlockPos().getX() >> 4, radar.getBlockPos().getZ() >> 4, r, gameTick);
                if (!fresh.isEmpty()) {
                    TeamMapIndex index = STORAGE.getOrLoad(level, radar.teamId());
                    for (ChunkTile t : fresh) {
                        index.putTile(t, true);
                    }
                    pushTilesToTeam(server, level, radar.teamId(), fresh, false, gameTick);
                }
            }
            for (PanelBlockEntity panel : PanelBlockEntity.activePanels()) {
                if (panel.isRemoved() || panel.getLevel() != level || !panel.isMaster() || panel.teamId().isEmpty()) {
                    continue;
                }
                List<ChunkTile> fresh = sampleRadius(
                        level, panel.getBlockPos().getX() >> 4, panel.getBlockPos().getZ() >> 4, r, gameTick);
                if (!fresh.isEmpty()) {
                    TeamMapIndex index = STORAGE.getOrLoad(level, panel.teamId());
                    for (ChunkTile t : fresh) {
                        index.putTile(t, true);
                    }
                    pushTilesToTeam(server, level, panel.teamId(), fresh, false, gameTick);
                }
            }
        }
    }

    private static List<ChunkTile> sampleRadiusWithCooldown(ServerLevel level, int centerCx, int centerCz,
                                                            int radius, long gameTick,
                                                            Map<Long, Long> recentChunks) {
        List<ChunkTile> out = new ArrayList<>();
        int rSq = radius * radius + 1;
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                if (dx * dx + dz * dz > rSq) {
                    continue;
                }
                int cx = centerCx + dx;
                int cz = centerCz + dz;
                long key = ChunkTile.packChunkKey(cx, cz);
                Long prevTick = recentChunks.get(key);
                if (prevTick != null && (gameTick - prevTick) < CHUNK_RESAMPLE_COOLDOWN_TICKS) {
                    continue;
                }
                ChunkTile tile = LevelChunkSampler.sampleLoaded(level, cx, cz, gameTick);
                if (tile != null) {
                    recentChunks.put(key, gameTick);
                    out.add(tile);
                }
            }
        }
        if (recentChunks.size() > 1024) {
            recentChunks.entrySet().removeIf(e -> (gameTick - e.getValue()) >= CHUNK_RESAMPLE_COOLDOWN_TICKS);
        }
        return out;
    }

    private static List<ChunkTile> sampleRadius(ServerLevel level, int centerCx, int centerCz,
                                                int radius, long gameTick) {
        List<ChunkTile> out = new ArrayList<>();
        int rSq = radius * radius + 1;
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                if (dx * dx + dz * dz > rSq) {
                    continue;
                }
                ChunkTile tile = LevelChunkSampler.sampleLoaded(level, centerCx + dx, centerCz + dz, gameTick);
                if (tile != null) {
                    out.add(tile);
                }
            }
        }
        return out;
    }

    /** Handles C2S viewport delta requests from wall monitors or handheld tablets. */
    public static void handleViewportRequest(ServerPlayer player, MapViewportRequestPayload req) {
        ServerLevel level = player.level();
        if (DimensionInterference.isScrambled(level)) {
            return;
        }
        String playerTeam = TeamManager.teamIdOf(player);
        if (playerTeam.isEmpty() || (!req.teamId().isEmpty() && !req.teamId().equals(playerTeam))) {
            return;
        }
        String teamId = playerTeam;
        // Clamp viewport span so a malicious client cannot request an absurd region
        int minCx = req.minCx();
        int maxCx = Math.min(req.maxCx(), minCx + 128);
        int minCz = req.minCz();
        int maxCz = Math.min(req.maxCz(), minCz + 128);

        Map<Long, Long> known = new HashMap<>();
        long[] keys = req.knownChunkKeys();
        long[] ticks = req.knownTicks();
        if (keys != null && ticks != null) {
            int n = Math.min(keys.length, ticks.length);
            for (int i = 0; i < n; i++) {
                known.put(keys[i], ticks[i]);
            }
        }

        TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
        List<ChunkTile> delta = index.queryViewport(minCx, maxCx, minCz, maxCz, known, MAX_VIEWPORT_BATCH);
        long gameTick = level.getServer().overworld().getGameTime();
        String dimId = level.dimension().identifier().toString();
        if (!delta.isEmpty()) {
            sendTileBatch(player, teamId, dimId, delta, false, gameTick);
        }
        // Also serve any local offline-buffered tiles inside this viewport so offline recon persists while panning
        ReconBuffer buf = getOrLoadBuffer(level.getServer(), player.getUUID(), dimId);
        if (!buf.isEmpty()) {
            List<ChunkTile> localDelta = new ArrayList<>();
            for (ChunkTile tile : buf.peekTiles()) {
                if (tile.chunkX() >= minCx && tile.chunkX() <= maxCx
                        && tile.chunkZ() >= minCz && tile.chunkZ() <= maxCz) {
                    Long knownTick = known.get(tile.chunkKey());
                    if (knownTick == null || tile.surveyedAtTick() > knownTick) {
                        localDelta.add(tile);
                        if (localDelta.size() >= MAX_VIEWPORT_BATCH) {
                            break;
                        }
                    }
                }
            }
            if (!localDelta.isEmpty()) {
                sendTileBatch(player, teamId, dimId, localDelta, true, gameTick);
            }
        }
    }

    /** Handles C2S NATO POI create / edit / delete actions. */
    public static void handlePoiAction(ServerPlayer player, PoiActionPayload payload) {
        ServerLevel level = player.level();
        if (DimensionInterference.isScrambled(level)) {
            return;
        }
        String playerTeam = TeamManager.teamIdOf(player);
        if (playerTeam.isEmpty() || (!payload.teamId().isEmpty() && !payload.teamId().equals(playerTeam))) {
            return;
        }
        String teamId = playerTeam;
        TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
        long gameTick = level.getServer().overworld().getGameTime();
        if (payload.action() == PoiActionPayload.ACTION_DELETE) {
            index.deletePoi(payload.poiId());
        } else {
            TacticalPoi existing = index.getPoi(payload.poiId());
            String owner = existing != null ? existing.ownerName() : player.getName().getString();
            long created = existing != null ? existing.createdAtTick() : gameTick;
            int px = Math.max(-30_000_000, Math.min(30_000_000, payload.x()));
            int pz = Math.max(-30_000_000, Math.min(30_000_000, payload.z()));
            TacticalPoi updated = new TacticalPoi(
                    payload.poiId(),
                    payload.title(),
                    px,
                    pz,
                    TacticalPoi.Priority.byId(payload.priorityId()),
                    TacticalPoi.Category.byId(payload.categoryId()),
                    owner,
                    created,
                    payload.notes());
            if (!index.upsertPoi(updated, true)) {
                player.sendOverlayMessage(Component.literal("[MAP] Team POI limit (" + TeamMapIndex.MAX_POIS_PER_TEAM + ") reached.")
                        .withStyle(ChatFormatting.RED));
                return;
            }
        }
        broadcastOverlayForTeam(level.getServer(), level, teamId, gameTick);
    }

    private static void broadcastOverlays(MinecraftServer server, long gameTick) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.level();
            if (DimensionInterference.isScrambled(level)) {
                LAST_SIGNAL_PCT.put(player.getUUID(), 0);
                LAST_JAM_DOM.put(player.getUUID(), true);
                TrackedPlayer prev = PLAYER_TRACKS.get(player.getUUID());
                if (prev != null && prev.live) {
                    PLAYER_TRACKS.put(player.getUUID(), new TrackedPlayer(
                            prev.uuid, prev.teamId, prev.dimensionId, prev.name,
                            prev.x, prev.z, prev.yawDeg, false, prev.lastSeenTick));
                }
                String teamId = TeamManager.teamIdOf(player);
                if (!teamId.isEmpty()) {
                    sendOverlayToPlayer(player, level, teamId, gameTick);
                }
                continue;
            }
            String teamId = TeamManager.teamIdOf(player);
            if (!teamId.isEmpty()) {
                sendOverlayToPlayer(player, level, teamId, gameTick);
            }
        }
    }

    private static void broadcastOverlayForTeam(MinecraftServer server, ServerLevel level,
                                                String teamId, long gameTick) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() == level && teamId.equals(TeamManager.teamIdOf(p))) {
                sendOverlayToPlayer(p, level, teamId, gameTick);
            }
        }
    }

    private static void sendOverlayToPlayer(ServerPlayer player, ServerLevel level,
                                            String teamId, long gameTick) {
        String dimId = level.dimension().identifier().toString();
        if (DimensionInterference.isScrambled(level)) {
            ModernWarfareNetwork.sendToPlayer(player, new MapOverlayPayload(
                    teamId, dimId, gameTick, 0, true, 0, List.of(), List.of(), List.of()));
            return;
        }
        TeamMapIndex index = STORAGE.getOrLoad(level, teamId);
        List<TacticalPoi> pois = List.copyOf(index.allPois());

        List<MapOverlayPayload.PlayerMarker> markers = new ArrayList<>();
        for (TrackedPlayer tp : PLAYER_TRACKS.values()) {
            if (tp.teamId.equals(teamId) && tp.dimensionId.equals(dimId)) {
                boolean tx = RADIO_TX_UNTIL.getOrDefault(tp.uuid, 0L) >= gameTick;
                markers.add(new MapOverlayPayload.PlayerMarker(
                        tp.uuid, tp.name, tp.x, tp.z, tp.yawDeg, tp.live, tp.lastSeenTick, tx));
            }
        }

        List<MapOverlayPayload.RelayMarker> relays = new ArrayList<>();
        for (FieldRelayBlockEntity relay : CommsWorldRegistry.teamRelayEntities(level, teamId)) {
            BlockPos rp = relay.getBlockPos();
            relays.add(new MapOverlayPayload.RelayMarker(
                    rp.getX(),
                    rp.getZ(),
                    (int) Math.round(FieldRelayBlockEntity.RELAY_RANGE),
                    relay.isOperational(),
                    relay.batteryPercent()));
        }

        ReconBuffer buf = getOrLoadBuffer(level.getServer(), player.getUUID(), dimId);
        int bufCount = buf.size();
        int sigPct = LAST_SIGNAL_PCT.getOrDefault(player.getUUID(), 0);
        boolean jamDom = LAST_JAM_DOM.getOrDefault(player.getUUID(), false);

        ModernWarfareNetwork.sendToPlayer(player, new MapOverlayPayload(
                teamId, dimId, gameTick, sigPct, jamDom, bufCount, pois, markers, relays));
    }

    private static void pushTilesToTeam(MinecraftServer server, ServerLevel level, String teamId,
                                        List<ChunkTile> tiles, boolean localUnsynced, long gameTick) {
        if (tiles.isEmpty()) {
            return;
        }
        String dimId = level.dimension().identifier().toString();
        byte[] compressed;
        try {
            compressed = RegionCodec.encodeTiles(tiles);
        } catch (IOException e) {
            return;
        }
        MapTilesPayload payload = new MapTilesPayload(teamId, dimId, gameTick, localUnsynced, compressed);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() == level && teamId.equals(TeamManager.teamIdOf(p))) {
                ModernWarfareNetwork.sendToPlayer(p, payload);
            }
        }
    }

    private static void sendTileBatch(ServerPlayer player, String teamId, String dimId,
                                      List<ChunkTile> tiles, boolean localUnsynced, long gameTick) {
        if (tiles.isEmpty()) {
            return;
        }
        try {
            byte[] compressed = RegionCodec.encodeTiles(tiles);
            ModernWarfareNetwork.sendToPlayer(player,
                    new MapTilesPayload(teamId, dimId, gameTick, localUnsynced, compressed));
        } catch (IOException ignored) {
            // Best-effort tile batch compression
        }
    }
}
