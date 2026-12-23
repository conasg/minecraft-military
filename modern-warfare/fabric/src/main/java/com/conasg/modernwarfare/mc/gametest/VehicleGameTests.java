package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** In-engine tests for vehicles. How they drive is tested in {@code VehicleBodyTest}. */
public class VehicleGameTests {

    private static final BlockPos START = new BlockPos(6, 1, 6);

    private static VehicleEntity truck(GameTestHelper helper, float yaw) {
        VehicleEntity truck = new VehicleEntity(
                ModernWarfareRegistries.UTILITY_TRUCK, helper.getLevel(), Vehicles.UTILITY_TRUCK);
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), yaw);
        helper.getLevel().addFreshEntity(truck);
        return truck;
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 1; x <= 40; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw assertFail(message);
        }
    }

    private static Player walkUp(GameTestHelper helper, VehicleEntity truck, double left) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(truck.position().add(left, 0, 0));
        player.setYRot(0);
        truck.interact(player, InteractionHand.MAIN_HAND, truck.position());
        return player;
    }

    public void vehicleSeatsTwoAndLetsThemSwap(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        helper.runAfterDelay(5, () -> {
            Player passenger = walkUp(helper, truck, -2);
            check(truck.seatOf(passenger) == 1 && truck.driverSeat() == null, "the right-hand door leads to the right-hand seat");
            Player other = walkUp(helper, truck, -2);
            check(truck.seatOf(other) == 0 && truck.driverSeat() == other, "the only free seat should be taken");
            Player third = walkUp(helper, truck, 2);
            check(!third.isPassenger(), "there is no third seat");

            truck.nextSeat(passenger);
            check(truck.seatOf(passenger) == 1, "a taken seat stays taken");
            other.stopRiding();
            check(truck.driverSeat() == null && truck.seatOf(other) < 0, "the seat should be free again");
            check(!truck.getBoundingBox().intersects(other.getBoundingBox())
                    && helper.getLevel().noCollision(other), "they should be standing clear, at " + other.position());
            truck.nextSeat(passenger);
            check(truck.driverSeat() == passenger, "the passenger should have slid across");

            other.setPos(truck.position().add(-2, 0, 0));
            UseEntityCallback.EVENT.invoker().interact(other, helper.getLevel(), InteractionHand.MAIN_HAND, passenger, null);
            check(truck.seatOf(other) == 1, "clicking someone inside should get you into the free seat");
            other.stopRiding();
            passenger.stopRiding();
            truck.discard();
            helper.succeed();
        });
    }

    public void vehicleBreaksAFenceAndHitsAZombie(GameTestHelper helper) {
        floor(helper);
        BlockPos fence = START.offset(5, 0, 0);
        helper.setBlock(fence, Blocks.OAK_FENCE);
        BlockPos trunk = START.offset(9, 0, 3);
        helper.setBlock(trunk, Blocks.OAK_LOG);
        BlockPos leaves = START.offset(6, 1, 0);
        helper.setBlock(leaves, Blocks.OAK_LEAVES);
        VehicleEntity truck = truck(helper, -90.0f);
        var husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, START.offset(8, 0, 0));
        Vec3 stood = husk.position();
        helper.runAfterDelay(25, () -> truck.push(new Vec3(Vehicles.UTILITY_TRUCK.mass() * 17, 0, 0),
                truck.position().add(0, 0.95, 0)));
        helper.runAfterDelay(90, () -> {
            helper.assertBlockPresent(Blocks.AIR, fence);
            helper.assertBlockPresent(Blocks.AIR, leaves);
            helper.assertBlockPresent(Blocks.OAK_LOG, trunk);
            check(truck.getX() - helper.absolutePos(START).getX() > 6, "it should have gone through, not stopped at "
                    + truck.position().subtract(Vec3.atBottomCenterOf(helper.absolutePos(START))));
            check(husk.getHealth() < husk.getMaxHealth(), "the zombie should be hurt");
            check(husk.getX() > stood.x + 0.5, "the zombie should be thrown forwards");
            truck.discard();
            helper.succeed();
        });
    }

    public void vehicleIsTurnedBackOntoItsWheels(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        truck.receive(VehicleState.parked(Conv.core(truck.position().add(0, 2.6, 0)),
                Quat.aroundAxis(new com.conasg.modernwarfare.core.math.Vec3(0, 0, 1), Math.PI)), true);
        helper.runAfterDelay(60, () -> {
            check(truck.state().up().y() < -0.9, "it should be lying on its roof");
            Player player = walkUp(helper, truck, 3);
            check(!player.isPassenger(), "nobody can get in while it is overturned");
        });
        helper.runAfterDelay(200, () -> {
            check(truck.state().up().y() > 0.98, "it should be back on its wheels, not " + truck.state().up());
            truck.discard();
            helper.succeed();
        });
    }
}
