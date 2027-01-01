package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.acoustics.mc.AcousticsServer;
import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.physics.BlastWindField;
import com.conasg.overpressure.core.physics.PromptExposure;
import com.conasg.overpressure.core.physics.ShockwaveExposure;
import com.conasg.overpressure.core.physics.TraumaModel;
import com.conasg.overpressure.core.sim.CraterGeologyPlanner;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.core.sim.FuelAirField;
import com.conasg.overpressure.core.sim.GasPlumeSolver;
import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.conasg.overpressure.core.sim.TreeBlastPlanner;
import com.conasg.overpressure.core.sim.WaterEvaporationPlanner;
import com.conasg.overpressure.core.sim.ThermitePiece;
import com.conasg.overpressure.core.sim.StructuralCollapse;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.api.BlastReceiver;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.OverpressureConfig;
import com.conasg.overpressure.mc.api.EmpPulse;
import com.conasg.overpressure.mc.api.OverpressureEvents;
import com.conasg.overpressure.mc.network.BlastDetonatePayload;
import com.conasg.overpressure.mc.network.BlastTraumaPayload;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import com.conasg.overpressure.mc.radiation.OverpressureEffects;
import com.conasg.overpressure.mc.radiation.RadiationManager;
import com.conasg.overpressure.mc.world.BlockMaterialMapper;
import com.conasg.overpressure.mc.world.LoadedWorldView;
import com.conasg.overpressure.mc.world.ThermiteSurroundings;
import com.conasg.overpressure.mc.world.SubChunkSnapshotView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Orchestrates the full server-side lifecycle of one detonation:
 * <ol>
 *   <li>Tick 0: single-packet visual broadcast, chunk-section snapshot, Stage 1 prompt flash/thermal
 *       exposure, and off-thread submission of the DDA crater + wavefront diffraction solvers.</li>
 *   <li>Budgeted multi-tick execution (≤ 3 ms/tick): outward crater carving, progressive fragile
 *       block shattering, prompt LOS thermal fire placement, Stage 2 delayed entity shockwave delivery,
 *       and lingering special payloads (Napalm splash, thermite slow rain, heavy sinking toxic gas).</li>
 * </ol>
 */
final class ActiveBlastJob {

    private static final int GAS_STEP_INTERVAL_TICKS = 6;
    private static final int GAS_MAX_STEPS = 85; // ~25 seconds of lingering gas cloud
    /** Max server ticks (2.0s) to wait for async BLAST chunk-ticket loading on un-prewarmed distant detonations. */
    private static final int MAX_CHUNK_WAIT_TICKS = 40;
    /**
     * The land of the crater itself is worth a longer wait, or it would end in a straight wall. In real time, as making land
     * takes as long however fast the game's own clock runs.
     */
    private static final long MAX_CRATER_WAIT_NANOS = 10_000_000_000L;
    private static final double CRATER_AND_RIM = 1.5;

    private record PromptSolveResult(
            CraterRaytracer.TraceResult crater,
            CraterGeologyPlanner.GeologyResult geology,
            WaterEvaporationPlanner.WaterResult water,
            List<IncendiaryPlanner.NapalmSplashHit> napalmHits,
            List<IncendiaryPlanner.ThermiteStreamer> thermiteStreamers) {}

    private record WavefrontEffectsResult(
            List<WavefrontSolver.FragileHit> fragileHits,
            GasPlumeSolver gasSolver) {}

    /** How much of a tick's work the leaves may take while a crater is still being dug. */
    private static final double TREES_SHARE = 0.6;
    /** How far a trunk can fall toward the crater. */
    private static final double LONGEST_TRUNK = 24;

    private record PendingEntityHit(UUID entityId, int arrivalTick) {}

    private final ServerLevel level;
    private final int blastId;
    private BlastSpec spec;
    private final BlastHandle handle;
    private final BlastRadii radii;
    private BlastWindField windField;
    private BlastTerrainMutator mutator;
    private int dustRgb;
    private final boolean highAltEmp;
    private final boolean deferVisualBroadcast;
    private final Executor workerPool;
    private final ChunkPos originChunk;
    private final int snapRadius;
    private final int chunkTicketRadius;
    private final int readyCheckRadiusBlocks;
    private boolean awaitingChunks = false;
    private int chunkWaitTicks = 0;
    private long waitingSince;
    private SubChunkSnapshotView snapshot;
    /** Spread of the ignited fuel mist; only thermobaric warheads have one. */
    @Nullable
    private final FuelAirField fuelAir;
    private CompletableFuture<PromptSolveResult> promptFuture;
    private CompletableFuture<WavefrontSolver> wavefrontOnlyFuture;
    private CompletableFuture<TreeBlastPlanner.TreePlanResult> treeFuture;
    private CompletableFuture<WavefrontEffectsResult> wavefrontEffectsFuture;

    private int elapsedTicks = 0;
    private volatile boolean cancelled = false;
    private boolean promptUnpacked = false;
    private boolean wavefrontSolved = false;
    private boolean wavefrontEffectsUnpacked = false;
    private boolean visualBroadcastSent = false;
    private boolean promptBreachedSurface = true;
    private boolean falloutDeposited = false;

    private List<CraterRaytracer.DestroyedBlock> craterQueue = List.of();
    private int craterCursor = 0;

    private List<CraterGeologyPlanner.FloorAlteration> floorQueue = List.of();
    private int floorCursor = 0;

    private List<CraterGeologyPlanner.RimPlacement> rimQueue = List.of();
    private int rimCursor = 0;

    private List<CraterGeologyPlanner.SurfaceScorch> scorchQueue = List.of();
    private int scorchCursor = 0;

    private List<BlockCoord> waterEvapQueue = List.of();
    private int waterEvapCursor = 0;
    private List<BlockCoord> meltedLakeIceQueue = List.of();
    private int meltedLakeIceCursor = 0;
    private List<BlockCoord> steamEmitters = List.of();
    private int steamEmitTicksRemaining = 0;

    private List<WavefrontSolver.FragileHit> fragileQueue = List.of();
    private int fragileCursor = 0;

    private List<TreeBlastPlanner.TreeAction> treeQueue = List.of();
    private int treeCursor = 0;
    private boolean treesUnpacked = false;
    /** How late the plan for the trees came. They go that much later, one after another all the same. */
    private int treesLate = 0;
    /** Trees by the crater, bare already, that wait for it to be dug. */
    private final ArrayDeque<BlastTerrainMutator.BareTree> bareTrees = new ArrayDeque<>();

    private List<CraterRaytracer.ThermalIgnition> thermalQueue = List.of();
    private int thermalCursor = 0;

    private List<IncendiaryPlanner.NapalmSplashHit> napalmQueue = List.of();
    private int napalmCursor = 0;

    private List<PendingEntityHit> entityQueue = List.of();
    private int entityCursor = 0;
    private WavefrontSolver solvedWavefront;

    /** Ticks after which burning thermite lights the ground under it again, and burns whoever stands there. */
    private static final int RELIGHTS = 15;
    private static final int SEARS = 10;
    private final List<ThermitePiece> thermite = new ArrayList<>();
    private GasPlumeSolver gasSolver;
    private int gasStepsTaken = 0;

    ActiveBlastJob(ServerLevel level, int blastId, BlastSpec spec, BlastHandle handle, Executor workerPool,
                   @Nullable FuelAirField fuelAir) {
        this.fuelAir = fuelAir;
        this.level = level;
        this.blastId = blastId;
        this.spec = spec;
        this.handle = handle;
        this.radii = BlastPhysics.characteristicRadii(spec);
        this.windField = BlastWindField.of(spec, radii);
        this.mutator = new BlastTerrainMutator(level, spec);
        this.workerPool = workerPool;

        BlockPos originPos = BlockPos.containing(spec.origin().x(), spec.origin().y(), spec.origin().z());
        this.originChunk = ChunkPos.containing(originPos);

        double empRadius = BlastPhysics.empRadiusBlocks(spec);
        this.highAltEmp = spec.burstGeometry() instanceof BurstGeometry.Airburst(double h)
                && h >= 100.0 && empRadius > 0.0;
        this.deferVisualBroadcast = spec.burstGeometry() instanceof BurstGeometry.Subsurface;

        // 1. Dispatch prompt Electromagnetic Pulse (EMP) at t = 0 (speed of light) for downstream mods!
        if (empRadius > 0.0) {
            double peakIntensity = highAltEmp ? 1.5 : 1.0;
            int durationTicks = highAltEmp ? 600 : 240;
            OverpressureEvents.EMP_PULSE.invoker().onEmpPulse(
                    new EmpPulse(level, spec.origin(), empRadius, peakIntensity, durationTicks, spec));
        }

        // 2. High-altitude EMP-only detonation: broadcast upper-atmosphere blue-violet EMP visual & finish cleanly!
        if (highAltEmp) {
            this.snapRadius = 0;
            this.chunkTicketRadius = 0;
            this.readyCheckRadiusBlocks = 0;
            this.dustRgb = BlockMaterialMapper.sampleDominantDustRgb(level, originPos);
            this.snapshot = null;
            this.visualBroadcastSent = true;
            OverpressureNetwork.broadcastDetonation(
                    level, blastId, spec, dustRgb, BlastDetonatePayload.FLAG_HIGH_ALT_EMP);
            this.promptFuture = CompletableFuture.completedFuture(null);
            this.wavefrontOnlyFuture = CompletableFuture.completedFuture(null);
            this.treeFuture = CompletableFuture.completedFuture(null);
            this.wavefrontEffectsFuture = CompletableFuture.completedFuture(null);
            return;
        }

        // 3. Post a self-expiring async BLAST chunk ticket covering the detonation footprint (bounded by
        //    OverpressureConfig.maxBlastChunkLoadRadius) so distant strikes cannot lose chunks mid-blast
        //    and un-prewarmed distant detonations can asynchronously load terrain with zero server stall.
        this.snapRadius = (int) Math.ceil(Math.min(
                spec.maxEffectRadiusBlocks(),
                Math.max(20.0, Math.max(radii.fragileGlassRadius() * 1.15, radii.craterRadiusSoil() * 2.4))
        ));
        this.chunkTicketRadius = BlastChunkTickets.chunkRadiusForBlocks(snapRadius);
        this.readyCheckRadiusBlocks = chunkTicketRadius > 0
                ? Math.min(snapRadius, chunkTicketRadius * 16)
                : 0;

        if (chunkTicketRadius > 0) {
            BlastChunkTickets.keepLoaded(level, originChunk, chunkTicketRadius);
            if (!isCraterLoaded()) {
                // Land that is not ready: it is being loaded or made by now, thanks to the BLAST ticket. Looking at it before
                // that is done would stop the whole server.
                this.waitingSince = System.nanoTime();
                this.awaitingChunks = true;
                return;
            }
        }

        beginDetonation();
    }

    /**
     * Captures the read-only terrain snapshot, broadcasts visuals/acoustics, applies prompt entity
     * exposures, and dispatches the off-thread crater + wavefront solvers. Invoked immediately at
     * {@code t = 0} whenever the blast chunks are already loaded, or on the first tick they finish
     * loading asynchronously.
     */
    private void beginDetonation() {
        // Re-seat surface burst in case the origin chunk was unloaded when detonate() was invoked
        BlastSpec seated = OverpressureEngine.seatSurfaceBurst(level, this.spec);
        if (seated != this.spec) {
            this.spec = seated;
            this.windField = BlastWindField.of(seated, radii);
            this.mutator = new BlastTerrainMutator(level, seated);
        }

        BlockPos originPos = BlockPos.containing(spec.origin().x(), spec.origin().y(), spec.origin().z());
        this.dustRgb = BlockMaterialMapper.sampleDominantDustRgb(level, originPos);

        // Capture read-only chunk-section snapshot on main thread (O(1) skip for empty sections)
        this.snapshot = SubChunkSnapshotView.capture(
                level, originPos.getX(), originPos.getY(), originPos.getZ(), snapRadius);

        // Broadcast compact visual packet immediately for Surface/Airburst (Subsurface waits ~1 tick so
        // FLAG_CONTAINED_UNDERGROUND matches exact rock-roof containment vs. surface blowout!).
        if (!deferVisualBroadcast) {
            byte flags = WaterEvaporationPlanner.isMaritimeDetonation(snapshot, spec.origin())
                    ? BlastDetonatePayload.FLAG_MARITIME_STEAM
                    : (byte) 0;
            this.visualBroadcastSent = true;
            OverpressureNetwork.broadcastDetonation(level, blastId, spec, dustRgb, flags);
            emitStandardAcousticsIfApplicable(true);
        }

        // Stage 1 (t = 0, speed of light): prompt retinal flash blindness & thermal burn on exposed entities,
        // AND schedule Stage 2 shockwave arrivals immediately so entity knockback/trauma ALWAYS lands
        // simultaneously with the acoustic boom and visual shockwave ring (never delayed by tree/glass solvers!).
        applyPromptEntityExposures();
        scheduleInitialEntityShockwaves();

        // Launch parallel async futures:
        // - promptFuture: crater + geology + water evaporation (starts immediately)
        // - wavefrontOnlyFuture: 3D pressure diffraction field (feeds entities & blast wind ASAP)
        // - treeFuture: what becomes of the trees (after the wavefront, but not after the slow collapse of buildings, or they
        //   would all be overdue by then and lose their leaves together)
        // - wavefrontEffectsFuture: fragile glass + collapsing buildings + gas (chained after all of those, never blocks entities)
        this.promptFuture = CompletableFuture.supplyAsync(this::solvePromptOffThread, workerPool)
                .exceptionally(err -> {
                    if (!cancelled && !isShutdownInterruption(err)) {
                        Overpressure.LOGGER.error("Prompt crater/thermal solver failed for blast {}", blastId, err);
                    }
                    return null;
                });
        this.wavefrontOnlyFuture = CompletableFuture.supplyAsync(() -> cancelled ? null : WavefrontSolver.solve(snapshot, spec), workerPool)
                .exceptionally(err -> {
                    if (!cancelled && !isShutdownInterruption(err)) {
                        Overpressure.LOGGER.error("Wavefront solver failed for blast {}", blastId, err);
                    }
                    return null;
                });
        this.treeFuture = this.wavefrontOnlyFuture.thenApplyAsync(
                        wf -> (cancelled || wf == null) ? null : TreeBlastPlanner.plan(snapshot, spec, wf, null), workerPool)
                .exceptionally(err -> {
                    if (!cancelled && !isShutdownInterruption(err)) {
                        Overpressure.LOGGER.error("Tree solver failed for blast {}", blastId, err);
                    }
                    return null;
                });
        this.wavefrontEffectsFuture = this.treeFuture.thenCombineAsync(this.promptFuture,
                        (trees, prompt) -> (cancelled || trees == null) ? null
                                : solveWavefrontEffectsOffThread(wavefrontOnlyFuture.join(), trees, prompt), workerPool)
                .exceptionally(err -> {
                    if (!cancelled && !isShutdownInterruption(err)) {
                        Overpressure.LOGGER.error("Wavefront effects solver failed for blast {}", blastId, err);
                    }
                    return null;
                });

        // Deliver ground-zero (arrivalTick == 0) shockwaves right at detonation so close hits never lag 1 tick.
        deliverDueEntityShockwaves();
    }

    /**
     * Dispatches standard explosive blasts (HE, bomblets, thermobaric, surface-breaching bunker busters,
     * and tactical nuclear blasts) through {@link AcousticsServer} so players up to 1,000–3,500+ blocks
     * away hear speed-of-sound propagation, OpenAL Soft EFX, SPR-hybrid reverb, and directional cliff
     * slap-back echoes with zero chunk loading. Specialized non-explosive/contained audio profiles
     * (contained underground, high-altitude EMP, Napalm, Magnesium Thermite) route through Acoustics on the
     * client via {@code DynamicBlastAudio.playSpecialized}.
     */
    private void emitStandardAcousticsIfApplicable(boolean breachedSurface) {
        if (highAltEmp || !breachedSurface) {
            return;
        }
        BlastProfile.FieldType ft = spec.profile().fieldType();
        if (ft == BlastProfile.FieldType.NAPALM_FIRE
                || ft == BlastProfile.FieldType.THERMITE
                || ft == BlastProfile.FieldType.TOXIC_GAS
                || ft == BlastProfile.FieldType.TACTICAL_SMOKE) {
            return;
        }
        // For ground-seated SURFACE bursts (origin sits 0.1 blocks above dirt), emit acoustics from the
        // physical expanding fireball / Mach-stem center rather than inside the grass layer so 1-block
        // ground bumps and the crater lip never falsely trigger 95% EFX low-pass occlusion!
        double acousticY = spec.origin().y();
        if (spec.burstGeometry() instanceof BurstGeometry.Surface) {
            acousticY += Math.max(1.8, Math.min(10.0, radii.fireballRadius() * 0.40));
        }
        if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.KINETIC_DUST) {
            AcousticsServer.emitKineticSlam(
                    level,
                    spec.origin().x(),
                    acousticY,
                    spec.origin().z(),
                    spec.energyMJ(),
                    spec.seed());
            return;
        }
        AcousticsServer.emitExplosion(
                level,
                spec.origin().x(),
                acousticY,
                spec.origin().z(),
                spec.energyMJ(),
                spec.seed());
    }

    private PromptSolveResult solvePromptOffThread() {
        if (cancelled || Thread.currentThread().isInterrupted()) {
            return null;
        }
        CraterRaytracer.TraceResult crater = CraterRaytracer.trace(snapshot, spec);
        CraterGeologyPlanner.GeologyResult geology = CraterGeologyPlanner.plan(snapshot, spec, crater);
        WaterEvaporationPlanner.WaterResult water = WaterEvaporationPlanner.WaterResult.EMPTY;
        if (crater.breachedSurface()) {
            java.util.Set<BlockCoord> craterCoords = new java.util.HashSet<>(crater.destroyedBlocks().size() * 2);
            for (CraterRaytracer.DestroyedBlock b : crater.destroyedBlocks()) {
                craterCoords.add(b.pos());
            }
            water = WaterEvaporationPlanner.plan(snapshot, spec, craterCoords);
        }

        List<IncendiaryPlanner.NapalmSplashHit> napalm = List.of();
        List<IncendiaryPlanner.ThermiteStreamer> thermitePieces = List.of();

        BlastProfile.FieldType fieldType = spec.profile().fieldType();
        if (fieldType == BlastProfile.FieldType.NAPALM_FIRE) {
            napalm = IncendiaryPlanner.planNapalmFlashSplash(snapshot, spec);
        } else if (fieldType == BlastProfile.FieldType.THERMITE) {
            thermitePieces = IncendiaryPlanner.planThermite(spec);
        }

        return new PromptSolveResult(crater, geology, water, napalm, thermitePieces);
    }

    private WavefrontEffectsResult solveWavefrontEffectsOffThread(WavefrontSolver wf, TreeBlastPlanner.TreePlanResult treePlan,
                                                                  @Nullable PromptSolveResult prompt) {
        if (cancelled || Thread.currentThread().isInterrupted()) {
            return null;
        }
        List<WavefrontSolver.FragileHit> fragile = StructuralCollapse.merge(
                wf.findFragileBlocks(snapshot, treePlan.claimedBlocks()),
                StructuralCollapse.plan(snapshot, spec, treePlan.claimedBlocks(),
                        prompt == null ? List.of() : prompt.crater().destroyedBlocks()));
        GasPlumeSolver gas = null;
        if (spec.profile().fieldType() == BlastProfile.FieldType.TOXIC_GAS) {
            int gasR = Math.max(10, Math.min(40, (int) Math.round(6.0 + 4.0 * spec.cubeRootMass() * spec.worldScale())));
            BlockCoord oc = spec.origin().toBlockCoord();
            gas = new GasPlumeSolver(snapshot, oc.x(), oc.y(), oc.z(), gasR, 2, 1.0f);
        }
        return new WavefrontEffectsResult(fragile, gas);
    }

    /** Cancels any in-flight off-thread solver futures cleanly (called during server stop). */
    void cancel() {
        this.cancelled = true;
        if (this.promptFuture != null) {
            this.promptFuture.cancel(true);
        }
        if (this.wavefrontOnlyFuture != null) {
            this.wavefrontOnlyFuture.cancel(true);
        }
        if (this.treeFuture != null) {
            this.treeFuture.cancel(true);
        }
        if (this.wavefrontEffectsFuture != null) {
            this.wavefrontEffectsFuture.cancel(true);
        }
    }

    /** Blocks up to {@code timeoutMs} for off-thread solvers to finish (intended for headless GameTests). */
    private boolean isCraterLoaded() {
        int reach = (int) Math.ceil(Math.max(16.0, radii.craterRadiusSoil() * CRATER_AND_RIM));
        return BlastChunkTickets.areBlastChunksLoaded(level, (int) Math.floor(spec.origin().x()),
                (int) Math.floor(spec.origin().z()), Math.min(readyCheckRadiusBlocks, reach));
    }

    void awaitSolvers(long timeoutMs) {
        if (awaitingChunks || promptFuture == null || wavefrontOnlyFuture == null || wavefrontEffectsFuture == null) {
            return;
        }
        try {
            CompletableFuture.allOf(promptFuture, wavefrontOnlyFuture, treeFuture, wavefrontEffectsFuture)
                    .get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            // GameTest assertions will report any incomplete state cleanly
        }
    }

    private static boolean isShutdownInterruption(Throwable err) {
        Throwable cur = err;
        while (cur != null) {
            if (cur instanceof java.util.concurrent.CancellationException
                    || cur instanceof java.util.concurrent.RejectedExecutionException
                    || cur instanceof InterruptedException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    /**
     * Advances this blast by one server tick within a strict per-tick CPU budget.
     *
     * @return {@code true} once all destruction, delayed trauma, and lingering fields have finished.
     */
    boolean tick() {
        if (cancelled) {
            return true;
        }
        if (awaitingChunks) {
            chunkWaitTicks++;
            if (chunkTicketRadius > 0 && (chunkWaitTicks % BlastChunkTickets.REFRESH_INTERVAL_TICKS) == 0) {
                BlastChunkTickets.keepLoaded(level, originChunk, chunkTicketRadius);
            }
            int ox = (int) Math.floor(spec.origin().x());
            int oz = (int) Math.floor(spec.origin().z());
            if (BlastChunkTickets.areBlastChunksLoaded(level, ox, oz, readyCheckRadiusBlocks)
                    || (chunkWaitTicks >= MAX_CHUNK_WAIT_TICKS && isCraterLoaded())
                    || System.nanoTime() - waitingSince > MAX_CRATER_WAIT_NANOS) {
                awaitingChunks = false;
                beginDetonation();
            }
            return false;
        }
        elapsedTicks++;
        if (chunkTicketRadius > 0 && (elapsedTicks % BlastChunkTickets.REFRESH_INTERVAL_TICKS) == 0) {
            BlastChunkTickets.keepLoaded(level, originChunk, chunkTicketRadius);
        }

        if (!promptUnpacked && promptFuture.isDone()) {
            promptUnpacked = true;
            PromptSolveResult res = promptFuture.join();
            if (res != null) {
                unpackPromptResult(res);
            }
        }
        if (!wavefrontSolved && wavefrontOnlyFuture.isDone()) {
            wavefrontSolved = true;
            this.solvedWavefront = wavefrontOnlyFuture.join();
        }
        if (!treesUnpacked && treeFuture.isDone()) {
            treesUnpacked = true;
            TreeBlastPlanner.TreePlanResult trees = treeFuture.join();
            if (trees != null && !trees.actions().isEmpty()) {
                treeQueue = trees.actions();
                treesLate = Math.max(0, elapsedTicks - treeQueue.getFirst().delayTicks());
            }
        }
        if (!wavefrontEffectsUnpacked && wavefrontEffectsFuture.isDone()) {
            wavefrontEffectsUnpacked = true;
            WavefrontEffectsResult res = wavefrontEffectsFuture.join();
            if (res != null) {
                unpackWavefrontEffectsResult(res);
            }
        }

        // Deliver Stage 2 entity shockwaves & post-shock blast wind strictly on exact speed-of-sound
        // arrival ticks — NEVER blocked behind crater excavation, tree felling, or glass diffraction!
        deliverDueEntityShockwaves();
        boolean windStillActive = tickBlastWind();

        if (!promptUnpacked && !treesUnpacked && !wavefrontEffectsUnpacked) {
            return false;
        }

        long budget = elapsedTicks <= 6
                ? OverpressureConfig.burstBudgetNanos()
                : OverpressureConfig.tickBudgetNanos();
        long deadline = System.nanoTime() + budget;

        // 0. Leaves go as the wind gets to them, whatever else there is to do
        stripTrees(System.nanoTime() + (long) (budget * TREES_SHARE));

        // 1. Prompt thermal fire placement (highest priority right after flash)
        while (thermalCursor < thermalQueue.size() && System.nanoTime() < deadline) {
            CraterRaytracer.ThermalIgnition ig = thermalQueue.get(thermalCursor++);
            mutator.tryPlaceFire(ig.igniteAirPos());
        }

        // 1b. Thermal water evaporation FIRST (clears fountains, boiled ponds, and unsupported crater water
        //     before riverbed carving so detached floating water sheets/columns never appear!)
        while (waterEvapCursor < waterEvapQueue.size() && System.nanoTime() < deadline) {
            mutator.evaporateWater(waterEvapQueue.get(waterEvapCursor++));
        }
        // 1c. Thaw frozen lake/river/ocean surface ice cleanly into flush water source blocks
        //     (strict live water-level verification guarantees zero mid-air waterfall streams!).
        while (meltedLakeIceCursor < meltedLakeIceQueue.size() && System.nanoTime() < deadline) {
            mutator.thawLakeIce(meltedLakeIceQueue.get(meltedLakeIceCursor++));
        }
        boolean steamStillEmitting = tickWaterSteam();

        // 2. Crater excavation shells synced to blast-front arrival tick
        boolean largeCrater = craterQueue.size() > 180;
        int setFlags = largeCrater ? BlastTerrainMutator.BULK_SET_FLAGS : Block.UPDATE_ALL;
        while (craterCursor < craterQueue.size() && System.nanoTime() < deadline) {
            CraterRaytracer.DestroyedBlock hit = craterQueue.get(craterCursor);
            if (hit.delayTicks() > elapsedTicks) {
                break;
            }
            craterCursor++;
            mutator.excavateCraterBlock(hit.pos(), setFlags);
        }

        // 2b. Crater floor vitrification / obsidian / magma / lava / scorched lining (after excavation opens the floor)
        while (floorCursor < floorQueue.size() && System.nanoTime() < deadline) {
            CraterGeologyPlanner.FloorAlteration alt = floorQueue.get(floorCursor);
            if (alt.delayTicks() > elapsedTicks) {
                break;
            }
            floorCursor++;
            mutator.applyFloorAlteration(alt);
        }

        // 2c. Raised upturned ejecta rim (material-matched soil/rubble/sand piled around perimeter)
        while (rimCursor < rimQueue.size() && System.nanoTime() < deadline) {
            CraterGeologyPlanner.RimPlacement rim = rimQueue.get(rimCursor);
            if (rim.delayTicks() > elapsedTicks) {
                break;
            }
            rimCursor++;
            mutator.applyRimPlacement(rim);
        }

        // 2d. Patchy LOS-shadowed dead grass & thermal scorch ring
        while (scorchCursor < scorchQueue.size() && System.nanoTime() < deadline) {
            CraterGeologyPlanner.SurfaceScorch sc = scorchQueue.get(scorchCursor);
            if (sc.delayTicks() > elapsedTicks) {
                break;
            }
            scorchCursor++;
            mutator.applySurfaceScorch(sc);
        }

        // 2e. Whole-tree radial blast physics (vaporize, fell radially outward, strip branches, or defoliate)
        stripTrees(deadline);
        while (promptUnpacked && !bareTrees.isEmpty() && System.nanoTime() < deadline) {
            mutator.finishTree(bareTrees.remove());
        }

        // 3. Fragile blocks shattering (glass, pottery, lanterns, tall grass) and walls coming down, synced to shockwave arrival
        boolean hugeFragile = fragileQueue.size() > 400;
        while (fragileCursor < fragileQueue.size() && System.nanoTime() < deadline) {
            WavefrontSolver.FragileHit hit = fragileQueue.get(fragileCursor);
            if (hit.delayTicks() > elapsedTicks) {
                break;
            }
            fragileCursor++;
            mutator.shatterFragileBlock(hit, hugeFragile);
        }

        // 4. Napalm simultaneous flash-splash fire coating
        while (napalmCursor < napalmQueue.size() && System.nanoTime() < deadline) {
            IncendiaryPlanner.NapalmSplashHit hit = napalmQueue.get(napalmCursor);
            if (hit.delayTicks() > elapsedTicks) {
                break;
            }
            napalmCursor++;
            mutator.tryPlaceFire(hit.fireAirPos());
        }

        // 5. Magnesium Thermite slow-falling burning rain
        boolean thermiteStillBurning = tickThermite();

        // 6. Heavy sinking toxic gas plume
        boolean gasStillActive = tickToxicGas();

        // 7. Place nuclear surface radiation & Fallout Ash STRICTLY LAST after crater excavation,
        //    ice/snow melting, tree felling, and fragile debris clearing have all finished — so
        //    fallout settles onto the final post-blast terrain and NEVER floats over melted ice!
        boolean terrainFinished = promptUnpacked && wavefrontEffectsUnpacked
                && thermalCursor >= thermalQueue.size()
                && waterEvapCursor >= waterEvapQueue.size()
                && meltedLakeIceCursor >= meltedLakeIceQueue.size()
                && craterCursor >= craterQueue.size()
                && floorCursor >= floorQueue.size()
                && rimCursor >= rimQueue.size()
                && scorchCursor >= scorchQueue.size()
                && treeCursor >= treeQueue.size()
                && bareTrees.isEmpty()
                && fragileCursor >= fragileQueue.size();

        if (terrainFinished && !falloutDeposited) {
            falloutDeposited = true;
            depositNuclearFalloutLast();
        }

        boolean done = terrainFinished
                && !steamStillEmitting
                && napalmCursor >= napalmQueue.size()
                && entityCursor >= entityQueue.size()
                && !thermiteStillBurning
                && !gasStillActive
                && !windStillActive;

        if (done) {
            handle.markComplete();
        }
        return done;
    }

    private boolean tickWaterSteam() {
        if (steamEmitTicksRemaining <= 0 || steamEmitters.isEmpty()) {
            return false;
        }
        steamEmitTicksRemaining--;
        if ((elapsedTicks % 3) != 0) {
            return steamEmitTicksRemaining > 0;
        }
        int stride = Math.max(1, steamEmitters.size() / 28);
        int start = (elapsedTicks / 3) % stride;
        for (int i = start; i < steamEmitters.size(); i += stride) {
            BlockCoord c = steamEmitters.get(i);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    c.x() + 0.5, c.y() + 0.3, c.z() + 0.5,
                    1, 0.35, 0.25, 0.35, 0.045);
            if ((i & 1) == 0) {
                level.sendParticles(ParticleTypes.CLOUD,
                        c.x() + 0.5, c.y() + 0.6, c.z() + 0.5,
                        2, 0.5, 0.3, 0.5, 0.04);
            }
        }
        return steamEmitTicksRemaining > 0;
    }

    private void applyPromptEntityExposures() {
        double promptRange = Math.max(radii.thermalIgnitionRadius(), radii.flashBlindnessRadius());
        if (promptRange < 2.0) {
            return;
        }
        AABB box = new AABB(
                spec.origin().x() - promptRange, spec.origin().y() - promptRange, spec.origin().z() - promptRange,
                spec.origin().x() + promptRange, spec.origin().y() + promptRange, spec.origin().z() + promptRange
        );
        Vec3 blastOrigin = spec.origin().add(0.0, 0.8, 0.0);

        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
            Vec3 eyePos = new Vec3(entity.getX(), entity.getEyeY(), entity.getZ());
            net.minecraft.world.phys.Vec3 mcLook = entity.getLookAngle();
            Vec3 lookDir = new Vec3(mcLook.x, mcLook.y, mcLook.z);

            boolean losVisible = hasLineOfSight(blastOrigin, eyePos);
            PromptExposure prompt = TraumaModel.evaluatePrompt(spec, eyePos, lookDir, losVisible);

            if (prompt.ignitesEntity()) {
                entity.igniteForSeconds(prompt.burnTicks() / 20.0f);
                if (prompt.thermalDamageHp() > 0.0) {
                    entity.hurtServer(level, level.damageSources().inFire(), (float) prompt.thermalDamageHp());
                }
            }
            // Direct LOS nuclear blast prompt radiation -> applies milk-proof "Irradiated" (Wither-like DoT; only Iodine cures it!)
            if (spec.profile().doubleFlash() && losVisible) {
                double promptRadR = Math.max(18.0, radii.thermalIgnitionRadius() * 0.72 * spec.nuclearVariant().promptRadiationMult());
                double dist = spec.origin().distanceTo(eyePos);
                if (dist <= promptRadR && !entity.hasEffect(OverpressureEffects.RADIATION_RESISTANCE)) {
                    double frac = 1.0 - (dist / promptRadR);
                    int durTicks = (int) Math.round(900.0 + frac * 1_500.0); // 45s..120s lethal DoT unless cured by Iodine!
                    int amp = (frac > 0.62 || spec.nuclearVariant().promptRadiationMult() >= 1.8) ? 1 : 0;
                    entity.addEffect(new MobEffectInstance(OverpressureEffects.IRRADIATED, durTicks, amp, false, true, true));
                }
            }
            if (entity instanceof ServerPlayer player) {
                double flashInt = prompt.flashIntensity();
                if (!losVisible && flashInt > 0.0) {
                    BlockPos eyeBlock = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ());
                    // Only open sky directly overhead bounces sky-scatter flash (never around corners underground)
                    float skyExp = hasOpenSkyOverhead(
                            level, new net.minecraft.world.phys.Vec3(entity.getX(), entity.getEyeY(), entity.getZ()), eyeBlock)
                            ? 1.0f : 0.0f;
                    flashInt *= skyExp;
                }
                if (flashInt > 0.04 || prompt.flashBlindnessTicks() > 0) {
                    OverpressureNetwork.sendTrauma(player, new BlastTraumaPayload(
                            BlastTraumaPayload.STAGE_PROMPT_FLASH,
                            (float) flashInt,
                            prompt.flashBlindnessTicks(),
                            prompt.doubleFlash(),
                            0, 0.0f, 0, 0.0f, 0.0f,
                            spec.origin().x(), spec.origin().y(), spec.origin().z()
                    ));
                }
            }
        }
    }

    private void unpackPromptResult(PromptSolveResult result) {
        this.craterQueue = result.crater().destroyedBlocks();
        this.floorQueue = result.geology().floorAlterations();
        this.rimQueue = result.geology().rimEjecta();
        this.scorchQueue = result.geology().surfaceScorches();
        this.thermalQueue = result.crater().promptThermalIgnitions();
        this.waterEvapQueue = result.water().evaporatedWaterBlocks();
        this.meltedLakeIceQueue = result.water().meltedLakeIceBlocks();
        this.steamEmitters = result.water().steamEmitterPositions();
        this.steamEmitTicksRemaining = steamEmitters.isEmpty() ? 0 : (result.water().oceanOrLakeSteamPlume() ? 140 : 75);
        this.napalmQueue = result.napalmHits();
        this.promptBreachedSurface = result.crater().breachedSurface();

        if (!visualBroadcastSent) {
            byte flags = 0;
            if (!result.crater().breachedSurface()) {
                flags |= BlastDetonatePayload.FLAG_CONTAINED_UNDERGROUND;
            }
            if (result.water().oceanOrLakeSteamPlume()) {
                flags |= BlastDetonatePayload.FLAG_MARITIME_STEAM;
            }
            visualBroadcastSent = true;
            OverpressureNetwork.broadcastDetonation(level, blastId, spec, dustRgb, flags);
            emitStandardAcousticsIfApplicable(result.crater().breachedSurface());
        }

        if (!result.thermiteStreamers().isEmpty()) {
            result.thermiteStreamers().forEach(plan -> thermite.add(new ThermitePiece(plan)));
            if (!IncendiaryPlanner.rains(spec)) {
                coverInThermite();
            }
        }
    }

    /**
     * Marks final post-blast surface blocks radioactive and settles thin stackable Fallout Ash
     * strictly AFTER all cratering, ice/snow melting, tree felling, and debris clearing finish.
     */
    private void depositNuclearFalloutLast() {
        if (spec.profile().fieldType() != BlastProfile.FieldType.NUCLEAR_FALLOUT || highAltEmp) {
            return;
        }
        var variant = spec.nuclearVariant();
        float halfLife = variant.blockHalfLifeSeconds();
        float peakRate = (float) (120_000.0 * variant.residualRateMult()); // 120 mSv/h standard peak at ground zero
        if (!promptBreachedSurface) {
            double cavR = Math.min(24.0, Math.max(10.0, radii.craterRadiusSoil() * 1.3));
            RadiationManager.irradiateCavityWall(level, spec.origin(), cavR, peakRate * 1.4f, halfLife);
        } else if (spec.burstGeometry() instanceof BurstGeometry.Airburst(double h)
                && h > radii.fireballRadius() * 1.15) {
            Vec3 groundZero = spec.origin().add(0.0, -h, 0.0);
            double radR = Math.min(54.0, Math.max(14.0, radii.fireballRadius() * 1.9 * variant.residualRadiusMult()));
            RadiationManager.irradiateSurfaceZone(level, groundZero, radR, peakRate * 0.35f, halfLife);
            RadiationManager.depositFalloutAsh(level, groundZero,
                    Math.max(4.0, radii.fireballRadius() * 0.55),
                    Math.min(76.0, radR * 1.35),
                    peakRate * 0.35f, halfLife, spec.seed());
        } else {
            double radR = Math.min(68.0, Math.max(18.0, radii.craterRadiusSoil() * 2.15 * variant.residualRadiusMult()));
            RadiationManager.irradiateSurfaceZone(level, spec.origin(), radR, peakRate, halfLife);
            RadiationManager.depositFalloutAsh(level, spec.origin(),
                    Math.max(6.0, radii.craterRadiusSoil() * 0.90),
                    Math.min(88.0, radR * 1.32),
                    peakRate, halfLife, spec.seed());
        }
    }

    private void stripTrees(long deadline) {
        while (treeCursor < treeQueue.size() && System.nanoTime() < deadline) {
            TreeBlastPlanner.TreeAction action = treeQueue.get(treeCursor);
            if (action.delayTicks() + treesLate > elapsedTicks) {
                return;
            }
            treeCursor++;
            BlastTerrainMutator.BareTree tree = mutator.stripTree(action);
            if (Math.hypot(action.rootPos().x() - spec.origin().x(), action.rootPos().z() - spec.origin().z())
                    > radii.craterRadiusSoil() * CRATER_AND_RIM + LONGEST_TRUNK) {
                mutator.finishTree(tree);
            } else {
                bareTrees.add(tree);
            }
        }
    }

    private void unpackWavefrontEffectsResult(WavefrontEffectsResult result) {
        this.fragileQueue = result.fragileHits();
        this.gasSolver = result.gasSolver();
    }

    /**
     * Captures nearby living entities at detonation and sorts them by their exact speed-of-sound
     * shockwave arrival tick so Stage 2 knockback & trauma ALWAYS land simultaneously with the
     * acoustic boom and visual shockwave ring (never delayed behind tree or glass solvers).
     */
    private void scheduleInitialEntityShockwaves() {
        double entityRange = Math.min(
                spec.maxEffectRadiusBlocks(),
                Math.max(radii.lethalOpenRadius(), Math.max(radii.fragileGlassRadius(), 24.0))
        );
        AABB box = new AABB(
                spec.origin().x() - entityRange, spec.origin().y() - entityRange, spec.origin().z() - entityRange,
                spec.origin().x() + entityRange, spec.origin().y() + entityRange, spec.origin().z() + entityRange
        );
        List<PendingEntityHit> pending = new ArrayList<>();
        for (Entity entity : level.getEntitiesOfClass(Entity.class, box,
                e -> e instanceof LivingEntity || e instanceof BlastReceiver)) {
            if (!entity.isAlive()) {
                continue;
            }
            Vec3 bodyPos = new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
            double dist = spec.origin().distanceTo(bodyPos);
            int arrival = BlastPhysics.shockwaveArrivalTicks(spec, dist);
            pending.add(new PendingEntityHit(entity.getUUID(), arrival));
        }
        pending.sort(Comparator.comparingInt(PendingEntityHit::arrivalTick));
        this.entityQueue = pending;
    }

    private void deliverDueEntityShockwaves() {
        if (deferVisualBroadcast && !promptUnpacked) {
            return;
        }
        if (!promptBreachedSurface) {
            entityCursor = entityQueue.size();
            return;
        }
        Vec3 probeOrigin = spec.origin().add(0.0, 0.8, 0.0);
        while (entityCursor < entityQueue.size()) {
            PendingEntityHit pending = entityQueue.get(entityCursor);
            if (pending.arrivalTick() > elapsedTicks) {
                break;
            }
            entityCursor++;
            Entity raw = level.getEntity(pending.entityId());
            if (raw instanceof BlastReceiver receiver && raw.isAlive()) {
                receiver.receiveBlast(level, spec, openness(raw, probeOrigin));
                continue;
            }
            if (!(raw instanceof LivingEntity entity) || !entity.isAlive()) {
                continue;
            }
            Vec3 bodyPos = new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
            double losFrac = measureEntityLosFraction(probeOrigin, entity);
            BlockPos bodyBlock = BlockPos.containing(bodyPos.x(), bodyPos.y(), bodyPos.z());
            boolean openSky = hasOpenSkyOverhead(level, new net.minecraft.world.phys.Vec3(bodyPos.x(), bodyPos.y(), bodyPos.z()), bodyBlock);
            double dist = spec.origin().distanceTo(bodyPos);
            boolean shelteredUnderground = losFrac <= 0.0 && !openSky
                    && dist > radii.craterRadiusSoil() + 2.0;

            double localP;
            double localI;
            if (shelteredUnderground) {
                // Underground bases/bunkers under a solid roof or closed hatch take zero air overpressure / knockback
                // (prevents coarse 4x4x4 nuclear wavefront cells from leaking across 1-3 block ceilings);
                // the client adds the ground-borne rumble & shake itself (see GroundRumbleModel).
                localP = 0.0;
                localI = 0.0;
            } else if (solvedWavefront != null) {
                localP = solvedWavefront.sampleOverpressureKPa(bodyPos.x(), bodyPos.y(), bodyPos.z());
                localI = solvedWavefront.sampleImpulseKPaMs(bodyPos.x(), bodyPos.y(), bodyPos.z());
            } else {
                // Close-range shockwave arrived before the 3D BFS finished: evaluate free-field
                // Friedlander pressure attenuated by optical + roof shelter.
                double skyExp = openSky ? 1.0 : 0.0;
                double shelter = losFrac > 0.0
                        ? (0.18 * skyExp + (1.0 - 0.18 * skyExp) * losFrac)
                        : (0.18 * skyExp);
                localP = BlastPhysics.peakOverpressureKPa(spec, dist) * shelter;
                localI = BlastPhysics.specificImpulseKPaMs(spec, dist) * shelter;
            }
            if (fuelAir != null && !openSky) {
                // Under a roof the fuel burns in the room itself, and the walls hold the pressure in
                double confined = fuelAir.confinedPressureKPa(bodyPos.x(), bodyPos.y(), bodyPos.z());
                if (confined > localP) {
                    localP = confined;
                    localI = confined * BlastPhysics.positivePhaseDurationMs(spec, dist) * 0.5;
                }
                if (fuelAir.mistReaches(bodyPos.x(), bodyPos.y(), bodyPos.z())) {
                    entity.igniteForSeconds(6.0f);
                }
            }
            BlastReceiver ride = around(entity);
            if (ride != null) {
                double exposed = ride.exposure(entity, spec);
                localP *= exposed;
                localI *= exposed;
                losFrac *= exposed;
            }
            ShockwaveExposure exp = TraumaModel.evaluateShockwave(spec, bodyPos, localP, localI,
                    entity.isVisuallyCrawling() ? losFrac * TraumaModel.reachesLying(spec.origin(), bodyPos) : losFrac);
            if (exp.tier() != ShockwaveExposure.TraumaTier.NONE) {
                deliverShockwaveToEntity(entity, exp);
            }
        }
    }

    /** What somebody is in, such as a vehicle. */
    @Nullable
    private BlastReceiver around(LivingEntity someone) {
        if (someone.getVehicle() instanceof BlastReceiver ride) {
            return ride;
        }
        for (Entity other : level.getEntities(someone, someone.getBoundingBox(), e -> e instanceof BlastReceiver)) {
            if (other instanceof BlastReceiver receiver && receiver.holds(someone)) {
                return receiver;
            }
        }
        return null;
    }

    /** What share of the blast in the open reaches an entity: walls and roofs take the rest. */
    private double openness(Entity entity, Vec3 probeOrigin) {
        Vec3 at = new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
        double seen = measureEntityLosFraction(probeOrigin, entity);
        BlockPos block = BlockPos.containing(at.x(), at.y(), at.z());
        boolean openSky = hasOpenSkyOverhead(level, new net.minecraft.world.phys.Vec3(at.x(), at.y(), at.z()), block);
        double dist = spec.origin().distanceTo(at);
        if (seen <= 0.0 && !openSky && dist > radii.craterRadiusSoil() + 2.0) {
            return 0.0;
        }
        if (solvedWavefront != null) {
            double free = BlastPhysics.peakOverpressureKPa(spec, dist);
            return free > 1e-4
                    ? Math.clamp(solvedWavefront.sampleOverpressureKPa(at.x(), at.y(), at.z()) / free, seen * 0.5, 1.0)
                    : seen;
        }
        return Math.max(seen, openSky ? 0.18 : 0.0);
    }

    /**
     * Returns true only if open sky is overhead with no solid roof or closed hatch/trapdoor above
     * (Minecraft's {@code LightLayer.SKY} passes through closed trapdoors, so we also check a
     * vertical {@code COLLIDER} ray).
     */
    private static boolean hasOpenSkyOverhead(
            ServerLevel level, net.minecraft.world.phys.Vec3 pos, BlockPos block) {
        if (!level.canSeeSky(block)) {
            return false;
        }
        var upHit = level.clip(new net.minecraft.world.level.ClipContext(
                pos, pos.add(0.0, 24.0, 0.0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return upHit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /**
     * Optical line of sight from the blast to a point near an entity. The snapshot is smaller than the
     * range of a nuclear flash and counts everything past its edge as visible, so targets out there are
     * checked against the loaded world too. Otherwise distant players would be blinded underground.
     */
    private boolean hasLineOfSight(Vec3 blastOrigin, Vec3 target) {
        if (!CraterRaytracer.hasOpticalLineOfSight(snapshot, blastOrigin, target)) {
            return false;
        }
        BlockPos at = BlockPos.containing(target.x(), target.y(), target.z());
        return snapshot.isLoaded(at.getX(), at.getY(), at.getZ())
                || CraterRaytracer.hasOpticalLineOfSight(new LoadedWorldView(level), target, blastOrigin);
    }

    private double measureEntityLosFraction(Vec3 blastOrigin, Entity entity) {
        double h = entity.getBbHeight();
        double w = entity.getBbWidth() * 0.35;
        Vec3[] probes = {
                new Vec3(entity.getX(), entity.getY() + h * 0.20, entity.getZ()),
                new Vec3(entity.getX(), entity.getY() + h * 0.55, entity.getZ()),
                new Vec3(entity.getX(), entity.getEyeY(), entity.getZ()),
                new Vec3(entity.getX() + w, entity.getY() + h * 0.55, entity.getZ() + w)
        };
        int visible = 0;
        for (Vec3 probe : probes) {
            if (hasLineOfSight(blastOrigin, probe)) {
                visible++;
            }
        }
        return visible / (double) probes.length;
    }

    private void deliverShockwaveToEntity(LivingEntity entity, ShockwaveExposure exp) {

        // 1. Directional blast knockback
        Vec3 kb = exp.knockbackVelocity();
        if (kb.lengthSquared() > 1e-6) {
            entity.pushFromExplosion(new net.minecraft.world.phys.Vec3(kb.x(), kb.y(), kb.z()));
            entity.syncVelocity = true;
        }

        // 2. Blast + fragmentation HP damage
        if (exp.totalDamageHp() > 0.0) {
            float dmg = exp.lethal() ? Math.max(40.0f, (float) exp.totalDamageHp()) : (float) exp.totalDamageHp();
            entity.hurtServer(level, level.damageSources().explosion(null), dmg);
        }

        // 3. Gameplay stagger effects for concussion/severe trauma (works for mobs & players alike;
        //    no MobEffects.NAUSEA nether-portal wobble — visual concussion is handled cleanly by shader blur/ripple)
        if (entity.isAlive() && exp.concussionTicks() >= 30) {
            int amp = exp.tier() == ShockwaveExposure.TraumaTier.SEVERE ? 2
                    : (exp.tier() == ShockwaveExposure.TraumaTier.CONCUSSION ? 1 : 0);
            int duration = Math.min(100, exp.concussionTicks());
            entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, duration, amp, false, false, true));
        }

        // 4. Send client sensory trauma packet (RenderPearl blur, deafness/tinnitus, camera punch)
        if (entity instanceof ServerPlayer player) {
            OverpressureNetwork.sendTrauma(player, new BlastTraumaPayload(
                    BlastTraumaPayload.STAGE_SHOCKWAVE,
                    0.0f, 0, false,
                    exp.concussionTicks(),
                    (float) exp.blurIntensity(),
                    exp.deafnessTicks(),
                    (float) exp.tinnitusIntensity(),
                    (float) exp.cameraShake(),
                    spec.origin().x(), spec.origin().y(), spec.origin().z()
            ));
        }
    }

    /**
     * Applies bounded Friedlander positive/negative reversal wind and buoyant stem afterwind to
     * server-authoritative entities (dropped items, projectiles, boats/minecarts, and mobs) on
     * every other server tick for large detonations. Local players apply the exact same
     * {@link BlastWindField} smoothly on the client so WASD movement is never overwritten.
     */
    private boolean tickBlastWind() {
        if (!windField.active() || !promptBreachedSurface) {
            return false;
        }
        int maxTicks = windField.durationTicks();
        if (elapsedTicks > maxTicks) {
            this.solvedWavefront = null;
            return false;
        }
        if ((elapsedTicks & 1) != 0) {
            return true;
        }

        double ageSec = elapsedTicks / BlastPhysics.TICKS_PER_SECOND;
        double r = windField.maxRadiusBlocks();
        double ox = spec.origin().x();
        double oy = spec.origin().y();
        double oz = spec.origin().z();
        double maxY = oy + Math.min(80.0, radii.plumeHeight() * 0.72);
        AABB box = new AABB(ox - r, oy - 16.0, oz - r, ox + r, maxY, oz + r);
        Vec3 probeOrigin = spec.origin().add(0.0, 0.8, 0.0);

        for (Entity entity : level.getEntitiesOfClass(Entity.class, box)) {
            if (!entity.isAlive() || entity.isSpectator() || entity.isNoGravity() || entity.isPassenger()
                    || entity instanceof ServerPlayer) {
                continue;
            }
            BlastWindField.EntityClass windClass;
            if (entity instanceof LivingEntity) {
                windClass = BlastWindField.EntityClass.MOB;
            } else if (entity instanceof VehicleEntity) {
                windClass = BlastWindField.EntityClass.VEHICLE;
            } else if (entity instanceof ItemEntity || entity instanceof Projectile) {
                windClass = BlastWindField.EntityClass.ITEM_OR_PROJECTILE;
            } else {
                continue;
            }

            double ex = entity.getX();
            double ey = entity.getY() + entity.getBbHeight() * 0.5;
            double ez = entity.getZ();
            Vec3 pos = new Vec3(ex, ey, ez);
            double dist = pos.distanceTo(spec.origin());
            if (dist > r) {
                continue;
            }

            // Use solved 3D wavefront diffraction once ready; always shield underground bunkers under a roof/hatch
            BlockPos entityBlock = BlockPos.containing(ex, ey, ez);
            boolean hasLos = hasLineOfSight(probeOrigin, pos);
            boolean openSky = hasOpenSkyOverhead(level, new net.minecraft.world.phys.Vec3(ex, ey, ez), entityBlock);
            if (!hasLos && !openSky && dist > radii.craterRadiusSoil() + 2.0) {
                continue;
            }
            double shelter;
            if (solvedWavefront != null) {
                double freeP = BlastPhysics.peakOverpressureKPa(spec, dist);
                double localP = solvedWavefront.sampleOverpressureKPa(ex, ey, ez);
                shelter = freeP > 1e-4 ? Math.max(0.0, Math.min(1.0, localP / freeP)) : 1.0;
            } else {
                shelter = hasLos ? 1.0 : (openSky ? 0.15 : 0.0);
            }
            if (shelter <= 0.05) {
                continue;
            }

            Vec3 dv = windField.velocityDelta(pos, ageSec, 2.0, shelter, windClass);
            if (dv.lengthSquared() > 1e-8) {
                entity.push(dv.x(), dv.y(), dv.z());
                entity.syncVelocity = true;
            }
        }
        return true;
    }

    /** Its pieces fly, set fire to where they land and light it again for as long as they burn. */
    private boolean tickThermite() {
        if (thermite.isEmpty()) {
            return false;
        }
        ThermiteSurroundings around = new ThermiteSurroundings(level);
        for (ThermitePiece piece : thermite) {
            boolean lay = piece.isLying();
            piece.tick(around);
            if (!piece.isBurning() || !LoadedLand.hasBlock(level, BlockPos.containing(piece.at().x(), piece.at().y(), piece.at().z()))) {
                continue;
            }
            if (piece.isLying() && (!lay || piece.age() % RELIGHTS == 0)) {
                mutator.kindle(BlockPos.containing(piece.at().x(), piece.at().y() + 0.05, piece.at().z()));
            }
            if (!piece.isLying() || piece.age() % SEARS == 0) {
                sear(piece);
            }
        }
        thermite.removeIf(ThermitePiece::isOut);
        return !thermite.isEmpty();
    }

    /** What a piece does to whoever it strikes, or whoever walks over it. */
    private void sear(ThermitePiece piece) {
        net.minecraft.world.phys.Vec3 at = new net.minecraft.world.phys.Vec3(piece.at().x(), piece.at().y(), piece.at().z());
        AABB near = AABB.ofSize(at, 1.4, 1.4, 1.4);
        for (Entity other : level.getEntities((Entity) null, near, e -> e instanceof LivingEntity || e instanceof BlastReceiver)) {
            if (other instanceof BlastReceiver receiver) {
                if (piece.age() % SEARS == 0) {
                    receiver.receiveFire(level, at);
                }
            } else if (!isInsideSomething(other)) {
                other.igniteForSeconds(8.0f);
                other.hurtServer(level, level.damageSources().inFire(), 3.0f);
                if (!piece.isLying()) {
                    piece.strike();
                }
            }
        }
    }

    /** Right beside a bursting shell, everybody in the open is covered in it. */
    private void coverInThermite() {
        double reach = IncendiaryPlanner.splashBlocks(spec);
        net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(spec.origin().x(), spec.origin().y() + 0.8, spec.origin().z());
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(from, reach * 2, reach * 2, reach * 2))) {
            net.minecraft.world.phys.Vec3 body = other.getBoundingBox().getCenter();
            double away = body.distanceTo(from);
            if (away > reach || isInsideSomething(other) || level.clip(new net.minecraft.world.level.ClipContext(from, body,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                continue;
            }
            other.igniteForSeconds(12.0f);
            other.hurtServer(level, level.damageSources().inFire(), (float) (4.0 + 14.0 * (1.0 - away / reach)));
        }
    }

    /** Whether they are in a vehicle, whose own walls decide about blasts. */
    private boolean isInsideSomething(Entity other) {
        return other.getVehicle() instanceof BlastReceiver receiver && receiver.exposure(other, spec) < 0.5;
    }

    private boolean tickToxicGas() {
        if (gasSolver == null || gasStepsTaken >= GAS_MAX_STEPS) {
            return false;
        }
        if (elapsedTicks % GAS_STEP_INTERVAL_TICKS != 0) {
            return true;
        }
        double wx = (((spec.seed() & 0xFF) / 255.0) - 0.5) * 0.25;
        double wz = ((((spec.seed() >> 8) & 0xFF) / 255.0) - 0.5) * 0.25;
        gasSolver.step(0.35f, 0.24f, (float) wx, (float) wz, 0.975f);
        gasStepsTaken++;

        List<GasPlumeSolver.ActiveCell> cells = gasSolver.activeCells(0.03f);
        if (cells.isEmpty()) {
            gasStepsTaken = GAS_MAX_STEPS;
            return false;
        }

        // Affect entities inside toxic gas cells (sinks into trenches & craters, blocked by sealed bunkers!)
        double gasRange = Math.max(16.0, 8.0 + 4.5 * spec.cubeRootMass() * spec.worldScale());
        AABB box = new AABB(
                spec.origin().x() - gasRange, spec.origin().y() - gasRange, spec.origin().z() - gasRange,
                spec.origin().x() + gasRange, spec.origin().y() + gasRange * 0.6, spec.origin().z() + gasRange
        );
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
            float conc = gasSolver.sample(entity.getX(), entity.getEyeY(), entity.getZ());
            if (conc >= 0.04f) {
                entity.addEffect(new MobEffectInstance(MobEffects.POISON, 60, conc > 0.25f ? 1 : 0, false, true, true));
                entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 0, false, false, true));
                if (conc > 0.20f) {
                    entity.hurtServer(level, level.damageSources().magic(), 1.5f);
                }
            }
        }

        // Lightweight server mist preview until M2 renders shader-native volumetric gas plumes
        int stepStride = Math.max(1, cells.size() / 24);
        for (int i = 0; i < cells.size(); i += stepStride) {
            BlockCoord c = cells.get(i).worldCenter();
            level.sendParticles(ParticleTypes.SNEEZE, c.x() + 0.5, c.y() + 0.5, c.z() + 0.5,
                    1, 0.8, 0.4, 0.8, 0.005);
        }
        return true;
    }
}
