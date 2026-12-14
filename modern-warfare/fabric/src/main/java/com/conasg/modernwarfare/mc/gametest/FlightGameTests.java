package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.LauncherBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine integration tests for the flight subsystem. */
public class FlightGameTests {
    public void cruiseMissileStrikesTarget(GameTestHelper helper) {
        silenceForeignRadars(helper);
        ServerLevel level = helper.getLevel();
        // Synthetic flat ground two blocks below the launch point — same relative geometry the
        // :core harness validated (launch 3 above ground, target 41 away on the ground).
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 5, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(44, 2, 6)));

        CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        missile.setPos(spawn.x, spawn.y, spawn.z);
        missile.launch(target, demoConfig(), new MarkerWarhead(), new FlatTerrain(footY));
        level.addFreshEntity(missile);

        helper.succeedWhen(() -> {
            FlightStatus status = missile.flightStatus();
            if (status != FlightStatus.HIT) {
                throw assertFail("missile not on target yet (status=" + status + ")");
            }
        });
    }

    /** A mid-flight cruise missile saved to NBT and reloaded (a server restart / chunk reload)
     *  resumes its flight instead of going inert — the persistence fix. */
    public void cruiseMissileSurvivesSaveAndReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 5, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(44, 2, 6)));

        CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        missile.setPos(spawn.x, spawn.y, spawn.z);
        missile.launch(target, demoConfig(), new MarkerWarhead(), new FlatTerrain(footY));
        missile.setRoundItem(ModernWarfareRegistries.MISSILE_HE);
        missile.setOriginConsole(helper.absolutePos(new BlockPos(2, 2, 2)));
        missile.setIffCode("KESTREL");
        level.addFreshEntity(missile);

        // Fly well into cruise, then snapshot to NBT and read it back into a brand-new entity.
        for (int i = 0; i < 30; i++) {
            missile.tick();
        }
        if (!missile.isLaunched() || missile.flightStatus() != FlightStatus.FLYING) {
            throw assertFail("missile should be airborne before the save (was "
                    + missile.flightStatus() + ")");
        }

        CompoundTag tag = saveEntity(missile);
        CruiseMissileEntity reloaded = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        loadEntity(reloaded, tag);

        if (!reloaded.isLaunched()) {
            throw assertFail("reloaded missile went inert instead of resuming its flight");
        }
        if (reloaded.flightStatus() != FlightStatus.FLYING) {
            throw assertFail("reloaded missile not flying (was " + reloaded.flightStatus() + ")");
        }
        if (!"KESTREL".equals(reloaded.iffCode())) {
            throw assertFail("reloaded missile lost its IFF code");
        }
        CompoundTag reloadedTag = saveEntity(reloaded);
        if (!tag.getCompound("OrdnanceFlight").equals(reloadedTag.getCompound("OrdnanceFlight"))) {
            throw assertFail("reloaded missile did not retain its complete flight snapshot");
        }
        helper.succeed();
    }
    public void terrainSamplerReadsHeightmap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LevelTerrainSampler sampler = new LevelTerrainSampler(level);

        BlockPos col = helper.absolutePos(new BlockPos(4, 0, 4));
        int x = col.getX();
        int z = col.getZ();

        // Baseline surface, then raise it with a block a few above and confirm the sampler follows.
        int baseline = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos placed = new BlockPos(x, baseline + 3, z);
        level.setBlock(placed, Blocks.STONE.defaultBlockState(), 3);

        double measured = sampler.groundHeight(x, z);
        double expected = baseline + 4; // first empty space above the newly-placed top block
        if (Math.abs(measured - expected) > 1.0E-3) {
            throw assertFail("sampler=" + measured + " expected=" + expected
                    + " (baseline=" + baseline + ")");
        }
        helper.succeed();
    }

    /** The OWA round fires from the STANDARD cruise tube and flies its own slow airframe. */
    public void owaRoundFliesFromTheCruiseTube(GameTestHelper helper) {
        BlockPos tubeRel = new BlockPos(4, 1, 6);
        helper.setBlock(tubeRel, ModernWarfareRegistries.LAUNCHER);
        if (!(blockEntity(helper, tubeRel) instanceof LauncherBlockEntity tube)) {
            throw assertFail("launcher block entity missing");
        }
        tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.OWA_DRONE_ITEM));
        CruiseMissileEntity fired = tube.fireAt(helper.absolutePos(tubeRel.offset(200, 0, 0)));
        if (!(fired instanceof com.conasg.modernwarfare.mc.OwaDroneEntity)) {
            throw assertFail("the OWA round should fly the OWA airframe");
        }
        if (tube.isLoaded()) {
            throw assertFail("firing should consume the round");
        }
        fired.discard(); // don't leave a six-minute sortie running behind the suite
        helper.succeed();
    }
}
