package com.conasg.overpressure.mc.gametest;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.spec.NuclearVariant;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.OverpressureConfig;
import com.conasg.overpressure.mc.api.EmpPulse;
import com.conasg.overpressure.mc.api.OverpressureEvents;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.burn.AshLayerBlock;
import com.conasg.overpressure.mc.engine.BlastChunkTickets;
import com.conasg.overpressure.mc.engine.BlastHandle;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Headless in-engine Fabric GameTests for {@code :overpressure:fabric}.
 */
public final class OverpressureGameTests {

    private static final List<EmpPulse> RECORDED_EMPS = new CopyOnWriteArrayList<>();
    private static volatile BlockPos protectedAnchor = null;
    private static boolean empHookRegistered = false;

    private OverpressureGameTests() {}

    public static void register() {
        if (!empHookRegistered) {
            empHookRegistered = true;
            OverpressureEvents.EMP_PULSE.register(RECORDED_EMPS::add);
            OverpressureEvents.BLOCK_MODIFICATION.register((level, pos, spec, kind) -> {
                BlockPos anchor = protectedAnchor;
                if (anchor == null || spec == null || spec.seed() != 707L) {
                    return true;
                }
                // Protect the +X half of the test pad (claiming all blocks with x >= anchor.x within 12 blocks)
                return !(pos.getX() >= anchor.getX()
                        && Math.abs(pos.getX() - anchor.getX()) <= 12
                        && Math.abs(pos.getZ() - anchor.getZ()) <= 12);
            });
        }
        reg("he_blast_carves_crater_and_shatters_glass", OverpressureGameTests::heBlastCarvesCraterAndShattersGlass);
        reg("wall_shields_glass_from_wavefront", OverpressureGameTests::wallShieldsGlassFromWavefront);
        reg("napalm_blast_chars_tree_and_deposits_ash", OverpressureGameTests::napalmBlastCharsTreeAndDepositsAsh);
        reg("thermobaric_kills_in_open_dugout", h -> fuelAirAgainstDugout(h, false, true));
        reg("thermobaric_spares_dugout_with_hatch_shut", h -> fuelAirAgainstDugout(h, true, true));
        reg("he_spares_the_same_open_dugout", h -> fuelAirAgainstDugout(h, false, false));
        reg("nuclear_radiation_exposure_and_clear", OverpressureGameTests::nuclearRadiationExposureAndClear);
        reg("emp_pulse_spares_terrain_and_notifies_listeners", OverpressureGameTests::empPulseSparesTerrainAndNotifiesListeners);
        reg("smoke_plume_occludes_los_without_crater", OverpressureGameTests::smokePlumeOccludesLosWithoutCrater);
        reg("protected_region_vetoes_blast_block_changes", OverpressureGameTests::protectedRegionVetoesBlastBlockChanges);
        reg("cruise_missile_levels_a_village_house", OverpressureGameTests::cruiseMissileLevelsAVillageHouse);
        reg("blast_treats_blocks_by_what_they_are", OverpressureGameTests::blastTreatsBlocksByWhatTheyAre);
        reg("tnt_cooks_off", OverpressureGameTests::tntCooksOff);
        reg("ash_drops_as_many_as_its_layers", OverpressureGameTests::ashDropsAsManyAsItsLayers);
        reg("distant_blast_async_loads_chunks_and_completes", OverpressureGameTests::distantBlastAsyncLoadsChunksAndCompletes);
    }

    private static void reg(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Overpressure.id(name), test);
    }

    /**
     * Detonates a 1,700 MJ HE blast on a dirt/stone pad and verifies that both crater blocks at
     * ground zero are carved and nearby glass windows are shattered by the diffracting shockwave.
     */
    private static void heBlastCarvesCraterAndShattersGlass(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));

        // Build a 13x4x13 dirt/stone pad beneath ground zero
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                for (int dy = -3; dy <= 0; dy++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    level.setBlock(p, dy == 0 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
                }
            }
        }
        // Place exposed glass panes 10 blocks away
        BlockPos glassA = origin.offset(10, 1, 0);
        BlockPos glassB = origin.offset(10, 2, 0);
        level.setBlock(glassA, Blocks.GLASS.defaultBlockState(), 3);
        level.setBlock(glassB, Blocks.GLASS.defaultBlockState(), 3);

        BlastSpec spec = BlastSpec.builder(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5)
                .energyMJ(1_700.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(0.6)
                .seed(101L)
                .build();
        OverpressureEngine.detonate(level, spec);
        OverpressureEngine.awaitPendingSolvers(5_000L);

        helper.succeedWhen(() -> {
            int carved = 0;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (level.getBlockState(origin.offset(dx, 0, dz)).isAir()) {
                        carved++;
                    }
                }
            }
            if (carved < 5) {
                throw fail("Expected HE crater to carve >=5 blocks, got " + carved);
            }
            if (!level.getBlockState(glassA).isAir() && !level.getBlockState(glassB).isAir()) {
                throw fail("Expected nearby glass windows to shatter from overpressure wavefront");
            }
        });
    }

    /** A 420 kg warhead on the roof of a house made of the blocks villagers use. */
    private static void cruiseMissileLevelsAVillageHouse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos corner = helper.absolutePos(new BlockPos(2, 4, 2));
        List<BlockPos> house = new ArrayList<>();
        for (int x = -2; x < 11; x++) {
            for (int z = -2; z < 11; z++) {
                level.setBlock(corner.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                level.setBlock(corner.offset(x, -2, z), Blocks.DIRT.defaultBlockState(), 3);
                for (int y = 0; y < 6; y++) {
                    boolean edgeX = x == 0 || x == 8;
                    boolean edgeZ = z == 0 || z == 8;
                    if (x < 0 || z < 0 || x > 8 || z > 8 || !(edgeX || edgeZ || y == 5)) {
                        continue;
                    }
                    Block block = y == 5 ? Blocks.OAK_PLANKS : edgeX && edgeZ ? Blocks.OAK_LOG
                            : y == 2 && (x == 4 || z == 4) ? Blocks.GLASS : y < 2 ? Blocks.COBBLESTONE : Blocks.STONE_BRICKS;
                    level.setBlock(corner.offset(x, y, z), block.defaultBlockState(), 3);
                    house.add(corner.offset(x, y, z));
                }
            }
        }
        OverpressureEngine.detonate(level, BlastSpec.builder(corner.getX() + 4.5, corner.getY() + 6.1, corner.getZ() + 4.5)
                .tntEquivalentKg(420).profile(BlastProfile.HIGH_EXPLOSIVE).seed(5L).build());
        OverpressureEngine.awaitPendingSolvers(5_000L);
        helper.succeedWhen(() -> {
            long left = house.stream().filter(p -> !level.getBlockState(p).isAir()).count();
            if (left > house.size() / 5) {
                throw fail(left + " of " + house.size() + " blocks still stand");
            }
        });
    }

    /** 8 kg on the ground: small things and open doors go, while earth and a hinged iron door stay. */
    private static void blastTreatsBlocksByWhatTheyAre(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<BlockState> go = List.of(Blocks.LADDER.defaultBlockState(), Blocks.RAIL.defaultBlockState(), Blocks.SKELETON_SKULL.defaultBlockState(),
                Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true), Blocks.JUKEBOX.defaultBlockState(),
                Blocks.COBWEB.defaultBlockState());
        List<BlockState> stay = List.of(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.PODZOL.defaultBlockState(),
                Blocks.DIRT_PATH.defaultBlockState(), Blocks.IRON_TRAPDOOR.defaultBlockState(), Blocks.STONE.defaultBlockState());
        BlockPos middle = blastFloor(helper);
        List<BlockPos> gone = ring(level, middle, go, 3.0);
        List<BlockPos> kept = ring(level, middle, stay, 4.6);
        blast(level, middle);
        helper.runAfterDelay(40, () -> {
            for (int i = 0; i < go.size(); i++) {
                if (level.getBlockState(gone.get(i)).is(go.get(i).getBlock())) {
                    throw fail(go.get(i) + " should be gone");
                }
            }
            for (int i = 0; i < stay.size(); i++) {
                if (!level.getBlockState(kept.get(i)).is(stay.get(i).getBlock())) {
                    throw fail(stay.get(i) + " should still be there");
                }
            }
            helper.succeed();
        });
    }

    /** The first block is set off by the blast, and the second, out of its reach, by the first. */
    private static void tntCooksOff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos middle = blastFloor(helper);
        BlockPos near = middle.offset(3, 0, 0);
        BlockPos next = middle.offset(6, 0, 0);
        level.setBlock(near, Blocks.TNT.defaultBlockState(), 3);
        level.setBlock(next, Blocks.TNT.defaultBlockState(), 3);
        blast(level, middle);
        boolean[] lit = new boolean[1];
        helper.onEachTick(() -> {
            if (!lit[0] && !level.getEntitiesOfClass(PrimedTnt.class, new AABB(middle).inflate(12)).isEmpty()) {
                lit[0] = true;
                if (level.getBlockState(next).isAir()) {
                    throw fail("the second one is out of reach of the first blast");
                }
            }
        });
        helper.runAfterDelay(60, () -> {
            if (!lit[0] || !level.getBlockState(near).isAir() || !level.getBlockState(next).isAir()) {
                throw fail("both should have gone off");
            }
            helper.succeed();
        });
    }

    /** @return the block above the middle of a stone floor */
    private static BlockPos blastFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos middle = helper.absolutePos(new BlockPos(7, 2, 7));
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-8, -2, -8), middle.offset(8, 4, 8))) {
            level.setBlock(pos, (pos.getY() < middle.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
        }
        return middle;
    }

    private static List<BlockPos> ring(ServerLevel level, BlockPos middle, List<BlockState> blocks, double radius) {
        List<BlockPos> places = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            double angle = Math.TAU * i / blocks.size() + radius;
            BlockPos at = BlockPos.containing(middle.getX() + 0.5 + Math.cos(angle) * radius, middle.getY() + 0.5, middle.getZ() + 0.5 + Math.sin(angle) * radius);
            // Without telling its neighbours, or a ladder would fall off for lack of a wall
            level.setBlock(at, blocks.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            places.add(at);
        }
        return places;
    }

    private static void blast(ServerLevel level, BlockPos middle) {
        OverpressureEngine.detonate(level, BlastSpec.builder(middle.getX() + 0.5, middle.getY() + 0.1, middle.getZ() + 0.5)
                .tntEquivalentKg(8).profile(BlastProfile.BARE_CHARGE).worldScale(BlastSpec.DEFAULT_WORLD_SCALE).seed(9L).build());
        OverpressureEngine.awaitPendingSolvers(5_000L);
    }

    /**
     * Places an exposed glass pane and a sealed obsidian-bunker glass pane at equal distance from a
     * moderate blast; verifies the exposed window shatters while the sealed bunker window survives.
     */
    private static void wallShieldsGlassFromWavefront(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));

        // Flat ground pad
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlock(origin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }

        // Exposed glass at +8 X
        BlockPos exposedGlass = origin.offset(8, 2, 0);
        level.setBlock(exposedGlass, Blocks.GLASS.defaultBlockState(), 3);

        // Sealed 3x3x3 obsidian bunker around -8 X enclosing a glass pane inside
        BlockPos bunkerCenter = origin.offset(-8, 2, 0);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = bunkerCenter.offset(dx, dy, dz);
                    boolean shell = Math.abs(dx) == 1 || Math.abs(dy) == 1 || Math.abs(dz) == 1;
                    level.setBlock(p, shell ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.GLASS.defaultBlockState(), 3);
                }
            }
        }

        BlastSpec spec = BlastSpec.builder(origin.getX() + 0.5, origin.getY() + 1.5, origin.getZ() + 0.5)
                .energyMJ(300.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(0.5)
                .seed(202L)
                .build();
        OverpressureEngine.detonate(level, spec);
        OverpressureEngine.awaitPendingSolvers(5_000L);

        helper.succeedWhen(() -> {
            if (!level.getBlockState(exposedGlass).isAir()) {
                throw fail("Expected exposed glass at +8m to shatter");
            }
            if (!level.getBlockState(bunkerCenter).is(Blocks.GLASS)) {
                throw fail("Expected glass inside sealed obsidian bunker at -8m to survive wavefront");
            }
        });
    }

    /** Burst beside a one-block shaft that drops into a short tunnel with a cow at the far end. */
    private static void fuelAirAgainstDugout(GameTestHelper helper, boolean hatchShut, boolean thermobaric) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-6, 0, -3), base.offset(6, 5, 3))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
        }
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-3, 1, 0), base.offset(1, 2, 0))) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        for (int y = 3; y <= 5; y++) {
            level.setBlock(base.offset(1, y, 0), Blocks.AIR.defaultBlockState(), 3);
        }
        if (hatchShut) {
            level.setBlock(base.offset(1, 5, 0), Blocks.IRON_TRAPDOOR.defaultBlockState(), 3);
        }
        var cow = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (cow == null) {
            throw fail("could not create the test cow");
        }
        cow.setNoAi(true);
        cow.setPos(base.getX() - 1.5, base.getY() + 1.0, base.getZ() + 0.5);
        level.addFreshEntity(cow);

        BlastSpec spec = BlastSpec.builder(base.getX() + 4.5, base.getY() + 6.1, base.getZ() + 0.5)
                .tntEquivalentKg(60.0)
                .profile(thermobaric ? BlastProfile.THERMOBARIC : BlastProfile.HIGH_EXPLOSIVE)
                .destroysTerrain(false)
                .maxEffectRadiusBlocks(14.0)
                .seed(77L)
                .build();
        if (thermobaric) {
            OverpressureEngine.detonateFuelAir(level, spec);
        } else {
            OverpressureEngine.detonate(level, spec);
        }
        boolean shouldDie = thermobaric && !hatchShut;
        helper.runAfterDelay(8, () -> {
            if (thermobaric && cow.getHealth() < cow.getMaxHealth()) {
                throw fail("the mist alone must not hurt before it ignites");
            }
        });
        helper.runAfterDelay(50, () -> {
            if (shouldDie && cow.isAlive()) {
                throw fail("expected the cow in the open dugout to die, health " + cow.getHealth());
            }
            if (!shouldDie && cow.getHealth() < cow.getMaxHealth()) {
                throw fail("expected the cow to be unharmed, health " + cow.getHealth());
            }
            cow.discard();
            helper.succeed();
        });
    }

    /**
     * Detonates a Napalm charge beside an oak tree and verifies the tree sustains defoliation /
     * charring / fire or ash deposition without crashing.
     */
    private static void napalmBlastCharsTreeAndDepositsAsh(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));

        // Ground pad
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                level.setBlock(origin.offset(dx, 0, dz), Blocks.DIRT.defaultBlockState(), 3);
            }
        }
        // Build a small oak tree 4 blocks from ground zero
        BlockPos trunkBase = origin.offset(4, 1, 0);
        for (int y = 0; y < 5; y++) {
            level.setBlock(trunkBase.above(y), Blocks.OAK_LOG.defaultBlockState(), 3);
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 3; dy <= 5; dy++) {
                    if (dx == 0 && dz == 0 && dy < 5) continue;
                    level.setBlock(trunkBase.offset(dx, dy, dz), Blocks.OAK_LEAVES.defaultBlockState(), 3);
                }
            }
        }

        BlastSpec spec = BlastSpec.builder(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5)
                .energyMJ(250.0)
                .profile(BlastProfile.NAPALM)
                .worldScale(0.6)
                .seed(303L)
                .build();
        OverpressureEngine.detonate(level, spec);
        OverpressureEngine.awaitPendingSolvers(5_000L);

        helper.succeedWhen(() -> {
            int thermalMarks = 0;
            for (int dx = -6; dx <= 8; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    for (int dy = 1; dy <= 6; dy++) {
                        BlockState s = level.getBlockState(origin.offset(dx, dy, dz));
                        if (s.is(Blocks.FIRE) || s.is(OverpressureItems.CHARRED_LOG) || s.is(OverpressureItems.ASH)) {
                            thermalMarks++;
                        }
                    }
                }
            }
            if (thermalMarks < 3) {
                throw fail("Expected Napalm blast to ignite/char/ash tree area (>=3 marks), got " + thermalMarks);
            }
        });
    }

    /**
     * Verifies dynamic radiation zone irradiation, inherent radioactive items/blocks
     * ({@code contaminated_rubble}, {@code fallout_ash}), and {@link OverpressureRadiation#clearAll}.
     */
    private static void nuclearRadiationExposureAndClear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));

        // Build a small stone pad
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlock(origin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }

        // 1. Dynamic surface irradiation
        int irradiated = OverpressureRadiation.irradiateSurfaceZone(
                level, new Vec3(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5),
                4.0, 5_000.0f, 300.0f);
        if (irradiated <= 0) {
            throw fail("Expected irradiateSurfaceZone to irradiate >0 blocks");
        }
        float centerRate = OverpressureRadiation.getBlockEmissionUSvH(level, origin);
        if (centerRate < OverpressureRadiation.DAMAGE_THRESHOLD_USV_H) {
            throw fail("Expected irradiated center block emission >= "
                    + OverpressureRadiation.DAMAGE_THRESHOLD_USV_H + ", got " + centerRate);
        }

        // 2. Inherent fallout_ash & contaminated_rubble emission
        BlockPos rubblePos = origin.offset(6, 1, 0);
        level.setBlock(rubblePos, OverpressureItems.CONTAMINATED_RUBBLE.defaultBlockState(), 3);
        float rubbleRate = OverpressureRadiation.getBlockEmissionUSvH(level, rubblePos);
        if (rubbleRate < 1_000.0f) {
            throw fail("Expected contaminated_rubble inherent emission >=1000 uSv/h, got " + rubbleRate);
        }
        float ashItemRate = OverpressureRadiation.getSingleItemEmissionUSvH(
                OverpressureItems.FALLOUT_ASH_ITEM.getDefaultInstance());
        if (ashItemRate <= 0.0f) {
            throw fail("Expected fallout_ash item to have positive inherent radiation emission");
        }

        // 3. Clearing dynamic radiation removes dynamic blocks cleanly
        int cleared = OverpressureRadiation.clearAll(level);
        if (cleared < irradiated) {
            throw fail("Expected clearAll to clear >= " + irradiated + " blocks, got " + cleared);
        }
        float afterClear = OverpressureRadiation.getBlockEmissionUSvH(level, origin);
        if (afterClear > 1.0f) {
            throw fail("Expected center stone block emission to drop to 0 after clearAll, got " + afterClear);
        }

        // 4. Salted nuclear blast deploys smoothly without crashing
        BlastSpec nuke = BlastSpec.builder(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5)
                .tntEquivalentKg(500_000.0)
                .profile(BlastProfile.TACTICAL_NUCLEAR)
                .nuclearVariant(NuclearVariant.SALTED)
                .worldScale(0.15)
                .maxEffectRadiusBlocks(24.0)
                .seed(404L)
                .build();
        OverpressureEngine.detonate(level, nuke);
        OverpressureEngine.awaitPendingSolvers(5_000L);

        helper.succeedWhen(() -> {
            if (OverpressureEngine.activeBlastCount() < 0) {
                throw fail("Unexpected negative active blast count");
            }
            // Wait until the nuke has carved at least 1 block or irradiated ground zero
            if (!level.getBlockState(origin).isAir() && OverpressureRadiation.getBlockEmissionUSvH(level, origin) <= 0.0f) {
                throw fail("Waiting for nuclear detonation prompt crater/fallout");
            }
        });
    }

    /**
     * Detonates a high-altitude nuclear EMP burst ({@code destroysTerrain(false)}) and verifies that
     * {@link OverpressureEvents#EMP_PULSE} fires with positive intensity while sparing ground blocks.
     */
    private static void empPulseSparesTerrainAndNotifiesListeners(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos ground = helper.absolutePos(new BlockPos(2, 4, 2));
        level.setBlock(ground, Blocks.GLASS.defaultBlockState(), 3);
        RECORDED_EMPS.removeIf(p -> p.sourceSpec().seed() == 505L);

        BlastSpec emp = BlastSpec.builder(ground.getX() + 0.5, ground.getY() + 140.0, ground.getZ() + 0.5)
                .tntEquivalentKg(500_000.0)
                .burstGeometry(BurstGeometry.airburst(140.0))
                .profile(BlastProfile.TACTICAL_NUCLEAR)
                .destroysTerrain(false)
                .worldScale(0.35)
                .maxEffectRadiusBlocks(180.0)
                .seed(505L)
                .build();
        OverpressureEngine.detonate(level, emp);

        helper.runAfterDelay(5, () -> {
            EmpPulse pulse = RECORDED_EMPS.stream()
                    .filter(p -> p.sourceSpec().seed() == 505L)
                    .findFirst()
                    .orElse(null);
            if (pulse == null) {
                throw fail("Expected OverpressureEvents.EMP_PULSE to fire for high-altitude nuclear EMP");
            }
            if (pulse.radiusBlocks() <= 50.0) {
                throw fail("Expected large EMP radius (>50m), got " + pulse.radiusBlocks());
            }
            if (pulse.intensityAt(ground.getX() + 0.5, ground.getY() + 0.5, ground.getZ() + 0.5) <= 0.0) {
                throw fail("Expected positive EMP intensity at ground directly under airburst");
            }
            if (!level.getBlockState(ground).is(Blocks.GLASS)) {
                throw fail("High-altitude EMP must not destroy ground-level glass/terrain");
            }
            helper.succeed();
        });
    }

    /**
     * Releases a non-explosive tactical smoke plume and verifies line-of-sight optical occlusion
     * returns {@code true} across the plume while leaving nearby fragile blocks intact.
     */
    private static void smokePlumeOccludesLosWithoutCrater(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(2, 4, 2));
        level.setBlock(center.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(center.offset(2, 0, 0), Blocks.GLASS.defaultBlockState(), 3);

        PlumeSpec plume = PlumeSpec.builder(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, PlumeSpec.Kind.SMOKE)
                .radiusBlocks(10)
                .durationTicks(120)
                .emitterTicks(40)
                .seed(606L)
                .build();
        OverpressureEngine.releasePlume(level, plume);

        Vec3 from = new Vec3(center.getX() - 4.0, center.getY() + 1.0, center.getZ() + 0.5);
        Vec3 to = new Vec3(center.getX() + 5.0, center.getY() + 1.0, center.getZ() + 0.5);

        helper.succeedWhen(() -> {
            if (!OverpressureEngine.isSmokeOccluded(level, from, to)) {
                throw fail("Expected smoke plume to occlude optical LOS across center");
            }
            if (!level.getBlockState(center.offset(2, 0, 0)).is(Blocks.GLASS)) {
                throw fail("Non-explosive smoke plume must not break glass");
            }
        });
    }

    /**
     * Verifies that {@link OverpressureEvents#BLOCK_MODIFICATION} cleanly vetoes crater excavation
     * and fragile shattering inside a claimed/protected region while allowing unprotected terrain
     * on the opposite side of the blast to be carved and shattered normally.
     */
    private static void protectedRegionVetoesBlastBlockChanges(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 6, 2));
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                for (int dy = -2; dy <= 0; dy++) {
                    level.setBlock(origin.offset(dx, dy, dz),
                            dy == 0 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
                }
            }
        }
        BlockPos protectedSoil = origin.offset(1, 0, 0);
        BlockPos unprotectedSoil = origin.offset(-1, 0, 0);
        BlockPos protectedGlass = origin.offset(3, 1, 0);
        BlockPos unprotectedGlass = origin.offset(-3, 1, 0);
        level.setBlock(protectedGlass, Blocks.GLASS.defaultBlockState(), 3);
        level.setBlock(unprotectedGlass, Blocks.GLASS.defaultBlockState(), 3);

        protectedAnchor = origin.offset(1, 0, 0);
        BlastSpec spec = BlastSpec.builder(origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5)
                .energyMJ(1_700.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(0.6)
                .seed(707L)
                .build();
        OverpressureEngine.detonate(level, spec);
        OverpressureEngine.awaitPendingSolvers(5_000L);

        helper.succeedWhen(() -> {
            if (!level.getBlockState(protectedSoil).is(Blocks.DIRT)) {
                throw fail("Protected soil at " + protectedSoil + " was modified despite BLOCK_MODIFICATION veto");
            }
            if (!level.getBlockState(protectedGlass).is(Blocks.GLASS)) {
                throw fail("Protected glass at " + protectedGlass + " was shattered despite BLOCK_MODIFICATION veto");
            }
            if (!level.getBlockState(unprotectedSoil).isAir()) {
                throw fail("Expected unprotected soil at " + unprotectedSoil + " to be excavated");
            }
            if (level.getBlockState(unprotectedGlass).is(Blocks.GLASS)) {
                throw fail("Expected unprotected glass at " + unprotectedGlass + " to shatter");
            }
            protectedAnchor = null;
        });
    }

    /**
     * Verifies that detonating far outside loaded chunks asynchronously loads the bounded blast
     * footprint via {@link BlastChunkTickets#BLAST}, respects the server config cap, and completes
     * the blast job cleanly without main-thread stalling.
     */
    private static void distantBlastAsyncLoadsChunksAndCompletes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int farX = 4096;
        int farZ = 4096;
        int farCX = farX >> 4;
        int farCZ = farZ >> 4;

        // Verify config cap behavior directly
        Integer prevCap = OverpressureConfig.maxBlastChunkLoadRadiusOverride;
        try {
            OverpressureConfig.maxBlastChunkLoadRadiusOverride = 0;
            if (BlastChunkTickets.chunkRadiusForBlocks(180.0) != 0) {
                throw fail("Expected chunkRadiusForBlocks=0 when maxBlastChunkLoadRadius=0");
            }
            OverpressureConfig.maxBlastChunkLoadRadiusOverride = 6;
            if (BlastChunkTickets.chunkRadiusForBlocks(180.0) != 6) {
                throw fail("Expected chunkRadiusForBlocks to clamp to config cap 6");
            }
        } finally {
            OverpressureConfig.maxBlastChunkLoadRadiusOverride = prevCap;
        }

        if (level.getChunkSource().getChunkNow(farCX, farCZ) != null) {
            throw fail("Expected distant test chunk (" + farCX + "," + farCZ + ") to start unloaded");
        }

        BlastSpec spec = BlastSpec.builder(farX + 0.5, 64.0, farZ + 0.5)
                .energyMJ(150.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(0.6)
                .seed(808L)
                .build();
        BlastHandle handle = OverpressureEngine.detonate(level, spec);

        helper.succeedWhen(() -> {
            if (level.getChunkSource().getChunkNow(farCX, farCZ) == null) {
                throw fail("Expected BLAST ticket to asynchronously load distant origin chunk");
            }
            if (!BlastChunkTickets.areBlastChunksLoaded(level, farX, farZ, 24)) {
                throw fail("Expected BLAST ticket to load chunks across the distant blast radius");
            }
            OverpressureEngine.awaitPendingSolvers(5_000L);
            if (!handle.isComplete()) {
                throw fail("Waiting for distant blast job to finish after async chunk load");
            }
        });
    }

    private static void ashDropsAsManyAsItsLayers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        for (Block ash : List.of(OverpressureItems.ASH, OverpressureItems.FALLOUT_ASH)) {
            for (int layers = 1; layers <= 8; layers++) {
                int dropped = 0;
                for (ItemStack stack : Block.getDrops(
                        ash.defaultBlockState().setValue(AshLayerBlock.LAYERS, layers), level, pos, null)) {
                    if (!stack.is(ash.asItem())) {
                        throw fail(ash + " dropped " + stack);
                    }
                    dropped += stack.getCount();
                }
                if (dropped != layers) {
                    throw fail(layers + " layers of " + ash + " dropped " + dropped);
                }
            }
        }
        helper.succeed();
    }

    private static GameTestAssertException fail(String msg) {
        return new GameTestAssertException(Component.literal(msg), 0);
    }
}
