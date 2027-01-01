package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.effects.SmokeEffects;
import com.conasg.modernwarfare.mc.flare.Flares;
import com.conasg.modernwarfare.core.flare.Flare;
import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.modernwarfare.core.vehicle.CrashSite;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.NuclearSubtype;
import com.conasg.modernwarfare.core.warhead.WarheadType;
import com.conasg.modernwarfare.mc.effects.BlastEffects;
import com.conasg.modernwarfare.mc.effects.BunkerBusterEffects;
import com.conasg.modernwarfare.mc.effects.ChemicalEffects;
import com.conasg.modernwarfare.mc.effects.ClusterEffects;
import com.conasg.modernwarfare.mc.effects.MineEffects;
import com.conasg.modernwarfare.mc.effects.NapalmEffects;
import com.conasg.modernwarfare.mc.effects.TungstenEffects;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.mc.engine.BlastHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dispatches the core's pure-data {@link ImpactReport} to the Minecraft implementation for its
 * effect family. The specialized implementations live in {@code mc.effects}; this facade keeps
 * entity call sites stable and makes the core-to-world boundary explicit.
 */
public final class ImpactEffects {

    private static final double WINDOW_MIN_POWER = 3;
    private static final double WINDOW_RADIUS_PER_POWER = 4.0;

    // Unarmed / dummy airframe fuel-and-kinetic crash constants
    private static final double DRONE_WINDOW_RADIUS = 4.0;
    private static final double DRONE_FIRE_RADIUS = 2.6;
    private static final int DRONE_MAX_FIRES = 7;
    private static final double DRONE_IGNITE_RADIUS = 2.8;

    private static final double CRUISE_FUEL_TNT_KG = 8.0;       // ~3x bomblet crater radius, ~4.3x fireball
    private static final double CRUISE_FUEL_CABLE_RADIUS = 5.5;
    private static final double CRUISE_WINDOW_RADIUS = 9.0;
    private static final double CRUISE_FIRE_RADIUS = 4.6;
    private static final int CRUISE_MAX_FIRES = 16;
    private static final double CRUISE_IGNITE_RADIUS = 5.0;

    private ImpactEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        apply(level, report, null);
    }

    public static void apply(ServerLevel level, ImpactReport report, @Nullable CruiseMissileEntity airframe) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        BlockPos at = BlockPos.containing(x, y, z);

        // Heavy ballistic missile / MIRV RV hypervelocity kinetic slam:
        //  - Inert / Dummy ballistic round: pure kinetic punch (deep crater, dust geyser, shock knockback,
        //    bassy seismic thud, ZERO explosive detonation / fireball / fire).
        //  - Any live ground-striking warhead: ALWAYS delivers the bassy, earth-shaking kinetic ground
        //    thud alongside its warhead detonation (skipped for mid-air bursts like EMP / Airburst / Cluster fuze).
        if (airframe instanceof BallisticMissileEntity ballistic && ballistic.isHeavyBallistic()) {
            double kineticMJ = ballisticKineticEnergyMJ(ballistic);
            if (report.type() == WarheadType.INERT) {
                applyBallisticKineticImpact(level, x, y, z, kineticMJ);
                return;
            }
            if (isBallisticGroundStrike(level, report, x, y, z)) {
                OverpressureBridge.emitBallisticSeismicThud(level, x, y, z, kineticMJ);
            }
        }

        // Unarmed / dummy / practice offensive airframes still break apart and burn their fuel on impact.
        if ((report.type() == WarheadType.INERT || report.type() == WarheadType.MARKER)
                && airframe != null
                && !airframe.isInterceptor()
                && !(airframe instanceof BallisticMissileEntity)
                && !(airframe instanceof GravityBombEntity)) {
            if (airframe instanceof OwaDroneEntity) {
                applyDroneFuelCrash(level, x, y, z, at);
            } else {
                applyCruiseFuelCrash(level, x, y, z, at);
            }
            return;
        }

        switch (report.type()) {
            case INERT ->
                    BlastEffects.impactSound(level, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), 0.6f, 1.4f);
            case MARKER -> {
                level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 1, 0, 0, 0, 0);
                double spread = Math.max(0.5, report.radius() * 0.4);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 24, spread, spread, spread, 0.02);
                BlastEffects.impactSound(level, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), 1.0f, 1.0f);
            }
            case HIGH_EXPLOSIVE -> {
                if (report.destroysTerrain()) {
                    // Overpressure synthesizes & plays the shockwave-delayed dynamic blast audio natively.
                    // Air-breathing airframes carry unburnt hydrocarbon fuel on impact (drone ~45 kg petrol,
                    // Storm Shadow ~240 kg Jet-A1), producing the huge buoyant orange fireball seen in real footage.
                    double fuelKg = 0.0;
                    if (airframe != null && !airframe.isInterceptor() && !(airframe instanceof BallisticMissileEntity)
                            && !(airframe instanceof GravityBombEntity)) {
                        fuelKg = (airframe instanceof OwaDroneEntity) ? 45.0 : 240.0;
                    }
                    OverpressureBridge.detonateHighExplosive(level, report, fuelKg);
                } else if (report.power() >= WINDOW_MIN_POWER) {
                    // Non-terrain-destructive HE: keep crisp optical LOS window sweep + Overpressure audio/visuals
                    OverpressureBridge.detonateAirburst(level, report);
                    BlastEffects.shatterWindows(level, new Vec3(x, y + 1.5, z),
                            report.power() * WINDOW_RADIUS_PER_POWER);
                } else {
                    BlastEffects.blastBoom(level, x, y, z, report.power());
                }
            }
            case AIRBURST -> OverpressureBridge.detonateAirburst(level, report);
            case CHEMICAL -> ChemicalEffects.apply(level, report);
            case BUNKER_BUSTER -> BunkerBusterEffects.apply(level, report);
            case CLUSTER -> ClusterEffects.apply(level, report);
            case NAPALM -> NapalmEffects.apply(level, report);
            case THERMITE -> OverpressureBridge.detonateThermite(level, x, y, z, report.power());
            case MINES -> MineEffects.scatter(level, x, y, z, report.submunitions(), report.radius());
            case SMOKE -> SmokeEffects.open(level, x, y, z, report.submunitions(), report.radius());
            case ILLUMINATION -> {
                Flares.light(level, Flare.Kind.values()[report.submunitions()], new Vec3(x, y, z));
                OverpressureBridge.openShell(level, x, y, z);
                BlastEffects.impactSound(level, x, y, z, ModernWarfareSounds.FLARE_LIGHTS, ModernWarfareSounds.FLARE_LIGHTS_VOLUME, 1f);
            }
            case TUNGSTEN -> TungstenEffects.burst(level, new Vec3(x, y, z), report.power());
            case THERMOBARIC -> OverpressureBridge.detonateThermobaric(level, report);
            case NUCLEAR -> OverpressureBridge.detonateNuclear(level, report);
        }
    }

    /**
     * Pure hypervelocity kinetic impact for an unarmed/dummy ballistic missile or decoy MIRV RV:
     * carves a substantial impact crater with upturned earth/rubble rim, kicks up a cold dust plume,
     * shatters nearby windows, shakes the ground, and slams with a deep bassy seismic thud —
     * zero explosive detonation, zero fireball, zero fire.
     */
    private static void applyBallisticKineticImpact(ServerLevel level, double x, double y, double z,
                                                    double kineticEnergyMJ) {
        OverpressureBridge.detonateKineticImpact(level, x, y, z, kineticEnergyMJ, 8.5);
        // Cold earthen/rock dust plume and shock debris (zero flames, zero lava!)
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y + 0.8, z, 42, 2.8, 1.4, 2.8, 0.06);
        level.sendParticles(ParticleTypes.CLOUD, x, y + 0.6, z, 36, 3.2, 0.8, 3.2, 0.14);
        level.sendParticles(ParticleTypes.POOF, x, y + 0.5, z, 28, 2.4, 1.2, 2.4, 0.10);
    }

    private static double ballisticKineticEnergyMJ(BallisticMissileEntity ballistic) {
        double speed = Math.max(95.0, ballistic.impactSpeedBlocksPerSec());
        double ratio = speed / 155.0;
        // Heavy hypervelocity ballistic airframe/RV kinetic energy (~1.25 GJ nominal, scaling with v^2):
        // punches a deep non-explosive crater, rubble rim, cold dust plume & earth-shaking seismic thud.
        return Mth.clamp(1_250.0 * ratio * ratio, 850.0, 1_850.0);
    }

    private static boolean isBallisticGroundStrike(ServerLevel level, ImpactReport report,
                                                   double x, double y, double z) {
        if (report.type() == WarheadType.AIRBURST) {
            return false;
        }
        if (report.type() == WarheadType.NUCLEAR) {
            NuclearSubtype sub = report.nuclearSubtype();
            if (sub == NuclearSubtype.AIRBURST || sub == NuclearSubtype.EMP || sub == NuclearSubtype.NEUTRON) {
                return false;
            }
        }
        if (report.type() == WarheadType.CLUSTER) {
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
            if (y > groundY + 4.5) {
                return false; // Mid-air cluster dispenser burst, not a ground impact
            }
        }
        return true;
    }

    /** Unarmed drone crash: bomblet-force detonation plus a small burning aviation-fuel splash. */
    private static void applyDroneFuelCrash(ServerLevel level, double x, double y, double z, BlockPos at) {
        BlastHandle handle = OverpressureBridge.detonateBomblet(level, x, y, z);
        double fireballR = BlastPhysics.fireballRadiusBlocks(handle.spec());
        BlastEffects.impactSound(level, x, y, z, SoundEvents.FIRECHARGE_USE, 1.4f, 0.95f, fireballR);
        BlastEffects.shatterWindows(level, new Vec3(x, y + 0.5, z), DRONE_WINDOW_RADIUS);

        level.sendParticles(ParticleTypes.FLAME, x, y + 0.3, z, 22, 0.9, 0.6, 0.9, 0.08);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 0.4, z, 16, 1.0, 0.7, 1.0, 0.04);

        igniteNearby(level, at, DRONE_IGNITE_RADIUS, 4.0f);
        // Place burning fuel after Overpressure's small crater finishes carving so fire lands on the new rim/floor
        DelayedEffects.schedule(3, () -> scatterFuelFire(level, x, y, z, DRONE_FIRE_RADIUS, DRONE_MAX_FIRES));
    }

    /** Unarmed Storm Shadow crash: Jet-A1 fuel-air fireball several times stronger than a bomblet, plus wider fire. */
    private static void applyCruiseFuelCrash(ServerLevel level, double x, double y, double z, BlockPos at) {
        BlastHandle handle = OverpressureBridge.detonateFuelCrash(level, x, y, z,
                CRUISE_FUEL_TNT_KG, CRUISE_FUEL_CABLE_RADIUS);
        double fireballR = BlastPhysics.fireballRadiusBlocks(handle.spec());
        BlastEffects.impactSound(level, x, y, z, SoundEvents.FIRECHARGE_USE, 2.2f, 0.72f, fireballR);
        BlastEffects.shatterWindows(level, new Vec3(x, y + 0.8, z), CRUISE_WINDOW_RADIUS);

        level.sendParticles(ParticleTypes.FLAME, x, y + 0.5, z, 48, 1.8, 1.1, 1.8, 0.12);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 0.8, z, 36, 2.0, 1.4, 2.0, 0.05);
        level.sendParticles(ParticleTypes.LAVA, x, y + 0.4, z, 12, 1.2, 0.6, 1.2, 0.08);

        igniteNearby(level, at, CRUISE_IGNITE_RADIUS, 6.5f);
        DelayedEffects.schedule(4, () -> scatterFuelFire(level, x, y, z, CRUISE_FIRE_RADIUS, CRUISE_MAX_FIRES));
    }

    /** An aircraft comes down: the hole it digs, its fuel going up, and pools of it that go on burning. */
    public static void crashSite(ServerLevel level, Vec3 at, CrashSite site) {
        BlastHandle handle = OverpressureBridge.crashAircraft(level, at.x, at.y, at.z, site);
        double fireballR = BlastPhysics.fireballRadiusBlocks(handle.spec());
        BlastEffects.impactSound(level, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, 2.2f, 0.65f, fireballR);
        igniteNearby(level, BlockPos.containing(at), site.fireRadius() * 0.6, 6.0f);
        // On bare ground a fire goes out by itself, so the fuel lights it again, less each time
        for (int i = 0; i < site.burns(); i += RELIGHT_SECONDS) {
            int after = i;
            double left = 1 - (double) after / site.burns();
            DelayedEffects.schedule(6 + after * 20, () -> scatterFuelFire(level, at.x, at.y, at.z,
                    site.fireRadius() * (0.5 + 0.5 * left), (int) (site.fires() * (after == 0 ? 1 : left * 0.5))));
        }
    }

    /** Fuel running out of a wreck as it slides over the ground. */
    public static void spillFire(ServerLevel level, Vec3 at, double radius) {
        scatterFuelFire(level, at.x, at.y, at.z, radius, 5);
    }

    private static final int RELIGHT_SECONDS = 6;

    private static void igniteNearby(ServerLevel level, BlockPos at, double radius, float seconds) {
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(radius))) {
            entity.igniteForSeconds(seconds);
        }
    }

    private static void scatterFuelFire(ServerLevel level, double cx, double cy, double cz,
                                        double radius, int maxFires) {
        RandomSource random = level.getRandom();
        int r = Mth.ceil(radius);
        int baseX = Mth.floor(cx);
        int baseY = Mth.floor(cy);
        int baseZ = Mth.floor(cz);
        int minY = Math.max(level.getMinY() + 1, baseY - 4);
        int maxY = Math.min(level.getMaxY() - 1, baseY + 3);

        List<BlockPos> candidates = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double horizDist = Math.hypot(dx, dz);
                if (horizDist > radius) {
                    continue;
                }
                int x = baseX + dx;
                int z = baseZ + dz;
                if (!LoadedLand.has(level, x >> 4, z >> 4)) {
                    continue;
                }
                double keepChance = 0.85 - 0.55 * (horizDist / Math.max(0.5, radius));
                if (horizDist > 1.0 && random.nextDouble() > keepChance) {
                    continue;
                }
                for (int y = maxY; y >= minY; y--) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (!state.isAir() && !state.canBeReplaced()) {
                        continue;
                    }
                    if (!level.getFluidState(pos).isEmpty()) {
                        continue;
                    }
                    BlockPos below = pos.below();
                    if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                        continue;
                    }
                    BlockState fire = BaseFireBlock.getState(level, pos);
                    if (fire.canSurvive(level, pos)) {
                        candidates.add(pos);
                        break;
                    }
                }
            }
        }
        Collections.shuffle(candidates, new java.util.Random(random.nextLong()));
        int placed = 0;
        for (BlockPos pos : candidates) {
            if (placed >= maxFires) {
                break;
            }
            BlockState fire = BaseFireBlock.getState(level, pos);
            if (fire.canSurvive(level, pos)) {
                level.setBlock(pos, fire, Block.UPDATE_ALL);
                placed++;
            }
        }
    }

    /** Existing facade for interceptor and bomblet call sites. */
    public static void blastBoom(ServerLevel level, double x, double y, double z, double power) {
        BlastEffects.blastBoom(level, x, y, z, power);
    }

    /** Existing package seam used by bomblets for their short-radius glass pop. */
    static void shatterWindows(ServerLevel level, Vec3 blast, double radius) {
        BlastEffects.shatterWindows(level, blast, radius);
    }
}
