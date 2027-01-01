package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.vehicle.Filling;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.connectedPlayer;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernengineering.mc.CoalGeneratorBlockEntity;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.mc.registry.IndustrialMaterials;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.vehicle.Cockpit;
import com.conasg.modernwarfare.core.vehicle.Blueprint;
import com.conasg.modernwarfare.core.vehicle.BuildJob.Snag;
import com.conasg.modernwarfare.core.vehicle.BuildZone;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.SightControl;
import com.conasg.modernwarfare.core.vehicle.TowLauncher;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.FallingTreeEntity;
import com.conasg.modernwarfare.mc.vehicle.FireControl;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.RocketPodEntity;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Link;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Order;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Problem;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayBlockEntity;
import com.conasg.modernwarfare.mc.vehicle.SmokeGrenadeEntity;
import com.conasg.modernwarfare.mc.airfield.RunwayLightBlock;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.conasg.overpressure.mc.api.OverpressureQueries;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    public void vehicleTakesPaint(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        helper.runAfterDelay(10, () -> {
            check(truck.paint() == VehiclePaint.FACTORY, "it should come in the factory's finish");
            Player painter = helper.makeMockPlayer(GameType.SURVIVAL);
            painter.setPos(truck.position().add(2, 0, 0));
            ItemStack kits = new ItemStack(ModernWarfareRegistries.DESERT_PAINT_KIT, 3);
            painter.setItemInHand(InteractionHand.MAIN_HAND, kits);
            truck.interact(painter, InteractionHand.MAIN_HAND, truck.position());
            check(truck.paint() == VehiclePaint.DESERT && kits.getCount() == 2, "one kit should paint it");
            check(!painter.isPassenger(), "nobody climbs in with a kit in hand");
            truck.interact(painter, InteractionHand.MAIN_HAND, truck.position());
            check(kits.getCount() == 2, "the same paint again should cost nothing");
            truck.push(new Vec3(0, 0, 3 * truck.spec().mass()), truck.position().add(0, 0.8, 0));
            painter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.FACTORY_PAINT_KIT));
            truck.interact(painter, InteractionHand.MAIN_HAND, truck.position());
            check(truck.paint() == VehiclePaint.DESERT, "a moving vehicle cannot be painted");
        });
        helper.runAfterDelay(90, () -> {
            Player painter = helper.makeMockPlayer(GameType.SURVIVAL);
            painter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.FACTORY_PAINT_KIT));
            truck.interact(painter, InteractionHand.MAIN_HAND, truck.position());
            check(truck.paint() == VehiclePaint.FACTORY, "the factory's finish should come back");
            helper.succeed();
        });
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

    public void vehicleRunsDryAndIsRefilled(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = truck(helper, 0.0f);
        double half = Vehicles.UTILITY_TRUCK.fuel().litres() / 2;
        helper.runAfterDelay(5, () -> {
            Player driver = walkUp(helper, truck, 2);
            truck.fuel().set(0.02);
            check(truck.isRunning(), "there is a drop left");
            helper.runAfterDelay(60, () -> {
                check(truck.fuel().isEmpty() && !truck.isRunning(), "the drop should be gone, not " + truck.fuel().litres());
                driver.stopRiding();
                ItemStack can = JerrycanItem.holding(Diesel.JERRYCAN_LITRES);
                driver.setItemInHand(InteractionHand.MAIN_HAND, can);
                driver.setPos(truck.position().add(3, 0, 0));
                truck.interact(driver, InteractionHand.MAIN_HAND, truck.position());
                check(!driver.isPassenger() && truck.fuel().litres() > 0, "a can in hand pours, and does not climb in");
                for (int i = 0; i < 20; i++) {
                    truck.interact(driver, InteractionHand.MAIN_HAND, truck.position());
                }
                check(truck.fuel().litres() == Diesel.JERRYCAN_LITRES && JerrycanItem.litres(can) == 0,
                        "the whole can should be in the tank, not " + truck.fuel().litres());
                driver.setShiftKeyDown(true);
                truck.interact(driver, InteractionHand.MAIN_HAND, truck.position());
                driver.setShiftKeyDown(false);
                check(JerrycanItem.litres(can) == 2 && truck.fuel().litres() == Diesel.JERRYCAN_LITRES - 2,
                        "sneaking should draw it back out");

                driver.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                truck.fuel().set(half);
                truck.damage().hit(new com.conasg.modernwarfare.core.math.Vec3(-6, 0.75, -0.6),
                        new com.conasg.modernwarfare.core.math.Vec3(1, 0, 0), 30);
                helper.runAfterDelay(40, () -> {
                    double left = truck.fuel().litres();
                    check(left < half - 2 && left > half - 5, "a hole should lose about 3 L in two seconds, but left " + left);
                    truck.discard();
                    helper.succeed();
                });
            });
        });
    }

    /** One truck runs into another: both feel it, the parked one is shoved, and they end up side by side. */
    public void vehicleShovesAnotherVehicle(GameTestHelper helper) {
        floor(helper);
        VehicleEntity rammer = truck(helper, -90.0f);
        VehicleEntity parked = truck(helper, 0.0f);
        Vec3 stood = Vec3.atBottomCenterOf(helper.absolutePos(START.offset(9, 0, 0)));
        parked.park(stood, 0.0f);
        double[] deepest = new double[1];
        helper.runAfterDelay(30, () -> rammer.push(new Vec3(Vehicles.UTILITY_TRUCK.mass() * 17, 0, 0),
                rammer.position().add(0, 0.95, 0)));
        helper.onEachTick(() -> deepest[0] = Math.max(deepest[0], rammer.getX() + 2.55 - (parked.getX() - 1.2)));
        helper.runAfterDelay(120, () -> {
            check(parked.getX() > stood.x + 0.5, "it should be shoved along, not " + (parked.getX() - stood.x));
            check(deepest[0] < 0.7, "they were " + deepest[0] + " inside each other");
            check(rammer.getX() < parked.getX() - 3, "they should end up apart");
            // The rammer was thrown by the test itself, and that never counts as a crash
            check(!parked.damage().isUnhurt(), "the parked one should be dented");
            check(Math.abs(parked.getY() - stood.y) < 0.3 && Math.abs(rammer.getY() - stood.y) < 0.3, "both on their wheels");
            rammer.discard();
            parked.discard();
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

    /** People get out where it stands, by their own key, and nobody makes a vehicle vanish from under anybody. */
    public void vehicleLetsPeopleOutOnlyWhenItStands(GameTestHelper helper) {
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (truck == null) {
            throw assertFail("there should be such a vehicle");
        }
        for (int x = 0; x <= 12; x++) {
            for (int z = 0; z <= 12; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 4))), 0);
        helper.getLevel().addFreshEntity(truck);
        ServerPlayer driver = connectedPlayer(helper);
        ServerPlayer vandal = connectedPlayer(helper);
        helper.runAfterDelay(3, () -> {
            sit(driver, truck, 0);
            driver.setShiftKeyDown(true);
            driver.rideTick();
            check(driver.getVehicle() == truck, "sneaking does not get them out");
            driver.setShiftKeyDown(false);
            var now = truck.state();
            truck.driveTo(driver, new VehicleState(now.position(), now.rotation(), new com.conasg.modernwarfare.core.math.Vec3(0, 0, 6), now.spin(), 0, 1));
            truck.work(driver, VehiclePayloads.Control.GET_OUT);
            check(driver.getVehicle() == truck, "not while it is moving");
            truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(vandal), 1);
            check(!truck.isRemoved() && driver.getVehicle() == truck, "nor can a creative player take it away from under them");
            truck.driveTo(driver, now);
            truck.work(driver, VehiclePayloads.Control.GET_OUT);
            check(driver.getVehicle() == null, "but once it stands they can");
            truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(driver), 1);
            check(!truck.isRemoved(), "a last click as they get out does no harm");
        });
        helper.runAfterDelay(30, () -> {
            truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(vandal), 1);
            check(truck.isRemoved(), "empty, it goes as before");
            driver.discard();
            vandal.discard();
            helper.succeed();
        });
    }

    /** Runway lights change colour by hand, go out with a signal and fall with the ground under them. */
    public void runwayLightWorks(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at, ModernWarfareRegistries.RUNWAY_LIGHT_ITEM.getBlock());
        check(helper.getBlockState(at).getValue(RunwayLightBlock.LIT), "lit from the start");
        helper.useBlock(at);
        check(helper.getBlockState(at).getValue(RunwayLightBlock.COLOUR) == RunwayLightBlock.Colour.GREEN, "then green");
        helper.setBlock(at.east(), Blocks.REDSTONE_BLOCK);
        check(!helper.getBlockState(at).getValue(RunwayLightBlock.LIT), "a signal puts it out");
        helper.setBlock(at.east(), Blocks.AIR);
        check(helper.getBlockState(at).getValue(RunwayLightBlock.LIT), "and it comes back");
        helper.setBlock(at.below(), Blocks.AIR);
        check(helper.getBlockState(at).isAir(), "it does not hang in the air");
        helper.succeed();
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

    private static void fill(VehicleBayBlockEntity bay) {
        for (Blueprint.Material material : bay.job().blueprint().materials()) {
            ((SimpleContainer) bay.store()).addItem(new ItemStack(VehicleBayBlockEntity.item(material), material.count()));
        }
    }

    private static BuildZone zone(GameTestHelper helper, BlockPos a, BlockPos b) {
        BlockPos from = helper.absolutePos(a);
        BlockPos to = helper.absolutePos(b);
        return BuildZone.between(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
    }

    private static void expect(VehicleBayBlockEntity bay, Snag wanted) {
        bay.start(null);
        check(bay.snag() == wanted, "it should say " + wanted + ", not " + bay.snag());
    }

    /** Runs the controller for a number of ticks at once, with as much power as it can take. */
    private static void run(GameTestHelper helper, VehicleBayBlockEntity bay, int ticks) {
        for (int i = 0; i < ticks; i++) {
            GameTestFixtures.insertEnergy(bay.energy(), 256);
            VehicleBayBlockEntity.tick(helper.getLevel(), bay.getBlockPos(), bay.getBlockState(), bay);
        }
    }

    public void vehicleBayBuildsATruck(GameTestHelper helper) {
        floor(helper);
        BlockPos desk = new BlockPos(3, 1, 6);
        helper.setBlock(desk, ModernWarfareRegistries.VEHICLE_BAY);
        VehicleBayBlockEntity bay = (VehicleBayBlockEntity) GameTestFixtures.blockEntity(helper, desk);
        bay.needPowerForTesting();
        expect(bay, Snag.NO_ZONE);
        check(!bay.mark(zone(helper, new BlockPos(6, 0, 3), new BlockPos(60, 0, 8)), 0), "that is far too long");
        check(bay.mark(zone(helper, new BlockPos(6, 0, 3), new BlockPos(8, 0, 5)), 0), "a small zone is allowed");
        expect(bay, Snag.TOO_SMALL);
        check(bay.mark(zone(helper, new BlockPos(13, 0, 8), new BlockPos(6, 0, 4)), 0), "corners in any order");
        check(bay.turns() == 1, "it should have turned to fit");
        check(bay.mark(zone(helper, new BlockPos(13, 0, 8), new BlockPos(6, 0, 4)), 3) && bay.turns() == 3,
                "it should face the way that was asked for when it fits");
        BlockPos middle = new BlockPos(10, 0, 6);
        helper.setBlock(middle, Blocks.WATER);
        expect(bay, Snag.WRONG_PLACE);
        check(bay.isOnWater(), "the zone is on water now");
        helper.setBlock(middle, Blocks.STONE);

        helper.setBlock(new BlockPos(10, 2, 6), Blocks.STONE);
        expect(bay, Snag.BLOCKED);
        helper.setBlock(new BlockPos(10, 2, 6), Blocks.AIR);
        helper.setBlock(new BlockPos(8, 0, 5), Blocks.AIR);
        expect(bay, Snag.NO_GROUND);
        helper.setBlock(new BlockPos(8, 0, 5), Blocks.STONE);
        expect(bay, Snag.MATERIALS);
        check(!bay.store().canPlaceItem(0, new ItemStack(Items.DIRT)), "it has no use for dirt");
        fill(bay);
        expect(bay, Snag.NO_POWER);
        GameTestFixtures.insertEnergy(bay.energy(), 256);
        check(!bay.job().isRunning(), "that is not enough to start on");
        for (int i = 0; i < 10; i++) {
            GameTestFixtures.insertEnergy(bay.energy(), 256);
        }
        var husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(10, 1, 6));
        expect(bay, Snag.OCCUPIED);
        husk.discard();

        check(bay.start(null) && bay.store().isEmpty(), "now it should start, and use the materials");
        bay.cancel();
        check(!bay.job().isRunning() && !bay.store().isEmpty(), "stopping should give them back");
        check(bay.start(null), "all of them");
        run(helper, bay, 600);
        check(bay.job().done() == 600 && bay.snag() == Snag.NONE, "halfway, not " + bay.job().done());

        CompoundTag saved = bay.saveWithoutMetadata(helper.getLevel().registryAccess());
        VehicleBayBlockEntity copy = new VehicleBayBlockEntity(bay.getBlockPos(), bay.getBlockState());
        GameTestFixtures.loadBlockEntity(copy, saved, helper.getLevel().registryAccess());
        check(copy.job().isRunning() && copy.job().done() == 600 && bay.zone().equals(copy.zone()),
                "a restart should not lose the work");

        run(helper, bay, 600);
        check(!bay.job().isRunning(), "it should be finished");
        List<VehicleEntity> built = helper.getLevel().getEntitiesOfClass(VehicleEntity.class,
                new AABB(helper.absolutePos(new BlockPos(10, 1, 6))).inflate(5));
        check(built.size() == 1, "there should be one truck, not " + built.size());
        fill(bay);
        expect(bay, Snag.OCCUPIED);
        VehicleEntity truck = built.getFirst();
        helper.runAfterDelay(40, () -> {
            check(truck.damage().isUnhurt() && truck.state().up().y() > 0.98 && Math.abs(truck.getY()
                    - helper.absolutePos(START).getY()) < 0.2, "it should be standing there undamaged");
            check(truck.getZ() > helper.absolutePos(new BlockPos(0, 0, 4)).getZ()
                    && truck.getZ() < helper.absolutePos(new BlockPos(0, 0, 9)).getZ(), "in its zone");
            truck.discard();
            helper.succeed();
        });
    }

    /** A walled pool, three deep, with its surface level with the top of the wall. */
    private static void pool(GameTestHelper helper) {
        for (int x = 1; x <= 18; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                for (int y = 1; y <= 3; y++) {
                    helper.setBlock(new BlockPos(x, y, z), x == 1 || x == 18 || z == 1 || z == 11 ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
    }

    /** Built on water only, floats level, comes to rest, burns although it is wet, and sinks as a wreck. */
    public void boatIsBuiltOnWaterAndSinksAsAWreck(GameTestHelper helper) {
        pool(helper);
        BlockPos desk = new BlockPos(1, 4, 6);
        helper.setBlock(desk, ModernWarfareRegistries.VEHICLE_BAY);
        VehicleBayBlockEntity bay = (VehicleBayBlockEntity) GameTestFixtures.blockEntity(helper, desk);
        bay.choose(Blueprint.ALL.stream().filter(b -> b.vehicle() == Vehicles.RIB).findFirst().orElseThrow());
        check(bay.mark(zone(helper, new BlockPos(4, 3, 3), new BlockPos(13, 3, 9)), 1), "the zone is big enough");
        BlockPos middle = new BlockPos(9, 3, 6);
        BlockPos rock = new BlockPos(11, 3, 6);
        helper.setBlock(rock, Blocks.STONE);
        expect(bay, Snag.NO_GROUND);
        helper.setBlock(rock, Blocks.WATER);
        expect(bay, Snag.MATERIALS);
        fill(bay);
        check(bay.start(null), "it should start, not say " + bay.snag());
        run(helper, bay, 1200);
        List<VehicleEntity> built = helper.getLevel().getEntitiesOfClass(VehicleEntity.class,
                new AABB(helper.absolutePos(middle)).inflate(5));
        check(built.size() == 1, "there should be one boat, not " + built.size());
        VehicleEntity boat = built.getFirst();
        double water = helper.absolutePos(middle).getY() + 8 / 9.0;
        double[] rested = new double[1];
        helper.runAfterDelay(100, () -> {
            check(boat.damage().isUnhurt() && boat.state().up().y() > 0.99, "level and unhurt");
            check(Math.abs(boat.getY() + 0.4 - water) < 0.12, "it should lie at its waterline, not " + (boat.getY() - water));
            rested[0] = boat.getY();
            Player guest = helper.makeMockPlayer(GameType.SURVIVAL);
            guest.setPos(boat.position().add(0, 0, 1.6));
            boat.interact(guest, InteractionHand.MAIN_HAND, boat.position());
            check(guest.getVehicle() == boat, "somebody swimming beside it can climb in");
            guest.stopRiding();
            blast(helper, boat.position().add(0, 1.2, 1.6), 25);
        });
        helper.runAfterDelay(130, () -> check(boat.damage().isWreck() || boat.damage().isBurning(), "it burns above the water, not " + boat.damage().health()));
        helper.succeedWhen(() -> {
            check(rested[0] != 0 && boat.damage().isWreck(), "it should have burnt out, not " + boat.damage().health());
            check(boat.getY() < rested[0] - 1.2, "the wreck should go down, not lie at " + (boat.getY() - rested[0]));
        });
    }

    /** Aground, it takes somebody to push it off. */
    public void boatIsPushedOffTheBeach(GameTestHelper helper) {
        floor(helper);
        VehicleEntity boat = VehicleEntity.create(helper.getLevel(), Vehicles.RIB);
        if (boat == null) {
            throw assertFail("there should be such a vehicle");
        }
        boat.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(10, 1, 6))), -90.0f);
        helper.getLevel().addFreshEntity(boat);
        double[] from = new double[1];
        helper.runAfterDelay(40, () -> {
            from[0] = boat.getX();
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setPos(boat.position().add(-4.5, 0, 0));
            player.setYRot(-90);
            player.setShiftKeyDown(true);
            boat.interact(player, InteractionHand.MAIN_HAND, boat.position());
            check(!player.isPassenger(), "crouching, one pushes and does not climb in");
        });
        helper.runAfterDelay(90, () -> {
            check(boat.getX() > from[0] + 0.4 && boat.getX() < from[0] + 4, "it should have slid along, not " + (boat.getX() - from[0]));
            check(boat.state().up().y() > 0.8 && boat.damage().health() > 0.95, "upright and whole");
            boat.discard();
            helper.succeed();
        });
    }

    private static VehicleEntity lars(GameTestHelper helper) {
        VehicleEntity lars = VehicleEntity.create(helper.getLevel(), Vehicles.LARS);
        if (lars == null) {
            throw assertFail("there should be such a vehicle");
        }
        lars.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        lars.fillUp();
        helper.getLevel().addFreshEntity(lars);
        return lars;
    }

    private static VehicleLauncher launcher(VehicleEntity vehicle) {
        VehicleLauncher launcher = vehicle.launcher();
        if (launcher == null) {
            throw assertFail("it should have a launcher");
        }
        return launcher;
    }

    /** From loading by hand to a rocket leaving its own tube, all by tablet. */
    public void vehicleLauncherIsLoadedAimedAndFired(GameTestHelper helper) {
        floor(helper);
        VehicleEntity lars = lars(helper);
        VehicleLauncher launcher = launcher(lars);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(lars.position().add(0, 0, -6));
        crew.setYRot(0);
        BlockPos target = lars.blockPosition().offset(500, 0, 300);
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    check(FirePayloads.answer(crew, ask(Order.ASK, target)).link() == Link.NOT_PAIRED, "no tablet yet");
                    crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET));
                    lars.interact(crew, InteractionHand.MAIN_HAND, lars.position());
                    CommsSlotContainer.setTabletItem(crew, crew.getMainHandItem().copy());
                    crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM, 8));
                    lars.interact(crew, InteractionHand.MAIN_HAND, lars.position());
                    check(launcher.rack().rockets() == 1, "one goes in at a time");
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    lars.interact(crew, InteractionHand.MAIN_HAND, lars.position());
                    check(launcher.rack().rockets() == 2, "and then another");
                    check(FirePayloads.answer(crew, ask(Order.FIRE_ALL, target)).snag() == RocketLauncher.Snag.JACKS_UP,
                            "it should want its jacks down");
                    FirePayloads.Status aimed = FirePayloads.answer(crew, ask(Order.TARGET, target));
                    check(aimed.problem() == Problem.NONE && !aimed.onAim() && aimed.range() > 500, "a plan, not " + aimed);
                    FirePayloads.answer(crew, ask(Order.JACKS_DOWN, target));
                    FirePayloads.answer(crew, ask(Order.LAY, target));
                })
                .thenWaitUntil(() -> {
                    FirePayloads.Status now = FirePayloads.answer(crew, ask(Order.ASK, target));
                    check(launcher.rack().rockets() == 2 && now.onAim() && now.snag() == RocketLauncher.Snag.NONE, "still " + now);
                })
                .thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ONE, target)))
                .thenIdle(2)
                .thenExecute(() -> {
                    List<BallisticMissileEntity> flying = helper.getLevel().getEntitiesOfClass(BallisticMissileEntity.class,
                            lars.getBoundingBox().inflate(20));
                    check(launcher.rack().rockets() == 1 && flying.size() == 1, "one rocket out, not " + flying.size());
                    Vec3 way = flying.getFirst().position().subtract(lars.position());
                    check(way.x > 0 && way.z < way.x, "off towards the target, not " + way);
                    flying.getFirst().discard();
                })
                .thenIdle(15)
                .thenExecute(() -> {
                    check(launcher.rack().rockets() == 1, "FIRE 1 means one");
                    check(lars.damage().isUnhurt(), "its own fire should not hurt it");
                    TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
                    lars.saveWithoutId(out);
                    VehicleEntity copy = VehicleEntity.create(helper.getLevel(), Vehicles.LARS);
                    if (copy == null) {
                        throw assertFail("no copy");
                    }
                    copy.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), out.buildResult()));
                    check(launcher(copy).rack().packed().equals(launcher.rack().packed()), "a restart should change nothing");
                    lars.discard();
                })
                .thenSucceed();
    }

    /** Each tube takes its own kind, and one person changes over and fires from the tablet and the panel. */
    public void vehicleLauncherChangesRockets(GameTestHelper helper) {
        floor(helper);
        VehicleEntity lars = lars(helper);
        VehicleLauncher launcher = launcher(lars);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(lars.position().add(0, 0, -6));
        BlockPos target = lars.blockPosition().offset(500, 0, 300);
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.ARTILLERY_MINE_ROCKET, 2));
            lars.interact(crew, InteractionHand.MAIN_HAND, lars.position());
            check(launcher.rack().rockets(Filling.MINES) == 1 && launcher.rack().chosen() == Filling.MINES, "the only kind there is");
        }).thenIdle(10).thenExecute(() -> {
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.ARTILLERY_INCENDIARY_ROCKET, 2));
            lars.interact(crew, InteractionHand.MAIN_HAND, lars.position());
            check(launcher.rack().rockets(Filling.INCENDIARY) == 1 && launcher.rack().rockets() == 2, "beside the other");
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET));
            lars.interact(crew, InteractionHand.MAIN_HAND, lars.position());
            CommsSlotContainer.setTabletItem(crew, crew.getMainHandItem().copy());
            crew.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            FirePayloads.answer(crew, ask(Order.TARGET, target));
            FirePayloads.answer(crew, ask(Order.JACKS_DOWN, target));
            FirePayloads.answer(crew, ask(Order.LAY, target));
        }).thenWaitUntil(() -> check(FirePayloads.answer(crew, ask(Order.ASK, target)).snag() == RocketLauncher.Snag.NONE, "still not ready"))
                .thenExecute(() -> {
                    FirePayloads.Status none = FirePayloads.answer(crew, ask(Order.CHANGE_ROUND, target));
                    check(none.round() == Filling.EXPLOSIVE && none.rockets() == 0 && none.snag() != RocketLauncher.Snag.NONE, "none of those, not " + none);
                    sit(crew, lars, 2);
                    lars.work(crew, VehiclePayloads.Control.SHELLS);
                    check(launcher.rack().chosen() == Filling.INCENDIARY, "the switch on the panel does the same");
                }).thenWaitUntil(() -> {
                    FirePayloads.Status now = FirePayloads.answer(crew, ask(Order.ASK, target));
                    check(now.onAim() && now.snag() == RocketLauncher.Snag.NONE, "it follows the other aim by itself");
                }).thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ALL, target))).thenIdle(2).thenExecute(() -> {
                    List<BallisticMissileEntity> flying = helper.getLevel().getEntitiesOfClass(BallisticMissileEntity.class, lars.getBoundingBox().inflate(20));
                    check(flying.size() == 1 && flying.getFirst().clientFilling() == Filling.INCENDIARY && !flying.getFirst().isClientHeavyBallistic(), "one that looks like what it is");
                    flying.forEach(Entity::discard);
                }).thenIdle(15).thenExecute(() -> {
                    check(launcher.rack().rockets() == 1 && launcher.rack().rockets(Filling.MINES) == 1, "the mines stay in their tube");
                    crew.discard();
                    lars.discard();
                }).thenSucceed();
    }

    /** Soldiers get in over the ramp, the crew from the sides, and it may lose a track. */
    public void vehicleCarriesTroops(GameTestHelper helper) {
        floor(helper);
        VehicleEntity bradley = VehicleEntity.create(helper.getLevel(), Vehicles.BRADLEY);
        if (bradley == null) {
            throw assertFail("there should be such a vehicle");
        }
        bradley.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        bradley.fillUp();
        helper.getLevel().addFreshEntity(bradley);
        List<ServerPlayer> riders = new ArrayList<>();
        helper.runAfterDelay(30, () -> {
            check(bradley.state().up().y() > 0.99 && Math.abs(bradley.getY() - helper.absolutePos(START).getY()) < 0.15,
                    "it should stand level on its tracks, not at " + bradley.position());
            check(!bradley.isRampDown(), "its ramp starts shut");
            ServerPlayer first = GameTestFixtures.connectedPlayer(helper);
            click(first, bradley, new Vec3(0, 0, -5.4), new Vec3(0, 1.2, -3.1));
            check(first.getVehicle() == null && bradley.isRampDown(), "clicking the ramp opens it, and no more");
            click(first, bradley, new Vec3(0, 0, -5.8), new Vec3(0, 0.3, -3.9));
            check(first.getVehicle() == null && !bradley.isRampDown(), "and shuts it, where it lies");
            click(first, bradley, new Vec3(2.6, 0, -2.0), new Vec3(0.86, 1.2, -2.05));
            check(bradley.seatOf(first) == 1, "nobody gets into the back through its side, but seat " + bradley.seatOf(first));
            first.stopRiding();
            click(first, bradley, new Vec3(0, 0, -5.4), new Vec3(0, 1.2, -3.1));
            for (int i = 0; i < 9; i++) {
                ServerPlayer player = i == 0 ? first : GameTestFixtures.connectedPlayer(helper);
                int seat = 8 - i;
                Vec3 hips = Conv.mc(bradley.spec().seats().get(seat).hips());
                Vec3 at = seat >= 3 ? new Vec3(0, 0.6, hips.z) : new Vec3(seat == 2 ? -2.6 : 2.6, 0, hips.z);
                click(player, bradley, at, hips.add(0, 0.3, 0));
                check(bradley.seatOf(player) == seat, "they looked at seat " + seat + ", not " + bradley.seatOf(player));
                riders.add(player);
            }
            check(bradley.driverSeat() == riders.get(8), "the last is the driver");
            riders.getFirst().stopRiding();
            Vec3 out = riders.getFirst().position().subtract(bradley.position());
            check(Math.abs(out.x) < 0.3 && out.z > -3 && out.z < -1 && out.y > 0.5, "they stand up inside, not at " + out);

            CompoundTag saved = GameTestFixtures.saveEntity(bradley);
            check(saved.getBooleanOr("Ramp", false), "a restart should not move the ramp");
            int track = bradley.spec().parts().stream().map(PartSpec::id).toList().indexOf("track_left");
            Vec3 from = bradley.position().add(4, 0.4, 0);
            for (int i = 0; i < 30 && !bradley.damage().isBroken(track); i++) {
                Arrow arrow = new Arrow(EntityTypes.ARROW, helper.getLevel());
                arrow.setPos(from);
                arrow.setDeltaMovement(-1, 0, 0);
                bradley.hurtServer(helper.getLevel(), helper.getLevel().damageSources().arrow(arrow, null), 40);
            }
            check(bradley.damage().isBroken(track) && bradley.damage().flatWheels() == 0b010101010101, "it lost its left track");
            check(!bradley.damage().isWreck(), "but not much else");
            riders.forEach(Entity::stopRiding);
            bradley.discard();
            helper.succeed();
        });
    }

    /** Somebody standing at one place beside a vehicle clicks another, both in its space. */
    private static void click(ServerPlayer player, VehicleEntity vehicle, Vec3 from, Vec3 to) {
        player.setPos(Conv.mc(vehicle.state().toWorld(Conv.core(from))));
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Conv.mc(vehicle.state().toWorld(Conv.core(to))));
        vehicle.interact(player, InteractionHand.MAIN_HAND, vehicle.position());
    }

    /** Head lamps, windows and smoke grenades. */
    public void vehicleFittingsWork(GameTestHelper helper) {
        floor(helper);
        VehicleEntity bradley = VehicleEntity.create(helper.getLevel(), Vehicles.BRADLEY);
        if (bradley == null) {
            throw assertFail("there should be such a vehicle");
        }
        bradley.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        helper.getLevel().addFreshEntity(bradley);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        List<Vec3> over = new ArrayList<>();
        helper.startSequence().thenExecuteAfter(30, () -> {
            click(crew, bradley, new Vec3(2.6, 0, 1.3), new Vec3(0.72, 1.2, 1.3));
            check(bradley.driverSeat() == crew, "at the wheel");
            bradley.work(crew, VehiclePayloads.Control.HEADLIGHTS);
            check(bradley.isLit(), "lamps on");
            crew.setYRot(bradley.getYRot());
            crew.setXRot(80);
            check(bradley.isWindowOpen(0), "shutters start open");
            bradley.work(crew, VehiclePayloads.Control.WINDOW);
            check(!bradley.isWindowOpen(0) && bradley.isWindowOpen(1), "only the driver's own shuts");
            bradley.work(crew, VehiclePayloads.Control.SMOKE);
            check(smokeGrenades(helper, bradley) == 0, "a new one has no grenades");
            crew.stopRiding();
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.SMOKE_GRENADE_ITEM, 9));
            for (int i = 0; i < 9; i++) {
                click(crew, bradley, new Vec3(2.6, 0, 1.3), new Vec3(0.72, 1.2, 1.3));
            }
            check(bradley.smokeGrenades() == 8, "eight tubes, not " + bradley.smokeGrenades());
            VehicleEntity copy = VehicleEntity.create(helper.getLevel(), Vehicles.BRADLEY);
            if (copy == null) {
                throw assertFail("no copy");
            }
            GameTestFixtures.loadEntity(copy, GameTestFixtures.saveEntity(bradley));
            check(copy.isLit() && copy.smokeGrenades() == 8 && !copy.isWindowOpen(0), "a restart should change nothing");
            crew.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            click(crew, bradley, new Vec3(2.6, 0, 1.3), new Vec3(0.72, 1.2, 1.3));
            bradley.work(crew, VehiclePayloads.Control.SMOKE);
            check(smokeGrenades(helper, bradley) == 8 && bradley.smokeGrenades() == 0, "all of them at once");
        }).thenExecuteAfter(24, () -> {
            for (SmokeGrenadeEntity grenade : helper.getLevel().getEntitiesOfClass(SmokeGrenadeEntity.class, bradley.getBoundingBox().inflate(40))) {
                over.add(grenade.position());
            }
            over.sort(Comparator.comparingDouble(Vec3::x));
            check(over.size() == 8 && over.getLast().x - over.getFirst().x > 20, "they should spread out, not " + over);
        }).thenExecuteAfter(80, () -> {
            check(smokeGrenades(helper, bradley) == 0, "they have burst");
            for (int i = 0; i + 1 < over.size(); i++) {
                Vec3 at = over.get(i).add(over.get(i + 1)).scale(0.5);
                check(OverpressureQueries.isSmokeOccluded(helper.getLevel(), at.add(0, 12, 0), at.add(0, -12, 0)),
                        "there should be no gap at " + at);
            }
            Vec3 eye = bradley.position().add(0, 2.4, 1);
            check(!OverpressureQueries.isSmokeOccluded(helper.getLevel(), eye, eye.add(0, 0, -10)), "and none behind");
            crew.stopRiding();
            bradley.discard();
        }).thenSucceed();
    }

    /** Creepers, arrows and claws do not get through armour, unless something is open. */
    public void vehicleSheltersItsCrew(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        VehicleEntity bradley = VehicleEntity.create(level, Vehicles.BRADLEY);
        if (bradley == null) {
            throw assertFail("there should be such a vehicle");
        }
        bradley.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        level.addFreshEntity(bradley);
        Villager driver = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, START.east(3).south(2));
        Villager soldier = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, START.east(4));
        ServerPlayer onFoot = GameTestFixtures.connectedPlayer(helper);
        helper.startSequence().thenExecuteAfter(20, () -> {
            check(driver.startRiding(bradley, true, true) && bradley.driverSeat() == driver, "at the wheel");
            Entity creeper = helper.spawnWithNoFreeWill(EntityTypes.CREEPER, START.south(4));
            level.explode(creeper, creeper.getX(), creeper.getY() + 0.5, creeper.getZ(), 3.0f, Level.ExplosionInteraction.NONE);
            creeper.discard();
            check(driver.getHealth() > driver.getMaxHealth() - 2, "a creeper should hardly hurt, not leave " + driver.getHealth());
            driver.setHealth(driver.getMaxHealth());
        }).thenExecuteAfter(25, () -> { // it cannot be hurt again at once
            // From inside the upright box round it, which the game takes for its shape
            arrow(level, bradley, new Vec3(1.7, 1.75, 1.4), new Vec3(-1, 0, 0));
        }).thenExecuteAfter(10, () -> {
            check(driver.getHealth() == driver.getMaxHealth(), "an arrow came through the side, leaving " + driver.getHealth());
            arrow(level, bradley, new Vec3(0.72, 1.81, 9), new Vec3(0, 0, -1));
        }).thenExecuteAfter(10, () -> {
            check(driver.getHealth() == driver.getMaxHealth(), "nor through the armoured glass, leaving " + driver.getHealth());
            onFoot.setPos(Conv.mc(bradley.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, 0.6, -2))));
            Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, START.east(3));
            check(VehicleEntity.reaching(level, onFoot, level.damageSources().mobAttack(husk), 5) == 0, "walking about inside is safe too");
            husk.setPos(bradley.position().add(4, 0, 0));
            check(VehicleEntity.reaching(level, driver, level.damageSources().mobAttack(husk), 5) == 0, "no claws through steel");
            onFoot.setPos(bradley.position().add(3, 0, 0));
            check(VehicleEntity.reaching(level, onFoot, level.damageSources().mobAttack(husk), 5) == 5, "but not outside");
            husk.discard();
            soldier.setPos(bradley.position().add(0.5, 0, -4.1));
            check(soldier.startRiding(bradley, true, true) && bradley.seatOf(soldier) >= 3, "in the back");
            click(onFoot, bradley, new Vec3(0, 0, -6), new Vec3(0, 1.2, -3.2));
            check(bradley.isRampDown(), "the ramp opens");
        }).thenExecuteAfter(60, () -> arrow(level, bradley, new Vec3(0.74, 1.75, -9), new Vec3(0, 0, 1))).thenExecuteAfter(12, () -> {
            check(soldier.getHealth() < soldier.getMaxHealth(), "with the ramp down, they can be hit from behind");
            soldier.discard();
            driver.discard();
        }).thenExecuteAfter(2, () -> {
            bradley.work(onFoot, VehiclePayloads.Control.RAMP);
            check(bradley.isRampDown(), "the switch is for those aboard");
            sit(onFoot, bradley, 0);
            bradley.work(onFoot, VehiclePayloads.Control.RAMP);
            check(!bradley.isRampDown(), "the driver's switch shuts it");
            bradley.work(onFoot, VehiclePayloads.Control.RAMP);
            check(bradley.isRampDown(), "and opens it");
            onFoot.discard();
            bradley.discard();
        }).thenSucceed();
    }

    private static void arrow(ServerLevel level, VehicleEntity at, Vec3 from, Vec3 way) {
        Arrow arrow = new Arrow(EntityTypes.ARROW, level);
        arrow.setPos(Conv.mc(at.state().toWorld(Conv.core(from))));
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(way.scale(1.6));
        level.addFreshEntity(arrow);
    }

    private static int smokeGrenades(GameTestHelper helper, VehicleEntity near) {
        return helper.getLevel().getEntitiesOfClass(SmokeGrenadeEntity.class, near.getBoundingBox().inflate(40)).size();
    }

    /** A loaded Bradley with somebody in the gunner's seat, side on to the length of the arena. */
    private static VehicleEntity gunship(GameTestHelper helper, ServerPlayer gunner) {
        for (int y = 1; y <= 5; y++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(39, y, z), Blocks.OBSIDIAN); // stray shells stop here
            }
        }
        VehicleEntity bradley = VehicleEntity.create(helper.getLevel(), Vehicles.BRADLEY);
        if (bradley == null) {
            throw assertFail("there should be such a vehicle");
        }
        bradley.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        helper.getLevel().addFreshEntity(bradley);
        gunner.setGameMode(GameType.SURVIVAL);
        gunner.setPos(bradley.position().add(3, 0, 0));
        return bradley;
    }

    private static VehicleTurret turret(VehicleEntity vehicle) {
        VehicleTurret turret = vehicle.turret();
        if (turret == null) {
            throw assertFail("it should have a turret");
        }
        return turret;
    }

    private static void sitAsGunner(ServerPlayer player, VehicleEntity vehicle) {
        sit(player, vehicle, 1);
    }

    private static void sit(ServerPlayer player, VehicleEntity vehicle, int seat) {
        check(player.getVehicle() == vehicle || player.startRiding(vehicle, true, true), "there is room");
        for (int i = 0; i < 9 && vehicle.seatOf(player) != seat; i++) {
            vehicle.nextSeat(player);
        }
        check(vehicle.seatOf(player) == seat, "in seat " + seat + ", not " + vehicle.seatOf(player));
    }

    /** The commander watches, takes the gun by holding the trigger, and gives it back by leaving the sight. */
    public void vehicleCommanderTakesTheGun(GameTestHelper helper) {
        floor(helper);
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        ServerPlayer commander = GameTestFixtures.connectedPlayer(helper);
        VehicleEntity bradley = gunship(helper, gunner);
        commander.setPos(gunner.position());
        bradley.fillUp();
        VehicleTurret turret = turret(bradley);
        Vec3 one = Vec3.atCenterOf(helper.absolutePos(new BlockPos(39, 2, 3)));
        Vec3 other = Vec3.atCenterOf(helper.absolutePos(new BlockPos(39, 2, 9)));
        ShellKind shell = ShellKind.EXPLOSIVE;
        double[] turn = new double[1];
        int[] full = new int[1];
        helper.startSequence().thenExecuteAfter(10, () -> {
            sitAsGunner(gunner, bradley);
            sit(commander, bradley, 2);
            full[0] = turret.gun().rounds(shell);
        }).thenExecuteFor(40, () -> {
            aim(gunner, bradley, one, false, shell);
            aim(commander, bradley, other, false, shell);
        }).thenExecute(() -> {
            check(turret.hands() == SightControl.Hands.GUNNER, "the commander only watches, not " + turret.hands());
            turn[0] = turret.turn();
        }).thenExecuteFor(4, () -> {
            aim(gunner, bradley, one, false, shell);
            aim(commander, bradley, other, true, shell);
        }).thenExecuteFor(3, () -> {
            aim(gunner, bradley, one, false, shell);
            aim(commander, bradley, other, false, shell);
        }).thenExecute(() -> check(turret.hands() == SightControl.Hands.GUNNER, "a short press does nothing"))
                .thenExecuteFor(14, () -> {
                    aim(gunner, bradley, one, false, shell);
                    aim(commander, bradley, other, true, shell);
                }).thenExecute(() -> {
                    check(turret.hands() == SightControl.Hands.COMMANDER, "a long one takes the gun, not " + turret.hands());
                    check(turret.gun().rounds(shell) == full[0], "without firing it");
                }).thenExecuteFor(40, () -> {
                    aim(gunner, bradley, one, true, shell);
                    aim(commander, bradley, other, false, shell);
                }).thenExecute(() -> {
                    check(Math.abs(turret.turn() - turn[0]) > 5, "it points where the commander looks, " + turn[0] + " to " + turret.turn());
                    check(turret.gun().rounds(shell) == full[0], "and the gunner cannot fire it");
                    aim(commander, bradley, other, true, shell);
                }).thenIdle(2).thenExecute(() -> check(turret.gun().rounds(shell) == full[0] - 1, "the commander can"))
                .thenExecuteFor(20, () -> aim(gunner, bradley, one, true, shell)).thenExecute(() -> {
                    check(turret.hands() == SightControl.Hands.GUNNER, "back to the gunner, not " + turret.hands());
                    check(turret.gun().rounds(shell) == full[0] - 1, "who must let go of the trigger first, leaving "
                            + (full[0] - turret.gun().rounds(shell)) + " fired");
                }).thenExecuteFor(2, () -> aim(gunner, bradley, one, false, shell))
                .thenExecuteFor(2, () -> aim(gunner, bradley, one, true, shell)).thenIdle(10).thenExecute(() -> {
                    check(turret.gun().rounds(shell) == full[0] - 2, "and can then fire, leaving "
                            + (full[0] - turret.gun().rounds(shell)) + " fired");
                    check(turret.hands() == SightControl.Hands.NOBODY, "nobody is there");
                    aim(commander, bradley, other, false, shell);
                }).thenIdle(2).thenExecute(() -> {
                    check(turret.hands() == SightControl.Hands.COMMANDER, "with no gunner it is the commander's at once");
                    bradley.discard();
                    gunner.discard();
                    commander.discard();
                }).thenSucceed();
    }

    /** What the gunner's own game sends each tick. */
    private static void aim(ServerPlayer gunner, VehicleEntity vehicle, Vec3 at, boolean fire, ShellKind kind) {
        Vec3 way = at.subtract(Conv.mc(turret(vehicle).sight(1.0f)));
        turret(vehicle).hold(gunner, Math.toDegrees(Math.atan2(-way.x, way.z)),
                -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), fire && kind != ShellKind.BULLET,
                fire && kind == ShellKind.BULLET, kind);
    }

    public void vehicleTurretHitsWhatItLooksAt(GameTestHelper helper) {
        floor(helper);
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        VehicleEntity bradley = gunship(helper, gunner);
        VehicleTurret turret = turret(bradley);
        BlockPos mark = new BlockPos(34, 2, 6);
        helper.setBlock(mark.below(), Blocks.STONE);
        helper.setBlock(mark, Blocks.STONE);
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(mark));
        helper.startSequence().thenExecuteAfter(10, () -> {
            check(turret.gun().rounds(ShellKind.EXPLOSIVE) == 0, "a new one comes without shells");
            gunner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.EXPLOSIVE_SHELLS, 3));
            bradley.interact(gunner, InteractionHand.MAIN_HAND, bradley.position());
            bradley.interact(gunner, InteractionHand.MAIN_HAND, bradley.position());
            check(turret.gun().rounds(ShellKind.EXPLOSIVE) == 25 && gunner.getMainHandItem().getCount() == 2, "one box at a time");
            sitAsGunner(gunner, bradley);
        }).thenExecute(() -> {
            for (int i = 0; i < 12; i++) {
                gunner.getCooldowns().tick(); // a player without a real connection does not tick
            }
            gunner.getMainHandItem().use(helper.getLevel(), gunner, InteractionHand.MAIN_HAND);
            check(turret.gun().rounds(ShellKind.EXPLOSIVE) == 50, "loaded from the seat, " + turret.gun().rounds(ShellKind.EXPLOSIVE));
        }).thenExecuteFor(40, () -> aim(gunner, bradley, at, false, ShellKind.EXPLOSIVE)).thenExecute(() -> {
            check(Math.abs(turret.turn() - 90) < 4, "turned to the left, " + turret.turn());
            double range = at.distanceTo(Conv.mc(turret.sight(1.0f)));
            check(Math.abs(turret.range() - range) < 1, "measured " + turret.range() + ", not " + range);
            Vec3 aside = Conv.mc(turret.landing(1.0f)).subtract(at);
            check(Math.abs(aside.y) < 0.12 && Math.abs(aside.z) < 0.12, "and straight at it, not " + aside);
            check(gunner.getX() > bradley.getX() - 0.3 && gunner.getZ() < bradley.getZ() - 0.2, "the gunner turned with it, to "
                    + gunner.position().subtract(bradley.position()));
            helper.assertBlockPresent(Blocks.STONE, mark);
        }).thenExecuteFor(40, () -> aim(gunner, bradley, at, true, ShellKind.EXPLOSIVE)).thenIdle(5).thenExecute(() -> {
            int left = turret.gun().rounds(ShellKind.EXPLOSIVE);
            check(left >= 42 && left <= 44, "two hundred a minute, leaving " + left);
            helper.assertBlockPresent(Blocks.AIR, mark);
            helper.assertBlockPresent(Blocks.OBSIDIAN, new BlockPos(39, 2, 6));
            gunner.discard();
            bradley.discard();
        }).thenSucceed();
    }

    public void vehicleShellsGoThroughAndBurst(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        VehicleEntity bradley = gunship(helper, gunner);
        bradley.fillUp();
        BlockPos planks = new BlockPos(18, 2, 3);
        helper.setBlock(planks, Blocks.OAK_PLANKS);
        Villager hiding = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(19, 1, 3));
        VehicleEntity truck = new VehicleEntity(ModernWarfareRegistries.UTILITY_TRUCK, level, Vehicles.UTILITY_TRUCK);
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(30, 1, 7))), 0.0f);
        level.addFreshEntity(truck);
        Villager driver = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(33, 1, 9));
        int wheel = truck.spec().parts().stream().map(PartSpec::id).toList().indexOf("wheel_front_right");
        Vec3 board = Vec3.atCenterOf(helper.absolutePos(planks));
        helper.startSequence().thenExecuteAfter(15, () -> {
            check(driver.startRiding(truck, true, true) && truck.driverSeat() == driver, "at the wheel");
            sitAsGunner(gunner, bradley);
        }).thenExecuteFor(40, () -> aim(gunner, bradley, board, false, ShellKind.ARMOUR_PIERCING)).thenExecute(() ->
            aim(gunner, bradley, board, true, ShellKind.ARMOUR_PIERCING)
        ).thenIdle(4).thenExecute(() -> {
            check(turret(bradley).gun().rounds(ShellKind.ARMOUR_PIERCING) == 74, "one shot");
            helper.assertBlockPresent(Blocks.OAK_PLANKS, planks);
            check(!hiding.isAlive(), "a plank does not stop it, and it kills");
            hiding.discard();
        }).thenExecuteFor(40, () -> aim(gunner, bradley, part(truck, wheel), false, ShellKind.EXPLOSIVE)).thenExecute(() ->
            aim(gunner, bradley, part(truck, wheel), true, ShellKind.EXPLOSIVE)
        ).thenIdle(4).thenExecute(() -> {
            check(truck.damage().isBroken(wheel), "it bursts the tyre");
            check(truck.damage().health() > 0.5, "one shell does not wreck a truck");
            driver.setHealth(driver.getMaxHealth());
        }).thenIdle(20).thenExecuteFor(20, () -> aim(gunner, bradley, driver.getEyePosition(), false, ShellKind.ARMOUR_PIERCING))
                .thenExecute(() -> aim(gunner, bradley, driver.getEyePosition(), true, ShellKind.ARMOUR_PIERCING))
                .thenIdle(4).thenExecute(() -> {
                    check(!driver.isAlive(), "a door does not stop a shell");
                    check(bradley.damage().health() >= 1, "and the gun does its own vehicle no harm");
                    driver.discard();
                    truck.discard();
                    gunner.discard();
                    bradley.discard();
                }).thenSucceed();
    }

    /** A pillager dies of one explosive shell, and of a short burst from the machine gun, which also bursts tyres. */
    public void vehicleGunsKillAPillager(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        VehicleEntity bradley = gunship(helper, gunner);
        VehicleTurret turret = turret(bradley);
        LivingEntity first = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(30, 1, 3));
        LivingEntity second = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(30, 1, 8));
        VehicleEntity truck = new VehicleEntity(ModernWarfareRegistries.UTILITY_TRUCK, level, Vehicles.UTILITY_TRUCK);
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(22, 1, 9))), 0.0f);
        int wheel = truck.spec().parts().stream().map(PartSpec::id).toList().indexOf("wheel_front_right");
        helper.startSequence().thenExecuteAfter(10, () -> {
            gunner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.MACHINE_GUN_BELT, 1));
            bradley.interact(gunner, InteractionHand.MAIN_HAND, bradley.position());
            check(turret.gun().rounds(ShellKind.BULLET) == 200, "a belt of 200, not " + turret.gun().rounds(ShellKind.BULLET));
            turret.gun().setRounds(ShellKind.EXPLOSIVE, 25);
            gunner.setPos(bradley.position().add(2.2, 0, 1.6));
            check(gunner.startRiding(bradley, true, true) && bradley.seatOf(gunner) == 0, "at the wheel");
            bradley.nextSeat(gunner);
            check(bradley.seatOf(gunner) == 1, "straight to the gunner's seat, not " + bradley.seatOf(gunner));
        }).thenExecuteFor(40, () -> aim(gunner, bradley, first.getBoundingBox().getCenter(), false, ShellKind.EXPLOSIVE))
                .thenExecute(() -> aim(gunner, bradley, first.getBoundingBox().getCenter(), true, ShellKind.EXPLOSIVE))
                .thenIdle(4).thenExecute(() -> {
                    check(turret.gun().rounds(ShellKind.EXPLOSIVE) == 24, "one shell");
                    check(!first.isAlive(), "is enough, not leaving " + first.getHealth());
                    check(second.getHealth() == second.getMaxHealth(), "and no further than it should");
                }).thenExecuteFor(20, () -> aim(gunner, bradley, second.getBoundingBox().getCenter(), false, ShellKind.EXPLOSIVE))
                .thenExecuteFor(10, () -> aim(gunner, bradley, second.getBoundingBox().getCenter(), true, ShellKind.BULLET))
                .thenIdle(8).thenExecute(() -> {
                    int fired = 200 - turret.gun().rounds(ShellKind.BULLET);
                    check(fired >= 5 && fired <= 10, "a short burst, not " + fired);
                    check(turret.gun().rounds(ShellKind.EXPLOSIVE) == 24, "the cannon stayed quiet");
                    check(!second.isAlive(), "a burst kills, not leaving " + second.getHealth());
                    level.addFreshEntity(truck);
                }).thenExecuteFor(30, () -> aim(gunner, bradley, part(truck, wheel), false, ShellKind.EXPLOSIVE))
                .thenExecuteFor(30, () -> aim(gunner, bradley, part(truck, wheel), true, ShellKind.BULLET))
                .thenIdle(5).thenExecute(() -> {
                    check(truck.damage().isBroken(wheel), "bullets burst a tyre");
                    check(truck.damage().health() > 0.7, "but do little to a truck, leaving " + truck.damage().health());
                    truck.discard();
                    gunner.discard();
                    bradley.discard();
                }).thenSucceed();
    }

    /** Shells bounce off the front and go in at the side, and bullets come in through a broken window until it is shuttered. */
    public void vehicleArmourDependsOnTheSide(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        VehicleEntity shooter = gunship(helper, gunner);
        shooter.fillUp();
        VehicleEntity facing = VehicleEntity.create(level, Vehicles.BRADLEY);
        VehicleEntity sideOn = VehicleEntity.create(level, Vehicles.BRADLEY);
        if (facing == null || sideOn == null) {
            throw assertFail("there should be such a vehicle");
        }
        facing.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(24, 1, 6))), 90.0f);
        sideOn.park(facing.position(), 180.0f);
        level.addFreshEntity(facing);
        Villager soldier = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(20, 1, 10));
        int window = sideOn.spec().parts().stream().map(PartSpec::id).toList().indexOf("glass_troop_1");
        double[] left = new double[2];
        helper.startSequence().thenExecuteAfter(15, () -> sitAsGunner(gunner, shooter))
                .thenExecuteFor(40, () -> aim(gunner, shooter, facing.position().add(-3, 1.2, 0), false, ShellKind.ARMOUR_PIERCING))
                .thenExecuteFor(20, () -> aim(gunner, shooter, facing.position().add(-3, 1.2, 0), true, ShellKind.ARMOUR_PIERCING))
                .thenIdle(5).thenExecute(() -> {
                    left[0] = facing.damage().health();
                    facing.discard();
                    level.addFreshEntity(sideOn);
                }).thenExecuteFor(20, () -> aim(gunner, shooter, sideOn.position().add(-1.6, 1.3, 1.7), false, ShellKind.ARMOUR_PIERCING))
                .thenExecuteFor(20, () -> aim(gunner, shooter, sideOn.position().add(-1.6, 1.3, 1.7), true, ShellKind.ARMOUR_PIERCING))
                .thenIdle(5).thenExecute(() -> {
                    left[1] = sideOn.damage().health();
                    check(left[0] < 1 && left[0] > 0.85, "a few in the front do little, leaving " + left[0]);
                    check(1 - left[1] > 2 * (1 - left[0]), "in the side they do much more, leaving " + left[1] + " against " + left[0]);
                    soldier.setPos(sideOn.position().add(-0.5, 0, 4.1));
                    check(soldier.startRiding(sideOn, true, true), "there is room");
                    check(sideOn.seatOf(soldier) == 3, "beside that window, not in seat " + sideOn.seatOf(soldier));
                    left[1] = sideOn.damage().health();
                }).thenExecuteFor(15, () -> aim(gunner, shooter, part(sideOn, window), false, ShellKind.EXPLOSIVE))
                .thenExecuteFor(30, () -> aim(gunner, shooter, part(sideOn, window), true, ShellKind.BULLET))
                .thenIdle(5).thenExecute(() -> {
                    check(sideOn.damage().isBroken(window), "bullets break the glass");
                    check(sideOn.damage().health() == left[1], "but do nothing to the steel");
                    check(!soldier.isAlive(), "and come in through the hole, not leaving " + soldier.getHealth());
                    soldier.discard();
                    sideOn.discard();
                    shooter.discard();
                    gunner.discard();
                }).thenSucceed();
    }

    /** Missiles are loaded by hand from outside, leave one for each pull of the trigger, and go where the gunner looks. */
    public void vehicleMissileFollowsTheCross(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        VehicleEntity shooter = gunship(helper, gunner);
        VehicleTurret turret = turret(shooter);
        VehicleEntity target = VehicleEntity.create(level, Vehicles.BRADLEY);
        TowLauncher tow = turret.tow();
        if (target == null || tow == null) {
            throw assertFail("there should be such a vehicle, with a launcher");
        }
        target.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(32, 1, 7))), 0.0f);
        level.addFreshEntity(target);
        Villager soldier = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(32, 1, 2));
        Vec3 beside = target.position().add(0, 7, -5);
        Vec3 middle = target.position().add(0, 1.3, 0);
        ShellKind kind = ShellKind.MISSILE;
        boolean[] flew = new boolean[1];
        helper.startSequence().thenExecuteAfter(10, () -> {
            soldier.setPos(target.position().add(0.5, 0, -4.1));
            check(soldier.startRiding(target, true, true), "there is room in the back");
            gunner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.TOW_MISSILE, 4));
            shooter.interact(gunner, InteractionHand.MAIN_HAND, shooter.position());
            shooter.interact(gunner, InteractionHand.MAIN_HAND, shooter.position());
            check(turret.gun().rounds(kind) == 1, "they are too heavy to put in two at once");
            for (int i = 0; i < 62; i++) {
                gunner.getCooldowns().tick();
            }
            sitAsGunner(gunner, shooter);
            gunner.getMainHandItem().use(level, gunner, InteractionHand.MAIN_HAND);
            check(turret.gun().rounds(kind) == 1, "the gunner cannot reach the launcher");
            gunner.stopRiding();
            gunner.setPos(shooter.position().add(0.5, 0, -4.1));
            check(gunner.startRiding(shooter, true, true) && shooter.seatOf(gunner) == 3, "in the back, not seat " + shooter.seatOf(gunner));
            gunner.getMainHandItem().use(level, gunner, InteractionHand.MAIN_HAND);
            check(turret.gun().rounds(kind) == 2, "somebody in the back can");
            gunner.stopRiding();
            gunner.setPos(shooter.position().add(3, 0, 0));
            sitAsGunner(gunner, shooter);
        }).thenExecuteFor(5, () -> aim(gunner, shooter, beside, false, kind)).thenExecute(() -> {
            aim(gunner, shooter, beside, true, kind);
            check(!tow.isFolded() && turret.towSnag() == TowLauncher.Snag.SWINGING, "the launcher swings out, not " + turret.towSnag());
        }).thenExecuteFor(60, () -> aim(gunner, shooter, beside, false, kind)).thenExecute(() -> {
            check(turret.gun().rounds(kind) == 2, "nothing leaves before it is out");
            check(turret.towSnag() == TowLauncher.Snag.NONE, "it is ready, not " + turret.towSnag());
        }).thenExecuteFor(5, () -> aim(gunner, shooter, beside, true, kind)).thenExecuteFor(30, () -> {
            flew[0] |= turret.wire() == VehicleTurret.Wire.WHOLE;
            aim(gunner, shooter, middle, true, kind); // it left pointing well over the target and to one side
        }).thenExecute(() -> {
            check(flew[0], "it hangs on its wire");
            check(turret.wire() == VehicleTurret.Wire.NONE, "until it strikes, not " + turret.wire());
            check(target.damage().isBurning() && target.damage().health() < 0.1, "one is enough, not leaving " + target.damage().health());
            check(!target.damage().isWreck() && soldier.isAlive(), "but there is time to get out, with " + soldier.getHealth() + " left");
            soldier.discard();
            check(turret.gun().rounds(kind) == 1, "and one pull lets go one missile, leaving " + turret.gun().rounds(kind));
            check(shooter.damage().health() >= 1, "it does its own vehicle no harm, leaving " + shooter.damage().health());
            target.discard();
        }).thenExecuteFor(20, () -> aim(gunner, shooter, beside, false, kind))
                .thenExecuteFor(3, () -> aim(gunner, shooter, beside, true, kind)).thenExecute(() ->
                    check(turret.wire() == VehicleTurret.Wire.WHOLE, "the second is away, not " + turret.wire())
                ).thenIdle(8).thenExecute(() -> {
                    check(turret.wire() == VehicleTurret.Wire.CUT, "with nobody at the sight it is lost, not " + turret.wire());
                    check(turret.gun().rounds(kind) == 0, "the launcher is empty");
                }).thenIdle(45).thenExecute(() -> {
                    check(tow.isFolded(), "it folds away by itself");
                    check(turret.wire() == VehicleTurret.Wire.NONE, "and the missile has come down");
                    shooter.discard();
                    gunner.discard();
                }).thenSucceed();
    }

    private static Vec3 part(VehicleEntity vehicle, int part) {
        return Conv.mc(vehicle.state().toWorld(vehicle.spec().parts().get(part).box().middle()));
    }

    /** One round at a time, faster with a loader. A dart goes through a wall and whoever is behind it; the other round wrecks a Bradley. */
    public void vehicleTankGunIsLoadedByHand(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        ServerPlayer loader = GameTestFixtures.connectedPlayer(helper);
        gunship(helper, gunner).discard(); // only for the wall at the end
        VehicleEntity tank = VehicleEntity.create(level, Vehicles.LEOPARD);
        VehicleEntity target = VehicleEntity.create(level, Vehicles.BRADLEY);
        if (tank == null || target == null) {
            throw assertFail("there should be such vehicles");
        }
        tank.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        level.addFreshEntity(tank);
        target.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(33, 1, 6))), 0.0f);
        level.addFreshEntity(target);
        loader.setPos(gunner.position());
        for (int y = 1; y <= 2; y++) {
            helper.setBlock(new BlockPos(22, y, 2), Blocks.BRICKS);
            helper.setBlock(new BlockPos(23, y, 2), Blocks.BRICKS);
        }
        Villager hiding = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(26, 1, 1));
        VehicleTurret turret = turret(tank);
        Vec3 wall = Vec3.atCenterOf(helper.absolutePos(new BlockPos(22, 2, 2)));
        Vec3 side = target.position().add(0, 1.3, 0);
        double[] seen = new double[2];
        helper.startSequence().thenExecuteAfter(5, () -> {
            gunner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.EXPLOSIVE_SHELLS, 1));
            tank.interact(gunner, InteractionHand.MAIN_HAND, tank.position());
            check(gunner.getMainHandItem().getCount() == 1, "an autocannon's shells do not fit");
            gunner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.SABOT_ROUND, 1));
            tank.interact(gunner, InteractionHand.MAIN_HAND, tank.position());
            check(turret.gun().rounds(ShellKind.SABOT) == 1 && gunner.getMainHandItem().isEmpty(), "in it goes");
            turret.gun().setRounds(ShellKind.HEAT, 3);
        }).thenIdle(20).thenExecute(() -> {
            check(turret.gun().loaded() == 0, "nobody is aboard to load it");
            sitAsGunner(gunner, tank);
            sit(loader, tank, 3);
        }).thenExecuteFor(20, () -> aim(gunner, tank, wall, false, ShellKind.SABOT)).thenExecute(() -> seen[0] = turret.gun().loaded())
                .thenExecuteFor(20, () -> {
                    aim(gunner, tank, wall, true, ShellKind.SABOT);
                    turret.load(loader);
                }).thenExecute(() -> {
                    seen[1] = turret.gun().loaded() - seen[0];
                    check(seen[0] > 0.08 && seen[1] > 1.8 * seen[0], "a loader helps: " + seen[0] + " then " + seen[1]);
                    check(turret.gun().rounds(ShellKind.SABOT) == 1, "the trigger does nothing until it is loaded");
                }).thenExecuteFor(70, () -> {
                    aim(gunner, tank, wall, false, ShellKind.SABOT);
                    turret.load(loader);
                }).thenExecute(() -> {
                    check(turret.gun().loaded() == 1, "loaded, not " + turret.gun().loaded());
                    aim(gunner, tank, wall, true, ShellKind.SABOT);
                }).thenExecuteFor(4, () -> seen[0] = Math.max(seen[0], tank.state().spin().length())).thenExecute(() -> {
                    check(turret.gun().rounds(ShellKind.SABOT) == 0, "one round");
                    check(!hiding.isAlive(), "two walls do not stop a dart");
                    helper.assertBlockPresent(Blocks.AIR, new BlockPos(22, 2, 2));
                    check(tank.state().velocity().length() > 0.02 || tank.state().spin().length() > 0.02, "firing rocks even a tank");
                    check(tank.damage().health() >= 1, "but does it no harm");
                }).thenExecuteFor(120, () -> {
                    aim(gunner, tank, side, false, ShellKind.HEAT);
                    turret.load(loader);
                }).thenExecute(() -> aim(gunner, tank, side, true, ShellKind.HEAT)).thenIdle(6).thenExecute(() -> {
                    check(turret.gun().rounds(ShellKind.HEAT) == 2, "one HEAT round");
                    check(target.damage().isBurning(), "it is as good as finished, at " + target.damage().health());
                    hiding.discard();
                    gunner.discard();
                    loader.discard();
                    target.discard();
                    tank.discard();
                }).thenSucceed();
    }

    /** The switches on the panels: only for whoever sits there, and not while the gun is in somebody's hands. */
    public void vehiclePanelSwitchesWork(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        check(Cockpit.of(Vehicles.LEOPARD).isPresent(), "the mod should carry the layout of its panels");
        VehicleEntity tank = VehicleEntity.create(level, Vehicles.LEOPARD);
        if (tank == null) {
            throw assertFail("there should be such a vehicle");
        }
        tank.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        level.addFreshEntity(tank);
        VehicleTurret turret = turret(tank);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        ServerPlayer other = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(tank.position().add(-4, 0, 0));
        other.setPos(tank.position().add(4, 0, 0));
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            turret.gun().setRounds(ShellKind.HEAT, 5);
            turret.gun().setRounds(ShellKind.SABOT, 5);
            sit(crew, tank, 0);
            ShellKind was = turret.gun().chosen();
            tank.work(crew, VehiclePayloads.Control.SHELLS);
            check(turret.gun().chosen() == was, "not from the driver's seat");
            tank.work(crew, VehiclePayloads.Control.HEADLIGHTS);
            check(tank.isLit(), "lamps on");
            sit(crew, tank, 1);
            tank.work(crew, VehiclePayloads.Control.HEADLIGHTS);
            check(tank.isLit(), "the lamps are the driver's");
            tank.work(crew, VehiclePayloads.Control.SHELLS);
            check(turret.gun().chosen() != was, "the next kind");
            sit(other, tank, 2);
        }).thenExecuteFor(40, () -> turret.hold(crew, tank.getYRot() + 60, 0, false, false, turret.gun().chosen())).thenExecute(() -> {
            check(Math.abs(turret.turn()) > 20, "turned aside, not " + turret.turn());
            ShellKind was = turret.gun().chosen();
            tank.work(other, VehiclePayloads.Control.SHELLS);
            tank.work(other, VehiclePayloads.Control.STOW);
            check(turret.gun().chosen() == was, "the gunner has it");
        }).thenIdle(10).thenExecute(() -> {
            check(Math.abs(turret.turn()) > 20, "and it stays there");
            tank.work(other, VehiclePayloads.Control.STOW);
        }).thenIdle(110).thenExecute(() -> {
            check(Math.abs(turret.turn()) < 0.2, "back to the front, not " + turret.turn());
            crew.discard();
            other.discard();
            tank.discard();
        }).thenSucceed();
    }

    /** The buttons under the launcher's screen: only for the gunner, and nothing goes without a target. */
    public void vehicleLauncherButtonsWork(GameTestHelper helper) {
        floor(helper);
        check(Cockpit.of(Vehicles.HIMARS).isPresent(), "the mod should carry the layout of its panels");
        VehicleEntity himars = VehicleEntity.create(helper.getLevel(), Vehicles.HIMARS);
        if (himars == null) {
            throw assertFail("there should be such a vehicle");
        }
        himars.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        himars.fillUp();
        helper.getLevel().addFreshEntity(himars);
        VehicleLauncher launcher = launcher(himars);
        launcher.rack().setPod(PodKind.ROCKETS, PodKind.ROCKETS.full());
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(himars.position().add(4, 0, 4));
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            sit(crew, himars, 1);
            himars.work(crew, VehiclePayloads.Control.LAY);
            himars.work(crew, VehiclePayloads.Control.FIRE);
            check(!launcher.rack().isLaying() && !launcher.rack().isFiring(), "nowhere to aim yet");
            launcher.aimAt(crew, (int) himars.getX() + 100, (int) himars.getZ() + 300);
            sit(crew, himars, 0);
            himars.work(crew, VehiclePayloads.Control.LAY);
            check(!launcher.rack().isLaying(), "not from the driver's seat");
            sit(crew, himars, 1);
            himars.work(crew, VehiclePayloads.Control.LAY);
            check(launcher.rack().isLaying(), "off it goes");
        }).thenWaitUntil(() -> check(launcher.snag() == RocketLauncher.Snag.NONE, "it should be on target by now")).thenExecute(() -> {
            check(launcher.rack().raise() > 40, "it points up steeply");
            himars.work(crew, VehiclePayloads.Control.STOW);
        }).thenWaitUntil(() -> check(!launcher.rack().isLaying() && launcher.rack().raise() < 0.1, "it should be down again")).thenExecute(() -> {
            check(launcher.rack().rockets() == PodKind.ROCKETS.tubes().size(), "and none has gone");
            crew.discard();
            himars.discard();
        }).thenSucceed();
    }

    /** The LARS's gunner rides on the turntable: from there the jacks go down, the launcher turns and a rocket leaves. */
    public void vehicleTurntableButtonsWork(GameTestHelper helper) {
        floor(helper);
        VehicleEntity lars = VehicleEntity.create(helper.getLevel(), Vehicles.LARS);
        if (lars == null) {
            throw assertFail("there should be such a vehicle");
        }
        lars.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        lars.fillUp();
        helper.getLevel().addFreshEntity(lars);
        VehicleLauncher launcher = launcher(lars);
        launcher.rack().setLoaded(0, true);
        launcher.rack().setLoaded(35, true);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(lars.position().add(4, 0, 4));
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            launcher.aimAt(crew, (int) lars.getX() + 500, (int) lars.getZ() + 900);
            sit(crew, lars, 1);
            lars.work(crew, VehiclePayloads.Control.JACKS);
            check(!launcher.rack().jacksWanted(), "not from the commander's seat");
            sit(crew, lars, 2);
            lars.work(crew, VehiclePayloads.Control.FIRE);
            check(!launcher.rack().isFiring(), "not with the jacks up");
            lars.work(crew, VehiclePayloads.Control.JACKS);
            check(launcher.rack().jacksWanted(), "down they go");
            lars.work(crew, VehiclePayloads.Control.LAY);
            check(launcher.rack().isLaying(), "and round it turns");
        }).thenWaitUntil(() -> check(launcher.snag() == RocketLauncher.Snag.NONE, "it should be ready by now")).thenExecute(() -> {
            check(launcher.rack().turn() > 20, "it points to the left, not " + launcher.rack().turn());
            lars.work(crew, VehiclePayloads.Control.FIRE);
        }).thenWaitUntil(() -> check(launcher.rack().rockets() == 1, "one rocket should have gone")).thenExecute(() -> {
            lars.work(crew, VehiclePayloads.Control.JACKS);
            check(!launcher.rack().jacksWanted(), "and up again");
            crew.discard();
            lars.discard();
        }).thenSucceed();
    }

    /** The buttons under the howitzer's screen: only for the gunner, and nothing goes without a target. */
    public void vehicleHowitzerButtonsWork(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        VehicleEntity gun = VehicleEntity.create(level, Vehicles.PZH);
        if (gun == null) {
            throw assertFail("there should be such a vehicle");
        }
        gun.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        level.addFreshEntity(gun);
        VehicleTurret turret = turret(gun);
        FireControl control = gun.fireControl();
        if (control == null) {
            throw assertFail("it should shoot at places on the map");
        }
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(gun.position().add(-4, 0, 0));
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            turret.gun().setRounds(ShellKind.HOWITZER, 5);
            sit(crew, gun, 1);
            gun.work(crew, VehiclePayloads.Control.LAY);
            gun.work(crew, VehiclePayloads.Control.FIRE);
            check(gun.aim().size() < 4, "nowhere to aim yet");
            control.aimAt(crew, (int) gun.getX() - 500, (int) gun.getZ() + 500);
            sit(crew, gun, 0);
            gun.work(crew, VehiclePayloads.Control.LAY);
        }).thenIdle(20).thenExecute(() -> {
            check(Math.abs(turret.turn()) < 1, "not from the driver's seat");
            // From the muzzle, which is some way ahead of the vehicle's middle
            check(gun.aim().size() > 3 && Math.abs(gun.aim().get(3) - 699) < 5, "the panel should show the range, not " + gun.aim());
            sit(crew, gun, 1);
            gun.work(crew, VehiclePayloads.Control.LAY);
        }).thenWaitUntil(() -> check(control.snag() == RocketLauncher.Snag.NONE, "it should be on target and loaded by now, not " + control.snag())).thenExecute(() -> {
            check(Math.abs(turret.turn()) > 30 && turret.raise(1) > 20, "turned aside and raised");
            gun.work(crew, VehiclePayloads.Control.FIRE);
        }).thenWaitUntil(() -> check(turret.gun().rounds(ShellKind.HOWITZER) == 4, "a shell should go")).thenExecute(() -> {
            level.getEntitiesOfClass(BallisticMissileEntity.class, gun.getBoundingBox().inflate(40)).forEach(Entity::discard);
            gun.work(crew, VehiclePayloads.Control.STOW);
        }).thenWaitUntil(() -> check(Math.abs(turret.turn()) < 0.2 && turret.raise(1) < 0.2, "it should be back at the front")).thenExecute(() -> {
            check(turret.gun().rounds(ShellKind.HOWITZER) == 4, "only one went");
            crew.discard();
            gun.discard();
        }).thenSucceed();
    }

    /** Magnesium thermite goes in beside the explosive shells, and one person can change over and fire it from the tablet. */
    public void vehicleHowitzerChangesShells(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        VehicleEntity gun = VehicleEntity.create(level, Vehicles.PZH);
        if (gun == null) {
            throw assertFail("there should be such a vehicle");
        }
        gun.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        level.addFreshEntity(gun);
        VehicleTurret turret = turret(gun);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(gun.position().add(-4, 0, 0));
        BlockPos target = gun.blockPosition().offset(-500, 0, 500);
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.HOWITZER_INCENDIARY_SHELL, 2));
            gun.interact(crew, InteractionHand.MAIN_HAND, gun.position());
            check(turret.gun().rounds(ShellKind.THERMITE) == 1 && turret.gun().rounds(ShellKind.HOWITZER) == 0, "in it goes, in its own rack");
            turret.gun().setRounds(ShellKind.THERMITE, 3);
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET));
            gun.interact(crew, InteractionHand.MAIN_HAND, gun.position());
            CommsSlotContainer.setTabletItem(crew, crew.getMainHandItem().copy());
            crew.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            sit(crew, gun, 1);
            FirePayloads.Status first = FirePayloads.answer(crew, ask(Order.TARGET, target));
            check(first.round() == Filling.EXPLOSIVE && first.rockets() == 0 && first.snag() == RocketLauncher.Snag.EMPTY, "explosive shells are chosen first, and there are none");
            FirePayloads.Status changed = FirePayloads.answer(crew, ask(Order.CHANGE_ROUND, target));
            check(changed.round() == Filling.INCENDIARY && changed.rockets() == 3 && changed.tubes() == 12, "now the other kind, not " + changed);
            FirePayloads.answer(crew, ask(Order.LAY, target));
        }).thenWaitUntil(() -> check(FirePayloads.answer(crew, ask(Order.ASK, target)).snag() == RocketLauncher.Snag.NONE, "still not ready"))
                .thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ONE, target)))
                // At once, before it flies out of the land that is loaded
                .thenWaitUntil(() -> {
                    List<BallisticMissileEntity> shells = level.getEntitiesOfClass(BallisticMissileEntity.class, gun.getBoundingBox().inflate(40));
                    check(shells.size() == 1 && shells.getFirst().clientFilling() == Filling.INCENDIARY && !shells.getFirst().isClientMortarRound()
                            && !shells.getFirst().isClientTacticalMissile(), "one shell that looks like what it is, not " + shells);
                    shells.forEach(Entity::discard);
                }).thenExecute(() -> {
                    check(turret.gun().rounds(ShellKind.THERMITE) == 2, "out of its own rack");
                    gun.work(crew, VehiclePayloads.Control.SHELLS);
                    check(turret.gun().chosen() == ShellKind.MINES, "the switch goes on to the mines");
                    for (ShellKind next : List.of(ShellKind.SMOKE, ShellKind.ILLUMINATION, ShellKind.HOWITZER)) {
                        gun.work(crew, VehiclePayloads.Control.SHELLS);
                        check(turret.gun().chosen() == next, "through the others and back to the first, not " + turret.gun().chosen());
                    }
                    crew.discard();
                    gun.discard();
                }).thenSucceed();
    }

    /** Loaded through its door, then aimed and fired from the tablet, first once and then so that all land together. */
    public void vehicleHowitzerFiresFromTheMap(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        VehicleEntity gun = VehicleEntity.create(level, Vehicles.PZH);
        if (gun == null) {
            throw assertFail("there should be such a vehicle");
        }
        gun.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        level.addFreshEntity(gun);
        VehicleTurret turret = turret(gun);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        ServerPlayer loader = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(gun.position().add(-4, 0, 0));
        loader.setPos(gun.position().add(4, 0, 0));
        BlockPos target = gun.blockPosition().offset(700, 0, -500);
        List<Double> landings = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        Runnable watch = () -> {
            // No further, or it would find what other tests have fired
            for (BallisticMissileEntity shell : level.getEntitiesOfClass(BallisticMissileEntity.class, gun.getBoundingBox().inflate(40))) {
                if (seen.add(shell.missionId())) {
                    Vec3 way = shell.position().subtract(gun.position());
                    check(way.x > 0 && way.z < 0, "off towards the target, not " + way);
                    double speed = shell.getDeltaMovement().length() * 20;
                    double up = shell.getDeltaMovement().y * 20;
                    check(speed > 60 && speed < 170, "as fast as a shell: " + speed);
                    landings.add(level.getGameTime() + 2 * up / 9.81 * 20);
                }
                shell.discard();
            }
        };
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.SABOT_ROUND, 1));
            gun.interact(crew, InteractionHand.MAIN_HAND, gun.position());
            check(crew.getMainHandItem().getCount() == 1, "a tank's round does not fit");
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.HOWITZER_SHELL, 2));
            gun.interact(crew, InteractionHand.MAIN_HAND, gun.position());
            check(turret.gun().rounds(ShellKind.HOWITZER) == 1, "in it goes");
            turret.gun().setRounds(ShellKind.HOWITZER, 12);
            crew.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET));
            gun.interact(crew, InteractionHand.MAIN_HAND, gun.position());
            CommsSlotContainer.setTabletItem(crew, crew.getMainHandItem().copy());
            crew.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            FirePayloads.Status near = FirePayloads.answer(crew, ask(Order.TARGET, gun.blockPosition().offset(60, 0, 0)));
            check(near.howitzer() && near.problem() == Problem.TOO_NEAR, "too near, not " + near.problem());
            check(FirePayloads.answer(crew, ask(Order.TARGET, gun.blockPosition().offset(5000, 0, 0))).problem() == Problem.TOO_FAR, "too far");
            FirePayloads.Status aimed = FirePayloads.answer(crew, ask(Order.TARGET, target));
            check(aimed.problem() == Problem.NONE && aimed.range() > 800 && aimed.snag() == RocketLauncher.Snag.UNMANNED, "nobody inside, not " + aimed);
            sit(crew, gun, 1);
            FirePayloads.answer(crew, ask(Order.LAY, target));
        }).thenWaitUntil(() -> check(FirePayloads.answer(crew, ask(Order.ASK, target)).snag() == RocketLauncher.Snag.NONE, "still "
                + turret.howitzer().snag())).thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ONE, target)))
                .thenExecuteFor(6, watch).thenIdle(110).thenExecuteFor(20, watch).thenExecute(() -> {
                    check(landings.size() == 1 && turret.gun().rounds(ShellKind.HOWITZER) == 11, "FIRE 1 means one, not " + landings.size());
                    check(gun.damage().isUnhurt(), "its own gun does it no harm");
                    landings.clear();
                    sit(loader, gun, 3);
                    check(FirePayloads.answer(crew, ask(Order.FIRE_TOGETHER, target)).firing(), "it should start");
                }).thenExecuteFor(460, () -> {
                    turret.load(loader);
                    watch.run();
                }).thenExecute(() -> {
                    check(landings.size() >= 3, "several, not " + landings.size());
                    double first = landings.getFirst();
                    check(landings.stream().allMatch(at -> Math.abs(at - first) < 16), "together: " + landings);
                    check(!turret.howitzer().isFiring(), "and then it stops");
                    landings.clear();
                    FirePayloads.answer(crew, ask(Order.LAY, target));
                    turret.gun().setRounds(ShellKind.HOWITZER, 12);
                }).thenIdle(80).thenExecute(() -> check(FirePayloads.answer(crew, ask(Order.FIRE_ALL, target)).firing(), "it should go on firing"))
                .thenExecuteFor(200, () -> {
                    turret.load(loader);
                    watch.run();
                }).thenExecute(() -> {
                    check(landings.size() >= 2, "one after the other, not " + landings.size());
                    check(!FirePayloads.answer(crew, ask(Order.STOP, target)).firing(), "until told to stop");
                    gun.push(new Vec3(0, 0, gun.spec().mass() * 6), gun.position().add(0, 1, 0));
                }).thenIdle(3).thenExecute(() -> {
                    check(turret.howitzer().snag() == RocketLauncher.Snag.DRIVING, "not while it moves");
                    crew.discard();
                    loader.discard();
                    gun.discard();
                }).thenSucceed();
    }

    /** A tank fells a tree that a truck would stop at, and leaves a log cabin alone. */
    public void vehicleTankFellsATree(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        BlockPos trunk = START.offset(9, 0, 0);
        BlockPos cabin = START.offset(9, 0, 5);
        for (int y = 0; y < 6; y++) {
            helper.setBlock(trunk.above(y), Blocks.OAK_LOG);
        }
        for (BlockPos leaf : BlockPos.betweenClosed(trunk.offset(-1, 4, -1), trunk.offset(1, 6, 1))) {
            if (level.getBlockState(helper.absolutePos(leaf)).isAir()) {
                helper.setBlock(leaf, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, Math.clamp(leaf.distManhattan(trunk.atY(leaf.getY())), 1, 2)));
            }
        }
        helper.setBlock(cabin, Blocks.OAK_LOG);
        helper.setBlock(cabin.above(), Blocks.OAK_LOG);
        helper.setBlock(cabin.above(2), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        VehicleEntity tank = VehicleEntity.create(level, Vehicles.LEOPARD);
        if (tank == null) {
            throw assertFail("there should be such a vehicle");
        }
        tank.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), -90.0f);
        level.addFreshEntity(tank);
        boolean[] fell = new boolean[1];
        helper.startSequence().thenExecuteAfter(20, () -> tank.push(new Vec3(Vehicles.LEOPARD.mass() * 14, 0, 0), tank.position().add(0, 1.05, 0)))
                .thenExecuteFor(60, () -> fell[0] |= !level.getEntitiesOfClass(FallingTreeEntity.class, tank.getBoundingBox().inflate(20)).isEmpty())
                .thenIdle(40).thenExecute(() -> {
                    check(fell[0], "it goes over in one piece");
                    for (int y = 0; y < 6; y++) {
                        helper.assertBlockPresent(Blocks.AIR, trunk.above(y));
                    }
                    helper.assertBlockPresent(Blocks.OAK_LOG, cabin.above());
                    int logs = level.getEntitiesOfClass(ItemEntity.class, tank.getBoundingBox().inflate(20)).stream()
                            .filter(e -> e.getItem().is(Items.OAK_LOG)).mapToInt(e -> e.getItem().getCount()).sum();
                    check(logs == 6, "its six logs lie there, not " + logs);
                    double went = tank.getX() - helper.absolutePos(START).getX();
                    check(went > 5.5, "it drives on: " + went);
                    check(tank.damage().health() >= 1, "unhurt");
                    tank.discard();
                }).thenSucceed();
    }

    /** Its crane fetches a pod, then swaps it for another, leaving the first on the ground. */
    public void vehicleCraneSwapsPods(GameTestHelper helper) {
        floor(helper);
        VehicleEntity himars = VehicleEntity.create(helper.getLevel(), Vehicles.HIMARS);
        if (himars == null) {
            throw assertFail("there should be such a vehicle");
        }
        himars.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        himars.fillUp();
        helper.getLevel().addFreshEntity(himars);
        VehicleLauncher launcher = launcher(himars);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(himars.position().add(4, 0, 4));
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    check(launcher.craneUse() == VehicleLauncher.CraneUse.NONE && "no_pod".equals(launcher.workCrane()),
                            "there is nothing to fetch yet");
                    layPod(helper, himars, PodKind.ROCKETS, 0b111, new Vec3(-4.4, 0, -1.5));
                    check(launcher.craneUse() == VehicleLauncher.CraneUse.LOAD, "a pod to its right is in reach");
                    check(launcher.workCrane() == null && himars.isBraced(), "off it goes, and it cannot drive");
                })
                .thenWaitUntil(() -> check(!launcher.rack().isCraneBusy() && launcher.rack().pod() == PodKind.ROCKETS,
                        "it should have the pod by now"))
                .thenExecute(() -> {
                    check(launcher.rack().fullTubes() == 0b111, "with the same three rockets in it");
                    check(pods(himars).isEmpty(), "and none left on the ground");
                    layPod(helper, himars, PodKind.MISSILE, 1, new Vec3(-4.4, 0, -1.5));
                    check(launcher.craneUse() == VehicleLauncher.CraneUse.SWAP && launcher.workCrane() == null, "swap");
                })
                .thenWaitUntil(() -> check(!launcher.rack().isCraneBusy() && launcher.rack().pod() == PodKind.MISSILE,
                        "it should have swapped them by now"))
                .thenExecute(() -> {
                    List<RocketPodEntity> left = pods(himars);
                    check(left.size() == 1 && left.getFirst().kind() == PodKind.ROCKETS && left.getFirst().full() == 0b111,
                            "the old pod should be on the ground");
                    check(himars.damage().isUnhurt(), "the crane should not have hurt the truck");
                    crew.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    crew.setShiftKeyDown(true);
                    left.getFirst().interact(crew, InteractionHand.MAIN_HAND, left.getFirst().position());
                    check(left.getFirst().isRemoved() && crew.getInventory().contains(
                            stack -> stack.is(ModernWarfareRegistries.ROCKET_POD)), "picked up");
                    himars.discard();
                })
                .thenSucceed();
    }

    /** A guided rocket and a missile both come down where the tablet says, out where no land is loaded. */
    public void vehicleHitsWhatItAimsAt(GameTestHelper helper) {
        floor(helper);
        VehicleEntity himars = VehicleEntity.create(helper.getLevel(), Vehicles.HIMARS);
        if (himars == null) {
            throw assertFail("there should be such a vehicle");
        }
        himars.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), 0.0f);
        himars.fillUp();
        helper.getLevel().addFreshEntity(himars);
        VehicleLauncher launcher = launcher(himars);
        ServerPlayer crew = GameTestFixtures.connectedPlayer(helper);
        crew.setPos(himars.position().add(4, 0, 4));
        ItemStack tablet = new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET);
        crew.setItemInHand(InteractionHand.MAIN_HAND, tablet);
        BlockPos target = himars.blockPosition().offset(-300, 0, 240);
        // The invisible wall around every test is in the way
        BlockPos.betweenClosed(himars.blockPosition().offset(-24, 1, -3), himars.blockPosition().offset(2, 40, 24))
                .forEach(at -> {
                    if (helper.getLevel().getBlockState(at).is(Blocks.BARRIER)) {
                        helper.getLevel().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                    }
                });
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    himars.interact(crew, InteractionHand.MAIN_HAND, himars.position());
                    CommsSlotContainer.setTabletItem(crew, crew.getMainHandItem().copy());
                    launcher.rack().setPod(PodKind.ROCKETS, 0b1);
                    check(FirePayloads.answer(crew, ask(Order.FIRE_ALL, target)).snag() == RocketLauncher.Snag.NO_TARGET,
                            "nowhere to go yet");
                    check(FirePayloads.answer(crew, ask(Order.TARGET, target)).snag() == RocketLauncher.Snag.OFF_AIM, "off aim");
                    FirePayloads.answer(crew, ask(Order.LAY, target));
                })
                .thenWaitUntil(() -> check(FirePayloads.answer(crew, ask(Order.ASK, target)).snag() == RocketLauncher.Snag.NONE,
                        "it should be ready by now"))
                .thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ONE, target)))
                .thenWaitUntil(() -> landedNear(crew, target, 1))
                .thenExecute(() -> {
                    launcher.rack().setPod(PodKind.MISSILE, 1);
                    FirePayloads.answer(crew, ask(Order.TARGET, target));
                    FirePayloads.answer(crew, ask(Order.LAY, target));
                })
                .thenWaitUntil(() -> check(FirePayloads.answer(crew, ask(Order.ASK, target)).snag() == RocketLauncher.Snag.NONE,
                        "it should be ready again"))
                .thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ALL, target)))
                .thenWaitUntil(() -> landedNear(crew, target, 2))
                .thenExecute(() -> {
                    launcher.rack().setPod(PodKind.TUNGSTEN, 0b1);
                    FirePayloads.answer(crew, ask(Order.TARGET, target));
                    FirePayloads.answer(crew, ask(Order.LAY, target));
                })
                .thenWaitUntil(() -> check(FirePayloads.answer(crew, ask(Order.ASK, target)).snag() == RocketLauncher.Snag.NONE,
                        "it should be ready a third time"))
                .thenExecute(() -> FirePayloads.answer(crew, ask(Order.FIRE_ALL, target)))
                .thenWaitUntil(() -> landedNear(crew, target, 3))
                .thenExecute(() -> {
                    check(launcher.rack().rockets() == 0 && launcher.rack().pod() == PodKind.TUNGSTEN, "an empty pod left aboard");
                    check(himars.damage().isUnhurt(), "its own fire should not hurt it");
                    himars.discard();
                })
                .thenSucceed();
    }

    private static void landedNear(ServerPlayer crew, BlockPos target, int count) {
        List<BlockPos> hits = FirePayloads.answer(crew, ask(Order.ASK, target)).hits();
        check(hits.size() == count, "still in the air: " + hits.size() + " of " + count + " down, " + crew.level().getEntitiesOfClass(
                BallisticMissileEntity.class, new AABB(target).inflate(600, 2000, 600)).stream().map(Entity::position).toList());
        BlockPos hit = hits.getLast();
        double off = Math.hypot(hit.getX() - target.getX(), hit.getZ() - target.getZ());
        check(off < 6, "it landed " + off + " blocks off");
    }

    private static void layPod(GameTestHelper helper, VehicleEntity vehicle, PodKind kind, int full, Vec3 at) {
        RocketPodEntity pod = new RocketPodEntity(ModernWarfareRegistries.ROCKET_POD_ENTITY, helper.getLevel());
        pod.fill(kind, full);
        pod.layAt(vehicle.position().add(at), 0);
        helper.getLevel().addFreshEntity(pod);
    }

    private static List<RocketPodEntity> pods(VehicleEntity vehicle) {
        return vehicle.level().getEntitiesOfClass(RocketPodEntity.class, vehicle.getBoundingBox().inflate(6));
    }

    /** The gunner's own controls, and why nobody should stand behind it. */
    public void vehicleLauncherBurnsWhoeverStandsBehind(GameTestHelper helper) {
        floor(helper);
        VehicleEntity lars = lars(helper);
        RocketLauncher rack = launcher(lars).rack();
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        gunner.setPos(lars.position().add(2, 0, -2.6));
        rack.setLoaded(0, true);
        CommsSlotContainer.setTabletItem(gunner, new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET));
        Husk[] behind = new Husk[1]; // other tests nearby have husks too
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    lars.interact(gunner, InteractionHand.MAIN_HAND, lars.position());
                    while (gunner.getVehicle() == lars && lars.seatOf(gunner) != rack.spec().gunner()) {
                        int seat = lars.seatOf(gunner);
                        lars.nextSeat(gunner);
                        check(lars.seatOf(gunner) != seat, "stuck in seat " + seat);
                    }
                    check(lars.seatOf(gunner) == rack.spec().gunner(), "in the gunner's seat");
                    check(FirePayloads.answer(gunner, ask(Order.ASK, BlockPos.ZERO)).link() == Link.OK,
                            "sitting in it should pair the tablet they wear");
                    launcher(lars).setJacks(true);
                })
                .thenExecuteFor(60, () -> launcher(lars).hold(gunner, 0, 1, false))
                .thenIdle(20)
                .thenExecute(() -> {
                    check(rack.raise() > 10 && Math.abs(rack.turn()) < 0.1, "the key should raise it, to " + rack.raise());
                    rack.layOn(0, 20);
                })
                .thenWaitUntil(() -> check(launcher(lars).snag() == RocketLauncher.Snag.NONE, "still " + launcher(lars).snag()))
                .thenExecute(() -> {
                    var husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 1));
                    husk.setPos(lars.position().add(0.8, 0, -5.2));
                    behind[0] = husk;
                    launcher(lars).hold(gunner, 0, 0, true);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    launcher(lars).hold(gunner, 0, 0, false);
                    helper.getLevel().getEntitiesOfClass(BallisticMissileEntity.class, lars.getBoundingBox().inflate(25))
                            .forEach(Entity::discard);
                    check(rack.rockets() == 0, "the trigger should fire it");
                    Husk husk = behind[0];
                    check(husk.getHealth() < husk.getMaxHealth(), "the flames should reach whoever is behind, at "
                            + husk.position().subtract(lars.position()) + " with the rack at " + rack.turn() + ", " + rack.raise());
                    husk.discard();
                    gunner.stopRiding();
                    lars.discard();
                })
                .thenSucceed();
    }

    private static FirePayloads.Ask ask(Order order, BlockPos at) {
        return new FirePayloads.Ask(order, at.getX(), at.getZ());
    }

    /** One coal generator makes half of what the work needs, so it goes in bursts. */
    public void vehicleBayRunsOffAGenerator(GameTestHelper helper) {
        floor(helper);
        BlockPos desk = new BlockPos(3, 1, 6);
        BlockPos generator = new BlockPos(3, 1, 9);
        helper.setBlock(desk, ModernWarfareRegistries.VEHICLE_BAY);
        helper.setBlock(generator, ModernEngineeringRegistries.COAL_GENERATOR);
        GameTestFixtures.connectPower(helper, generator, desk);
        ((CoalGeneratorBlockEntity) GameTestFixtures.blockEntity(helper, generator)).fuelContainer().setItem(0, new ItemStack(Items.COAL, 16));
        VehicleBayBlockEntity bay = (VehicleBayBlockEntity) GameTestFixtures.blockEntity(helper, desk);
        bay.needPowerForTesting();
        bay.mark(zone(helper, new BlockPos(6, 0, 4), new BlockPos(13, 0, 8)), 0);
        fill(bay);
        helper.succeedWhen(() -> {
            bay.start(null);
            check(bay.job().isRunning() && bay.job().done() > 40, "it should be working by now: " + bay.snag()
                    + ", " + bay.powerStored() + " E");
            bay.cancel();
        });
    }
}
