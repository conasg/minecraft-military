package com.conasg.overpressure.mc.engine;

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
import com.conasg.overpressure.core.sim.GasPlumeSolver;
import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.conasg.overpressure.core.sim.TreeBlastPlanner;
import com.conasg.overpressure.core.sim.WaterEvaporationPlanner;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.OverpressureConfig;
import com.conasg.overpressure.mc.api.EmpPulse;
import com.conasg.overpressure.mc.api.OverpressureEvents;
import com.conasg.overpressure.mc.api.OverpressureEvents.BlastModificationKind;
import com.conasg.overpressure.mc.burn.AshLayerBlock;
import com.conasg.overpressure.mc.burn.CharredLogBlock;
import com.conasg.overpressure.mc.network.BlastDetonatePayload;
import com.conasg.overpressure.mc.network.BlastTraumaPayload;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import com.conasg.overpressure.mc.radiation.OverpressureEffects;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.conasg.overpressure.mc.radiation.RadiationManager;
import com.conasg.overpressure.mc.radiation.RadiationSavedData;
import com.conasg.overpressure.mc.world.BlockMaterialMapper;
import com.conasg.overpressure.mc.world.SubChunkSnapshotView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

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
 *       and lingering special payloads (Napalm splash, WP slow rain, heavy sinking toxic gas).</li>
 * </ol>
 */
final class ActiveBlastJob {

    private static final long DETONATION_BURST_BUDGET_NANOS = 8_000_000L; // 8 ms/tick for first 6 ticks so crater opens at detonation
    private static final long TICK_BUDGET_NANOS = 3_000_000L;             // 3 ms/tick steady-state budget
    private static final int BULK_SET_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int GAS_STEP_INTERVAL_TICKS = 6;
    private static final int GAS_MAX_STEPS = 85; // ~25 seconds of lingering gas cloud

    private record PromptSolveResult(
            CraterRaytracer.TraceResult crater,
            CraterGeologyPlanner.GeologyResult geology,
            WaterEvaporationPlanner.WaterResult water,
            List<IncendiaryPlanner.NapalmSplashHit> napalmHits,
            List<IncendiaryPlanner.WpStreamer> wpStreamers) {}

    private record WavefrontEffectsResult(
            List<TreeBlastPlanner.TreeAction> treeActions,
            List<WavefrontSolver.FragileHit> fragileHits,
            GasPlumeSolver gasSolver) {}

    private record PendingEntityHit(UUID entityId, int arrivalTick) {}

    private static final class ActiveWpStreamer {
        final IncendiaryPlanner.WpStreamer streamer;
        boolean landed;

        ActiveWpStreamer(IncendiaryPlanner.WpStreamer streamer) {
            this.streamer = streamer;
        }
    }

    private final ServerLevel level;
    private final int blastId;
    private final BlastSpec spec;
    private final BlastHandle handle;
    private final BlastRadii radii;
    private final BlastWindField windField;
    private final int dustRgb;
    private final boolean highAltEmp;
    private final boolean deferVisualBroadcast;
    private final SubChunkSnapshotView snapshot;
    private final CompletableFuture<PromptSolveResult> promptFuture;
    private final CompletableFuture<WavefrontSolver> wavefrontOnlyFuture;
    private final CompletableFuture<WavefrontEffectsResult> wavefrontEffectsFuture;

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

    private List<CraterRaytracer.ThermalIgnition> thermalQueue = List.of();
    private int thermalCursor = 0;

    private List<IncendiaryPlanner.NapalmSplashHit> napalmQueue = List.of();
    private int napalmCursor = 0;

    private List<PendingEntityHit> entityQueue = List.of();
    private int entityCursor = 0;
    private WavefrontSolver solvedWavefront;

    private List<ActiveWpStreamer> wpActive = List.of();
    private GasPlumeSolver gasSolver;
    private int gasStepsTaken = 0;

    ActiveBlastJob(ServerLevel level, int blastId, BlastSpec spec, BlastHandle handle, Executor workerPool) {
        this.level = level;
        this.blastId = blastId;
        this.spec = spec;
        this.handle = handle;
        this.radii = BlastPhysics.characteristicRadii(spec);
        this.windField = BlastWindField.of(spec, radii);

        BlockPos originPos = BlockPos.containing(spec.origin().x(), spec.origin().y(), spec.origin().z());
        this.dustRgb = BlockMaterialMapper.sampleDominantDustRgb(level, originPos);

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
            this.snapshot = null;
            this.visualBroadcastSent = true;
            OverpressureNetwork.broadcastDetonation(
                    level, blastId, spec, dustRgb, BlastDetonatePayload.FLAG_HIGH_ALT_EMP);
            this.promptFuture = CompletableFuture.completedFuture(null);
            this.wavefrontOnlyFuture = CompletableFuture.completedFuture(null);
            this.wavefrontEffectsFuture = CompletableFuture.completedFuture(null);
            return;
        }

        // 3. Capture read-only chunk-section snapshot on main thread (O(1) skip for empty sections)
        int snapRadius = (int) Math.ceil(Math.min(
                spec.maxEffectRadiusBlocks(),
                Math.max(20.0, Math.max(radii.fragileGlassRadius() * 1.15, radii.craterRadiusSoil() * 2.4))
        ));
        this.snapshot = SubChunkSnapshotView.capture(level, originPos.getX(), originPos.getY(), originPos.getZ(), snapRadius);

        // 4. Broadcast compact visual packet immediately for Surface/Airburst (Subsurface waits ~1 tick so
        //    FLAG_CONTAINED_UNDERGROUND matches exact rock-roof containment vs. surface blowout!).
        if (!deferVisualBroadcast) {
            byte flags = WaterEvaporationPlanner.isMaritimeDetonation(snapshot, spec.origin())
                    ? BlastDetonatePayload.FLAG_MARITIME_STEAM
                    : (byte) 0;
            this.visualBroadcastSent = true;
            OverpressureNetwork.broadcastDetonation(level, blastId, spec, dustRgb, flags);
            emitStandardAcousticsIfApplicable(true);
        }

        // 5. Stage 1 (t = 0, speed of light): prompt retinal flash blindness & thermal burn on exposed entities,
        //    AND schedule Stage 2 shockwave arrivals immediately so entity knockback/trauma ALWAYS lands
        //    simultaneously with the acoustic boom and visual shockwave ring (never delayed by tree/glass solvers!).
        applyPromptEntityExposures();
        scheduleInitialEntityShockwaves();

        // 6. Launch parallel async futures:
        //    - promptFuture: crater + geology + water evaporation (starts immediately)
        //    - wavefrontOnlyFuture: 3D pressure diffraction field (feeds entities & blast wind ASAP)
        //    - wavefrontEffectsFuture: tree felling + fragile glass + gas (chained after wavefront, never blocks entities)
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
        this.wavefrontEffectsFuture = this.wavefrontOnlyFuture.thenApplyAsync(
                        wf -> (cancelled || wf == null) ? null : solveWavefrontEffectsOffThread(wf), workerPool)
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
     * (contained underground, high-altitude EMP, Napalm, White Phosphorus) route through Acoustics on the
     * client via {@code DynamicBlastAudio.playSpecialized}.
     */
    private void emitStandardAcousticsIfApplicable(boolean breachedSurface) {
        if (highAltEmp || !breachedSurface) {
            return;
        }
        BlastProfile.FieldType ft = spec.profile().fieldType();
        if (ft == BlastProfile.FieldType.NAPALM_FIRE
                || ft == BlastProfile.FieldType.WHITE_PHOSPHORUS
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
        List<IncendiaryPlanner.WpStreamer> wp = List.of();

        BlastProfile.FieldType fieldType = spec.profile().fieldType();
        if (fieldType == BlastProfile.FieldType.NAPALM_FIRE) {
            napalm = IncendiaryPlanner.planNapalmFlashSplash(snapshot, spec);
        } else if (fieldType == BlastProfile.FieldType.WHITE_PHOSPHORUS) {
            double wx = (((spec.seed() & 0xFF) / 255.0) - 0.5) * 1.6;
            double wz = ((((spec.seed() >> 8) & 0xFF) / 255.0) - 0.5) * 1.6;
            wp = IncendiaryPlanner.planWhitePhosphorusRain(spec, new Vec3(wx, 0.0, wz));
        }

        return new PromptSolveResult(crater, geology, water, napalm, wp);
    }

    private WavefrontEffectsResult solveWavefrontEffectsOffThread(WavefrontSolver wf) {
        if (cancelled || Thread.currentThread().isInterrupted()) {
            return null;
        }
        TreeBlastPlanner.TreePlanResult treePlan = TreeBlastPlanner.plan(snapshot, spec, wf, null);
        List<WavefrontSolver.FragileHit> fragile = wf.findFragileBlocks(snapshot, treePlan.claimedBlocks());
        GasPlumeSolver gas = null;
        if (spec.profile().fieldType() == BlastProfile.FieldType.TOXIC_GAS) {
            int gasR = Math.max(10, Math.min(40, (int) Math.round(6.0 + 4.0 * spec.cubeRootMass() * spec.worldScale())));
            BlockCoord oc = spec.origin().toBlockCoord();
            gas = new GasPlumeSolver(snapshot, oc.x(), oc.y(), oc.z(), gasR, 2, 1.0f);
        }
        return new WavefrontEffectsResult(treePlan.actions(), fragile, gas);
    }

    /** Cancels any in-flight off-thread solver futures cleanly (called during server stop). */
    void cancel() {
        this.cancelled = true;
        this.promptFuture.cancel(true);
        this.wavefrontOnlyFuture.cancel(true);
        this.wavefrontEffectsFuture.cancel(true);
    }

    /** Blocks up to {@code timeoutMs} for off-thread solvers to finish (intended for headless GameTests). */
    void awaitSolvers(long timeoutMs) {
        try {
            CompletableFuture.allOf(promptFuture, wavefrontOnlyFuture, wavefrontEffectsFuture)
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
        elapsedTicks++;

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

        if (!promptUnpacked && !wavefrontEffectsUnpacked) {
            return false;
        }

        long budget = elapsedTicks <= 6
                ? OverpressureConfig.burstBudgetNanos()
                : OverpressureConfig.tickBudgetNanos();
        long deadline = System.nanoTime() + budget;

        // 1. Prompt thermal fire placement (highest priority right after flash)
        while (thermalCursor < thermalQueue.size() && System.nanoTime() < deadline) {
            CraterRaytracer.ThermalIgnition ig = thermalQueue.get(thermalCursor++);
            tryPlaceFire(ig.igniteAirPos());
        }

        // 1b. Thermal water evaporation FIRST (clears fountains, boiled ponds, and unsupported crater water
        //     before riverbed carving so detached floating water sheets/columns never appear!)
        while (waterEvapCursor < waterEvapQueue.size() && System.nanoTime() < deadline) {
            BlockCoord wc = waterEvapQueue.get(waterEvapCursor++);
            BlockPos pos = new BlockPos(wc.x(), wc.y(), wc.z());
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.WATER_EVAPORATE)) {
                continue;
            }
            BlockState st = level.getBlockState(pos);
            if (st.is(Blocks.WATER)) {
                boolean touchesFluid = hasAdjacentFluid(pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), touchesFluid ? Block.UPDATE_ALL : BULK_SET_FLAGS);
                if (touchesFluid) {
                    wakeAdjacentFluids(pos);
                }
            }
        }
        // 1c. Thaw frozen lake/river/ocean surface ice cleanly into flush water source blocks
        //     (strict live water-level verification guarantees zero mid-air waterfall streams!).
        while (meltedLakeIceCursor < meltedLakeIceQueue.size() && System.nanoTime() < deadline) {
            BlockCoord ic = meltedLakeIceQueue.get(meltedLakeIceCursor++);
            BlockPos pos = new BlockPos(ic.x(), ic.y(), ic.z());
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.WATER_EVAPORATE)) {
                continue;
            }
            BlockState st = level.getBlockState(pos);
            if (st.is(Blocks.ICE) || st.is(Blocks.FROSTED_ICE)) {
                if (isLiveWaterLevelIce(pos)) {
                    // Flush water source at lake/sea level; clear any thin snow layer sitting on top so it never floats!
                    level.setBlock(pos, Blocks.WATER.defaultBlockState(), BULK_SET_FLAGS);
                    BlockPos abovePos = pos.above();
                    BlockState above = level.getBlockState(abovePos);
                    if (above.is(Blocks.SNOW)) {
                        level.setBlock(abovePos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    }
                } else {
                    // Safety fallback: if terrain beneath shifted to air, sublimate to air instead of spawning a stream
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                }
            }
        }
        boolean steamStillEmitting = tickWaterSteam();

        // 2. Crater excavation shells synced to blast-front arrival tick
        boolean largeCrater = craterQueue.size() > 180;
        int setFlags = largeCrater ? BULK_SET_FLAGS : Block.UPDATE_ALL;
        while (craterCursor < craterQueue.size() && System.nanoTime() < deadline) {
            CraterRaytracer.DestroyedBlock hit = craterQueue.get(craterCursor);
            if (hit.delayTicks() > elapsedTicks) {
                break;
            }
            craterCursor++;
            BlockPos pos = new BlockPos(hit.pos().x(), hit.pos().y(), hit.pos().z());
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.CRATER_EXCAVATE)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !BlockMaterialMapper.classify(state).isIndestructible()) {
                boolean wasFallout = state.is(OverpressureItems.FALLOUT_ASH);
                boolean touchesFluid = hasAdjacentFluid(pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), touchesFluid ? Block.UPDATE_ALL : setFlags);
                if (wasFallout) {
                    RadiationSavedData.get(level).clearBlock(pos);
                }
                if (touchesFluid) {
                    wakeAdjacentFluids(pos);
                }
            }
        }

        // 2b. Crater floor vitrification / obsidian / magma / lava / scorched lining (after excavation opens the floor)
        while (floorCursor < floorQueue.size() && System.nanoTime() < deadline) {
            CraterGeologyPlanner.FloorAlteration alt = floorQueue.get(floorCursor);
            if (alt.delayTicks() > elapsedTicks) {
                break;
            }
            floorCursor++;
            applyFloorAlteration(alt);
        }

        // 2c. Raised upturned ejecta rim (material-matched soil/rubble/sand piled around perimeter)
        while (rimCursor < rimQueue.size() && System.nanoTime() < deadline) {
            CraterGeologyPlanner.RimPlacement rim = rimQueue.get(rimCursor);
            if (rim.delayTicks() > elapsedTicks) {
                break;
            }
            rimCursor++;
            applyRimPlacement(rim);
        }

        // 2d. Patchy LOS-shadowed dead grass & thermal scorch ring
        while (scorchCursor < scorchQueue.size() && System.nanoTime() < deadline) {
            CraterGeologyPlanner.SurfaceScorch sc = scorchQueue.get(scorchCursor);
            if (sc.delayTicks() > elapsedTicks) {
                break;
            }
            scorchCursor++;
            applySurfaceScorch(sc);
        }

        // 2e. Whole-tree radial blast physics (vaporize, fell radially outward, strip branches, or defoliate)
        while (treeCursor < treeQueue.size() && System.nanoTime() < deadline) {
            TreeBlastPlanner.TreeAction action = treeQueue.get(treeCursor);
            if (action.delayTicks() > elapsedTicks) {
                break;
            }
            treeCursor++;
            applyTreeAction(action);
        }

        // 3. Fragile block shattering (glass, pottery, lanterns, tall grass) synced to shockwave arrival
        boolean hugeFragile = fragileQueue.size() > 400;
        while (fragileCursor < fragileQueue.size() && System.nanoTime() < deadline) {
            WavefrontSolver.FragileHit hit = fragileQueue.get(fragileCursor);
            if (hit.delayTicks() > elapsedTicks) {
                break;
            }
            fragileCursor++;
            BlockPos pos = new BlockPos(hit.pos().x(), hit.pos().y(), hit.pos().z());
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.FRAGILE_SHATTER)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(OverpressureItems.ASH) || state.is(OverpressureItems.FALLOUT_ASH)) {
                boolean wasFallout = state.is(OverpressureItems.FALLOUT_ASH);
                int curLayers = state.getValue(AshLayerBlock.LAYERS);
                int stripped = hit.pressureKPa() >= 14.0f
                        ? curLayers
                        : Math.max(1, (int) Math.ceil((hit.pressureKPa() - 4.0f) * 0.5f));
                int remaining = curLayers - stripped;
                if (remaining <= 0) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    if (wasFallout) {
                        RadiationSavedData.get(level).clearBlock(pos);
                    }
                } else {
                    level.setBlock(pos, state.setValue(AshLayerBlock.LAYERS, remaining), BULK_SET_FLAGS);
                }
            } else if (BlockMaterialMapper.isFragile(state)) {
                if (hugeFragile) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                } else {
                    level.destroyBlock(pos, false);
                }
            }
        }

        // 4. Napalm simultaneous flash-splash fire coating
        while (napalmCursor < napalmQueue.size() && System.nanoTime() < deadline) {
            IncendiaryPlanner.NapalmSplashHit hit = napalmQueue.get(napalmCursor);
            if (hit.delayTicks() > elapsedTicks) {
                break;
            }
            napalmCursor++;
            tryPlaceFire(hit.fireAirPos());
        }

        // 5. White Phosphorus slow-falling burning rain
        boolean wpStillFalling = tickWhitePhosphorus();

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
                && fragileCursor >= fragileQueue.size();

        if (terrainFinished && !falloutDeposited) {
            falloutDeposited = true;
            depositNuclearFalloutLast();
        }

        boolean done = terrainFinished
                && !steamStillEmitting
                && napalmCursor >= napalmQueue.size()
                && entityCursor >= entityQueue.size()
                && !wpStillFalling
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

            boolean losVisible = CraterRaytracer.hasOpticalLineOfSight(snapshot, blastOrigin, eyePos);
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
            if (entity instanceof ServerPlayer player
                    && (prompt.flashIntensity() > 0.04 || prompt.flashBlindnessTicks() > 0)) {
                OverpressureNetwork.sendTrauma(player, new BlastTraumaPayload(
                        BlastTraumaPayload.STAGE_PROMPT_FLASH,
                        (float) prompt.flashIntensity(),
                        prompt.flashBlindnessTicks(),
                        prompt.doubleFlash(),
                        0, 0.0f, 0, 0.0f, 0.0f,
                        spec.origin().x(), spec.origin().y(), spec.origin().z()
                ));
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

        if (!result.wpStreamers().isEmpty()) {
            List<ActiveWpStreamer> list = new ArrayList<>(result.wpStreamers().size());
            for (IncendiaryPlanner.WpStreamer s : result.wpStreamers()) {
                list.add(new ActiveWpStreamer(s));
            }
            this.wpActive = list;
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

    /**
     * Live-world check matching {@link WaterEvaporationPlanner#isWaterLevelIce}: returns {@code true}
     * only if {@code pos} rests on water (frozen lake/river/sea) or rests on solid seabed/shore
     * horizontally adjacent to water/lake-ice — NEVER when suspended over air.
     */
    private boolean isLiveWaterLevelIce(BlockPos pos) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.is(Blocks.WATER)) {
            return true;
        }
        if (!below.isSolid() || below.isAir()) {
            return false;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos nPos = pos.relative(dir);
            if (!level.hasChunk(nPos.getX() >> 4, nPos.getZ() >> 4)) {
                continue;
            }
            BlockState nState = level.getBlockState(nPos);
            if (nState.is(Blocks.WATER)) {
                return true;
            }
            if ((nState.is(Blocks.ICE) || nState.is(Blocks.FROSTED_ICE))
                    && level.getBlockState(nPos.below()).is(Blocks.WATER)) {
                return true;
            }
        }
        return false;
    }

    private void unpackWavefrontEffectsResult(WavefrontEffectsResult result) {
        this.treeQueue = result.treeActions();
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
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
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
            if (!(raw instanceof LivingEntity entity) || !entity.isAlive()) {
                continue;
            }
            Vec3 bodyPos = new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
            double losFrac = measureEntityLosFraction(probeOrigin, entity);
            double localP;
            double localI;
            if (solvedWavefront != null) {
                localP = solvedWavefront.sampleOverpressureKPa(bodyPos.x(), bodyPos.y(), bodyPos.z());
                localI = solvedWavefront.sampleImpulseKPaMs(bodyPos.x(), bodyPos.y(), bodyPos.z());
            } else {
                // Close-range shockwave arrived before the 3D BFS finished: evaluate exact free-field
                // Friedlander pressure attenuated by optical shelter so the hit is NEVER delayed!
                double dist = spec.origin().distanceTo(bodyPos);
                double shelter = 0.18 + 0.82 * losFrac;
                localP = BlastPhysics.peakOverpressureKPa(spec, dist) * shelter;
                localI = BlastPhysics.specificImpulseKPaMs(spec, dist) * shelter;
            }
            ShockwaveExposure exp = TraumaModel.evaluateShockwave(spec, bodyPos, localP, localI, losFrac);
            if (exp.tier() != ShockwaveExposure.TraumaTier.NONE) {
                deliverShockwaveToEntity(entity, exp);
            }
        }
    }

    private double measureEntityLosFraction(Vec3 blastOrigin, LivingEntity entity) {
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
            if (CraterRaytracer.hasOpticalLineOfSight(snapshot, blastOrigin, probe)) {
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

            // Use solved 3D wavefront diffraction once ready; fall back to fast snapshot LOS on early ticks
            double shelter;
            if (solvedWavefront != null) {
                double freeP = BlastPhysics.peakOverpressureKPa(spec, dist);
                double localP = solvedWavefront.sampleOverpressureKPa(ex, ey, ez);
                shelter = freeP > 1e-4 ? Math.max(0.0, Math.min(1.0, localP / freeP)) : 1.0;
            } else {
                shelter = CraterRaytracer.hasOpticalLineOfSight(snapshot, probeOrigin, pos) ? 1.0 : 0.15;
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

    private boolean tickWhitePhosphorus() {
        if (wpActive.isEmpty()) {
            return false;
        }
        double ageSec = elapsedTicks / 20.0;
        boolean anyAlive = false;

        for (ActiveWpStreamer active : wpActive) {
            if (active.landed) {
                continue;
            }
            if (elapsedTicks >= active.streamer.lifetimeTicks()) {
                active.landed = true;
                continue;
            }
            anyAlive = true;
            Vec3 pos = active.streamer.positionAt(ageSec);
            BlockPos bp = BlockPos.containing(pos.x(), pos.y(), pos.z());
            if (!level.hasChunk(bp.getX() >> 4, bp.getZ() >> 4)) {
                continue;
            }

            // Emit visible trailing white smoke even before M2 custom streamer ribbons are built
            if ((elapsedTicks & 1) == 0) {
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x(), pos.y(), pos.z(), 1, 0.08, 0.08, 0.08, 0.01);
            }

            BlockState hitState = level.getBlockState(bp);
            if (!hitState.isAir() && hitState.isSolid()) {
                active.landed = true;
                tryPlaceFire(new BlockCoord(bp.getX(), bp.getY() + 1, bp.getZ()));
                level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                        pos.x(), bp.getY() + 1.2, pos.z(), 6, 0.6, 0.3, 0.6, 0.02);
                AABB burnBox = new AABB(bp).inflate(2.2);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, burnBox)) {
                    e.igniteForSeconds(10.0f);
                    e.hurtServer(level, level.damageSources().inFire(), 4.0f);
                }
            }
        }
        return anyAlive;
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

    private void applyFloorAlteration(CraterGeologyPlanner.FloorAlteration alt) {
        BlockPos pos = new BlockPos(alt.pos().x(), alt.pos().y(), alt.pos().z());
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.CRATER_FLOOR_ALTER)) {
            return;
        }
        BlockState cur = level.getBlockState(pos);
        if (cur.isAir() || BlockMaterialMapper.classify(cur).isIndestructible()) {
            return;
        }
        int h = Math.floorMod(pos.getX() * 31 + pos.getY() * 17 + pos.getZ() * 13, 100);
        BlockState next = switch (alt.kind()) {
            case MOLTEN_LAVA -> Blocks.LAVA.defaultBlockState();
            case MAGMA_CRUST -> Blocks.MAGMA_BLOCK.defaultBlockState();
            case VITRIFIED_OBSIDIAN -> h < 82 ? Blocks.OBSIDIAN.defaultBlockState()
                    : (h < 94 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.CRYING_OBSIDIAN.defaultBlockState());
            case TRINITITE_GLASS -> h < 70 ? Blocks.TINTED_GLASS.defaultBlockState()
                    : Blocks.GLASS.defaultBlockState();
            case CHARRED_ROCK -> h < 45 ? Blocks.BASALT.defaultBlockState()
                    : (h < 80 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.TUFF.defaultBlockState());
            case CRACKED_RUBBLE -> h < 55 ? Blocks.COBBLESTONE.defaultBlockState()
                    : (h < 85 ? Blocks.GRAVEL.defaultBlockState() : Blocks.ANDESITE.defaultBlockState());
            case SCORCHED_SOIL -> h < 55 ? Blocks.COARSE_DIRT.defaultBlockState()
                    : (h < 85 ? Blocks.PODZOL.defaultBlockState() : Blocks.ROOTED_DIRT.defaultBlockState());
        };
        int flags = alt.kind() == CraterGeologyPlanner.FloorKind.MOLTEN_LAVA ? Block.UPDATE_ALL : BULK_SET_FLAGS;
        level.setBlock(pos, next, flags);
    }

    private void applyRimPlacement(CraterGeologyPlanner.RimPlacement rim) {
        BlockPos pos = new BlockPos(rim.pos().x(), rim.pos().y(), rim.pos().z());
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return;
        }
        // Settle rim block downward onto real solid terrain if anything underneath was cleared
        // (guarantees zero floating rim blocks over cleared trees, caves, or riverbanks!)
        for (int drop = 0; drop < 6; drop++) {
            BlockState below = level.getBlockState(pos.below());
            if (!below.getFluidState().isEmpty()) {
                return; // Never drop rim debris into open water
            }
            var belowMat = BlockMaterialMapper.classify(below);
            if (belowMat.solid() && !belowMat.isFragile() && !belowMat.flammable()) {
                break; // Firmly resting on solid non-foliage terrain (or an earlier rim layer)
            }
            pos = pos.below();
            if (pos.getY() <= level.getMinY() + 1) {
                return;
            }
        }
        // Final strict ground-support verification
        BlockState finalBelow = level.getBlockState(pos.below());
        var finalBelowMat = BlockMaterialMapper.classify(finalBelow);
        if (!finalBelow.getFluidState().isEmpty()
                || !finalBelowMat.solid() || finalBelowMat.isFragile() || finalBelowMat.flammable()) {
            return;
        }

        BlockState cur = level.getBlockState(pos);
        if (!cur.getFluidState().isEmpty()) {
            return;
        }
        var curMat = BlockMaterialMapper.classify(cur);
        if (!cur.isAir() && curMat.solid() && !curMat.isFragile()) {
            return;
        }
        if (!canModify(pos, BlastModificationKind.CRATER_RIM_PLACE)) {
            return;
        }
        int h = Math.floorMod(pos.getX() * 37 + pos.getY() * 19 + pos.getZ() * 23, 100);
        BlockState placed = switch (rim.kind()) {
            case SOIL -> h < 60 ? Blocks.COARSE_DIRT.defaultBlockState()
                    : (h < 85 ? Blocks.DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState());
            case RUBBLE -> h < 50 ? Blocks.COBBLESTONE.defaultBlockState()
                    : (h < 80 ? Blocks.GRAVEL.defaultBlockState() : Blocks.ANDESITE.defaultBlockState());
            case SAND -> h < 70 ? Blocks.SAND.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();
            case SCORCHED_RUBBLE -> h < 40 ? Blocks.BASALT.defaultBlockState()
                    : (h < 75 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState());
        };
        level.setBlock(pos, placed, BULK_SET_FLAGS);
    }

    private boolean hasAdjacentFluid(BlockPos pos) {
        if (!level.getFluidState(pos.above()).isEmpty()) {
            return true;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!level.getFluidState(pos.relative(dir)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void wakeAdjacentFluids(BlockPos pos) {
        BlockPos above = pos.above();
        var aboveFluid = level.getFluidState(above);
        if (!aboveFluid.isEmpty()) {
            level.scheduleTick(above, aboveFluid.getType(), 1);
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos n = pos.relative(dir);
            var f = level.getFluidState(n);
            if (!f.isEmpty()) {
                level.scheduleTick(n, f.getType(), 1);
            }
        }
    }

    private void applySurfaceScorch(CraterGeologyPlanner.SurfaceScorch sc) {
        BlockPos pos = new BlockPos(sc.pos().x(), sc.pos().y(), sc.pos().z());
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.SURFACE_SCORCH)) {
            return;
        }
        BlockState cur = level.getBlockState(pos);
        if (cur.isAir()) {
            return;
        }
        int h = Math.floorMod(pos.getX() * 41 + pos.getZ() * 29, 100);
        switch (sc.kind()) {
            case MELT_SNOW -> {
                if (cur.is(Blocks.SNOW) || cur.is(Blocks.SNOW_BLOCK)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    BlockPos belowPos = pos.below();
                    BlockState below = level.getBlockState(belowPos);
                    if (below.hasProperty(BlockStateProperties.SNOWY) && below.getValue(BlockStateProperties.SNOWY)) {
                        level.setBlock(belowPos, below.setValue(BlockStateProperties.SNOWY, false), BULK_SET_FLAGS);
                    }
                } else if (cur.is(Blocks.ICE) || cur.is(Blocks.FROSTED_ICE)) {
                    if (isLiveWaterLevelIce(pos)) {
                        level.setBlock(pos, Blocks.WATER.defaultBlockState(), BULK_SET_FLAGS);
                    } else {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    }
                }
            }
            case VITRIFY_SAND -> {
                if (cur.is(Blocks.SAND) || cur.is(Blocks.RED_SAND)) {
                    level.setBlock(pos, h < 65 ? Blocks.TINTED_GLASS.defaultBlockState()
                            : Blocks.GLASS.defaultBlockState(), BULK_SET_FLAGS);
                }
            }
            case HEAVY_SCORCH -> {
                if (cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.MOSS_BLOCK) || cur.is(Blocks.MYCELIUM)) {
                    BlockState dead = h < 55 ? Blocks.COARSE_DIRT.defaultBlockState()
                            : (h < 85 ? Blocks.PODZOL.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                    level.setBlock(pos, dead, BULK_SET_FLAGS);
                } else if (cur.is(Blocks.DIRT)) {
                    level.setBlock(pos, Blocks.COARSE_DIRT.defaultBlockState(), BULK_SET_FLAGS);
                }
            }
            case DEAD_GRASS -> {
                if (cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.MOSS_BLOCK) || cur.is(Blocks.MYCELIUM)) {
                    BlockState dead = h < 55 ? Blocks.DIRT.defaultBlockState()
                            : (h < 90 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.PODZOL.defaultBlockState());
                    level.setBlock(pos, dead, BULK_SET_FLAGS);
                }
            }
        }
        if (sc.igniteGround()) {
            tryPlaceFire(sc.pos().offset(0, 1, 0));
        }
    }

    private void applyTreeAction(TreeBlastPlanner.TreeAction action) {
        // Sample original wood log species BEFORE clearing standing trunk so felled logs match exact species
        // and convert to either smoldering CharredLog (inner fireball) or bark-stripped variant (mid zone)!
        List<BlockState> sampledFelledStates = null;
        if (!action.felledLogs().isEmpty()) {
            sampledFelledStates = new ArrayList<>(action.felledLogs().size());
            for (TreeBlastPlanner.FelledLogPlacement fell : action.felledLogs()) {
                Direction.Axis axis = fell.axis() == TreeBlastPlanner.FallAxis.X
                        ? Direction.Axis.X
                        : Direction.Axis.Z;
                BlockState placedState;
                if (fell.charred()) {
                    placedState = OverpressureItems.CHARRED_LOG.defaultBlockState()
                            .setValue(CharredLogBlock.SMOLDERING, true)
                            .setValue(RotatedPillarBlock.AXIS, axis);
                } else {
                    BlockPos srcPos = new BlockPos(fell.sourceLogPos().x(), fell.sourceLogPos().y(), fell.sourceLogPos().z());
                    BlockState srcState = level.hasChunk(srcPos.getX() >> 4, srcPos.getZ() >> 4)
                            ? level.getBlockState(srcPos)
                            : Blocks.OAK_LOG.defaultBlockState();
                    if (!"wood_log".equals(BlockMaterialMapper.classify(srcState).id())) {
                        srcState = Blocks.OAK_LOG.defaultBlockState();
                    }
                    placedState = stripBarkIfAvailable(srcState);
                    if (placedState.hasProperty(RotatedPillarBlock.AXIS)) {
                        placedState = placedState.setValue(RotatedPillarBlock.AXIS, axis);
                    }
                }
                sampledFelledStates.add(placedState);
            }
        }

        // Remove leaves, branches, or standing upper trunk cleanly
        for (BlockCoord c : action.blocksToRemove()) {
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.TREE_DAMAGE)) {
                continue;
            }
            BlockState cur = level.getBlockState(pos);
            String matId = BlockMaterialMapper.classify(cur).id();
            if ("wood_log".equals(matId) || "leaves".equals(matId)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            }
        }

        // Char inner-fireball standing trunks and ground-zero stumps (no ash deposited — scoured by shockwave!).
        // Verify ground support at the root so a stump never floats over a freshly excavated crater bowl.
        if (!action.logsToChar().isEmpty()) {
            BlockPos rootPos = new BlockPos(action.rootPos().x(), action.rootPos().y(), action.rootPos().z());
            boolean rootGrounded = level.hasChunk(rootPos.getX() >> 4, rootPos.getZ() >> 4)
                    && level.getBlockState(rootPos.below()).isSolid();
            for (BlockCoord c : action.logsToChar()) {
                BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
                if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                        || !canModify(pos, BlastModificationKind.TREE_DAMAGE)) {
                    continue;
                }
                BlockState cur = level.getBlockState(pos);
                if (!"wood_log".equals(BlockMaterialMapper.classify(cur).id())) {
                    continue;
                }
                if (!rootGrounded) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    continue;
                }
                BlockState charred = OverpressureItems.CHARRED_LOG.defaultBlockState()
                        .setValue(CharredLogBlock.SMOLDERING, true);
                if (cur.hasProperty(RotatedPillarBlock.AXIS)) {
                    charred = charred.setValue(RotatedPillarBlock.AXIS, cur.getValue(RotatedPillarBlock.AXIS));
                }
                level.setBlock(pos, charred, BULK_SET_FLAGS);
                extinguishAdjacentFire(pos);
            }
        }

        // Strip bark off surviving standing vertical trunks and felled stumps (every vanilla & modded stripped_* log)
        for (BlockCoord c : action.logsToStrip()) {
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.TREE_DAMAGE)) {
                continue;
            }
            BlockState cur = level.getBlockState(pos);
            if ("wood_log".equals(BlockMaterialMapper.classify(cur).id())) {
                BlockState stripped = stripBarkIfAvailable(cur);
                if (stripped != cur) {
                    level.setBlock(pos, stripped, BULK_SET_FLAGS);
                }
                extinguishAdjacentFire(pos);
            }
        }

        // Lay felled horizontal trunk logs pointing radially away from the detonation
        if (sampledFelledStates != null) {
            for (int i = 0; i < action.felledLogs().size(); i++) {
                TreeBlastPlanner.FelledLogPlacement fell = action.felledLogs().get(i);
                BlockPos target = new BlockPos(fell.targetPos().x(), fell.targetPos().y(), fell.targetPos().z());
                if (!level.hasChunk(target.getX() >> 4, target.getZ() >> 4)
                        || !canModify(target, BlastModificationKind.TREE_DAMAGE)) {
                    continue;
                }
                BlockState cur = level.getBlockState(target);
                if (!cur.getFluidState().isEmpty()) {
                    continue;
                }
                String curId = BlockMaterialMapper.classify(cur).id();
                boolean replaceable = cur.isAir()
                        || cur.canBeReplaced()
                        || cur.is(Blocks.FIRE)
                        || cur.is(Blocks.SOUL_FIRE)
                        || "tall_grass".equals(curId)
                        || "leaves".equals(curId)
                        || "snow".equals(curId)
                        || "ash".equals(curId)
                        || "fallout_ash".equals(curId);
                if (!replaceable) {
                    continue;
                }
                // Verify real solid ground underneath so a felled trunk never floats over a freshly carved crater
                BlockPos belowPos = target.below();
                BlockState below = level.getBlockState(belowPos);
                if (below.isAir() || !below.getFluidState().isEmpty() || !below.isSolid()) {
                    continue;
                }
                if (below.hasProperty(BlockStateProperties.SNOWY) && below.getValue(BlockStateProperties.SNOWY)) {
                    level.setBlock(belowPos, below.setValue(BlockStateProperties.SNOWY, false), BULK_SET_FLAGS);
                }
                level.setBlock(target, sampledFelledStates.get(i), BULK_SET_FLAGS);
                extinguishAdjacentFire(target);
            }
        }
    }

    /**
     * Resolves any vanilla or modded log/wood/stem/hyphae/bamboo block to its {@code stripped_*}
     * barkless variant via the block registry while preserving {@link RotatedPillarBlock#AXIS}.
     */
    private static BlockState stripBarkIfAvailable(BlockState state) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = key.getPath();
        if (path.startsWith("stripped_")) {
            return state;
        }
        Identifier strippedId = Identifier.fromNamespaceAndPath(key.getNamespace(), "stripped_" + path);
        if (!BuiltInRegistries.BLOCK.containsKey(strippedId)) {
            return state;
        }
        BlockState stripped = BuiltInRegistries.BLOCK.getValue(strippedId).defaultBlockState();
        if (state.hasProperty(RotatedPillarBlock.AXIS) && stripped.hasProperty(RotatedPillarBlock.AXIS)) {
            stripped = stripped.setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
        }
        return stripped;
    }

    private void extinguishAdjacentFire(BlockPos center) {
        if (!level.hasChunk(center.getX() >> 4, center.getZ() >> 4)) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockPos n = center.relative(dir);
            if (!level.hasChunk(n.getX() >> 4, n.getZ() >> 4)) {
                continue;
            }
            BlockState st = level.getBlockState(n);
            if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) {
                level.setBlock(n, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            }
        }
    }

    private void tryPlaceFire(BlockCoord coord) {
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.FIRE_IGNITE)) {
            return;
        }
        if (!level.isEmptyBlock(pos)) {
            return;
        }
        // BaseFireBlock.getState attaches cleanly to BOTH rooftops and vertical wooden village walls!
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (fire.canSurvive(level, pos)) {
            level.setBlock(pos, fire, Block.UPDATE_ALL);
        }
    }

    private boolean canModify(BlockPos pos, BlastModificationKind kind) {
        return OverpressureEvents.canModifyBlock(level, pos, spec, kind);
    }
}
