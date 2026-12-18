package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.ReconBuffer;
import com.conasg.modernwarfare.core.map.RegionCodec;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.map.TeamMapIndex;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Per-(team, dimension) disk-backed region store inside {@code <world>/data/modern_warfare_maps/}.
 * Stores chunks in compressed {@code 32×32}-chunk {@code .mwmap} region files and POIs in {@code pois.dat}.
 */
public final class TeamMapStorage {

    private static final Logger LOGGER = LoggerFactory.getLogger(TeamMapStorage.class);
    private static final int POI_MAGIC = 0x4D575049; // "MWPI"
    private static final int POI_VERSION = 1;

    private final Map<String, TeamMapIndex> indices = new ConcurrentHashMap<>();

    public TeamMapIndex getOrLoad(ServerLevel level, String teamId) {
        String safeTeam = sanitizePathSegment(teamId);
        String dimKey = sanitizePathSegment(level.dimension().identifier().toString());
        String mapKey = safeTeam + "|" + dimKey;
        return indices.computeIfAbsent(mapKey, k -> loadIndex(level.getServer(), safeTeam, dimKey));
    }

    public void flushAll(MinecraftServer server) {
        for (Map.Entry<String, TeamMapIndex> entry : indices.entrySet()) {
            String[] parts = entry.getKey().split("\\|", 2);
            if (parts.length != 2) {
                continue;
            }
            flushIndex(server, parts[0], parts[1], entry.getValue());
        }
    }

    public void clear() {
        indices.clear();
    }

    /** Loads a player's persisted offline recon buffer for {@code dimId} (survives logout/restarts). */
    public ReconBuffer loadPlayerBuffer(MinecraftServer server, UUID playerId, String dimId) {
        ReconBuffer buf = new ReconBuffer();
        Path file = playerBufferFile(server, playerId, dimId);
        if (!Files.isRegularFile(file)) {
            return buf;
        }
        try {
            byte[] raw = Files.readAllBytes(file);
            for (ChunkTile tile : RegionCodec.decodeTiles(raw)) {
                buf.stage(tile);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to load player recon buffer {}", file, e);
        }
        return buf;
    }

    /** Saves (or deletes if empty) a player's offline recon buffer for {@code dimId}. */
    public void savePlayerBuffer(MinecraftServer server, UUID playerId, String dimId, ReconBuffer buf) {
        Path file = playerBufferFile(server, playerId, dimId);
        try {
            if (buf == null || buf.isEmpty()) {
                Files.deleteIfExists(file);
                return;
            }
            writeAtomically(file, RegionCodec.encodeTiles(buf.peekTiles()));
        } catch (IOException e) {
            LOGGER.warn("Failed to save player recon buffer {}", file, e);
        }
    }

    /** Deletes all persisted offline recon buffers for {@code playerId} (invoked on death). */
    public void deleteAllPlayerBuffers(MinecraftServer server, UUID playerId) {
        Path dir = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("modern_warfare_maps")
                .resolve("_player_buffers")
                .resolve(playerId.toString());
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            files.forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // Best-effort buffer file cleanup
                }
            });
        } catch (IOException ignored) {
            // Best-effort buffer directory cleanup
        }
    }

    private static Path playerBufferFile(MinecraftServer server, UUID playerId, String dimId) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("modern_warfare_maps")
                .resolve("_player_buffers")
                .resolve(playerId.toString())
                .resolve(sanitizePathSegment(dimId) + ".mwmap");
    }

    private TeamMapIndex loadIndex(MinecraftServer server, String safeTeam, String dimKey) {
        TeamMapIndex index = new TeamMapIndex();
        Path dir = teamDimDir(server, safeTeam, dimKey);
        if (!Files.isDirectory(dir)) {
            return index;
        }
        // Load all .mwmap region files
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(p -> p.getFileName().toString().endsWith(".mwmap")).forEach(file -> {
                try {
                    byte[] raw = Files.readAllBytes(file);
                    List<ChunkTile> tiles = RegionCodec.decodeTiles(raw);
                    for (ChunkTile tile : tiles) {
                        index.putTile(tile, false);
                    }
                } catch (IOException e) {
                    LOGGER.warn("Failed to load map region {}", file, e);
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Failed to list map directory {}", dir, e);
        }

        // Load POIs
        Path poiFile = dir.resolve("pois.dat");
        if (Files.isRegularFile(poiFile)) {
            try (DataInputStream in = new DataInputStream(Files.newInputStream(poiFile))) {
                int magic = in.readInt();
                int ver = in.readInt();
                if (magic == POI_MAGIC && ver == POI_VERSION) {
                    int count = Math.min(2048, Math.max(0, in.readInt()));
                    for (int i = 0; i < count; i++) {
                        UUID id = new UUID(in.readLong(), in.readLong());
                        String title = in.readUTF();
                        int x = in.readInt();
                        int z = in.readInt();
                        TacticalPoi.Priority prio = TacticalPoi.Priority.byId(in.readUTF());
                        TacticalPoi.Category cat = TacticalPoi.Category.byId(in.readUTF());
                        String owner = in.readUTF();
                        long created = in.readLong();
                        String notes = in.readUTF();
                        index.upsertPoi(new TacticalPoi(id, title, x, z, prio, cat, owner, created, notes), false);
                    }
                } else {
                    LOGGER.warn("Ignoring POI file {} with magic=0x{} version={}",
                            poiFile, Integer.toHexString(magic), ver);
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to load POI file {}", poiFile, e);
            }
        }
        return index;
    }

    private void flushIndex(MinecraftServer server, String safeTeam, String dimKey, TeamMapIndex index) {
        Set<RegionCodec.RegionKey> dirtyRegions = index.drainDirtyRegions();
        boolean dirtyPois = index.consumePoisDirty();
        if (dirtyRegions.isEmpty() && !dirtyPois) {
            return;
        }
        Path dir = teamDimDir(server, safeTeam, dimKey);
        try {
            Files.createDirectories(dir);
            for (RegionCodec.RegionKey rk : dirtyRegions) {
                List<ChunkTile> regionTiles = index.tilesInRegion(rk);
                if (!regionTiles.isEmpty()) {
                    byte[] bytes = RegionCodec.encodeTiles(regionTiles);
                    writeAtomically(dir.resolve(rk.fileName()), bytes);
                }
            }
            if (dirtyPois) {
                Path poiFile = dir.resolve("pois.dat");
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (DataOutputStream out = new DataOutputStream(baos)) {
                    out.writeInt(POI_MAGIC);
                    out.writeInt(POI_VERSION);
                    var all = index.allPois();
                    out.writeInt(all.size());
                    for (TacticalPoi poi : all) {
                        out.writeLong(poi.id().getMostSignificantBits());
                        out.writeLong(poi.id().getLeastSignificantBits());
                        out.writeUTF(poi.title());
                        out.writeInt(poi.x());
                        out.writeInt(poi.z());
                        out.writeUTF(poi.priority().id());
                        out.writeUTF(poi.category().id());
                        out.writeUTF(poi.ownerName());
                        out.writeLong(poi.createdAtTick());
                        out.writeUTF(poi.notes());
                    }
                }
                writeAtomically(poiFile, baos.toByteArray());
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to flush map data to {}", dir, e);
        }
    }

    private static void writeAtomically(Path target, byte[] bytes) throws IOException {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path teamDimDir(MinecraftServer server, String safeTeam, String dimKey) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("modern_warfare_maps")
                .resolve(safeTeam)
                .resolve(dimKey);
    }

    private static String sanitizePathSegment(String raw) {
        if (raw == null || raw.isBlank()) {
            return "default";
        }
        String cleaned = raw.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (cleaned.equals(".") || cleaned.equals("..") || cleaned.contains("..")) {
            return "default";
        }
        return cleaned;
    }
}
