package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.OverpressureConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;

/**
 * Self-expiring async chunk-ticket manager for large and long-range detonations.
 *
 * <p>Minecraft's {@link ServerChunkCache#addTicketWithRadius(TicketType, ChunkPos, int)} schedules
 * chunk loading/generation on background worker threads without blocking the main server tick.
 * Holding a {@link #BLAST} ticket for the duration of an {@link ActiveBlastJob} prevents distant
 * missiles from losing chunks mid-explosion (cratering, tree felling, fragile glass, and fallout
 * ash all complete cleanly) and lets approaching munitions pre-warm the target footprint before
 * impact so detonation starts with zero main-thread stall.
 */
public final class BlastChunkTickets {

    /** Ticket lifetime in ticks (3s) — auto-expires cleanly once the blast finishes or server stops. */
    public static final int TICKET_TTL_TICKS = 60;

    /** Refresh cadence in ticks (1s) while a blast job or approaching missile holds the region. */
    public static final int REFRESH_INTERVAL_TICKS = 20;

    private static final int BLAST_FLAGS =
            TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED;

    public static final TicketType BLAST = Registry.register(
            BuiltInRegistries.TICKET_TYPE,
            Overpressure.id("blast"),
            new TicketType(TICKET_TTL_TICKS, BLAST_FLAGS));

    /** Loads land without starting it. {@link LandWaker} does that a little at a time. */
    private static final TicketType LAND = Registry.register(
            BuiltInRegistries.TICKET_TYPE,
            Overpressure.id("blast_land"),
            new TicketType(TICKET_TTL_TICKS, TicketType.FLAG_LOADING | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED));

    private BlastChunkTickets() {
    }

    public static void register() {
        // Static initializers perform registry registration.
    }

    /**
     * Computes the bounded chunk-ticket radius needed to cover a horizontal blast footprint of
     * {@code radiusBlocks}, respecting {@link OverpressureConfig#maxBlastChunkLoadRadius()}.
     *
     * <p>A Minecraft ticket of radius {@code R} keeps all chunks within Chebyshev distance {@code <= R}
     * at {@code FullChunkStatus.FULL} (covering at least {@code 16 * R} blocks in every direction
     * from the center chunk). Adding a 1-chunk margin (up to the config cap) avoids clipping when
     * the detonation sits near the edge of its center chunk.
     */
    public static int chunkRadiusForBlocks(double radiusBlocks) {
        int cap = OverpressureConfig.maxBlastChunkLoadRadius();
        if (cap <= 0 || !Double.isFinite(radiusBlocks) || radiusBlocks <= 0.0) {
            return 0;
        }
        int needed = (int) Math.ceil(radiusBlocks / 16.0) + 1;
        return Math.max(1, Math.min(cap, needed));
    }

    /**
     * Loads the land around {@code center} at once and has it start to run from the middle outwards. The
     * radius is clamped to {@link OverpressureConfig#maxBlastChunkLoadRadius()}. Lasts a few seconds, so ask
     * again every {@link #REFRESH_INTERVAL_TICKS}.
     */
    public static void keepLoaded(ServerLevel level, ChunkPos center, int chunkRadius) {
        int clamped = Math.min(chunkRadius, OverpressureConfig.maxBlastChunkLoadRadius());
        if (clamped <= 0) {
            return;
        }
        level.getChunkSource().addTicketWithRadius(LAND, center, clamped);
        LandWaker.ask(level, center, clamped);
    }

    /**
     * Asynchronously pre-warms the chunks around {@code targetPos} for an imminent detonation with
     * expected effect radius {@code blastRadiusBlocks}. Safe to call repeatedly as a missile
     * approaches; Minecraft deduplicates matching tickets and refreshes their TTL.
     */
    public static void prewarm(ServerLevel level, BlockPos targetPos, double blastRadiusBlocks) {
        int r = chunkRadiusForBlocks(blastRadiusBlocks);
        if (r > 0) {
            keepLoaded(level, ChunkPos.containing(targetPos), r);
        }
    }

    /**
     * Non-blocking check returning {@code true} if every in-bounds chunk intersecting the horizontal
     * circle of radius {@code checkRadiusBlocks} around {@code (originX, originZ)} is currently
     * loaded at {@code FULL} status.
     */
    public static boolean areBlastChunksLoaded(
            ServerLevel level, int originX, int originZ, int checkRadiusBlocks) {
        if (checkRadiusBlocks <= 0) {
            return true;
        }
        ServerChunkCache chunkSource = level.getChunkSource();
        WorldBorder border = level.getWorldBorder();
        double minBorderX = border.getMinX();
        double maxBorderX = border.getMaxX();
        double minBorderZ = border.getMinZ();
        double maxBorderZ = border.getMaxZ();

        int minCX = (originX - checkRadiusBlocks) >> 4;
        int maxCX = (originX + checkRadiusBlocks) >> 4;
        int minCZ = (originZ - checkRadiusBlocks) >> 4;
        int maxCZ = (originZ + checkRadiusBlocks) >> 4;
        long rSq = (long) checkRadiusBlocks * (long) checkRadiusBlocks;

        for (int cz = minCZ; cz <= maxCZ; cz++) {
            int chunkMinZ = cz << 4;
            int chunkMaxZ = chunkMinZ + 15;
            if (chunkMaxZ < minBorderZ || chunkMinZ > maxBorderZ) {
                continue;
            }
            long dz = clampDistance(originZ, chunkMinZ, chunkMaxZ);
            long dzSq = dz * dz;
            if (dzSq > rSq) {
                continue;
            }
            for (int cx = minCX; cx <= maxCX; cx++) {
                int chunkMinX = cx << 4;
                int chunkMaxX = chunkMinX + 15;
                if (chunkMaxX < minBorderX || chunkMinX > maxBorderX) {
                    continue;
                }
                long dx = clampDistance(originX, chunkMinX, chunkMaxX);
                if (dx * dx + dzSq > rSq) {
                    continue;
                }
                if (chunkSource.getChunkNow(cx, cz) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static long clampDistance(int coord, int min, int max) {
        if (coord < min) {
            return (long) min - coord;
        }
        if (coord > max) {
            return (long) coord - max;
        }
        return 0L;
    }
}
