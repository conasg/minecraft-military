package com.conasg.acoustics.mc.client;

import com.conasg.acoustics.core.AcousticEventSpec;
import com.conasg.acoustics.core.AcousticLod;
import com.conasg.acoustics.core.AcousticPhysics;
import com.conasg.acoustics.core.HeightQuery;
import com.conasg.acoustics.core.ReflectionTap;
import com.conasg.acoustics.core.SlapBackSolver;
import com.conasg.acoustics.core.TerrainReflectorMap;
import com.conasg.acoustics.mc.network.AcousticDebugPayload;
import com.conasg.acoustics.mc.network.AcousticImpulsePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client-side acoustic propagation scheduler, cached listener terrain reflector map, local
 * loaded-chunk occlusion/enclosure prober, voice-budgeted directional slap-back echo spawner,
 * and live telemetry feed for {@link AcousticsDebugHud} and {@link AcousticsDebugRenderer}.
 */
public final class AcousticPropagationManager {

    /** Global concurrent reflection voice budget across all overlapping events. */
    public static final int MAX_CONCURRENT_REFLECTION_VOICES = 14;

    private static final double REFLECTOR_REBUILD_MOVE_BLOCKS = 8.0;
    private static final int REFLECTOR_REBUILD_INTERVAL_TICKS = 20;
    private static final int MAX_OCCLUSION_PROBE_BLOCKS = 48;
    private static final int MAX_RECENT_TELEMETRY = 8;
    private static final int TELEMETRY_LIFETIME_TICKS = 160; // 8 seconds
    private static final int BOUNCE_RAY_LIFETIME_TICKS = 120; // 6 seconds

    /** Active wavefront still traveling at speed of sound toward the listener. */
    public static final class InFlightWavefront {
        public final int eventId;
        public final AcousticEventSpec spec;
        public final AcousticLod lod;
        public final long startTick;
        public double currentDistBlocks;
        public double remainingEtaSeconds;
        public double estimatedSplDb;
        /** The sound itself, worked out while it is still on its way. */
        @Nullable
        private CompletableFuture<short[]> waveform;

        private short[] soundAt(double dist) {
            CompletableFuture<short[]> made = waveform;
            return made == null || made.isCompletedExceptionally() ? DynamicAcousticAudio.synthesize(spec, dist) : made.join();
        }

        InFlightWavefront(int eventId, AcousticEventSpec spec, AcousticLod lod, long startTick,
                          double dist, double etaSec, double estDb) {
            this.eventId = eventId;
            this.spec = spec;
            this.lod = lod;
            this.startTick = startTick;
            this.currentDistBlocks = dist;
            this.remainingEtaSeconds = etaSec;
            this.estimatedSplDb = estDb;
        }
    }

    /** Queued directional slap-back echo waiting for its exact physical round-trip delay. */
    private static final class PendingReflection {
        final int eventId;
        final AcousticEventSpec spec;
        final ReflectionTap tap;
        final double directReceivedSplDb;
        final double triggerTick;
        final double priority;
        @Nullable
        private CompletableFuture<short[]> waveform;

        PendingReflection(int eventId, AcousticEventSpec spec, ReflectionTap tap,
                          double directReceivedSplDb, double triggerTick) {
            this.eventId = eventId;
            this.spec = spec;
            this.tap = tap;
            this.directReceivedSplDb = directReceivedSplDb;
            this.triggerTick = triggerTick;
            this.priority = tap.score() * Math.max(0.1, AcousticPhysics.receivedSplToGain(directReceivedSplDb));
        }
    }

    /** Tracks one currently playing reflection voice until its PCM buffer finishes. */
    private record ActiveReflectionVoice(double expireTick, double priority) {}

    /** HUD telemetry row for an arrived direct boom or directional slap-back reflection. */
    public record VoiceTelemetry(
            int eventId,
            boolean isReflection,
            double distanceBlocks,
            double bearingDeg,
            int bounceDelayMs,
            double cutoffHz,
            float occlusion,
            double receivedSplDb,
            double durationSeconds,
            long recordedTick,
            long expiresTick) {
    }

    /** Snapshot of a queued upcoming slap-back echo for live countdown display in the debug HUD. */
    public record QueuedReflectionView(
            int eventId,
            double bearingDeg,
            double reflectorDistBlocks,
            double remainingSeconds,
            double gain) {
    }

    /** 3D debug bounce path rendered when {@code /acoustics debug rays} is enabled. */
    public record DebugBounceRay(
            double sourceX, double sourceY, double sourceZ,
            double bounceX, double bounceY, double bounceZ,
            double listenerX, double listenerY, double listenerZ,
            float gain,
            long expiresTick) {
    }

    /** Listener notified on the exact client tick a direct acoustic wavefront arrives at the listener. */
    @FunctionalInterface
    public interface ArrivalListener {
        void onWavefrontArrived(double originX, double originY, double originZ);
    }

    private static final List<InFlightWavefront> IN_FLIGHT = new ArrayList<>();
    private static final List<PendingReflection> PENDING_REFLECTIONS = new ArrayList<>();
    /** Echoes that are due, but still being worked out. */
    private static final List<PendingReflection> MAKING_REFLECTIONS = new ArrayList<>();
    private static final double PREPARE_SECONDS = 1.5;
    private static final double LATEST_SECONDS = 0.1;
    private static final List<ActiveReflectionVoice> ACTIVE_REFLECTION_VOICES = new ArrayList<>();
    private static final List<VoiceTelemetry> RECENT_VOICES = new ArrayList<>();
    private static final List<DebugBounceRay> DEBUG_BOUNCE_RAYS = new ArrayList<>();
    private static final List<ArrivalListener> ARRIVAL_LISTENERS = new CopyOnWriteArrayList<>();
    private static final AtomicInteger NEXT_LOCAL_EVENT_ID = new AtomicInteger(-1);

    private static TerrainReflectorMap reflectorMap = TerrainReflectorMap.empty();
    private static long lastReflectorScanTick = Long.MIN_VALUE;
    private static float cachedIndoorEnclosure;
    private static long clientTick;

    private static boolean debugHudEnabled;
    private static boolean debugRaysEnabled;

    private AcousticPropagationManager() {}

    public static void addArrivalListener(ArrivalListener listener) {
        if (listener != null) {
            ARRIVAL_LISTENERS.add(listener);
        }
    }

    public static void removeArrivalListener(ArrivalListener listener) {
        if (listener != null) {
            ARRIVAL_LISTENERS.remove(listener);
        }
    }

    private static void notifyArrivalListeners(double ox, double oy, double oz) {
        for (ArrivalListener listener : ARRIVAL_LISTENERS) {
            listener.onWavefrontArrived(ox, oy, oz);
        }
    }

    /**
     * Immediately plays a caller-supplied mono 44.1 kHz 16-bit PCM impulse (e.g. specialized
     * Overpressure Napalm, Magnesium Thermite, contained underground seismic thump, or EMP bursts)
     * through Acoustics' hardware EFX pool, SPR-hybrid coexistence, directional slap-back echo
     * spawner, arrival listeners, and debug telemetry HUD.
     */
    public static void playCustomImpulse(
            AcousticEventSpec spec,
            short[] customDirectPcm,
            boolean allowReflections,
            SoundSource soundSource) {
        playImpulse(spec, customDirectPcm, allowReflections, soundSource, false);
    }

    /**
     * Plays a caller-supplied impulse that reaches the listener through the ground: surrounding walls do
     * not muffle it, and arrival listeners are not told because the air blast is still on its way.
     */
    public static void playGroundBorne(AcousticEventSpec spec, short[] pcm, SoundSource soundSource) {
        playImpulse(spec, pcm, false, soundSource, true);
    }

    private static void playImpulse(
            AcousticEventSpec spec,
            short[] customDirectPcm,
            boolean allowReflections,
            SoundSource soundSource,
            boolean groundBorne) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || customDirectPcm == null || customDirectPcm.length == 0) {
            return;
        }
        ClientLevel level = mc.level;
        Vec3 listener = mc.getSoundManager().getListenerTransform().position();
        double dist = spec.distanceTo(listener.x, listener.y, listener.z);
        double maxRange = Math.max(240.0, AcousticPhysics.maxAudibleRangeBlocks(spec));
        if (dist > maxRange) {
            return;
        }

        if (!groundBorne) {
            notifyArrivalListeners(spec.x(), spec.y(), spec.z());
        }

        double rxDb = Math.max(AcousticPhysics.AUDIBILITY_THRESHOLD_DB + 4.0,
                AcousticPhysics.receivedSplDb(spec, dist));
        AcousticLod lod = AcousticPhysics.classifyLod(spec, dist);
        float occlusion;
        if (groundBorne) {
            occlusion = 0.0f;
        } else if (allowReflections && lod.localOcclusionProbe()) {
            occlusion = probeLocalOcclusion(level, listener, spec.x(), spec.y(), spec.z(), dist);
        } else {
            occlusion = Math.min(0.45f, cachedIndoorEnclosure * 0.55f);
        }

        double cutoffHz = AcousticPhysics.effectiveCutoffHz(dist, occlusion);
        float lpGain = AcousticPhysics.occlusionToEfxGain(occlusion);
        float lpGainHf = AcousticPhysics.cutoffHzToEfxGainHf(cutoffHz);

        OpenAlEfxManager.EfxParams efxParams = new OpenAlEfxManager.EfxParams(
                lpGain, lpGainHf, (float) cutoffHz, occlusion, cachedIndoorEnclosure);

        double durSec = DynamicAcousticAudio.playCustomDirect(
                spec.x(), spec.y(), spec.z(),
                customDirectPcm, dist, rxDb, maxRange, efxParams, soundSource);
        if (durSec <= 0.0) {
            return;
        }

        int eventId = NEXT_LOCAL_EVENT_ID.getAndDecrement();
        double directBearing = (Math.toDegrees(Math.atan2(spec.x() - listener.x, -(spec.z() - listener.z))) + 360.0) % 360.0;
        recordTelemetry(new VoiceTelemetry(
                eventId,
                false,
                dist,
                directBearing,
                0,
                cutoffHz,
                occlusion,
                rxDb,
                durSec,
                clientTick,
                clientTick + TELEMETRY_LIFETIME_TICKS));

        if (allowReflections && lod.maxReflectionTaps() > 0 && reflectorMap.reflectorCount() > 0) {
            List<ReflectionTap> taps = SlapBackSolver.solve(
                    spec, listener.x, listener.y, listener.z, reflectorMap, lod.maxReflectionTaps());
            for (ReflectionTap tap : taps) {
                double triggerTick = clientTick + tap.extraDelayTicks();
                PENDING_REFLECTIONS.add(new PendingReflection(
                        eventId, spec, tap, rxDb, triggerTick));
            }
        }
    }

    public static void handleImpulse(AcousticImpulsePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        AcousticEventSpec spec = payload.toSpec();
        Vec3 listener = mc.getSoundManager().getListenerTransform().position();
        double dist = spec.distanceTo(listener.x, listener.y, listener.z);
        double eta = AcousticPhysics.propagationTimeSeconds(spec, dist);
        double estDb = AcousticPhysics.receivedSplDb(spec, dist);

        IN_FLIGHT.add(new InFlightWavefront(
                payload.eventId(), spec, payload.lod(), clientTick, dist, eta, estDb));
    }

    public static void handleDebugAction(byte action) {
        switch (action) {
            case AcousticDebugPayload.ACTION_TOGGLE_HUD -> debugHudEnabled = !debugHudEnabled;
            case AcousticDebugPayload.ACTION_HUD_ON -> debugHudEnabled = true;
            case AcousticDebugPayload.ACTION_HUD_OFF -> debugHudEnabled = false;
            case AcousticDebugPayload.ACTION_TOGGLE_RAYS -> debugRaysEnabled = !debugRaysEnabled;
            case AcousticDebugPayload.ACTION_CLEAR -> clearTelemetryAndActive();
            default -> {}
        }
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        clientTick++;
        ClientLevel level = mc.level;
        Vec3 listener = mc.getSoundManager().getListenerTransform().position();

        // 1. Update cached listener polar TerrainReflectorMap strictly inside loaded chunks
        if (lastReflectorScanTick == Long.MIN_VALUE
                || (clientTick - lastReflectorScanTick) >= REFLECTOR_REBUILD_INTERVAL_TICKS
                || reflectorMap.needsRebuild(listener.x, listener.y, listener.z, REFLECTOR_REBUILD_MOVE_BLOCKS)) {
            rebuildReflectorMap(level, listener);
            cachedIndoorEnclosure = probeIndoorEnclosure(level, listener);
            lastReflectorScanTick = clientTick;
        }

        // 2. Expire finished reflection voices, telemetry rows, and debug bounce rays
        ACTIVE_REFLECTION_VOICES.removeIf(v -> clientTick >= v.expireTick());
        RECENT_VOICES.removeIf(v -> clientTick >= v.expiresTick());
        DEBUG_BOUNCE_RAYS.removeIf(r -> clientTick >= r.expiresTick());

        // 3. Advance in-flight wavefronts and trigger direct arrivals + slap-back queue
        Iterator<InFlightWavefront> wfIt = IN_FLIGHT.iterator();
        while (wfIt.hasNext()) {
            InFlightWavefront wf = wfIt.next();
            double dist = wf.spec.distanceTo(listener.x, listener.y, listener.z);
            double totalTravelSec = AcousticPhysics.propagationTimeSeconds(wf.spec, dist);
            double elapsedSec = (clientTick - wf.startTick) / AcousticPhysics.TICKS_PER_SECOND;
            double remainingSec = totalTravelSec - elapsedSec;

            wf.currentDistBlocks = dist;
            wf.remainingEtaSeconds = Math.max(0.0, remainingSec);
            wf.estimatedSplDb = AcousticPhysics.receivedSplDb(wf.spec, dist);

            if (wf.waveform == null && remainingSec <= PREPARE_SECONDS && wf.spec.usesProceduralSynthesis()
                    && wf.estimatedSplDb >= AcousticPhysics.AUDIBILITY_THRESHOLD_DB) {
                wf.waveform = DynamicAcousticAudio.prepareDirect(wf.spec, dist);
            }
            // For something very close there may be no time to prepare. A moment late is better than a frozen picture
            boolean ready = wf.waveform == null || wf.waveform.isDone() || remainingSec < -LATEST_SECONDS;
            if (remainingSec <= 0.0 && ready) {
                wfIt.remove();
                onWavefrontArrived(level, listener, wf);
            }
        }

        playFinishedReflections(listener);

        // 4. Trigger due directional slap-back reflections under the global 14-voice cap
        if (!PENDING_REFLECTIONS.isEmpty()) {
            List<PendingReflection> due = new ArrayList<>();
            Iterator<PendingReflection> prIt = PENDING_REFLECTIONS.iterator();
            while (prIt.hasNext()) {
                PendingReflection pr = prIt.next();
                if (clientTick >= pr.triggerTick) {
                    prIt.remove();
                    due.add(pr);
                }
            }
            if (!due.isEmpty()) {
                due.sort(Comparator.comparingDouble((PendingReflection p) -> p.priority).reversed());
                for (PendingReflection pr : due) {
                    if (ACTIVE_REFLECTION_VOICES.size() + MAKING_REFLECTIONS.size() >= MAX_CONCURRENT_REFLECTION_VOICES) {
                        break;
                    }
                    pr.waveform = DynamicAcousticAudio.prepareReflection(pr.spec, pr.tap);
                    MAKING_REFLECTIONS.add(pr);
                }
            }
        }
    }

    /** Plays the echoes whose sound is worked out by now, a tick or so after they were due. */
    private static void playFinishedReflections(Vec3 listener) {
        Iterator<PendingReflection> it = MAKING_REFLECTIONS.iterator();
        while (it.hasNext()) {
            PendingReflection pr = it.next();
            CompletableFuture<short[]> waveform = pr.waveform;
            if (waveform != null && waveform.isDone()) {
                it.remove();
                if (!waveform.isCompletedExceptionally()) {
                    spawnReflectionVoice(listener, pr, waveform.join());
                }
            }
        }
    }

    private static void onWavefrontArrived(ClientLevel level, Vec3 listener, InFlightWavefront wf) {
        // Notify arrival listeners (e.g. retarded-time missile engine loops) on the exact shockwave tick
        notifyArrivalListeners(wf.spec.x(), wf.spec.y(), wf.spec.z());

        double dist = wf.currentDistBlocks;
        double rxDb = AcousticPhysics.receivedSplDb(wf.spec, dist);
        if (rxDb < AcousticPhysics.AUDIBILITY_THRESHOLD_DB) {
            return;
        }

        float occlusion = wf.lod.localOcclusionProbe()
                ? probeLocalOcclusion(level, listener, wf.spec.x(), wf.spec.y(), wf.spec.z(), dist)
                : Math.min(0.45f, cachedIndoorEnclosure * 0.55f);

        double cutoffHz = AcousticPhysics.effectiveCutoffHz(dist, occlusion);
        float lpGain = AcousticPhysics.occlusionToEfxGain(occlusion);
        float lpGainHf = AcousticPhysics.cutoffHzToEfxGainHf(cutoffHz);

        OpenAlEfxManager.EfxParams efxParams = new OpenAlEfxManager.EfxParams(
                lpGain, lpGainHf, (float) cutoffHz, occlusion, cachedIndoorEnclosure);

        double durSec = DynamicAcousticAudio.playDirect(wf.spec, () -> wf.soundAt(dist), dist, rxDb, efxParams);
        if (durSec <= 0.0) {
            return;
        }

        double directBearing = (Math.toDegrees(Math.atan2(wf.spec.x() - listener.x, -(wf.spec.z() - listener.z))) + 360.0) % 360.0;
        recordTelemetry(new VoiceTelemetry(
                wf.eventId,
                false,
                dist,
                directBearing,
                0,
                cutoffHz,
                occlusion,
                rxDb,
                durSec,
                clientTick,
                clientTick + TELEMETRY_LIFETIME_TICKS));

        // Solve O(sectors) directional slap-back echoes from cached nearby ridges/cliffs
        int maxTaps = wf.lod.maxReflectionTaps();
        if (maxTaps > 0 && reflectorMap.reflectorCount() > 0) {
            List<ReflectionTap> taps = SlapBackSolver.solve(
                    wf.spec, listener.x, listener.y, listener.z, reflectorMap, maxTaps);
            for (ReflectionTap tap : taps) {
                double triggerTick = clientTick + tap.extraDelayTicks();
                PENDING_REFLECTIONS.add(new PendingReflection(
                        wf.eventId, wf.spec, tap, rxDb, triggerTick));
            }
        }
    }

    private static void spawnReflectionVoice(Vec3 listener, PendingReflection pr, short[] waveform) {
        ReflectionTap tap = pr.tap;
        double listenerToBounce = Math.sqrt(
                (tap.reflectionX() - listener.x) * (tap.reflectionX() - listener.x)
                        + (tap.reflectionY() - listener.y) * (tap.reflectionY() - listener.y)
                        + (tap.reflectionZ() - listener.z) * (tap.reflectionZ() - listener.z));

        float lpGainHf = AcousticPhysics.cutoffHzToEfxGainHf(tap.lowPassCutoffHz());
        OpenAlEfxManager.EfxParams efxParams = new OpenAlEfxManager.EfxParams(
                1.0f, lpGainHf, (float) tap.lowPassCutoffHz(), 0.0f, cachedIndoorEnclosure * 0.4f);

        double durSec = DynamicAcousticAudio.playReflection(
                pr.spec, waveform, tap, pr.directReceivedSplDb, listenerToBounce, efxParams);
        if (durSec <= 0.0) {
            return;
        }

        double expireTick = clientTick + Math.max(8.0, durSec * AcousticPhysics.TICKS_PER_SECOND);
        ACTIVE_REFLECTION_VOICES.add(new ActiveReflectionVoice(expireTick, pr.priority));

        double reflSplDb = pr.directReceivedSplDb + 20.0 * Math.log10(Math.max(0.02, tap.gain()));
        recordTelemetry(new VoiceTelemetry(
                pr.eventId,
                true,
                listenerToBounce,
                tap.bearingDeg(),
                (int) Math.round(tap.extraDelaySeconds() * 1000.0),
                tap.lowPassCutoffHz(),
                0.0f,
                reflSplDb,
                durSec,
                clientTick,
                clientTick + TELEMETRY_LIFETIME_TICKS));

        DEBUG_BOUNCE_RAYS.add(new DebugBounceRay(
                pr.spec.x(), pr.spec.y(), pr.spec.z(),
                tap.reflectionX(), tap.reflectionY(), tap.reflectionZ(),
                listener.x, listener.y, listener.z,
                (float) tap.gain(),
                clientTick + BOUNCE_RAY_LIFETIME_TICKS));
    }

    private static void recordTelemetry(VoiceTelemetry entry) {
        RECENT_VOICES.addFirst(entry);
        while (RECENT_VOICES.size() > MAX_RECENT_TELEMETRY) {
            RECENT_VOICES.removeLast();
        }
    }

    /**
     * Rebuilds the polar {@link TerrainReflectorMap} around the listener using ONLY resident
     * chunks ({@code level.hasChunk(bx >> 4, bz >> 4)}). Never forces chunk loading.
     */
    private static void rebuildReflectorMap(ClientLevel level, Vec3 listener) {
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        HeightQuery heightQuery = (bx, bz) -> {
            if (!level.hasChunk(bx >> 4, bz >> 4)) {
                return HeightQuery.UNLOADED;
            }
            return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        };
        HeightQuery.ReflectivityQuery reflQuery = (bx, by, bz) -> {
            if (!level.hasChunk(bx >> 4, bz >> 4)) {
                return 0.55;
            }
            mutable.set(bx, by, bz);
            BlockState state = level.getBlockState(mutable);
            return estimateBlockReflectivity(state);
        };
        reflectorMap = TerrainReflectorMap.scan(
                listener.x, listener.y, listener.z,
                heightQuery, reflQuery,
                TerrainReflectorMap.DEFAULT_SECTORS,
                TerrainReflectorMap.defaultRings());
    }

    /**
     * Short local DDA occlusion raycast from the listener toward the incoming acoustic direction
     * (capped at 48 blocks, stopping immediately if an unloaded chunk is reached).
     */
    private static float probeLocalOcclusion(
            ClientLevel level, Vec3 listener, double sx, double sy, double sz, double totalDist) {
        double probeDist = Math.min(MAX_OCCLUSION_PROBE_BLOCKS, Math.max(0.0, totalDist - 1.0));
        if (probeDist < 2.0) {
            return 0.0f;
        }
        double invD = 1.0 / Math.max(1.0, totalDist);
        double dx = (sx - listener.x) * invD;
        double dy = (sy - listener.y) * invD;
        double dz = (sz - listener.z) * invD;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        float solidBlocks = 0.0f;
        int steps = (int) Math.ceil(probeDist);
        for (int i = 2; i <= steps; i++) {
            int bx = (int) Math.floor(listener.x + dx * i);
            int by = (int) Math.floor(listener.y + dy * i);
            int bz = (int) Math.floor(listener.z + dz * i);
            if (!level.hasChunk(bx >> 4, bz >> 4)) {
                break;
            }
            pos.set(bx, by, bz);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !state.getCollisionShape(level, pos).isEmpty()) {
                solidBlocks += state.isSolidRender() ? 1.0f : 0.4f;
                if (solidBlocks >= 8.0f) {
                    return 0.95f;
                }
            }
        }
        return (float) Math.min(0.95, 1.0 - Math.exp(-solidBlocks * 0.34));
    }

    /**
     * Lightweight 6-ray enclosure estimate around the listener (<= 14 blocks, strictly in loaded
     * chunks) to drive subtle native indoor reverb when SPR is not installed.
     */
    private static float probeIndoorEnclosure(ClientLevel level, Vec3 listener) {
        int[][] dirs = {
                {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}
        };
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int hits = 0;
        boolean roofHit = false;
        for (int d = 0; d < dirs.length; d++) {
            int[] dir = dirs[d];
            for (int r = 1; r <= 14; r++) {
                int bx = (int) Math.floor(listener.x + dir[0] * r);
                int by = (int) Math.floor(listener.y + dir[1] * r);
                int bz = (int) Math.floor(listener.z + dir[2] * r);
                if (!level.hasChunk(bx >> 4, bz >> 4)) {
                    break;
                }
                pos.set(bx, by, bz);
                BlockState state = level.getBlockState(pos);
                if (!state.isAir() && !state.getCollisionShape(level, pos).isEmpty()) {
                    hits++;
                    if (d == 4) {
                        roofHit = true;
                    }
                    break;
                }
            }
        }
        if (!roofHit) {
            return 0.0f;
        }
        return Math.min(1.0f, Math.max(0.0f, (hits - 2) / 4.0f));
    }

    private static double estimateBlockReflectivity(BlockState state) {
        if (state.isAir()) {
            return 0.55;
        }
        if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) {
            return 0.24;
        }
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.SAND)) {
            return 0.52;
        }
        if (state.isSolidRender()) {
            return 0.84;
        }
        return 0.45;
    }

    /** Clears active wavefronts & telemetry without changing debug display toggles. */
    public static void clearTelemetryAndActive() {
        IN_FLIGHT.clear();
        PENDING_REFLECTIONS.clear();
        MAKING_REFLECTIONS.clear();
        ACTIVE_REFLECTION_VOICES.clear();
        RECENT_VOICES.clear();
        DEBUG_BOUNCE_RAYS.clear();
    }

    /** Full cleanup on world disconnect. */
    public static void clear() {
        clearTelemetryAndActive();
        ARRIVAL_LISTENERS.clear();
        reflectorMap = TerrainReflectorMap.empty();
        lastReflectorScanTick = Long.MIN_VALUE;
        cachedIndoorEnclosure = 0.0f;
        DynamicAcousticAudio.clear();
    }

    public static boolean isDebugHudEnabled() {
        return debugHudEnabled;
    }

    public static boolean isDebugRaysEnabled() {
        return debugRaysEnabled;
    }

    public static TerrainReflectorMap reflectorMap() {
        return reflectorMap;
    }

    public static List<InFlightWavefront> inFlightWavefronts() {
        return IN_FLIGHT;
    }

    public static List<VoiceTelemetry> recentVoices() {
        return RECENT_VOICES;
    }

    public static List<DebugBounceRay> debugBounceRays() {
        return DEBUG_BOUNCE_RAYS;
    }

    public static int activeReflectionVoiceCount() {
        return ACTIVE_REFLECTION_VOICES.size();
    }

    public static int pendingReflectionCount() {
        return PENDING_REFLECTIONS.size();
    }

    public static long currentClientTick() {
        return clientTick;
    }

    public static List<QueuedReflectionView> queuedReflections(Vec3 listener) {
        if (PENDING_REFLECTIONS.isEmpty()) {
            return List.of();
        }
        List<QueuedReflectionView> out = new ArrayList<>(PENDING_REFLECTIONS.size());
        for (PendingReflection pr : PENDING_REFLECTIONS) {
            double remSec = Math.max(0.0, (pr.triggerTick - clientTick) / AcousticPhysics.TICKS_PER_SECOND);
            double dx = pr.tap.reflectionX() - listener.x;
            double dy = pr.tap.reflectionY() - listener.y;
            double dz = pr.tap.reflectionZ() - listener.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            out.add(new QueuedReflectionView(pr.eventId, pr.tap.bearingDeg(), dist, remSec, pr.tap.gain()));
        }
        out.sort(Comparator.comparingDouble(QueuedReflectionView::remainingSeconds));
        return out;
    }

    public static float cachedIndoorEnclosure() {
        return cachedIndoorEnclosure;
    }
}
