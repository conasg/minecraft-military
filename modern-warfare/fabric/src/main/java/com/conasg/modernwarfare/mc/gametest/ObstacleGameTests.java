package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.obstacle.BarbedWire;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.obstacle.BarbedWireBlock;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** Barbed wire and tank traps in the world. */
public final class ObstacleGameTests {

    private static final BlockPos START = new BlockPos(6, 1, 6);
    private static final int ROW = 14;

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 1; x <= 40; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static VehicleEntity drive(GameTestHelper helper, VehicleSpec spec) {
        VehicleEntity vehicle = VehicleEntity.create(helper.getLevel(), spec);
        if (vehicle == null) {
            throw assertFail("there should be such a vehicle");
        }
        vehicle.park(Vec3.atBottomCenterOf(helper.absolutePos(START)), -90.0f);
        helper.getLevel().addFreshEntity(vehicle);
        helper.runAfterDelay(25, () -> vehicle.push(new Vec3(spec.mass() * 17, 0, 0), vehicle.position().add(0, 0.95, 0)));
        return vehicle;
    }

    private static void row(GameTestHelper helper, Block block, int apart) {
        for (int z = 1; z <= 11; z += apart) {
            helper.setBlock(new BlockPos(ROW, 1, z), block);
        }
    }

    private static double past(GameTestHelper helper, VehicleEntity vehicle) {
        return vehicle.getX() - helper.absolutePos(new BlockPos(ROW, 1, 6)).getX();
    }

    /** One use lays a stretch of it, over a step in the ground too, and uses up as much. */
    public void wireIsLaidInARow(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(new BlockPos(6, 1, 4), Blocks.STONE);
        ServerPlayer player = GameTestFixtures.connectedPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(2.5, 1, 4.5)));
        Vec3 ahead = helper.absoluteVec(new Vec3(9, 1, 4.5)).subtract(helper.absoluteVec(new Vec3(2, 1, 4.5)));
        player.setYRot((float) Math.toDegrees(Math.atan2(-ahead.x, ahead.z)));
        ItemStack stack = new ItemStack(ModernWarfareRegistries.BARBED_WIRE_ITEM, 7);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(helper.absoluteVec(new Vec3(4.5, 1, 4.5)), Direction.UP, helper.absolutePos(new BlockPos(4, 0, 4)), false)));
        check(stack.getCount() == 7 - BarbedWire.STRETCH, "it should use five, and leave " + stack.getCount());
        for (int x = 4; x <= 8; x++) {
            helper.assertBlockPresent(ModernWarfareRegistries.BARBED_WIRE, new BlockPos(x, x == 6 ? 2 : 1, 4));
        }
        player.discard();
        helper.setBlock(new BlockPos(5, 0, 4), Blocks.AIR);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 1, 4));
        helper.succeed();
    }

    /** Shears give the wire back. Without them it is lost. */
    public void onlyShearsGiveWireBack(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(4, 1, 4));
        for (ItemStack tool : List.of(new ItemStack(Items.SHEARS), ItemStack.EMPTY, new ItemStack(Items.IRON_PICKAXE))) {
            int dropped = Block.getDrops(ModernWarfareRegistries.BARBED_WIRE.defaultBlockState(),
                    helper.getLevel(), pos, null, null, tool).size();
            check(dropped == (tool.is(Items.SHEARS) ? 1 : 0), tool + " should not give back " + dropped);
        }
        helper.succeed();
    }

    /** Whoever struggles is held up and bleeds. Whoever stands still does not. */
    public void wireCutsWhoeverMoves(GameTestHelper helper) {
        floor(helper);
        for (int x = 4; x <= 8; x++) {
            helper.setBlock(new BlockPos(x, 1, 4), ModernWarfareRegistries.BARBED_WIRE);
        }
        Pig still = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(8, 1, 4));
        Pig caught = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 1, 4));
        Pig free = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 1, 8));
        double from = caught.getX();
        for (int tick = 15; tick < 45; tick++) {
            helper.runAfterDelay(tick, () -> {
                caught.setDeltaMovement(0.12, caught.getDeltaMovement().y, 0);
                free.setDeltaMovement(0.12, free.getDeltaMovement().y, 0);
            });
        }
        helper.runAfterDelay(46, () -> {
            check(caught.getHealth() < caught.getMaxHealth(), "it should be cut");
            check(caught.getX() - from < (free.getX() - from) * 0.5, "it should be held up: " + (caught.getX() - from) + " against " + (free.getX() - from));
            check(still.getHealth() >= still.getMaxHealth(), "standing still should not hurt");
            helper.succeed();
        });
    }

    /** A lorry gets through on burst tyres. */
    public void wireBurstsTyres(GameTestHelper helper) {
        floor(helper);
        row(helper, ModernWarfareRegistries.BARBED_WIRE, 1);
        VehicleEntity truck = drive(helper, Vehicles.UTILITY_TRUCK);
        helper.runAfterDelay(90, () -> {
            check(past(helper, truck) > 0, "it should get through, not stop at " + past(helper, truck));
            check(Integer.bitCount(truck.damage().flatWheels()) >= 2, "tyres should burst: " + truck.damage().flatWheels());
            check(truck.damage().health() > 0.7, "and nothing much else: " + truck.damage().health());
            check(helper.getBlockState(new BlockPos(ROW, 1, 6)).getValue(BarbedWireBlock.FLAT), "the wire should be flat");
            check(!helper.getBlockState(new BlockPos(ROW, 1, 1)).getValue(BarbedWireBlock.FLAT), "but not beside it");
            truck.discard();
            helper.succeed();
        });
    }

    /** A tank does not mind the wire. */
    public void tankRollsOverWire(GameTestHelper helper) {
        floor(helper);
        row(helper, ModernWarfareRegistries.BARBED_WIRE, 1);
        VehicleEntity tank = drive(helper, Vehicles.LEOPARD);
        helper.runAfterDelay(90, () -> {
            check(past(helper, tank) > -2, "it should get there, not stop at " + past(helper, tank));
            check(tank.damage().isUnhurt(), "nothing should happen to it");
            check(helper.getBlockState(new BlockPos(ROW, 1, 6)).getValue(BarbedWireBlock.FLAT), "the wire should be flat");
            tank.discard();
            helper.succeed();
        });
    }

    /** Even a tank at full speed stays in front of them. */
    public void trapsStopATank(GameTestHelper helper) {
        floor(helper);
        row(helper, ModernWarfareRegistries.STEEL_HEDGEHOG, 2);
        VehicleEntity tank = drive(helper, Vehicles.LEOPARD);
        helper.runAfterDelay(90, () -> {
            check(past(helper, tank) < -2, "it should stay in front of them, not get to " + past(helper, tank));
            check(past(helper, tank) > -6, "but reach them: " + past(helper, tank));
            helper.assertBlockPresent(ModernWarfareRegistries.STEEL_HEDGEHOG, new BlockPos(ROW, 1, 5));
            tank.discard();
            helper.succeed();
        });
    }

    /** A hand grenade does nothing to a trap. C4 beside it does, and clears the wire too. */
    public void chargesClearObstacles(GameTestHelper helper) {
        floor(helper);
        BlockPos steel = new BlockPos(6, 1, 3);
        BlockPos tooth = new BlockPos(6, 1, 9);
        BlockPos wire = new BlockPos(6, 1, 5);
        BlockPos far = new BlockPos(16, 1, 6);
        helper.setBlock(steel, ModernWarfareRegistries.STEEL_HEDGEHOG);
        helper.setBlock(tooth, ModernWarfareRegistries.DRAGONS_TOOTH);
        helper.setBlock(wire, ModernWarfareRegistries.BARBED_WIRE);
        helper.setBlock(far, ModernWarfareRegistries.BARBED_WIRE);
        for (BlockPos trap : new BlockPos[] {steel, tooth}) {
            Vec3 beside = helper.absoluteVec(Vec3.atBottomCenterOf(trap).add(-1, 0.1, 0));
            OverpressureBridge.detonateGrenade(helper.getLevel(), beside.x, beside.y, beside.z);
        }
        OverpressureEngine.awaitPendingSolvers(5_000L);
        helper.runAfterDelay(40, () -> {
            helper.assertBlockPresent(ModernWarfareRegistries.STEEL_HEDGEHOG, steel);
            helper.assertBlockPresent(ModernWarfareRegistries.DRAGONS_TOOTH, tooth);
            for (BlockPos trap : new BlockPos[] {steel, tooth}) {
                Vec3 beside = helper.absoluteVec(Vec3.atBottomCenterOf(trap).add(-0.7, 0.1, 0));
                OverpressureBridge.detonateCharge(helper.getLevel(), beside.x, beside.y, beside.z, 2.5);
            }
            OverpressureEngine.awaitPendingSolvers(5_000L);
        });
        helper.runAfterDelay(90, () -> {
            helper.assertBlockPresent(Blocks.AIR, steel);
            helper.assertBlockPresent(Blocks.AIR, tooth);
            helper.assertBlockPresent(Blocks.AIR, wire);
            helper.assertBlockPresent(ModernWarfareRegistries.BARBED_WIRE, far);
            helper.succeed();
        });
    }

    private static void wall(GameTestHelper helper, int x, Block block) {
        for (int z = 2; z <= 10; z++) {
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(new BlockPos(x, y, z), block);
            }
        }
    }

    /** Wood and glass hardly slow a tank, and cobblestone gives way once. The rest of each wall stays up. */
    public void tankGoesThroughWalls(GameTestHelper helper) {
        floor(helper);
        wall(helper, 13, Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(13, 2, 6), Blocks.GLASS);
        wall(helper, 17, Blocks.COBBLESTONE);
        BlockPos chest = new BlockPos(15, 1, 6);
        helper.setBlock(chest, Blocks.CHEST);
        helper.getBlockEntity(chest, ChestBlockEntity.class).setItem(0, new ItemStack(Items.DIAMOND));
        VehicleEntity tank = drive(helper, Vehicles.LEOPARD);
        helper.runAfterDelay(110, () -> {
            for (int x : new int[] {13, 17}) {
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, 6));
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 2, 6));
            }
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(13, 1, 2));
            helper.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(17, 1, 10));
            var dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(4));
            check(dropped.stream().anyMatch(each -> each.getItem().is(Items.DIAMOND)), "what was in the chest should lie there");
            check(dropped.stream().noneMatch(each -> each.getItem().is(Items.COBBLESTONE)), "the wall should be rubble");
            check(tank.damage().health() > 0.95, "it should not be harmed: " + tank.damage().health());
            check(Math.abs(tank.getY() - helper.absolutePos(START).getY()) < 0.3, "it should stay on the ground");
            tank.discard();
            helper.succeed();
        });
    }

    /** Neither stone bricks nor cobblestone two blocks thick give way, and a truck goes through none of it. */
    public void thickWallsStopATank(GameTestHelper helper) {
        floor(helper);
        wall(helper, 14, Blocks.COBBLESTONE);
        wall(helper, 15, Blocks.COBBLESTONE);
        VehicleEntity tank = drive(helper, Vehicles.LEOPARD);
        helper.startSequence().thenIdle(90).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(14, 1, 6));
            check(past(helper, tank) < -2, "it should stop, not get to " + past(helper, tank));
            tank.discard();
            wall(helper, 14, Blocks.STONE_BRICKS);
            wall(helper, 15, Blocks.AIR);
        }).thenExecuteAfter(2, () -> drive(helper, Vehicles.LEOPARD)).thenIdle(90).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(14, 1, 6));
            vehicles(helper);
            wall(helper, 14, Blocks.OAK_PLANKS);
        }).thenExecuteAfter(2, () -> drive(helper, Vehicles.UTILITY_TRUCK)).thenIdle(90).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(14, 1, 6));
            vehicles(helper);
        }).thenSucceed();
    }

    private static void vehicles(GameTestHelper helper) {
        helper.getLevel().getEntitiesOfClass(VehicleEntity.class, helper.getBounds().inflate(4)).forEach(VehicleEntity::discard);
    }

    /** Planks one block high are a step or a bridge, which must bear the tank and not break under it. */
    public void tankDrivesOverPlanks(GameTestHelper helper) {
        floor(helper);
        for (int x = 14; x <= 24; x++) {
            for (int z = 2; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.OAK_PLANKS);
            }
        }
        VehicleEntity tank = drive(helper, Vehicles.LEOPARD);
        helper.runAfterDelay(90, () -> {
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(14, 1, 6));
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(16, 1, 5));
            check(tank.getY() - helper.absolutePos(START).getY() > 0.3, "it should have driven up on them: " + tank.getY());
            tank.discard();
            helper.succeed();
        });
    }
}
