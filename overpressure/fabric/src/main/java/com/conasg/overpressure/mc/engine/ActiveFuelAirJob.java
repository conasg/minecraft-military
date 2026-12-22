package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.core.sim.FuelAirField;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.network.GasVolumePayload;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import com.conasg.overpressure.mc.world.SubChunkSnapshotView;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * First stage of a thermobaric warhead: bursts open and spreads a fuel mist that seeps through
 * openings, then hands the mist over to an {@link ActiveBlastJob} that ignites it.
 */
final class ActiveFuelAirJob {

    static final int IGNITION_TICKS = (int) Math.round(FuelAirField.IGNITION_DELAY_SEC * BlastPhysics.TICKS_PER_SECOND);
    private static final int SYNC_INTERVAL_TICKS = 3;
    private static final int MIST_RGB = 0xE4E6E2;
    private static final int FLAME_RGB = 0xFF8A2A;
    /** The burning mist is shown for this long while the blast itself takes over. */
    private static final int BURN_TICKS = 9;

    private final ServerLevel level;
    private final int blastId;
    private final BlastSpec spec;
    private final BlastHandle handle;
    private final CompletableFuture<FuelAirField> field;
    private int elapsedTicks;

    ActiveFuelAirJob(ServerLevel level, int blastId, BlastSpec spec, BlastHandle handle, ExecutorService pool) {
        this.level = level;
        this.blastId = blastId;
        this.spec = spec;
        this.handle = handle;
        BlockPos at = BlockPos.containing(spec.origin().x(), spec.origin().y(), spec.origin().z());
        SubChunkSnapshotView snapshot = SubChunkSnapshotView.capture(
                level, at.getX(), at.getY(), at.getZ(), FuelAirField.solveRadiusBlocks(spec));
        this.field = CompletableFuture.supplyAsync(() -> FuelAirField.spread(snapshot, spec), pool);
        OverpressureNetwork.broadcastFuelMist(level, spec);
    }

    /** Returns true once the mist has burnt out. */
    boolean tick() {
        elapsedTicks++;
        int burning = elapsedTicks - IGNITION_TICKS;
        if (burning == 0) {
            OverpressureEngine.startBlast(level, blastId, spec, handle, field.join());
        }
        if (burning >= BURN_TICKS) {
            OverpressureNetwork.broadcastGasVolume(level, spec.origin(), GasVolumePayload.removal(blastId));
            return true;
        }
        if (burning >= 0) {
            if (burning % 2 == 0) {
                float left = 1.0f - (float) burning / BURN_TICKS;
                sync(field.join(), 1.0, FLAME_RGB, GasVolumePayload.BURNING + left);
            }
        } else if (elapsedTicks % SYNC_INTERVAL_TICKS == 1 && field.isDone()) {
            sync(field.join(), (double) (elapsedTicks + SYNC_INTERVAL_TICKS) / IGNITION_TICKS, MIST_RGB, 1.0f);
        }
        return false;
    }

    void cancel() {
        field.cancel(true);
        handle.markComplete();
    }

    private void sync(FuelAirField f, double progress, int rgb, float fade) {
        int nx = GasVolumePayload.VOL_X;
        int ny = GasVolumePayload.VOL_Y;
        int nz = GasVolumePayload.VOL_Z;
        // The mist hugs the burst, so stream only the part of the field it can fill
        int span = Math.min(f.size(), 2 * (int) Math.ceil(f.mistReach()) + 1);
        int inset = (f.size() - span) / 2;
        float[] dense = new float[nx * ny * nz];
        for (int y = 0; y < span; y++) {
            for (int z = 0; z < span; z++) {
                for (int x = 0; x < span; x++) {
                    double wx = f.minX() + inset + x + 0.5;
                    double wy = f.minY() + inset + y + 0.5;
                    double wz = f.minZ() + inset + z + 0.5;
                    float d = f.mistDensity(wx, wy, wz, progress);
                    if (d <= 0.0f) {
                        continue;
                    }
                    // Ragged, billowing cloud rather than a smooth dome
                    double lumps = CraterRaytracer.spatialNoise(wx * 0.24, wy * 0.24 + elapsedTicks * 0.05, wz * 0.24, spec.seed());
                    d *= (float) Math.max(0.0, Math.min(1.0, (lumps - 0.22) * 2.4 + d * 0.35));
                    // Keep the densest block per cell so one-block tunnels and doorways stay visible
                    int i = ((y * ny / span) * nz + z * nz / span) * nx + x * nx / span;
                    dense[i] = Math.max(dense[i], d);
                }
            }
        }
        byte[] raw = new byte[dense.length];
        for (int i = 0; i < raw.length; i++) {
            raw[i] = (byte) Math.round(dense[i] * 130.0f);
        }
        Vec3 o = spec.origin();
        OverpressureNetwork.broadcastGasVolume(level, o, new GasVolumePayload(blastId, false,
                f.minX() + inset, f.minY() + inset, f.minZ() + inset, span, span, span,
                rgb, fade, GasVolumePayload.rleEncode(raw)));
    }
}
