package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.mc.registry.IndustrialMaterials;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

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

    public void vehicleSeatsItsCrewAndLetsThemSwap(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        helper.runAfterDelay(5, () -> {
            Player passenger = walkUp(helper, truck, -2);
            check(truck.seatOf(passenger) == 1 && truck.driverSeat() == null, "the right-hand door leads to the right-hand seat");
            Player other = walkUp(helper, truck, 2);
            check(truck.seatOf(other) == 0 && truck.driverSeat() == other, "the left-hand door leads to the wheel");
            Player[] bench = new Player[4];
            for (int i = 0; i < bench.length; i++) {
                bench[i] = walkUp(helper, truck, i % 2 == 0 ? 2 : -2);
                check(truck.seatOf(bench[i]) >= 2, "the rest ride on the benches");
            }
            Player late = walkUp(helper, truck, 2);
            check(!late.isPassenger(), "there is no seventh seat");

            truck.nextSeat(passenger);
            check(truck.seatOf(passenger) == 1, "a taken seat stays taken");
            truck.positionRider(bench[0]);
            check(bench[0].getY() > truck.getY() + 0.9, "the bench is up in the bed");
            for (Player player : bench) {
                player.stopRiding();
                check(helper.getLevel().noCollision(player), "they should be standing clear, at " + player.position());
            }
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

    private static int part(String id) {
        for (int i = 0; i < Vehicles.UTILITY_TRUCK.parts().size(); i++) {
            if (Vehicles.UTILITY_TRUCK.parts().get(i).id().equals(id)) {
                return i;
            }
        }
        throw assertFail("no part " + id);
    }

    public void vehicleIsHurtAndMended(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        helper.runAfterDelay(5, () -> {
            Arrow arrow = helper.spawn(EntityTypes.ARROW, START.offset(5, 1, 0));
            arrow.setPos(truck.position().add(4, 1.85, 0.1));
            arrow.setDeltaMovement(-3, 0, 0);
        });
        helper.runAfterDelay(15, () -> {
            check(truck.damage().isBroken(part("window_left")), "the arrow should have broken the window");
            check(truck.damage().health() >= 1, "and nothing else");
            VehicleEntity copy = copyOf(helper, truck);
            check(copy.damage().packed().equals(truck.damage().packed()), "damage should survive a restart");
            Player mechanic = helper.makeMockPlayer(GameType.SURVIVAL);
            mechanic.setPos(truck.position().add(2.5, 0, 0));
            mechanic.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernEngineeringRegistries.WRENCH));
            int strokes = 0;
            while (!truck.damage().isUnhurt() && strokes++ < 50) {
                truck.interact(mechanic, InteractionHand.MAIN_HAND, truck.position());
            }
            check(strokes > 4 && strokes < 20, "a window should take a little while, not " + strokes);
            check(!mechanic.isPassenger(), "nobody gets in holding a wrench");
            truck.discard();
            helper.succeed();
        });
    }

    public void vehicleFeelsABlast(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        Player driver = walkUp(helper, truck, 2);
        Vec3 parked = truck.position();
        helper.runAfterDelay(30, () -> blast(helper, truck.position().add(4.2, 0.3, 0), 20));
        helper.runAfterDelay(70, () -> {
            check(truck.damage().health() < 0.95 && !truck.damage().isWreck(),
                    "it should be hurt, not " + truck.damage().health());
            check(truck.damage().isBroken(part("window_left")), "the windows should be gone");
            check(truck.getX() < parked.x - 0.05, "it should have been shoved away, not " + truck.position().subtract(parked));
            check(driver.isPassenger(), "the driver should still be in it");
            blast(helper, truck.position().add(1.6, 0.6, 0), 40);
        });
        helper.runAfterDelay(110, () -> {
            check(truck.damage().isBurning() && !truck.damage().isWreck() && driver.isPassenger(),
                    "that should set it alight, and leave the driver time to get out");
            truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().lava(), 60);
            check(truck.damage().isWreck(), "a burning truck cannot take much more");
            check(truck.getPassengers().isEmpty(), "nobody stays in a wreck");
            Player player = walkUp(helper, truck, 2);
            check(!player.isPassenger(), "nobody gets into a wreck");
            truck.discard();
            helper.succeed();
        });
    }

    private static void blast(GameTestHelper helper, Vec3 at, double kilograms) {
        OverpressureEngine.detonate(helper.getLevel(), BlastSpec.builder(
                        new com.conasg.overpressure.core.math.Vec3(at.x, at.y, at.z))
                .tntEquivalentKg(kilograms).burstGeometry(BurstGeometry.SURFACE).profile(BlastProfile.HIGH_EXPLOSIVE)
                .destroysTerrain(false).worldScale(BlastSpec.DEFAULT_WORLD_SCALE).maxEffectRadiusBlocks(10).seed(3).build());
    }

    public void vehicleIsWreckedByALongFall(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        truck.receive(new VehicleState(Conv.core(truck.position().add(0, 6, 0)), truck.state().rotation(),
                new com.conasg.modernwarfare.core.math.Vec3(0, -65, 0),
                com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0), true);
        helper.runAfterDelay(30, () -> {
            check(truck.damage().isWreck(), "it should be ruined, not at " + truck.damage().health());
            truck.discard();
            helper.succeed();
        });
    }

    public void vehicleWreckIsMinedForIron(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().lava(), 1000);
        Player miner = helper.makeMockPlayer(GameType.SURVIVAL);
        miner.setPos(truck.position().add(2.6, 0, 0));
        miner.setYRot(90);
        for (int i = 1; i <= 75; i++) {
            helper.runAfterDelay(i * 5L, () -> {
                if (!truck.isRemoved()) {
                    miner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                    truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(miner), 1);
                }
            });
        }
        helper.runAfterDelay(50, () -> {
            miner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            check(!truck.isRemoved(), "it should take longer than that");
            VehicleEntity copy = copyOf(helper, truck);
            check(copy.damage().isWreck(), "a wreck stays a wreck after a restart");
        });
        helper.runAfterDelay(385, () -> {
            check(truck.isRemoved(), "it should be all gone");
            int iron = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(miner.blockPosition()).inflate(8),
                    item -> item.getItem().is(Items.IRON_INGOT)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            check(iron == 16, "it should give 16 iron, not " + iron);
            helper.succeed();
        });
    }

    /** What a restart does to it. */
    private static VehicleEntity copyOf(GameTestHelper helper, VehicleEntity truck) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        truck.saveWithoutId(out);
        VehicleEntity copy = new VehicleEntity(ModernWarfareRegistries.UTILITY_TRUCK, helper.getLevel(), Vehicles.UTILITY_TRUCK);
        copy.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), out.buildResult()));
        return copy;
    }

    private static void click(VehicleEntity truck, Player player, int place, ItemStack held, boolean sneaking) {
        Vec3 target = Conv.mc(truck.state().toWorld(Vehicles.UTILITY_TRUCK.cargo().get(place).box().middle()));
        player.setPos(truck.position().add(Math.signum(target.x - truck.getX()) * 2.4, 0, target.z - truck.getZ()));
        player.setShiftKeyDown(sneaking);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target.add(0, 0.15, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        truck.interact(player, InteractionHand.MAIN_HAND, truck.position());
    }

    private static ItemStack holding(ItemStack box) {
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                List.of(new ItemStack(IndustrialMaterials.ENRICHED_URANIUM_INGOT))));
        return box;
    }

    public void vehicleCarriesCargo(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        helper.runAfterDelay(5, () -> {
            Player loader = helper.makeMockPlayer(GameType.SURVIVAL);
            ItemStack chests = new ItemStack(Items.CHEST, 3);
            click(truck, loader, 2, chests, false);
            check(truck.cargo(2).is(Blocks.CHEST) && chests.getCount() == 2, "the chest should be aboard");
            check(!loader.isPassenger(), "and nobody should have got in");

            ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
            shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 7))));
            click(truck, loader, 0, shulker, false);
            check(truck.cargo(0).is(Blocks.SHULKER_BOX), "the shulker box should be aboard");
            click(truck, loader, 0, ItemStack.EMPTY, true);
            check(truck.cargo(0).isAir(), "it should come off again");
            check(loader.getMainHandItem().is(Items.SHULKER_BOX) && loader.getMainHandItem().getOrDefault(
                    DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne().is(Items.DIAMOND),
                    "with the diamonds still inside");

            click(truck, loader, 0, holding(new ItemStack(IndustrialMachines.LEAD_CHEST)), false);
            check(!truck.cargo(0).isAir() && truck.radiationUSvH() == 0, "lead should keep the radiation in");
            click(truck, loader, 0, ItemStack.EMPTY, true);
            check(!truck.cargo(0).isAir(), "a chest with something in it stays put");
            click(truck, loader, 1, holding(new ItemStack(Items.SHULKER_BOX)), false);
            check(truck.radiationUSvH() > 1000, "uranium in an ordinary box should not be safe");

            VehicleEntity copy = copyOf(helper, truck);
            check(copy.cargo(2).is(Blocks.CHEST), "cargo should survive a restart");

            for (int i = 0; i < 4; i++) {
                click(truck, loader, 2, new ItemStack(Items.BARREL), true);
            }
            for (int i = 0; i < 4; i++) {
                check(!truck.cargo(i).isAir(), "every place should be full");
            }
            for (int i = 0; i < 2; i++) {
                check(truck.seatOf(walkUp(helper, truck, 2)) >= 0, "the cab still has room");
            }
            check(!walkUp(helper, truck, 2).isPassenger(), "but there is nowhere to sit in the back");
            truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().lava(), 1000);
            check(truck.cargo(2).isAir(), "it should be lost with the truck");
            truck.discard();
            helper.succeed();
        });
    }
}
