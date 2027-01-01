package com.conasg.overpressure.mc.engine;

import java.util.List;
import java.util.ArrayList;
import net.minecraft.world.entity.Mob;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.GasPlumeSolver;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.network.GasVolumePayload;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.conasg.overpressure.mc.world.SubChunkSnapshotView;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * Server-side lifecycle for a non-explosive gas or tactical smoke release ({@link PlumeSpec}):
 * <ul>
 *   <li>Zero cratering, zero shockwave, zero fireball — just a muted canister pop &amp; hiss.</li>
 *   <li>Uses {@link GasPlumeSolver} at 1-block cell resolution (for radii &le; 18) so gas &amp; smoke
 *       seep accurately through open 1-block bunker doors and stop dead at closed doors/walls.</li>
 *   <li>Syncs a compact RLE-compressed 24×12×24 3D voxel density volume to nearby clients every 10
 *       ticks so the GPU volumetric raymarcher matches indoor hallways &amp; bunkers 1:1!</li>
 * </ul>
 */
final class ActivePlumeJob {

    private static final int STEP_INTERVAL_TICKS = 5;
    private static final float FIRST_PUFF = 1.4f;
    private static final float PUFF = 0.95f;
    private static final int SYNC_INTERVAL_TICKS = 10;
    /** Share of its time in which a cloud fades out, and of its radius within which another canister joins it. */
    private static final float FADES = 0.22f;
    private static final double JOINS_WITHIN = 0.65;

    private final ServerLevel level;
    private final int plumeId;
    private final PlumeSpec spec;
    private final BlastHandle handle;
    private final GasPlumeSolver solver;

    private int elapsedTicks = 0;
    /** The tick it is gone, which moves when another canister joins in. */
    private int endsAt;
    private final List<Joined> joined = new ArrayList<>();

    /** A canister that was thrown into the cloud later on, and the tick it runs dry. */
    private record Joined(Vec3 at, int until) {
    }

    ActivePlumeJob(ServerLevel level, int plumeId, PlumeSpec spec, BlastHandle handle) {
        this.level = level;
        this.plumeId = plumeId;
        this.spec = spec;
        this.handle = handle;
        this.endsAt = spec.durationTicks();

        BlockPos originPos = BlockPos.containing(spec.origin().x(), spec.origin().y(), spec.origin().z());
        int snapR = Math.min(40, spec.radiusBlocks() + 6);
        SubChunkSnapshotView snap = SubChunkSnapshotView.capture(
                level, originPos.getX(), originPos.getY(), originPos.getZ(), snapR);

        // 1-block resolution up to 18-block radius -> exact single-block bunker doorway seepage!
        int cellSize = spec.radiusBlocks() <= 18 ? 1 : 2;
        this.solver = new GasPlumeSolver(
                snap, originPos.getX(), originPos.getY(), originPos.getZ(),
                spec.radiusBlocks(), cellSize, spec.mouths().isEmpty() ? FIRST_PUFF : 0.0f);
        spec.mouths().forEach(at -> solver.injectAt(at, FIRST_PUFF));

        // Soft muffled canister-rupture pop + hissing release (NOT a huge HE boom!)
        level.playSound(null, originPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.8f, 0.72f);
        level.playSound(null, originPos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.55f, 1.45f);

        // Step twice immediately & push initial volume so clients see gas/smoke on Tick 0!
        stepSolver();
        syncVolumeToClients(1.0f);
    }

    ServerLevel level() {
        return level;
    }

    Vec3 origin() {
        return spec.origin();
    }

    /** Another canister of the same kind near enough makes this cloud thicker and lasting, instead of one of its own. One that would fill more room than this cloud has does not. */
    boolean join(ServerLevel where, PlumeSpec other) {
        double reach = spec.radiusBlocks() * JOINS_WITHIN;
        if (where != level || other.kind() != spec.kind() || other.colorRgb() != spec.colorRgb() || elapsedTicks > spec.durationTicks()
                || other.radiusBlocks() > spec.radiusBlocks() || other.origin().distanceTo(spec.origin()) > reach) {
            return false;
        }
        joined.add(new Joined(other.origin(), elapsedTicks + other.emitterTicks()));
        endsAt = Math.max(endsAt, elapsedTicks + other.durationTicks());
        solver.injectAt(other.origin(), FIRST_PUFF);
        level.playSound(null, BlockPos.containing(other.origin().x(), other.origin().y(), other.origin().z()),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.8f, 0.72f);
        return true;
    }

    boolean isLineOccluded(Vec3 from, Vec3 to) {
        float fade = currentFade();
        if (fade <= 0.08f) {
            return false;
        }
        return solver.isLineOccluded(from, to, 0.45f / fade);
    }

    boolean tick() {
        elapsedTicks++;
        if (elapsedTicks > endsAt) {
            OverpressureNetwork.broadcastGasVolume(level, spec.origin(), GasVolumePayload.removal(plumeId));
            handle.markComplete();
            return true;
        }

        // One brief follow-up vent hiss right after release (no repetitive looping!)
        if (elapsedTicks == 16) {
            BlockPos op = BlockPos.containing(spec.origin().x(), spec.origin().y(), spec.origin().z());
            level.playSound(null, op, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.75f, 0.95f);
        }

        if ((elapsedTicks % STEP_INTERVAL_TICKS) == 0) {
            if (elapsedTicks <= spec.emitterTicks()) {
                if (spec.mouths().isEmpty()) {
                    solver.injectAtOrigin(PUFF);
                }
                spec.mouths().forEach(at -> solver.injectAt(at, PUFF));
            }
            for (Joined one : joined) {
                if (elapsedTicks <= one.until()) {
                    solver.injectAt(one.at(), PUFF);
                }
            }
            stepSolver();
            applyEntityEffects();
        }

        if ((elapsedTicks % SYNC_INTERVAL_TICKS) == 0) {
            syncVolumeToClients(currentFade());
        }

        return false;
    }

    private float currentFade() {
        float left = (endsAt - elapsedTicks) / (FADES * spec.durationTicks());
        return Math.clamp(left, 0.0f, 1.0f);
    }

    private void stepSolver() {
        boolean stillEmitting = elapsedTicks <= spec.emitterTicks() || joined.stream().anyMatch(one -> elapsedTicks <= one.until());
        // Gentle decay while active so gas/smoke fills rooms & lingers for the full configured durationTicks
        float decay = stillEmitting ? 0.994f : 0.985f;
        float spread = spec.kind() == PlumeSpec.Kind.SMOKE ? 0.42f : 0.38f;
        solver.step(spec.gravityBias(), spread, spec.windX(), spec.windZ(), decay);
    }

    private void applyEntityEffects() {
        if (spec.kind() == PlumeSpec.Kind.SMOKE) {
            return; // Harmless tactical cover!
        }
        AABB box = new AABB(
                solver.minWorldX(), solver.minWorldY(), solver.minWorldZ(),
                solver.minWorldX() + solver.worldSizeX(),
                solver.minWorldY() + solver.worldSizeY(),
                solver.minWorldZ() + solver.worldSizeZ()
        );
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!entity.isAlive()) {
                continue;
            }
            float conc = solver.sample(entity.getX(), entity.getEyeY(), entity.getZ());
            if (conc < 0.03f) {
                continue;
            }
            // Wearing a CBRN respirator hood protects against tear gas; full CBRN suit protects against toxic gas!
            boolean hasRespirator = isProtectivePiece(entity.getItemBySlot(EquipmentSlot.HEAD));
            boolean fullCbrn = hasRespirator
                    && isProtectivePiece(entity.getItemBySlot(EquipmentSlot.CHEST))
                    && isProtectivePiece(entity.getItemBySlot(EquipmentSlot.LEGS))
                    && isProtectivePiece(entity.getItemBySlot(EquipmentSlot.FEET));

            if (spec.kind() == PlumeSpec.Kind.TEAR_GAS) {
                if (!hasRespirator) {
                    if (entity instanceof Mob mob) {
                        mob.setTarget(null);
                    }
                    entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 65, 0, false, false, true));
                    entity.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 85, 0, false, false, false));
                    entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 1, false, false, true));
                }
            } else {
                // TOXIC_GAS: deadly in enclosed spaces unless wearing full CBRN gear!
                if (!fullCbrn) {
                    float suitMult = hasRespirator ? 0.45f : 1.0f;
                    entity.addEffect(new MobEffectInstance(MobEffects.POISON, 60, conc > 0.22f ? 1 : 0, false, true, true));
                    entity.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 80, 0, false, false, false));
                    if (spec.damagePerSecond() > 0.0f && conc > 0.12f) {
                        float dmg = spec.damagePerSecond() * (STEP_INTERVAL_TICKS / 20.0f) * suitMult;
                        entity.hurtServer(level, level.damageSources().magic(), dmg);
                    }
                }
            }
        }
    }

    private static boolean isProtectivePiece(ItemStack stack) {
        return !stack.isEmpty() && stack.is(OverpressureItems.RADIATION_PROTECTIVE);
    }

    private void syncVolumeToClients(float fade) {
        GasPlumeSolver.Heights heights = solver.cloudHeights();
        byte[] raw = solver.packToVolumeBytes(
                GasVolumePayload.VOL_X, GasVolumePayload.VOL_Y, GasVolumePayload.VOL_Z, heights);
        byte[] rle = GasVolumePayload.rleEncode(raw);
        GasVolumePayload payload = new GasVolumePayload(
                plumeId, false,
                solver.minWorldX(), heights.minY(), solver.minWorldZ(),
                solver.worldSizeX(), heights.size(), solver.worldSizeZ(),
                spec.colorRgb(), fade, rle
        );
        OverpressureNetwork.broadcastGasVolume(level, spec.origin(), payload);
    }
}
