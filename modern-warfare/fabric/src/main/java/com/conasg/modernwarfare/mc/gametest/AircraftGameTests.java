package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/**
 * In-engine tests for aircraft. How they fly is tested in {@code RotorTest}. They stay above the arena, whose walls are
 * closer together than the blades are long.
 */
public class AircraftGameTests {

    private static final int HIGH = 32;

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw assertFail(message);
        }
    }

    /** In the air with its blades at full speed, and somebody aboard who touches nothing. */
    private static VehicleEntity hovering(GameTestHelper helper, int x) {
        VehicleEntity apache = VehicleEntity.create(helper.getLevel(), Vehicles.APACHE);
        if (apache == null) {
            throw assertFail("there should be such a vehicle");
        }
        apache.fillUp();
        CompoundTag saved = saveEntity(apache);
        saved.putDouble("Rotor", 1);
        loadEntity(apache, saved);
        apache.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, HIGH, 6))), -90);
        helper.getLevel().addFreshEntity(apache);
        Player pilot = helper.makeMockPlayer(GameType.SURVIVAL);
        pilot.setPos(apache.position());
        check(pilot.startRiding(apache, true, true), "there is room");
        return apache;
    }

    public void aircraftHoversWithHandsOff(GameTestHelper helper) {
        VehicleEntity apache = hovering(helper, 24);
        Vec3 from = apache.position();
        helper.runAfterDelay(160, () -> {
            check(apache.isFlying() && apache.isWorthShootingDown(), "it should still fly");
            check(apache.position().distanceTo(from) < 3, "moved " + apache.position().subtract(from));
            check(apache.damage().isUnhurt(), "nothing should have hurt it");
            helper.succeed();
        });
    }

    public void aircraftBladesCutLeavesAndBreakOnStone(GameTestHelper helper) {
        VehicleEntity apache = hovering(helper, 24);
        BlockPos leaves = new BlockPos(24, HIGH + 3, 1);
        helper.setBlock(leaves, Blocks.OAK_LEAVES);
        helper.runAfterDelay(20, () -> {
            check(helper.getBlockState(leaves).isAir(), "the leaves should be gone");
            check(apache.damage().isUnhurt(), "leaves should not hurt it");
            helper.setBlock(leaves, Blocks.STONE);
        });
        helper.runAfterDelay(60, () -> {
            check(!helper.getBlockState(leaves).isAir(), "stone should stay");
            check(apache.damage().isLost(PartSpec.Kind.ROTOR), "the rotor should have broken");
            helper.setBlock(leaves, Blocks.AIR);
            apache.discard();
            helper.succeed();
        });
    }

    /** Destroyed in the air, it keeps the speed it had, and burns where it lands. */
    public void aircraftWreckFliesOnAndBurns(GameTestHelper helper) {
        for (int x = 1; x <= 46; x++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        VehicleEntity apache = hovering(helper, 6);
        double from = apache.getX();
        apache.push(new Vec3(Vehicles.APACHE.mass() * 14, 0, 0),
                com.conasg.modernwarfare.mc.flight.Conv.mc(apache.state().toWorld(Vehicles.APACHE.balance())));
        boolean[] hit = new boolean[1];
        double[] carried = new double[1];
        helper.runAfterDelay(3, () -> {
            for (int i = 0; i < 40 && !apache.damage().isWreck(); i++) {
                apache.pepper(helper.getLevel(), apache.besideHull(apache.position().add(0, -9, 0)));
            }
            check(apache.damage().isWreck() && apache.isFlying(), "destroyed while flying");
            check(!apache.getPassengers().isEmpty(), "it has not blown up yet");
            hit[0] = true;
        });
        helper.succeedWhen(() -> {
            check(hit[0], "waiting for the hit");
            carried[0] = Math.max(carried[0], apache.getX() - from);
            check(!apache.isFlying() && apache.getPassengers().isEmpty(), "waiting for the ground, whichever way up it lies");
            check(carried[0] > 10, "it should be carried on, not " + carried[0]);
            int fires = 0;
            for (int x = 1; x <= 46; x++) {
                for (int z = 1; z <= 10; z++) {
                    for (int y = 1; y <= 3; y++) {
                        fires += helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.FIRE) ? 1 : 0;
                    }
                }
            }
            check(fires > 5, "fires: " + fires);
        });
    }

    /** The whole chain: radar, launcher, rocket, fuse. What it breaks is luck. */
    public void aircraftIsHitByARealMissile(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radar = new BlockPos(4, 1, 6);
        BlockPos tube = new BlockPos(4, 1, 8);
        helper.setBlock(radar, ModernWarfareRegistries.RADAR);
        helper.setBlock(tube, ModernWarfareRegistries.BATTERY);
        connectData(helper, radar, tube);
        if (!(blockEntity(helper, tube) instanceof BatteryBlockEntity battery)) {
            throw assertFail("battery missing");
        }
        battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
        loadRockets(battery, 1);
        VehicleEntity apache = hovering(helper, 34);
        helper.succeedWhen(() -> {
            check(battery.launchCount() == 1, "waiting for the launch");
            check(!apache.damage().isUnhurt(), "waiting for the hit");
            apache.discard();
        });
    }
}
