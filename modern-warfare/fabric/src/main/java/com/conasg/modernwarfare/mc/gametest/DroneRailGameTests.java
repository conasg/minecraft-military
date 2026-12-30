package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.blockEntity;

import com.conasg.modernwarfare.mc.DroneRailBlock;
import com.conasg.modernwarfare.mc.DroneRailBlockEntity;
import com.conasg.modernwarfare.mc.LauncherBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** In-engine tests for the attack drone's launch rail. */
public class DroneRailGameTests {

    private static final BlockPos RAIL = new BlockPos(4, 1, 6);

    private static DroneRailBlockEntity loadedRail(GameTestHelper helper) {
        helper.setBlock(RAIL, ModernWarfareRegistries.DRONE_RAIL.defaultBlockState()
                .setValue(DroneRailBlock.FACING, Direction.EAST));
        if (!(blockEntity(helper, RAIL) instanceof DroneRailBlockEntity rail)) {
            throw assertFail("rail block entity missing");
        }
        rail.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.OWA_DRONE_ITEM));
        return rail;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw assertFail(message);
        }
    }

    /** The real drone takes over from the mounted one on the spot, runs up its engine, and climbs off at 45 degrees. */
    public void droneLaunchesFromWhereItSits(GameTestHelper helper) {
        DroneRailBlockEntity rail = loadedRail(helper);
        helper.setBlock(RAIL.offset(0, 0, 4), ModernWarfareRegistries.LAUNCHER);
        if (!(blockEntity(helper, RAIL.offset(0, 0, 4)) instanceof LauncherBlockEntity tube)) {
            throw assertFail("launcher block entity missing");
        }
        check(!tube.acceptsRound(new ItemStack(ModernWarfareRegistries.OWA_DRONE_ITEM)), "tubes no longer take drones");
        check(!rail.acceptsRound(new ItemStack(ModernWarfareRegistries.MISSILE_ITEM)), "a rail takes only drones");

        if (!(rail.fireAt(helper.absolutePos(RAIL.offset(400, 0, 0))) instanceof OwaDroneEntity drone)) {
            throw assertFail("the drone should be off");
        }
        Vec3 mount = rail.mount();
        check(drone.position().equals(mount) && Math.abs(drone.getXRot() - 45.0f) < 0.1f
                && Math.abs(drone.getYRot() - 90.0f) < 0.1f, "it should start exactly as it sat");
        helper.runAfterDelay(10, () -> {
            check(drone.position().equals(mount) && !drone.isMotorBurning(), "it should wait for its engine");
            check(!helper.getBlockState(RAIL).getValue(DroneRailBlock.LOADED), "the mounted drone should be gone");
        });
        helper.runAfterDelay(32, () -> {
            Vec3 moved = drone.position().subtract(mount);
            check(drone.isAlive() && moved.y > 1.0 && Math.abs(moved.y - moved.x) < 0.01 && Math.abs(moved.z) < 0.01,
                    "it should go up at 45 degrees, but moved " + moved);
            drone.discard();
            helper.succeed();
        });
    }

    /** Nothing leaves while there is a wall in the way. */
    public void blockedRailHoldsFire(GameTestHelper helper) {
        DroneRailBlockEntity rail = loadedRail(helper);
        BlockPos wall = RAIL.offset(4, 4, 0);
        BlockPos target = helper.absolutePos(RAIL.offset(400, 0, 0));
        helper.setBlock(wall, Blocks.STONE);
        check(rail.fireAt(target) == null && rail.isLoaded(), "it must not fly into the wall");
        helper.setBlock(wall, Blocks.AIR);
        BlockPos besideWing = RAIL.offset(0, 1, 2);
        helper.setBlock(besideWing, Blocks.STONE);
        check(rail.fireAt(target) == null && rail.isLoaded(), "nor strike anything with a wing");
        helper.setBlock(besideWing, Blocks.AIR);
        if (!(rail.fireAt(target) instanceof OwaDroneEntity drone)) {
            throw assertFail("it should launch once the way is clear");
        }
        drone.discard();
        helper.succeed();
    }
}
