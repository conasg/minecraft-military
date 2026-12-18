package com.conasg.acoustics.mc;

import com.conasg.acoustics.core.AcousticEventSpec;
import com.conasg.acoustics.core.AcousticLod;
import com.conasg.acoustics.core.AcousticPhysics;
import com.conasg.acoustics.mc.network.AcousticImpulsePayload;
import com.conasg.acoustics.mc.network.AcousticsNetwork;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Explicit opt-in server-side API for emitting long-range physical acoustic events.
 *
 * <p>Performs {@code O(players)} energy, received-SPL, and LOD classification across
 * {@link ServerLevel#players()} with <b>zero chunk loading</b> and zero block queries, sending
 * compact {@link AcousticImpulsePayload} packets only to players within audible range (including
 * {@code 1,000–3,500+} blocks away across unloaded chunks).
 */
public final class AcousticsServer {

    private static final AtomicInteger NEXT_EVENT_ID = new AtomicInteger(1);

    /** Per-player server dispatch record returned inside {@link DispatchSummary}. */
    public record Recipient(
            UUID playerId,
            String playerName,
            double distanceBlocks,
            double receivedSplDb,
            AcousticLod lod,
            boolean packetSent) {
    }

    /** Summary of one server-side acoustic emission (useful for commands, logging, and tests). */
    public record DispatchSummary(
            int eventId,
            AcousticEventSpec spec,
            double maxAudibleRangeBlocks,
            List<Recipient> audibleRecipients,
            int culledPlayerCount) {

        public int audibleCount() {
            return audibleRecipients.size();
        }
    }

    private AcousticsServer() {}

    /**
     * Emits a procedural explosion impulse driven by {@code energyMJ} at {@code (x, y, z)}.
     * Never loads chunks; works seamlessly across 1,000+ block distances in multiplayer.
     */
    public static DispatchSummary emitExplosion(
            ServerLevel level, double x, double y, double z, double energyMJ, long seed) {
        return emit(level, AcousticEventSpec.explosion(x, y, z, energyMJ, seed));
    }

    /**
     * Emits a bassy, earth-shaking kinetic/seismic ground-slam impulse (e.g. hypersonic ballistic
     * missile or inert RV impact) with full long-range speed-of-sound propagation and terrain echoes.
     */
    public static DispatchSummary emitKineticSlam(
            ServerLevel level, double x, double y, double z, double energyMJ, long seed) {
        return emit(level, AcousticEventSpec.kineticSlam(x, y, z, energyMJ, seed));
    }

    /**
     * Emits a custom long-range sound event at {@code (x, y, z)} with explicit acoustic energy
     * (and optional custom reference SPL @ 1 m if {@code customSourceSplDb > 0}).
     */
    public static DispatchSummary emitSound(
            ServerLevel level,
            double x,
            double y,
            double z,
            double energyMJ,
            double customSourceSplDb,
            Identifier soundEventId,
            boolean supersonicNearField,
            long seed) {
        String idStr = soundEventId != null ? soundEventId.toString() : "";
        return emit(level, AcousticEventSpec.customSound(
                x, y, z, energyMJ, customSourceSplDb, idStr, supersonicNearField, seed));
    }

    /**
     * Evaluates {@code spec} against every player in {@code level} in {@code O(players)} with zero
     * chunk access and dispatches {@link AcousticImpulsePayload} only to audible players.
     */
    public static DispatchSummary emit(ServerLevel level, AcousticEventSpec spec) {
        int eventId = NEXT_EVENT_ID.getAndIncrement();
        if (!AcousticsConfig.enabled()) {
            return new DispatchSummary(eventId, spec, 0.0, List.of(), level.players().size());
        }
        double maxRange = Math.min(
                AcousticPhysics.maxAudibleRangeBlocks(spec),
                AcousticsConfig.maxAudibleRangeCapBlocks());
        double maxRangeSq = maxRange * maxRange;

        List<Recipient> recipients = new ArrayList<>();
        int culled = 0;

        for (ServerPlayer player : level.players()) {
            double dx = player.getX() - spec.x();
            double dy = player.getEyeY() - spec.y();
            double dz = player.getZ() - spec.z();
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > maxRangeSq) {
                culled++;
                continue;
            }
            double dist = Math.sqrt(distSq);
            AcousticLod lod = AcousticPhysics.classifyLod(spec, dist);
            if (!lod.isAudible()) {
                culled++;
                continue;
            }
            double rxDb = AcousticPhysics.receivedSplDb(spec, dist);
            AcousticImpulsePayload payload = AcousticImpulsePayload.fromSpec(eventId, spec, lod);
            boolean sent = AcousticsNetwork.sendImpulse(player, payload);
            recipients.add(new Recipient(
                    player.getUUID(),
                    player.getScoreboardName(),
                    dist,
                    rxDb,
                    lod,
                    sent));
        }

        return new DispatchSummary(
                eventId,
                spec,
                maxRange,
                Collections.unmodifiableList(recipients),
                culled);
    }
}
