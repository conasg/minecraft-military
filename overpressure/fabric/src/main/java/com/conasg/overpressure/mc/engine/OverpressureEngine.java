package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.FuelAirField;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.OverpressureConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.Nullable;

/**
 * Primary public entry point for triggering Overpressure detonations and non-explosive gas/smoke
 * releases from any mod (such as Modern Warfare / Ordnance) or command.
 */
public final class OverpressureEngine {

    private static final AtomicInteger NEXT_BLAST_ID = new AtomicInteger(1);
    private static final List<ActiveBlastJob> ACTIVE_JOBS = new CopyOnWriteArrayList<>();
    private static final List<ActivePlumeJob> ACTIVE_PLUMES = new CopyOnWriteArrayList<>();
    private static final List<ActiveFuelAirJob> ACTIVE_FUEL_AIR = new CopyOnWriteArrayList<>();

    private static volatile ExecutorService workerPool;

    private OverpressureEngine() {}

    /**
     * Triggers a physically simulated detonation in {@code level}.
     *
     * <p>Non-explosive chemical gas and tactical smoke specs automatically route through
     * {@link #releasePlume(ServerLevel, PlumeSpec)} so they produce zero cratering/shockwave and
     * seep cleanly through open 1-block doors.
     */
    public static BlastHandle detonate(ServerLevel level, BlastSpec spec) {
        BlastProfile.FieldType ft = spec.profile().fieldType();
        if (ft == BlastProfile.FieldType.TOXIC_GAS || ft == BlastProfile.FieldType.TACTICAL_SMOKE) {
            int radius = Math.max(10, Math.min(24, (int) Math.round(10.0 + 3.2 * spec.cubeRootMass() * spec.worldScale())));
            int duration = spec.durationTicks() > 0 ? spec.durationTicks()
                    : (ft == BlastProfile.FieldType.TACTICAL_SMOKE ? 500 : 900);
            PlumeSpec.Kind kind = ft == BlastProfile.FieldType.TACTICAL_SMOKE
                    ? PlumeSpec.Kind.SMOKE : PlumeSpec.Kind.TOXIC_GAS;
            PlumeSpec.Builder pb = PlumeSpec.builder(spec.origin(), kind)
                    .radiusBlocks(radius)
                    .durationTicks(duration)
                    .emitterTicks(Math.min(240, duration / 3))
                    .seed(spec.seed());
            if (spec.tintRgb() != 0) {
                pb.colorRgb(spec.tintRgb());
            }
            return releasePlume(level, pb.build());
        }

        spec = seatSurfaceBurst(level, spec).withServerCaps(
                OverpressureConfig.allowTerrainDestruction(),
                OverpressureConfig.maxBlastRadiusCapBlocks());
        int id = NEXT_BLAST_ID.getAndIncrement();
        BlastHandle handle = new BlastHandle(id, spec);
        startBlast(level, id, spec, handle, null);
        return handle;
    }

    static void startBlast(ServerLevel level, int id, BlastSpec spec, BlastHandle handle, @Nullable FuelAirField fuelAir) {
        // Acoustic arrival is synced to the expanding shockwave on each client (ClientBlastInstance)
        // rather than broadcasting an instant server-wide explosion sound at t = 0.
        ACTIVE_JOBS.add(new ActiveBlastJob(level, id, spec, handle, ensureWorkerPool(), fuelAir));
    }

    /**
     * Detonates a two-stage thermobaric warhead: a fuel mist spreads for three quarters of a second,
     * seeping through open doors, shafts and gaps, and then ignites. Anyone under cover that the mist or
     * its pressure can reach is hit hard; sealed rooms are untouched.
     */
    public static BlastHandle detonateFuelAir(ServerLevel level, BlastSpec requested) {
        BlastSpec spec = seatSurfaceBurst(level, requested).withServerCaps(
                OverpressureConfig.allowTerrainDestruction(),
                OverpressureConfig.maxBlastRadiusCapBlocks());
        int id = NEXT_BLAST_ID.getAndIncrement();
        BlastHandle handle = new BlastHandle(id, spec);
        ACTIVE_FUEL_AIR.add(new ActiveFuelAirJob(level, id, spec, handle, ensureWorkerPool()));
        return handle;
    }

    /** Max height above solid ground at which a SURFACE burst is treated as ground contact. */
    private static final int SURFACE_SEAT_MAX_DROP = 4;

    /**
     * Contact/proximity-fuzed munitions (e.g. a diving cruise missile's swept HIT test) report their
     * detonation point 1-2 blocks above the ground. For a {@code SURFACE} burst, seat the origin on the
     * ground beneath (0.1 above the top face) so the crater, fireball dome, base surge and debris all
     * couple to the terrain consistently. Water, plants and snow layers are not "ground" for this purpose.
     */
    static BlastSpec seatSurfaceBurst(ServerLevel level, BlastSpec spec) {
        if (!(spec.burstGeometry() instanceof com.conasg.overpressure.core.spec.BurstGeometry.Surface)) {
            return spec;
        }
        Vec3 o = spec.origin();
        net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos(
                net.minecraft.util.Mth.floor(o.x()), net.minecraft.util.Mth.floor(o.y()), net.minecraft.util.Mth.floor(o.z()));
        if (!LoadedLand.hasBlock(level, pos)) {
            return spec;
        }
        int startY = pos.getY();
        for (int y = startY; y >= startY - SURFACE_SEAT_MAX_DROP && y >= level.getMinY(); y--) {
            pos.setY(y);
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) {
                return spec;
            }
            if (state.isAir() || state.canBeReplaced()) {
                continue;
            }
            double seatedY = y + 1.1;
            if (seatedY >= o.y()) {
                return spec;
            }
            return spec.withOrigin(new Vec3(o.x(), seatedY, o.z()));
        }
        return spec;
    }

    /**
     * Releases a non-explosive gas or tactical smoke plume (zero crater, zero fireball, door-exact
     * 3D advection-diffusion synced live to clients).
     */
    public static BlastHandle releasePlume(ServerLevel level, PlumeSpec spec) {
        int id = NEXT_BLAST_ID.getAndIncrement();
        BlastSpec dummySpec = BlastSpec.builder(spec.origin())
                .energyMJ(1.0)
                .profile(spec.kind() == PlumeSpec.Kind.SMOKE ? BlastProfile.TACTICAL_SMOKE : BlastProfile.TOXIC_GAS)
                .destroysTerrain(false)
                .durationTicks(spec.durationTicks())
                .tintRgb(spec.colorRgb())
                .seed(spec.seed())
                .build();
        BlastHandle handle = new BlastHandle(id, dummySpec);
        ACTIVE_PLUMES.add(new ActivePlumeJob(level, id, spec, handle));
        return handle;
    }

    /**
     * The same for a small canister such as a hand grenade. Only the two nearest clouds can be drawn, so one that goes
     * off in or beside a cloud of its kind feeds that instead.
     *
     * @return whether it made a cloud of its own
     */
    public static boolean releaseOrJoin(ServerLevel level, PlumeSpec spec) {
        for (ActivePlumeJob plume : ACTIVE_PLUMES) {
            if (plume.join(level, spec)) {
                return false;
            }
        }
        releasePlume(level, spec);
        return true;
    }

    /** Returns {@code true} if any active smoke/gas plume in {@code level} optically occludes {@code from -> to}. */
    public static boolean isSmokeOccluded(ServerLevel level, Vec3 from, Vec3 to) {
        for (ActivePlumeJob plume : ACTIVE_PLUMES) {
            if (plume.level() == level && plume.isLineOccluded(from, to)) {
                return true;
            }
        }
        return false;
    }

    /** Called every server tick via {@code ServerTickEvents.END_SERVER_TICK}. */
    public static void tickServer(MinecraftServer server) {
        LandWaker.tick(server);
        ACTIVE_FUEL_AIR.removeIf(ActiveFuelAirJob::tick);
        if (!ACTIVE_JOBS.isEmpty()) {
            Iterator<ActiveBlastJob> it = ACTIVE_JOBS.iterator();
            while (it.hasNext()) {
                ActiveBlastJob job = it.next();
                if (job.tick()) {
                    ACTIVE_JOBS.remove(job);
                }
            }
        }
        if (!ACTIVE_PLUMES.isEmpty()) {
            Iterator<ActivePlumeJob> it = ACTIVE_PLUMES.iterator();
            while (it.hasNext()) {
                ActivePlumeJob plume = it.next();
                if (plume.tick()) {
                    ACTIVE_PLUMES.remove(plume);
                }
            }
        }
    }

    /** Clears pending jobs and shuts down background workers cleanly on server stop. */
    public static void shutdown() {
        for (ActiveBlastJob job : ACTIVE_JOBS) {
            job.cancel();
        }
        for (ActiveFuelAirJob job : ACTIVE_FUEL_AIR) {
            job.cancel();
        }
        ACTIVE_JOBS.clear();
        ACTIVE_PLUMES.clear();
        ACTIVE_FUEL_AIR.clear();
        LandWaker.clear();
        ExecutorService pool = workerPool;
        if (pool != null) {
            workerPool = null;
            pool.shutdownNow();
        }
    }

    public static int activeBlastCount() {
        return ACTIVE_JOBS.size() + ACTIVE_PLUMES.size() + ACTIVE_FUEL_AIR.size();
    }

    /** How many clouds were released within that distance. */
    public static int cloudsNear(ServerLevel level, Vec3 at, double distance) {
        return (int) ACTIVE_PLUMES.stream().filter(plume -> plume.level() == level && plume.origin().distanceTo(at) <= distance).count();
    }

    /**
     * Waits for all active off-thread blast solvers to finish computing their plans.
     * Intended for deterministic headless GameTests (where server ticks run faster than wall clock).
     */
    public static void awaitPendingSolvers(long timeoutMs) {
        for (ActiveBlastJob job : ACTIVE_JOBS) {
            job.awaitSolvers(timeoutMs);
        }
    }

    private static ExecutorService ensureWorkerPool() {
        ExecutorService pool = workerPool;
        if (pool == null || pool.isShutdown()) {
            synchronized (OverpressureEngine.class) {
                pool = workerPool;
                if (pool == null || pool.isShutdown()) {
                    int threads = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
                    pool = Executors.newFixedThreadPool(threads, r -> {
                        Thread t = new Thread(r, "Overpressure-Solver");
                        t.setDaemon(true);
                        return t;
                    });
                    workerPool = pool;
                }
            }
        }
        return pool;
    }
}
