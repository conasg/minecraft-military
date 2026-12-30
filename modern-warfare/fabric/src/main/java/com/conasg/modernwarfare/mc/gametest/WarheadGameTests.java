package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.warhead.ImpactContext;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.NuclearWarhead;
import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernengineering.mc.CoalGeneratorBlockEntity;
import com.conasg.modernengineering.mc.GeneratorMenu;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.industrial.CrusherBlockEntity;
import com.conasg.modernengineering.mc.industrial.GasCentrifugeBlockEntity;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineMenu;
import com.conasg.modernengineering.mc.industrial.MixerBlockEntity;
import com.conasg.modernengineering.mc.industrial.SmelterBlockEntity;
import com.conasg.modernwarfare.mc.ImpactEffects;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.conasg.modernwarfare.mc.registry.IndustrialMaterials;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.stream.Collectors;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine integration tests for the warhead subsystem. */
public class WarheadGameTests {

    /** Each cruise-missile round resolves to its own warhead — what the launch tube will detonate. */
    public void cruiseRoundsCarryTheirWarhead(GameTestHelper helper) {
        assertWarhead(ModernWarfareRegistries.MISSILE_HE, "high_explosive");
        assertWarhead(ModernWarfareRegistries.MISSILE_AIRBURST, "airburst");
        assertWarhead(ModernWarfareRegistries.MISSILE_BLISTER, "blister_agent");
        assertWarhead(ModernWarfareRegistries.MISSILE_NERVE, "nerve_agent");
        assertWarhead(ModernWarfareRegistries.MISSILE_BUNKER_BUSTER, "bunker_buster");
        assertWarhead(ModernWarfareRegistries.MISSILE_CLUSTER, "cluster");
        assertWarhead(ModernWarfareRegistries.MISSILE_NAPALM, "napalm");
        assertFits(WarheadKind.AirframeKind.CRUISE, "he airburst cluster bunker_buster heavy_bunker_buster nuclear nuclear_airburst nuclear_salted nuclear_neutron");
        assertFits(WarheadKind.AirframeKind.BALLISTIC, "dummy he cluster bunker_buster heavy_bunker_buster thermobaric blister nerve "
                + "nuclear nuclear_airburst nuclear_emp nuclear_salted nuclear_neutron");
        assertFits(WarheadKind.AirframeKind.MIRV, "dummy nuclear nuclear_airburst nuclear_emp nuclear_salted nuclear_neutron");
        assertFits(WarheadKind.AirframeKind.BOMB, "he airburst cluster bunker_buster heavy_bunker_buster napalm thermobaric blister nerve "
                + "nuclear nuclear_airburst nuclear_salted nuclear_neutron");
        assertFits(WarheadKind.AirframeKind.OWA, "he airburst cluster thermobaric_light");
        assertFits(WarheadKind.AirframeKind.FPV_DRONE, "");
        if (WarheadKind.byId("he_heavy") != WarheadKind.HE || WarheadKind.byId("du_bunker_buster") != WarheadKind.HEAVY_BUNKER_BUSTER
                || BuiltInRegistries.ITEM.getValue(ModernWarfare.id("warhead_he_medium")) != ModernWarfareRegistries.WARHEAD_HE) {
            throw assertFail("older worlds should keep their warheads");
        }
        if (!helper.getLevel().getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.RECIPE, ModernWarfare.id("warhead_thermobaric"))).isPresent()) {
            throw assertFail("thermobaric warhead recipe did not load");
        }
        assertWarhead(ModernWarfareRegistries.MISSILE_INERT, "inert");
        assertWarhead(ModernWarfareRegistries.MISSILE_ITEM, "marker");
        helper.succeed();
    }

    private static void assertFits(WarheadKind.AirframeKind airframe, String ids) {
        String fits = Arrays.stream(WarheadKind.values()).filter(kind -> kind.fits(airframe)).map(WarheadKind::id).collect(Collectors.joining(" "));
        if (!fits.equals(ids)) {
            throw assertFail(airframe + " takes " + fits);
        }
    }

    /** Each ballistic round resolves to its own warhead too — including the two chemical agents. */
    public void ballisticRoundsCarryTheirWarhead(GameTestHelper helper) {
        assertWarhead(ModernWarfareRegistries.BALLISTIC_HE, "high_explosive");
        assertWarhead(ModernWarfareRegistries.BALLISTIC_CLUSTER, "cluster");
        assertWarhead(ModernWarfareRegistries.BALLISTIC_BUNKER_BUSTER, "bunker_buster");
        assertWarhead(ModernWarfareRegistries.BALLISTIC_BLISTER, "blister_agent");
        assertWarhead(ModernWarfareRegistries.BALLISTIC_NERVE, "nerve_agent");
        assertWarhead(ModernWarfareRegistries.BALLISTIC_NAPALM, "napalm");
        helper.succeed();
    }

    /** The blast wave blows out line-of-sight windows — and only those: shielded glass survives. */
    public void heBlastBlowsOutLineOfSightWindows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos open = new BlockPos(7, 4, 4);     // clear line of sight to the burst
        BlockPos shielded = new BlockPos(7, 4, 7); // behind the stone wall
        helper.setBlock(open, Blocks.GLASS);
        // Enclose the shielded window in a sealed obsidian bunker so 3D wavefront diffraction/transmission cannot reach it.
        for (int dx = 6; dx <= 8; dx++) {
            for (int dy = 3; dy <= 5; dy++) {
                for (int dz = 6; dz <= 8; dz++) {
                    if (dx != 7 || dy != 4 || dz != 7) {
                        helper.setBlock(new BlockPos(dx, dy, dz), Blocks.OBSIDIAN);
                    }
                }
            }
        }
        helper.setBlock(shielded, Blocks.GLASS);
        // A standard-HE detonation with destroysTerrain=false: the explosion itself touches no
        // blocks, so anything that breaks was the window/wavefront sweep.
        Vec3 burst = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 4, 4)));
        ImpactEffects.apply(level, ImpactReport.highExplosive(
                new com.conasg.modernwarfare.core.math.Vec3(burst.x, burst.y, burst.z),
                6, 6, false, com.conasg.modernwarfare.core.math.Vec3.ZERO));
        com.conasg.overpressure.mc.engine.OverpressureEngine.awaitPendingSolvers(5_000L);
        helper.runAfterDelay(10, () -> {
            helper.assertBlockNotPresent(Blocks.GLASS, open);
            helper.assertBlockPresent(Blocks.GLASS, shielded);
            helper.succeed();
        });
    }

    /** The village-window case: a glass PANE set in a wall, blast a few blocks out — must pop. */
    public void heBlastBlowsOutAPaneInAWall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pane = new BlockPos(6, 4, 4);
        for (int dy = 2; dy <= 6; dy++) {
            for (int dz = 2; dz <= 6; dz++) {
                helper.setBlock(new BlockPos(6, dy, dz), Blocks.STONE);
            }
        }
        helper.setBlock(pane, Blocks.GLASS_PANE);
        BlockPos behind = new BlockPos(7, 4, 4); // glass behind glass: sight passes through
        helper.setBlock(behind, Blocks.GLASS);
        Vec3 burst = Vec3.atCenterOf(helper.absolutePos(new BlockPos(0, 3, 4)));
        ImpactEffects.apply(level, ImpactReport.highExplosive(
                new com.conasg.modernwarfare.core.math.Vec3(burst.x, burst.y, burst.z),
                6, 6, false, com.conasg.modernwarfare.core.math.Vec3.ZERO));
        helper.runAfterDelay(10, () -> {
            helper.assertBlockNotPresent(Blocks.GLASS_PANE, pane);
            helper.assertBlockNotPresent(Blocks.GLASS, behind);
            helper.succeed();
        });
    }

    /** A grenade beside a window still pops it — a short LOS sweep, and only line-of-sight glass. */
    public void bombletShattersANearbyWindow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos open = new BlockPos(7, 5, 4);     // 3 blocks east of the burst, clear line of sight
        BlockPos shielded = new BlockPos(1, 5, 4); // 3 blocks west, behind a stone wall
        helper.setBlock(open, Blocks.GLASS_PANE);
        helper.setBlock(shielded, Blocks.GLASS_PANE);
        for (int dy = 4; dy <= 6; dy++) {
            for (int dz = 2; dz <= 6; dz++) {
                helper.setBlock(new BlockPos(2, dy, dz), Blocks.STONE);
            }
        }
        // The bomblet's own 1.1 blast can't reach 3 blocks, so glass that breaks at that range is
        // the short window sweep, not the explosion. Fuse 1 = it goes off ~where it spawns.
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 5, 4)));
        BombletEntity.scatter(level, at, Vec3.ZERO, 1);
        helper.runAfterDelay(15, () -> {
            helper.assertBlockNotPresent(Blocks.GLASS_PANE, open);
            helper.assertBlockPresent(Blocks.GLASS_PANE, shielded);
            helper.succeed();
        });
    }

    /** A scattered bomblet falls, sits on its fuse, then detonates and removes itself. */
    public void bombletDetonatesOnItsFuse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 6, 6)));
        BombletEntity bomblet = BombletEntity.scatter(level, at, new Vec3(0.1, 0, 0), 20);
        helper.runAfterDelay(10, () -> {
            if (!bomblet.isAlive()) {
                throw assertFail("bomblet detonated before its fuse");
            }
        });
        helper.succeedWhen(() -> {
            if (bomblet.isAlive()) {
                throw assertFail("bomblet has not detonated yet");
            }
        });
    }

    /** An Overpressure high-altitude EMP pulse knocks ModernWarfare's radar and HEL laser offline. */
    public void empPulseDisablesRadarAndLaser(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(3, 2, 4);
        BlockPos laserRel = new BlockPos(6, 2, 4);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(laserRel, ModernWarfareRegistries.LASER_TURRET);

        Vec3 empPos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 2, 4))).add(0, 120, 0);
        BlastSpec emp = BlastSpec.builder(new com.conasg.overpressure.core.math.Vec3(empPos.x, empPos.y, empPos.z))
                .tntEquivalentKg(500_000.0)
                .burstGeometry(BurstGeometry.airburst(120.0))
                .profile(BlastProfile.TACTICAL_NUCLEAR)
                .destroysTerrain(false)
                .seed(42L)
                .build();
        OverpressureEngine.detonate(level, emp);

        helper.runAfterDelay(2, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar) || !radar.isEmpDisabled()) {
                throw assertFail("radar must be EMP-disabled after high-altitude EMP pulse");
            }
            if (!(blockEntity(helper, laserRel) instanceof LaserTurretBlockEntity laser) || !laser.isEmpDisabled()) {
                throw assertFail("laser turret must be EMP-disabled after high-altitude EMP pulse");
            }
            helper.succeed();
        });
    }

    /** Dense Overpressure tactical smoke breaks a HEL laser turret's optical line of sight. */
    public void smokePlumeBlindsLaserTurret(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos laserRel = new BlockPos(1, 2, 4);
        helper.setBlock(laserRel, ModernWarfareRegistries.LASER_TURRET);

        // Give the smoke cloud a solid floor underneath so it pools along the sightline
        for (int dx = 2; dx <= 6; dx++) {
            for (int dz = 2; dz <= 6; dz++) {
                helper.setBlock(new BlockPos(dx, 1, dz), Blocks.STONE);
            }
        }

        Vec3 targetPos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 3, 4)));
        DroneEntity target = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        target.setNoGravity(true);
        target.setPos(targetPos.x, targetPos.y, targetPos.z);
        level.addFreshEntity(target);

        if (!(blockEntity(helper, laserRel) instanceof LaserTurretBlockEntity laser)
                || !laser.hasClearLineOfSight(level, target)) {
            throw assertFail("laser must initially have clear LOS before smoke deploys");
        }

        Vec3 smokePos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 3, 4)));
        PlumeSpec smoke = PlumeSpec.builder(smokePos.x, smokePos.y, smokePos.z, PlumeSpec.Kind.SMOKE)
                .radiusBlocks(10)
                .durationTicks(200)
                .emitterTicks(80)
                .seed(7L)
                .build();
        OverpressureEngine.releasePlume(level, smoke);

        helper.runAfterDelay(25, () -> {
            if (laser.hasClearLineOfSight(level, target)) {
                throw assertFail("dense Overpressure tactical smoke must blind the laser turret's optical LOS");
            }
            helper.succeed();
        });
    }

    /** Verifies Uranium Ore prospecting radiation, Enriched Ingot lethality, and unshielded chest leakage. */
    public void uraniumOreAndEnrichedItemsEmitRadiation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos oreRel = new BlockPos(2, 2, 4);
        BlockPos chestRel = new BlockPos(5, 2, 4);
        helper.setBlock(oreRel, IndustrialMaterials.URANIUM_ORE);
        helper.setBlock(chestRel, Blocks.CHEST);

        float oreRate = OverpressureRadiation.getBlockEmissionUSvH(level, helper.absolutePos(oreRel));
        if (oreRate < 20.0f || oreRate >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H) {
            throw assertFail("Uranium Ore should be Geiger-detectable yet harmless, got " + oreRate);
        }

        float ingotRate = OverpressureRadiation.getSingleItemEmissionUSvH(new ItemStack(IndustrialMaterials.ENRICHED_URANIUM_INGOT));
        float coreRate = OverpressureRadiation.getSingleItemEmissionUSvH(new ItemStack(IndustrialMaterials.FISSILE_CORE));
        if (ingotRate < 1_000.0f || coreRate <= ingotRate) {
            throw assertFail("Enriched ingot (" + ingotRate + ") and Fissile Core (" + coreRate + ") must be dangerously hot");
        }

        if (!(blockEntity(helper, chestRel) instanceof Container chest)) {
            throw assertFail("expected vanilla chest block entity");
        }
        chest.setItem(0, new ItemStack(IndustrialMaterials.ENRICHED_URANIUM_INGOT));
        float chestRate = OverpressureRadiation.getBlockEmissionUSvH(level, helper.absolutePos(chestRel));
        if (Math.abs(chestRate - ingotRate) > 1.0f) {
            throw assertFail("unshielded chest must radiate at hottest item inside (" + ingotRate + "), got " + chestRate);
        }
        helper.succeed();
    }

    /** End-to-end verification of Crusher -> Mixer -> Gas Centrifuge + 100% shielded Lead Chest & Waste Barrel. */
    public void nuclearEnrichmentFacilityEndToEnd(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos crusherRel = new BlockPos(1, 2, 4);
        BlockPos mixerRel = new BlockPos(3, 2, 4);
        BlockPos smelterRel = new BlockPos(3, 2, 6);
        BlockPos centRel = new BlockPos(5, 2, 4);
        BlockPos leadChestRel = new BlockPos(7, 2, 4);
        BlockPos barrelRel = new BlockPos(7, 2, 6);

        helper.setBlock(crusherRel, ModernEngineeringRegistries.CRUSHER);
        helper.setBlock(mixerRel, ModernEngineeringRegistries.MIXER);
        helper.setBlock(smelterRel, ModernEngineeringRegistries.SMELTER);
        helper.setBlock(centRel, IndustrialMachines.GAS_CENTRIFUGE);
        helper.setBlock(leadChestRel, IndustrialMachines.LEAD_CHEST);
        helper.setBlock(barrelRel, IndustrialMachines.WASTE_BARREL);

        // 1. Verify Lead-Lined Chest & Nuclear Waste Barrel block 100% of a scorching Fissile Core!
        if (!(blockEntity(helper, leadChestRel) instanceof Container leadChest)
                || !(blockEntity(helper, barrelRel) instanceof Container wasteBarrel)) {
            throw assertFail("expected shielded storage containers");
        }
        leadChest.setItem(0, new ItemStack(IndustrialMaterials.FISSILE_CORE));
        wasteBarrel.setItem(0, new ItemStack(IndustrialMaterials.FISSILE_CORE));
        if (OverpressureRadiation.getBlockEmissionUSvH(level, helper.absolutePos(leadChestRel)) > 0.01f) {
            throw assertFail("Lead-Lined Chest must block 100% of interior Fissile Core radiation");
        }
        if (OverpressureRadiation.getBlockEmissionUSvH(level, helper.absolutePos(barrelRel)) > 0.01f) {
            throw assertFail("Nuclear Waste Barrel must block 100% of interior Fissile Core radiation");
        }

        // 2. Verify Crusher, Mixer, Induction Smelter, and Gas Centrifuge processing (using fast test cycle override)
        if (!(blockEntity(helper, crusherRel) instanceof CrusherBlockEntity crusher)
                || !(blockEntity(helper, mixerRel) instanceof MixerBlockEntity mixer)
                || !(blockEntity(helper, smelterRel) instanceof SmelterBlockEntity smelter)
                || !(blockEntity(helper, centRel) instanceof GasCentrifugeBlockEntity centrifuge)) {
            throw assertFail("expected industrial machine block entities");
        }
        // Charge Modern Engineering's electric machines for deterministic processing verification
        for (int c = 0; c < 30; c++) {
            try (Transaction tx = Transaction.openOuter()) {
                crusher.getEnergy().insert(512, tx);
                mixer.getEnergy().insert(512, tx);
                smelter.getEnergy().insert(512, tx);
                tx.commit();
            }
        }
        crusher.insertInput(new ItemStack(IndustrialMaterials.URANIUM_ORE_ITEM, 1));
        mixer.addWater(1_000);
        mixer.insertInput(new ItemStack(IndustrialMaterials.CRUSHED_URANIUM, 2));
        smelter.insertInput(new ItemStack(IndustrialMaterials.YELLOWCAKE_POWDER, 1));
        // Pass 1: 4 UF6 -> 2 LEU + 2 DU
        centrifuge.insertInput(new ItemStack(IndustrialMaterials.URANIUM_GAS_CANISTER, 4));

        Integer prevOverride = ModernWarfareConfig.centrifugeCycleTicksOverride;
        ModernWarfareConfig.centrifugeCycleTicksOverride = 20;
        try {
            // Tick machines directly for clean deterministic verification within test window
            for (int t = 0; t < 130; t++) {
                crusher.tickServer(level, crusher.getBlockState());
                mixer.tickServer(level, mixer.getBlockState());
                smelter.tickServer(level, smelter.getBlockState());
                centrifuge.tickServer(level, centrifuge.getBlockState());
            }
            if (!centrifuge.getItem(1).is(IndustrialMaterials.LOW_ENRICHED_URANIUM) || centrifuge.getItem(1).getCount() != 2
                    || !centrifuge.getItem(2).is(IndustrialMaterials.DEPLETED_URANIUM_DUST) || centrifuge.getItem(2).getCount() != 2) {
                throw assertFail("Centrifuge Pass 1 must turn 4 UF6 into 2 LEU + 2 DU, got "
                        + centrifuge.getItem(1) + " & " + centrifuge.getItem(2));
            }
            // Pass 2: Re-feed 4 LEU -> 1 Weapons-Grade HEU Dust + 3 DU (emitting >= 400 uSv/h while spinning!)
            centrifuge.setItem(1, ItemStack.EMPTY);
            centrifuge.setItem(2, ItemStack.EMPTY);
            centrifuge.insertInput(new ItemStack(IndustrialMaterials.LOW_ENRICHED_URANIUM, 4));
            for (int t = 0; t < 25; t++) {
                centrifuge.tickServer(level, centrifuge.getBlockState());
                if (t == 5) {
                    float activeRad = OverpressureRadiation.getBlockEmissionUSvH(level, helper.absolutePos(centRel));
                    if (activeRad < 400.0f) {
                        throw assertFail("spinning Pass 2 Gas Centrifuge must emit active weapons-grade radiation, got " + activeRad);
                    }
                }
            }
        } finally {
            ModernWarfareConfig.centrifugeCycleTicksOverride = prevOverride;
        }

        if (!crusher.getItem(1).is(IndustrialMaterials.CRUSHED_URANIUM) || crusher.getItem(1).getCount() != 2) {
            throw assertFail("Crusher must turn 1 Uranium Ore into 2 Crushed Uranium, got " + crusher.getItem(1));
        }
        if (!mixer.getItem(1).is(IndustrialMaterials.YELLOWCAKE_POWDER) || mixer.getItem(1).getCount() != 1) {
            throw assertFail("Mixer must wash 2 Crushed Uranium into 1 Yellowcake Powder, got " + mixer.getItem(1));
        }
        if (!smelter.getItem(1).is(IndustrialMaterials.URANIUM_GAS_CANISTER) || smelter.getItem(1).getCount() != 1) {
            throw assertFail("Induction Smelter must refine Yellowcake Powder into UF6 Canister, got " + smelter.getItem(1));
        }
        if (!centrifuge.getItem(1).is(IndustrialMaterials.ENRICHED_URANIUM_DUST) || centrifuge.getItem(1).getCount() != 1
                || !centrifuge.getItem(2).is(IndustrialMaterials.DEPLETED_URANIUM_DUST) || centrifuge.getItem(2).getCount() != 3) {
            throw assertFail("Centrifuge Pass 2 must turn 4 LEU into 1 Enriched (HEU) + 3 Depleted Dust, got "
                    + centrifuge.getItem(1) + " & " + centrifuge.getItem(2));
        }

        // 2b. Verify Modern Engineering vanilla-role recipes (Ore doubling, Concrete hardening, Auto-Smelting)
        crusher.setItem(1, ItemStack.EMPTY);
        mixer.setItem(1, ItemStack.EMPTY);
        smelter.setItem(1, ItemStack.EMPTY);
        crusher.insertInput(new ItemStack(Items.IRON_ORE, 1));
        mixer.insertInput(new ItemStack(Items.CONCRETE_POWDER.white(), 1));
        smelter.insertInput(new ItemStack(Items.SAND, 1));
        for (int t = 0; t < 90; t++) {
            crusher.tickServer(level, crusher.getBlockState());
            mixer.tickServer(level, mixer.getBlockState());
            smelter.tickServer(level, smelter.getBlockState());
        }
        if (!crusher.getItem(1).is(Items.RAW_IRON) || crusher.getItem(1).getCount() != 2) {
            throw assertFail("Crusher must double vanilla Iron Ore into 2 Raw Iron, got " + crusher.getItem(1));
        }
        if (!mixer.getItem(1).is(Items.CONCRETE.white()) || mixer.getItem(1).getCount() != 1) {
            throw assertFail("Mixer must harden White Concrete Powder into White Concrete, got " + mixer.getItem(1));
        }
        if (!smelter.getItem(1).is(Items.GLASS) || smelter.getItem(1).getCount() != 1) {
            throw assertFail("Induction Smelter must auto-smelt vanilla Sand into Glass, got " + smelter.getItem(1));
        }

        // 3. Verify ModernEngineering Power & Combined cables deliver Coal Generator FE to machines
        int crusherEnergyBeforeGen = crusher.energyStored();
        BlockPos genRel = new BlockPos(1, 2, 6);
        helper.setBlock(genRel, ModernEngineeringRegistries.COAL_GENERATOR);
        if (!(blockEntity(helper, genRel) instanceof CoalGeneratorBlockEntity generator)) {
            throw assertFail("expected generator block entity");
        }
        connectPower(helper, genRel, crusherRel);
        connectCombined(helper, genRel, centRel);
        generator.fuelContainer().setItem(0, new ItemStack(Items.COAL, 4));
        for (int t = 0; t < 10; t++) {
            CoalGeneratorBlockEntity.serverTick(level, helper.absolutePos(genRel), generator.getBlockState(), generator);
            com.conasg.modernengineering.mc.PowerGridRouter.tickPowerGrid(
                    level, com.conasg.modernengineering.mc.CableWorldManager.get(level).allCables());
        }
        if (crusher.energyStored() <= crusherEnergyBeforeGen) {
            throw assertFail("Coal Generator must deliver FE to Crusher through ModernEngineering Power cable, before="
                    + crusherEnergyBeforeGen + " after=" + crusher.energyStored());
        }
        if (centrifuge.energyStored() <= 0) {
            throw assertFail("Coal Generator must deliver FE to Gas Centrifuge through ModernEngineering Combined cable, got " + centrifuge.energyStored());
        }

        // 3b. Verify Concealed Wiring Tool links + Pole Transformer hub + Power-Required Monitor Blackout
        BlockPos xformerRel = new BlockPos(1, 2, 8);
        BlockPos monRel = new BlockPos(3, 2, 8);
        helper.setBlock(xformerRel, ModernEngineeringRegistries.POLE_TRANSFORMER);
        helper.setBlock(monRel, ModernEngineeringRegistries.NETWORK_MONITOR);
        if (!(blockEntity(helper, monRel) instanceof com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity netMon)) {
            throw assertFail("expected network monitor block entity");
        }
        com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity.serverTick(level, helper.absolutePos(monRel), netMon.getBlockState(), netMon);
        if (netMon.isPowered()) {
            throw assertFail("unpowered Network Monitor must be dark (isPowered=false)");
        }
        var cwm = com.conasg.modernengineering.mc.CableWorldManager.get(level);
        cwm.toggleConcealedLink(level, helper.absolutePos(genRel), helper.absolutePos(xformerRel));
        cwm.toggleConcealedLink(level, helper.absolutePos(xformerRel), helper.absolutePos(monRel));
        for (int t = 0; t < 6; t++) {
            CoalGeneratorBlockEntity.serverTick(level, helper.absolutePos(genRel), generator.getBlockState(), generator);
            com.conasg.modernengineering.mc.PowerGridRouter.tickPowerGrid(level, cwm.allCables());
            com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity.serverTick(level, helper.absolutePos(monRel), netMon.getBlockState(), netMon);
        }
        if (!netMon.isPowered()) {
            throw assertFail("Network Monitor wired via Concealed Wire + Pole Transformer must power ON");
        }
        // Verify toggleConcealedLink cleanly removes the concealed wire when clicked a second time
        if (cwm.toggleConcealedLink(level, helper.absolutePos(xformerRel), helper.absolutePos(monRel)) != null) {
            throw assertFail("toggling an existing concealed wire must disconnect it cleanly");
        }

        // 3c. The heavy bunker buster goes deeper
        ImpactReport heavy = WarheadKind.HEAVY_BUNKER_BUSTER.createWarhead(WarheadKind.AirframeKind.BALLISTIC).detonate(new ImpactContext(
                com.conasg.modernwarfare.core.math.Vec3.ZERO, com.conasg.modernwarfare.core.math.Vec3.ZERO, true, null));
        if (heavy.penetrationDepth() < 13.5) {
            throw assertFail("the heavy bunker buster must penetrate >= 14 blocks, got " + heavy.penetrationDepth());
        }

        // 4. Verify IndustrialMachineMenu, GeneratorMenu, and client LCD telemetry sync tag
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        IndustrialMachineMenu centMenu = (IndustrialMachineMenu) centrifuge.createMenu(1, player.getInventory(), player);
        if (centMenu.kind() != IndustrialMachineMenu.MachineKind.CENTRIFUGE
                || centMenu.energyCapacity() != 100_000
                || !centMenu.hasWaitingOutput()) {
            throw assertFail("Centrifuge menu must expose CENTRIFUGE kind, 100,000 FE capacity, and output flag");
        }
        IndustrialMachineMenu mixerMenu = (IndustrialMachineMenu) mixer.createMenu(2, player.getInventory(), player);
        int waterBefore = mixer.waterMb();
        mixerMenu.slots.get(mixerMenu.bucketSlotIndex()).set(new ItemStack(Items.WATER_BUCKET));
        if (mixer.waterMb() != waterBefore + 1_000
                || !mixerMenu.slots.get(mixerMenu.bucketSlotIndex()).getItem().is(Items.BUCKET)) {
            throw assertFail("Mixer GUI bucket slot must drain 1,000 mB water and return empty bucket");
        }
        GeneratorMenu genMenu = (GeneratorMenu) generator.createMenu(3, player.getInventory(), player);
        if (genMenu.energyCapacity() != 40_000 || !genMenu.isBurning() || genMenu.drawFePerTick() <= 0 || !genMenu.isEnabled()) {
            throw assertFail("Generator menu must report 40,000 FE capacity, active burn, enabled=true, and live draw rate");
        }
        var genTag = generator.getUpdateTag(level.registryAccess());
        if (genTag.getIntOr("DrawRate", 0) <= 0 || genTag.getIntOr("Consumers", 0) < 2) {
            throw assertFail("Generator client sync tag must expose live DrawRate and Consumers for in-world LCD");
        }
        genMenu.clickMenuButton(player, GeneratorMenu.BTN_TOGGLE_POWER);
        if (generator.isEnabled() || generator.isBurning()
                || generator.generationPerTick() != 0L
                || !"SWITCHED OFF".equals(generator.powerStatusDetail())
                || !genMenu.blockPos().equals(generator.getBlockPos())
                || generator.getUpdateTag(level.registryAccess()).getBooleanOr("Enabled", true)) {
            throw assertFail("Coal Generator power switch must shut off burning, zero telemetry, and sync Enabled=false immediately");
        }
        genMenu.clickMenuButton(player, GeneratorMenu.BTN_TOGGLE_POWER);
        IndustrialMachineMenu smelterMenu = (IndustrialMachineMenu) smelter.createMenu(4, player.getInventory(), player);
        if (smelterMenu.kind() != IndustrialMachineMenu.MachineKind.SMELTER || smelterMenu.energyCapacity() != 30_000) {
            throw assertFail("Induction Smelter menu must expose SMELTER kind and 30,000 FE capacity");
        }
        var updateTag = centrifuge.getUpdateTag(level.registryAccess());
        if (!updateTag.getBooleanOr("HasOutput", false)) {
            throw assertFail("Centrifuge client sync tag must include HasOutput=true for in-world LCD");
        }
        helper.succeed();
    }

    /** Verifies nuclear warhead airframe compatibility and nuclear EMP warhead detonation hook. */
    public void nuclearWarheadsMountAndTriggerEmp(GameTestHelper helper) {
        if (!WarheadKind.NUCLEAR.fits(WarheadKind.AirframeKind.BALLISTIC)
                || !WarheadKind.NUCLEAR.fits(WarheadKind.AirframeKind.CRUISE)
                || !WarheadKind.NUCLEAR_EMP.fits(WarheadKind.AirframeKind.BALLISTIC)
                || WarheadKind.NUCLEAR_EMP.fits(WarheadKind.AirframeKind.CRUISE)
                || WarheadKind.NUCLEAR.fits(WarheadKind.AirframeKind.OWA)) {
            throw assertFail("Nuclear warheads must fit Ballistic/Cruise (EMP Ballistic-only) and NOT OWA drones");
        }
        if (WarheadKind.NUCLEAR_AIRBURST.createWarhead(WarheadKind.AirframeKind.CRUISE).fuzeHeight() >= 25.0
                || WarheadKind.NUCLEAR_AIRBURST.createWarhead(WarheadKind.AirframeKind.BALLISTIC).fuzeHeight() < 40.0) {
            throw assertFail("Nuclear Airburst must scale fuze height down for low-flying Cruise vs high-arc Ballistic");
        }
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(4, 2, 4);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);

        Vec3 burst = Vec3.atCenterOf(helper.absolutePos(radarRel)).add(0, 140, 0);
        ImpactReport report = NuclearWarhead.emp().detonate(new ImpactContext(
                new com.conasg.modernwarfare.core.math.Vec3(burst.x, burst.y, burst.z),
                com.conasg.modernwarfare.core.math.Vec3.ZERO, true, null));
        ImpactEffects.apply(level, report);

        helper.runAfterDelay(2, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar) || !radar.isEmpDisabled()) {
                throw assertFail("Nuclear EMP warhead impact must disable nearby radar via Overpressure EMP");
            }
            helper.succeed();
        });
    }

    /** Unarmed/dummy drone and Storm Shadow airframes still detonate with fuel-crash blast & fire. */
    public void unarmedAirframesDetonateWithFuelFire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // Lay down a solid stone pad for both crash zones so fire has a clean surface to burn on.
        for (int dx = 1; dx <= 15; dx++) {
            for (int dz = 1; dz <= 15; dz++) {
                helper.setBlock(new BlockPos(dx, 1, dz), Blocks.STONE);
                helper.setBlock(new BlockPos(dx, 2, dz), Blocks.AIR);
            }
        }
        BlockPos droneCenter = new BlockPos(4, 2, 4);
        BlockPos droneGlass = new BlockPos(4, 2, 6); // 2 blocks away: within bomblet window radius (4)
        helper.setBlock(droneGlass, Blocks.GLASS);

        BlockPos cruiseCenter = new BlockPos(11, 2, 11);
        BlockPos cruiseGlass = new BlockPos(11, 2, 5); // 6 blocks away: inside Storm Shadow fuel blast (9), outside bomblet (4)
        helper.setBlock(cruiseGlass, Blocks.GLASS);

        var drone = new com.conasg.modernwarfare.mc.OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level);
        Vec3 sPos = Vec3.atCenterOf(helper.absolutePos(droneCenter));
        drone.setPos(sPos.x, sPos.y, sPos.z);
        ImpactEffects.apply(level,
                new com.conasg.modernwarfare.core.warhead.InertWarhead().detonate(new ImpactContext(
                        new com.conasg.modernwarfare.core.math.Vec3(sPos.x, sPos.y, sPos.z),
                        com.conasg.modernwarfare.core.math.Vec3.ZERO, true, null)),
                drone);

        var cruise = new com.conasg.modernwarfare.mc.CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        Vec3 cPos = Vec3.atCenterOf(helper.absolutePos(cruiseCenter));
        cruise.setPos(cPos.x, cPos.y, cPos.z);
        ImpactEffects.apply(level,
                new com.conasg.modernwarfare.core.warhead.InertWarhead().detonate(new ImpactContext(
                        new com.conasg.modernwarfare.core.math.Vec3(cPos.x, cPos.y, cPos.z),
                        com.conasg.modernwarfare.core.math.Vec3.ZERO, true, null)),
                cruise);

        helper.runAfterDelay(10, () -> {
            helper.assertBlockNotPresent(Blocks.GLASS, droneGlass);
            helper.assertBlockNotPresent(Blocks.GLASS, cruiseGlass);

            int droneFires = countFireAround(level, helper.absolutePos(droneCenter), 3);
            int cruiseFires = countFireAround(level, helper.absolutePos(cruiseCenter), 5);
            if (droneFires < 1) {
                throw assertFail("unarmed drone fuel crash should leave at least 1 fire block, got " + droneFires);
            }
            if (cruiseFires < 2) {
                throw assertFail("unarmed Storm Shadow fuel crash should leave multiple fire blocks, got " + cruiseFires);
            }
            helper.succeed();
        });
    }

    private static int countFireAround(ServerLevel level, BlockPos center, int radius) {
        int count = 0;
        for (BlockPos p : BlockPos.betweenClosed(
                center.offset(-radius, -3, -radius),
                center.offset(radius, 3, radius))) {
            if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock) {
                count++;
            }
        }
        return count;
    }
}
