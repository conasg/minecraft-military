package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.SmokeWarhead;
import com.conasg.acoustics.mc.AcousticsServer;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernwarfare.core.vehicle.CrashSite;
import com.conasg.modernwarfare.core.warhead.ChemicalAgent;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.WarheadType;
import com.conasg.modernwarfare.core.warhead.NuclearSubtype;
import com.conasg.modernwarfare.mc.DelayedEffects;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.spec.NuclearVariant;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.engine.BlastHandle;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import com.conasg.overpressure.mc.network.BlastTraumaPayload;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.List;

/**
 * Clean parametric bridge translating ModernWarfare's core {@link ImpactReport} and munition detonations
 * into {@link OverpressureEngine} blast and 3D plume specifications.
 */
public final class OverpressureBridge {

    private static final double CLUSTER_OPENS_KG = 1.0;

    /** A burning load of jerrycans gets no worse than this. */
    private static final double MOST_LITRES = 240.0;
    private static final int COLOUR_BLISTER = 0xB6C423;
    private static final int COLOUR_NERVE = 0x7A2F9C;

    private static final double LOW_INTERCEPT_HEIGHT = 20.0;

    private OverpressureBridge() {}

    /** Maps ModernWarfare's abstract warhead power (typically 4..8, a mortar's round 1.2) to calibrated TNT-equivalent MJ. */
    public static double powerToEnergyMJ(double power) {
        double p = Math.max(0.5, power);
        return 22.0 * Math.pow(p, 2.45);
    }

    public static BlastHandle detonateHighExplosive(ServerLevel level, ImpactReport report) {
        return detonateHighExplosive(level, report, 0.0);
    }

    /**
     * Detonates a high-explosive warhead, optionally accompanied by {@code fuelMassKg} of unburnt
     * hydrocarbon fuel carried by the airframe (e.g. ~45 kg petrol on a one-way attack drone, ~240 kg
     * Jet-A1 on a Storm Shadow cruise missile), which flashes into a buoyant CCPS fuel fireball.
     */
    public static BlastHandle detonateHighExplosive(ServerLevel level, ImpactReport report, double fuelMassKg) {
        Vec3 origin = new Vec3(report.center().x(), report.center().y(), report.center().z());
        BlastSpec spec = BlastSpec.builder(origin)
                .energyMJ(powerToEnergyMJ(report.power()))
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .fuelMassKg(fuelMassKg)
                .destroysTerrain(report.destroysTerrain())
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        BlastHandle handle = OverpressureEngine.detonate(level, spec);
        severCables(level, origin.x(), origin.y(), origin.z(), Math.max(4.5, report.power() * 2.0));
        return handle;
    }

    public static BlastHandle detonateAirburst(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        double hob = Math.max(2.5, y - groundY);
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(powerToEnergyMJ(report.power()))
                .burstGeometry(BurstGeometry.airburst(hob))
                .profile(report.type() == WarheadType.AIRBURST ? BlastProfile.FRAGMENTATION : BlastProfile.HIGH_EXPLOSIVE)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        BlastHandle handle = OverpressureEngine.detonate(level, spec);
        severCables(level, x, y, z, Math.max(6.0, report.power() * 2.4));
        return handle;
    }

    /** The charge that throws out tungsten balls, high enough to leave walls standing. */
    public static void detonateTungsten(ServerLevel level, double x, double y, double z, double kilograms) {
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(kilograms)
                .burstGeometry(BurstGeometry.airburst(Math.max(2.5, y - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)))))
                .profile(BlastProfile.BARE_CHARGE)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
        severCables(level, x, y, z, 12);
    }

    /** The small charge that throws a cluster warhead's casing open. The bomblets do the harm. */
    public static void openCluster(ServerLevel level, double x, double y, double z) {
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(CLUSTER_OPENS_KG)
                .burstGeometry(BurstGeometry.airburst(Math.max(2.5, y - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)))))
                .profile(BlastProfile.BARE_CHARGE)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    public static void detonateBunkerBusterChamber(ServerLevel level, BlockPos chamber, double depth, double power) {
        Vec3 origin = new Vec3(chamber.getX() + 0.5, chamber.getY() + 0.5, chamber.getZ() + 0.5);
        BlastSpec spec = BlastSpec.builder(origin)
                .energyMJ(powerToEnergyMJ(power))
                .burstGeometry(BurstGeometry.subsurface(Math.max(1.5, depth)))
                .profile(BlastProfile.BUNKER_BUSTER)
                .destroysTerrain(true)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        OverpressureEngine.detonate(level, spec);
        severCables(level, origin.x(), origin.y(), origin.z(), Math.max(4.5, power * 1.8));
    }

    public static void detonateNapalm(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double z = report.center().z();
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        double y = Math.min(report.center().y(), groundY + 1.2);
        // Scale napalm energy smoothly with ModernWarfare's requested fire-field radius (default radius 10 -> ~220 MJ)
        double energyMJ = Math.max(80.0, 2.2 * report.radius() * report.radius());
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(energyMJ)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.NAPALM)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        OverpressureEngine.detonate(level, spec);
    }

    private static final double RAINS_FROM = 8.0;

    /**
     * Magnesium thermite. High above the ground, burning pieces rain down slowly over a wide area. Lower than that they fly out in
     * arcs, and thick white smoke hides the place.
     */
    public static void detonateThermite(ServerLevel level, double x, double y, double z, double megajoules) {
        double height = y - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(megajoules)
                .burstGeometry(height > RAINS_FROM ? BurstGeometry.airburst(height) : BurstGeometry.SURFACE)
                .profile(BlastProfile.THERMITE)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** Two-stage fuel-air warhead; {@link ImpactReport#power()} carries its TNT equivalent in kilograms. */
    public static BlastHandle detonateThermobaric(ServerLevel level, ImpactReport report) {
        Vec3 origin = new Vec3(report.center().x(), report.center().y(), report.center().z());
        BlastSpec spec = BlastSpec.builder(origin)
                .tntEquivalentKg(report.power())
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.THERMOBARIC)
                .destroysTerrain(report.destroysTerrain())
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        BlastHandle handle = OverpressureEngine.detonateFuelAir(level, spec);
        severCables(level, origin.x(), origin.y(), origin.z(), 5.0);
        return handle;
    }

    public static void releaseChemicalPlume(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double z = report.center().z();
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        double y = Math.min(report.center().y(), groundY + 1.5);
        boolean nerve = report.chemicalAgent() == ChemicalAgent.NERVE;
        int colorRgb = nerve ? COLOUR_NERVE : COLOUR_BLISTER;
        int radius = (int) Math.round(Math.max(10.0, Math.min(26.0, report.radius() * 1.45)));

        PlumeSpec spec = PlumeSpec.builder(x, y, z, nerve ? PlumeSpec.Kind.TOXIC_GAS : PlumeSpec.Kind.TEAR_GAS)
                .radiusBlocks(radius)
                .durationTicks(nerve ? 700 : 600)
                .emitterTicks(160)
                .colorRgb(colorRgb)
                .gravityBias(nerve ? 0.55f : 0.42f)
                .damagePerSecond(nerve ? 3.2f : 1.1f)
                .seed(level.getRandom().nextLong())
                .build();
        OverpressureEngine.releasePlume(level, spec);
    }

    /** The cloud from a vehicle's smoke grenades. Harmless, but it hides whatever is behind it, from lasers too. */
    public static void releaseSmokeScreen(ServerLevel level, List<net.minecraft.world.phys.Vec3> grenades) {
        net.minecraft.world.phys.Vec3 middle = net.minecraft.world.phys.Vec3.ZERO;
        for (net.minecraft.world.phys.Vec3 at : grenades) {
            middle = middle.add(at.scale(1.0 / grenades.size()));
        }
        double farthest = 0;
        for (net.minecraft.world.phys.Vec3 at : grenades) {
            farthest = Math.max(farthest, at.distanceTo(middle));
        }
        OverpressureEngine.releasePlume(level, PlumeSpec.builder(middle.x, middle.y, middle.z, PlumeSpec.Kind.SMOKE)
                .radiusBlocks((int) Math.ceil(farthest) + 9)
                .durationTicks(600)
                .emitterTicks(200)
                .seed(level.getRandom().nextLong())
                .mouths(grenades.stream().map(at -> new Vec3(at.x, at.y, at.z)).toList())
                .build());
    }

    /** One hand grenade's smoke: enough to cross a street in. */
    public static void releaseGrenadeSmoke(ServerLevel level, double x, double y, double z) {
        OverpressureEngine.releaseOrJoin(level, PlumeSpec.builder(x, y, z, PlumeSpec.Kind.SMOKE)
                .radiusBlocks(10)
                .durationTicks(700)
                .emitterTicks(200)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** The small charge that throws smoke canisters or a flare out of a shell. */
    public static void openShell(ServerLevel level, double x, double y, double z) {
        level.sendParticles(ParticleTypes.CLOUD, true, true, x, y, z, 26, 0.5, 0.5, 0.5, 0.06);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, true, true, x, y, z, 10, 0.3, 0.3, 0.3, 0.03);
    }

    /** From an artillery or mortar shell: shells that come down near each other fill one large cloud between them. */
    public static void releaseShellSmoke(ServerLevel level, double x, double y, double z) {
        OverpressureEngine.releaseOrJoin(level, PlumeSpec.builder(x, y, z, PlumeSpec.Kind.SMOKE)
                .radiusBlocks(SmokeWarhead.CLOUD)
                .durationTicks(SmokeWarhead.LASTS)
                .emitterTicks(SmokeWarhead.POURS)
                .gravityBias(0.075f)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** Stings the eyes of anybody without a mask, but does not wound. */
    public static void releaseTearGas(ServerLevel level, double x, double y, double z) {
        OverpressureEngine.releaseOrJoin(level, PlumeSpec.builder(x, y, z, PlumeSpec.Kind.TEAR_GAS)
                .radiusBlocks(9)
                .durationTicks(560)
                .emitterTicks(160)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** Mines and charges laid by hand. What their casing throws about is the business of whoever sets them off. */
    public static void detonateCharge(ServerLevel level, double x, double y, double z, double kilograms) {
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(kilograms)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.BARE_CHARGE)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
        severCables(level, x, y, z, Math.min(5.0, 1.0 + kilograms * 0.6));
    }

    /** A hand grenade: a small charge that throws splinters far. It leaves walls standing. */
    public static void detonateGrenade(ServerLevel level, double x, double y, double z) {
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(0.20)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HAND_GRENADE)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    public static BlastHandle detonateBomblet(ServerLevel level, double x, double y, double z) {
        // M77-class anti-personnel submunition (~0.30 kg TNT): small divot & tight local glass pop
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(0.30)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.FRAG_BOMBLET)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        BlastHandle handle = OverpressureEngine.detonate(level, spec);
        severCables(level, x, y, z, 3.0);
        return handle;
    }

    /**
     * Fuel-air and kinetic crash detonation for an unarmed / dummy airframe whose fuel tank ignites
     * on impact (e.g. a Storm Shadow's Jet-A1 load). Uses the thermobaric profile for an authentic
     * fireball and scaled crash crater — several times stronger than a bomblet, yet much smaller than
     * a live HE warhead.
     */
    public static BlastHandle detonateFuelCrash(ServerLevel level, double x, double y, double z,
                                                double tntEquivalentKg, double cableSeverRadius) {
        return detonateFuelCrash(level, x, y, z, tntEquivalentKg, tntEquivalentKg * 2.5, cableSeverRadius);
    }

    public static BlastHandle detonateFuelCrash(ServerLevel level, double x, double y, double z,
                                                double tntEquivalentKg, double fuelMassKg, double cableSeverRadius) {
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(tntEquivalentKg)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.THERMOBARIC)
                .fuelMassKg(fuelMassKg)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        BlastHandle handle = OverpressureEngine.detonate(level, spec);
        severCables(level, x, y, z, cableSeverRadius);
        return handle;
    }

    /**
     * Pure hypervelocity kinetic ground strike (inert / dummy ballistic missile or decoy MIRV RV):
     * punches a deep crater with upturned rubble/dirt rim, throws a cold dust plume, shatters nearby
     * glass, delivers heavy shock knockback, and emits the bassy seismic kinetic slam — with zero
     * explosive fireball, zero flash, and zero thermal fire.
     */
    public static BlastHandle detonateKineticImpact(ServerLevel level, double x, double y, double z,
                                                    double energyMJ, double cableSeverRadius) {
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(Math.max(50.0, energyMJ))
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.KINETIC_IMPACT)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        BlastHandle handle = OverpressureEngine.detonate(level, spec);
        severCables(level, x, y, z, cableSeverRadius);
        deliverSeismicGroundShake(level, x, y, z, energyMJ);
        return handle;
    }

    /**
     * Emits the bassy, earth-shaking ballistic ground-slam acoustic impulse and ground-coupled
     * seismic camera shudder for any ground-impacting heavy ballistic missile, regardless of
     * whether a live warhead is simultaneously detonating.
     */
    public static void emitBallisticSeismicThud(ServerLevel level, double x, double y, double z,
                                                double kineticEnergyMJ) {
        double acousticEnergy = Math.max(480.0, kineticEnergyMJ * 1.45);
        AcousticsServer.emitKineticSlam(level, x, y, z, acousticEnergy, level.getRandom().nextLong());
        deliverSeismicGroundShake(level, x, y, z, kineticEnergyMJ);
    }

    private static void deliverSeismicGroundShake(ServerLevel level, double x, double y, double z,
                                                  double kineticEnergyMJ) {
        double maxRange = Mth.clamp(95.0 + 18.0 * Math.cbrt(Math.max(10.0, kineticEnergyMJ)), 110.0, 220.0);
        for (ServerPlayer player : level.players()) {
            double dist = Math.sqrt(player.distanceToSqr(x, y, z));
            if (dist > maxRange) {
                continue;
            }
            // Ground-coupled Rayleigh seismic wave travels faster than air sound (~1,100 blocks/s)
            int delayTicks = (int) Math.min(6, Math.round((dist / 1100.0) * 20.0));
            float norm = (float) (1.0 - dist / maxRange);
            float shake = Mth.clamp(0.10f + 0.62f * norm * norm, 0.06f, 0.74f);
            BlastTraumaPayload payload = new BlastTraumaPayload(
                    BlastTraumaPayload.STAGE_SHOCKWAVE,
                    0.0f, 0, false,
                    0, 0.0f, 0, 0.0f,
                    shake,
                    x, y, z);
            if (delayTicks <= 0) {
                OverpressureNetwork.sendTrauma(player, payload);
            } else {
                var playerId = player.getUUID();
                DelayedEffects.schedule(delayTicks, () -> {
                    ServerPlayer live = level.getServer().getPlayerList().getPlayer(playerId);
                    if (live != null && live.level() == level) {
                        OverpressureNetwork.sendTrauma(live, payload);
                    }
                });
            }
        }
    }

    public static void detonateStrikeDrone(ServerLevel level, double x, double y, double z) {
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(150.0)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        OverpressureEngine.detonate(level, spec);
        severCables(level, x, y, z, 6.0);
    }

    /** An anti-tank warhead. Most of its work is done by the jet, so the blast around it is modest. */
    public static void detonateShaped(ServerLevel level, double x, double y, double z, double megajoules) {
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(megajoules)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
        severCables(level, x, y, z, 4.0);
    }

    /** A vehicle going up: mostly flame, with little behind it. The more diesel aboard, the worse. */
    public static void burnFuel(ServerLevel level, double x, double y, double z, double litres) {
        double burnt = Math.min(litres, MOST_LITRES);
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(0.25 + burnt * 0.005)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .fuelMassKg(4.0 + burnt * 0.3)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** An aircraft and the fuel left in it. Without much speed it digs no hole. */
    public static BlastHandle crashAircraft(ServerLevel level, double x, double y, double z, CrashSite site) {
        return OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(site.kilograms())
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.AIR_CRASH)
                .fuelMassKg(site.fuelMass())
                .destroysTerrain(site.digs())
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** Rockets still in their tubes when a vehicle burns out. */
    public static void cookOffRockets(ServerLevel level, double x, double y, double z, int rockets) {
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .tntEquivalentKg(4.0 + 2.5 * rockets)
                .burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    /** An interceptor that lost its target, blowing itself up high above the ground. */
    public static void selfDestruct(ServerLevel level, double x, double y, double z) {
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        OverpressureEngine.detonate(level, BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(12.0)
                .burstGeometry(BurstGeometry.airburst(Math.max(6.0, y - groundY)))
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build());
    }

    public static BlastHandle detonateIntercept(ServerLevel level, double x, double y, double z) {
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        double hob = Math.max(6.0, y - groundY);
        BlastSpec spec = BlastSpec.builder(new Vec3(x, y, z))
                .energyMJ(y - groundY < LOW_INTERCEPT_HEIGHT ? 25.0 : 75.0) // a low burst has roofs beneath it
                .burstGeometry(BurstGeometry.airburst(hob))
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .destroysTerrain(false)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(level.getRandom().nextLong())
                .build();
        return OverpressureEngine.detonate(level, spec);
    }

    public static void detonateNuclear(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        double tntKg = Math.max(10_000.0, report.power() * 1_000.0); // power carries metric tons TNT (default 500t -> 500,000 kg)
        NuclearSubtype sub = report.nuclearSubtype() != null ? report.nuclearSubtype() : NuclearSubtype.SURFACE;

        BurstGeometry geom;
        NuclearVariant variant;
        boolean destroysTerrain = true;
        double burstY = y;

        switch (sub) {
            case AIRBURST -> {
                double hob = Math.max(24.0, report.radius());
                geom = BurstGeometry.airburst(hob);
                variant = NuclearVariant.STANDARD;
            }
            case EMP -> {
                double hob = Math.max(110.0, report.radius());
                int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
                burstY = Math.max(y, groundY + hob);
                geom = BurstGeometry.airburst(hob);
                variant = NuclearVariant.STANDARD;
                destroysTerrain = false;
            }
            case SALTED -> {
                geom = BurstGeometry.SURFACE;
                variant = NuclearVariant.SALTED;
            }
            case NEUTRON -> {
                double hob = Math.max(24.0, report.radius());
                geom = BurstGeometry.airburst(hob);
                variant = NuclearVariant.NEUTRON;
            }
            default -> {
                geom = BurstGeometry.SURFACE;
                variant = NuclearVariant.STANDARD;
            }
        }

        BlastSpec spec = BlastSpec.builder(new Vec3(x, burstY, z))
                .tntEquivalentKg(tntKg)
                .burstGeometry(geom)
                .profile(BlastProfile.TACTICAL_NUCLEAR)
                .nuclearVariant(variant)
                .destroysTerrain(destroysTerrain)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .maxEffectRadiusBlocks(180.0)
                .seed(level.getRandom().nextLong())
                .build();
        OverpressureEngine.detonate(level, spec);
        if (sub != NuclearSubtype.EMP) {
            severCables(level, x, burstY, z, 48.0);
        }
    }

    private static void severCables(ServerLevel level, double x, double y, double z, double radius) {
        if (radius > 0.0) {
            EngineeringNetworkApi.severCablesInSphere(level, new com.conasg.modernengineering.core.Vec3d(x, y, z), radius);
        }
    }
}
