package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import com.conasg.modernwarfare.core.charge.Burial;
import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** Mines, Claymores and C4 in the world. */
public final class ChargeGameTests {

    private static final int SIZE = 8;

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    private static void floor(GameTestHelper helper, Block block) {
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                helper.setBlock(new BlockPos(x, 0, z), block);
            }
        }
    }

    private static ServerPlayer player(GameTestHelper helper, double x, double z) {
        ServerPlayer player = GameTestFixtures.connectedPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(x, 1, z)));
        return player;
    }

    /** Uses an item on the side of a block, as a click would. */
    private static void place(GameTestHelper helper, ServerPlayer player, Item item, Vec3 at, Direction side, BlockPos block) {
        ItemStack stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 where = helper.absoluteVec(at);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(where, side, helper.absolutePos(block), false)));
        check(stack.isEmpty(), "it should have left the hand");
    }

    private static List<ChargeEntity> charges(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ChargeEntity.class, helper.getBounds().inflate(2));
    }

    private static void use(ServerPlayer player, ItemStack held, ChargeEntity charge) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        charge.interact(player, InteractionHand.MAIN_HAND, charge.position());
    }

    private static VehicleEntity park(GameTestHelper helper, VehicleSpec spec) {
        VehicleEntity vehicle = VehicleEntity.create(helper.getLevel(), spec);
        if (vehicle == null) {
            throw assertFail("there should be such a vehicle");
        }
        vehicle.park(helper.absoluteVec(new Vec3(4, 1, 4)), 0.0f);
        helper.getLevel().addFreshEntity(vehicle);
        return vehicle;
    }

    /** The small one goes off under somebody once it is armed. The big one does not mind them. */
    public void minesFeelFeet(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        ServerPlayer player = player(helper, 4.5, 4.5);
        place(helper, player, ModernWarfareRegistries.ANTI_PERSONNEL_MINE, new Vec3(1.5, 1, 1.5), Direction.UP, new BlockPos(1, 0, 1));
        place(helper, player, ModernWarfareRegistries.ANTI_TANK_MINE, new Vec3(6.5, 1, 6.5), Direction.UP, new BlockPos(6, 0, 6));
        player.discard();
        Pig small = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 1, 1));
        Pig big = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(6, 1, 6));
        helper.startSequence().thenIdle(50).thenExecute(() -> check(small.isAlive() && charges(helper).size() == 2, "not armed yet"))
                .thenWaitUntil(() -> check(!small.isAlive(), "it should go off")).thenIdle(20).thenExecute(() -> {
                    check(big.isAlive() && charges(helper).size() == 1, "nobody on foot sets off the big one");
                    helper.assertBlockPresent(Blocks.STONE, new BlockPos(1, 0, 3));
                    charges(helper).forEach(ChargeEntity::discard);
                }).thenSucceed();
    }

    /** Side by side they go off one after another. Whatever lies further off stays. */
    public void minesSetEachOtherOff(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        ChargeEntity[] small = new ChargeEntity[4];
        for (int i = 0; i < small.length; i++) {
            small[i] = lay(helper, ChargeKind.ANTI_PERSONNEL_MINE, 0.5 + i, 0.5);
        }
        ChargeEntity spaced = lay(helper, ChargeKind.ANTI_PERSONNEL_MINE, 5.5, 0.5);
        ChargeEntity[] big = {lay(helper, ChargeKind.ANTI_TANK_MINE, 0.5, 7.5), lay(helper, ChargeKind.ANTI_TANK_MINE, 2.0, 7.5)};
        ChargeEntity far = lay(helper, ChargeKind.ANTI_TANK_MINE, 5.5, 7.5);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            shoot(helper, small[0]);
        }).thenIdle(2).thenExecute(() -> check(small[0].isRemoved() && !small[3].isRemoved(), "not all at once")).thenIdle(28).thenExecute(() -> {
            for (ChargeEntity each : small) {
                check(each.isRemoved(), "the row of small ones should go off");
            }
            check(!spaced.isRemoved(), "two blocks off it should stay");
            check(!big[0].isRemoved(), "the big ones are too far off");
            shoot(helper, big[0]);
        }).thenIdle(30).thenExecute(() -> {
            check(big[0].isRemoved() && big[1].isRemoved(), "both big ones should go off");
            check(!far.isRemoved(), "more than three blocks off it should stay");
            charges(helper).forEach(ChargeEntity::discard);
        }).thenSucceed();
    }

    private static ChargeEntity lay(GameTestHelper helper, ChargeKind kind, double x, double z) {
        return ChargeEntity.lay(helper.getLevel(), kind, helper.absoluteVec(new Vec3(x, 1, z)), new Vec3(0, 1, 0), null);
    }

    private static void shoot(GameTestHelper helper, ChargeEntity charge) {
        Arrow arrow = new Arrow(EntityTypes.ARROW, helper.getLevel());
        charge.hurtServer(helper.getLevel(), helper.getLevel().damageSources().arrow(arrow, null), 5);
    }

    /** A wheel sets it off and is gone after. */
    public void tankMineStopsAVehicle(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        VehicleEntity truck = park(helper, Vehicles.UTILITY_TRUCK);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            Vec3 middle = Conv.mc(truck.state().toWorld(com.conasg.modernwarfare.core.math.Vec3.ZERO));
            ChargeEntity.lay(helper.getLevel(), ChargeKind.ANTI_TANK_MINE, new Vec3(middle.x, helper.absoluteVec(new Vec3(0, 1, 0)).y, middle.z), new Vec3(0, 1, 0), null);
        }).thenIdle(70).thenExecute(() -> {
            check(charges(helper).size() == 1, "between the wheels nothing touches it");
            check(truck.damage().isUnhurt(), "and nothing happens");
            charges(helper).forEach(ChargeEntity::discard);
            Vec3 wheel = Conv.mc(truck.state().toWorld(Vehicles.UTILITY_TRUCK.wheels().getFirst().hub()));
            ChargeEntity.lay(helper.getLevel(), ChargeKind.ANTI_TANK_MINE, new Vec3(wheel.x, helper.absoluteVec(new Vec3(0, 1, 0)).y, wheel.z), new Vec3(0, 1, 0), null);
        }).thenWaitUntil(() -> check(!charges(helper).isEmpty(), "it should be there")).thenWaitUntil(() -> check(charges(helper).isEmpty(), "it should go off")).thenExecute(() -> {
            check((truck.damage().flatWheels() & 1) == 1, "that wheel should be gone");
            check(truck.damage().health() < 0.35, "and most of the truck: " + truck.damage().health());
            truck.discard();
        }).thenSucceed();
    }

    /** A shovel digs it in, but not into stone. Sneaking with an empty hand takes it back. */
    public void minesAreBuriedAndPickedUp(GameTestHelper helper) {
        floor(helper, Blocks.DIRT);
        helper.setBlock(new BlockPos(6, 0, 4), Blocks.STONE);
        ServerPlayer player = player(helper, 4.5, 2.5);
        place(helper, player, ModernWarfareRegistries.ANTI_TANK_MINE, new Vec3(3.5, 1, 4.5), Direction.UP, new BlockPos(3, 0, 4));
        place(helper, player, ModernWarfareRegistries.ANTI_PERSONNEL_MINE, new Vec3(6.5, 1, 4.5), Direction.UP, new BlockPos(6, 0, 4));
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            ChargeEntity soft = charges(helper).stream().filter(each -> each.kind() == ChargeKind.ANTI_TANK_MINE).findFirst().orElseThrow();
            ChargeEntity hard = charges(helper).stream().filter(each -> each.kind() == ChargeKind.ANTI_PERSONNEL_MINE).findFirst().orElseThrow();
            ItemStack shovel = new ItemStack(Items.IRON_SHOVEL);
            for (int i = 0; i < 6; i++) {
                use(player, shovel, soft);
                use(player, shovel, hard);
            }
            check(soft.depth() == Burial.DEEPEST && hard.depth() == 0, "in the dirt but not in the stone: " + soft.depth() + ", " + hard.depth());
            use(player, ItemStack.EMPTY, soft);
            check(!soft.isRemoved(), "not without sneaking");
            player.setShiftKeyDown(true);
            use(player, ItemStack.EMPTY, soft);
            check(soft.isRemoved() && player.getInventory().countItem(ModernWarfareRegistries.ANTI_TANK_MINE) == 1, "it should be in the bag");
            use(player, ItemStack.EMPTY, hard);
            player.discard();
        }).thenSucceed();
    }

    /** Somebody in the wire sets it off; it kills in front and spares behind. */
    public void claymoreTripsAndSprays(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        Vec3 from = helper.absoluteVec(new Vec3(4.5, 1, 3.5));
        Vec3 ahead = helper.absoluteVec(new Vec3(4.5, 1, 7.5)).subtract(from);
        ServerPlayer player = player(helper, 4.5, 1.5);
        player.setYRot((float) Math.toDegrees(Math.atan2(-ahead.x, ahead.z)));
        ChargeEntity mine = ChargeEntity.lay(helper.getLevel(), ChargeKind.CLAYMORE, from, new Vec3(0, 1, 0), player);
        use(player, new ItemStack(Items.STRING), mine);
        check(mine.wire() > 2, "there should be a wire, not " + mine.wire());
        player.discard();
        Pig behind = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 1, 0));
        Pig[] front = new Pig[1];
        helper.startSequence().thenIdle(75).thenExecute(() -> {
            check(!mine.isRemoved(), "nobody is in the wire yet");
            front[0] = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 1, 6));
        }).thenWaitUntil(() -> check(mine.isRemoved() && !front[0].isAlive(), "it should go off and kill"))
                .thenIdle(5).thenExecute(() -> check(behind.isAlive(), "whoever is behind it should live")).thenSucceed();
    }

    /** It sticks to walls, and only its owner's detonator sets it off, all of it at once. */
    public void c4BlowsAHole(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        for (int x = 0; x < SIZE; x++) {
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(new BlockPos(x, y, 5), Blocks.COBBLESTONE);
            }
        }
        ServerPlayer owner = player(helper, 1.5, 1.5);
        ServerPlayer other = player(helper, 6.5, 1.5);
        Direction side = Direction.getApproximateNearest(helper.absoluteVec(new Vec3(4, 1, 3)).subtract(helper.absoluteVec(new Vec3(4, 1, 5))));
        place(helper, owner, ModernWarfareRegistries.C4, new Vec3(4.1, 2.2, 5), side, new BlockPos(4, 2, 5));
        place(helper, owner, ModernWarfareRegistries.C4, new Vec3(4.9, 2.2, 5), side, new BlockPos(4, 2, 5));
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            check(charges(helper).size() == 2, "both should stick there, not " + charges(helper).size());
            ItemStack detonator = new ItemStack(ModernWarfareRegistries.DETONATOR);
            other.setItemInHand(InteractionHand.MAIN_HAND, detonator);
            detonator.use(helper.getLevel(), other, InteractionHand.MAIN_HAND);
            check(charges(helper).size() == 2, "it is not theirs");
            owner.setItemInHand(InteractionHand.MAIN_HAND, detonator);
            owner.setPos(owner.position().add(0, 12, 0));
            other.discard();
            detonator.use(helper.getLevel(), owner, InteractionHand.MAIN_HAND);
            check(charges(helper).isEmpty(), "all should go off");
            owner.discard();
            OverpressureEngine.awaitPendingSolvers(5_000L);
        }).thenWaitUntil(() -> helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 2, 5))).thenSucceed();
    }

    /** Stuck to a vehicle it rides along and tears it open. */
    public void c4SticksToAVehicle(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        VehicleEntity truck = park(helper, Vehicles.UTILITY_TRUCK);
        ServerPlayer player = player(helper, 0.5, 4.5);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            Vec3 middle = Conv.mc(truck.state().toWorld(Vehicles.UTILITY_TRUCK.bounds().middle()));
            Vec3 left = Conv.mc(truck.state().rotation().rotate(new com.conasg.modernwarfare.core.math.Vec3(1, 0, 0)));
            player.setPos(middle.add(left.scale(3)).add(0, -1.6, 0));
            player.lookAt(EntityAnchorArgument.Anchor.EYES, middle.add(0, -0.5, 0));
            ItemStack stack = new ItemStack(ModernWarfareRegistries.C4);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            truck.interact(player, InteractionHand.MAIN_HAND, truck.position());
            check(stack.isEmpty() && !player.isPassenger(), "it should stick, and nobody climb in");
        }).thenIdle(2).thenExecute(() -> {
            check(charges(helper).size() == 1, "one should be on it");
            Vec3 before = charges(helper).getFirst().position();
            truck.push(new Vec3(0, 0, 9000), truck.position().add(0, 0.8, 0));
            check(charges(helper).getFirst().vehicle() == truck && before.distanceTo(truck.position()) < 5, "it belongs to it");
        }).thenIdle(20).thenExecute(() -> {
            ChargeEntity charge = charges(helper).getFirst();
            check(charge.position().distanceTo(Conv.mc(truck.state().toWorld(Conv.core(charge.spot())))) < 0.3, "it should ride along");
            ItemStack detonator = new ItemStack(ModernWarfareRegistries.DETONATOR);
            player.setItemInHand(InteractionHand.MAIN_HAND, detonator);
            detonator.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            check(truck.damage().isBurning(), "it should burn: " + truck.damage().health());
            player.discard();
            truck.discard();
        }).thenSucceed();
    }

    private static List<ChargeEntity> scattered(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ChargeEntity.class, helper.getBounds().inflate(14, 40, 14), mine -> mine.kind() == ChargeKind.SCATTERED_MINE);
    }

    /** A row of cows right under it, one walled in with stone, and a window. */
    public void tungstenStrikesWhoeverIsInTheOpen(GameTestHelper helper) {
        floor(helper, Blocks.STONE);
        java.util.List<net.minecraft.world.entity.LivingEntity> open = new java.util.ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            open.add(helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(i, 1, 1)));
        }
        BlockPos safe = new BlockPos(2, 1, 5);
        for (BlockPos at : BlockPos.betweenClosed(safe.offset(-1, 0, -1), safe.offset(1, 2, 1))) {
            if (!at.equals(safe) && !at.equals(safe.above())) {
                helper.setBlock(at, Blocks.STONE);
            }
        }
        var hidden = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.COW, safe);
        BlockPos pane = new BlockPos(6, 3, 6);
        helper.setBlock(pane, Blocks.GLASS);
        Vec3 burst = helper.absoluteVec(new Vec3(4.5, 10, 4.5));
        com.conasg.modernwarfare.mc.ImpactEffects.apply(helper.getLevel(), com.conasg.modernwarfare.core.warhead.ImpactReport.tungsten(Conv.core(burst),
                com.conasg.modernwarfare.core.warhead.TungstenWarhead.ROCKET.kilograms(), com.conasg.modernwarfare.core.math.Vec3.ZERO));
        helper.runAfterDelay(5, () -> {
            long alive = open.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).count();
            if (alive > 2) {
                throw assertFail(alive + " of eight got away right under it");
            }
            if (!hidden.isAlive()) {
                throw assertFail("stone should have been cover");
            }
            helper.assertBlockNotPresent(Blocks.GLASS, pane);
            helper.assertBlockPresent(Blocks.STONE, safe.above(2));
            helper.succeed();
        });
    }

    /** All come down, lie there, and only go once their time is up. */
    public void shellScattersMines(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 burst = helper.absoluteVec(new Vec3(4, 20, 4));
        helper.startSequence().thenIdle(5).thenExecute(() -> com.conasg.modernwarfare.mc.ImpactEffects.apply(level,
                com.conasg.modernwarfare.core.warhead.ImpactReport.mines(Conv.core(burst), 2, 5, new com.conasg.modernwarfare.core.math.Vec3(60, -60, 0))))
                .thenIdle(70).thenExecute(() -> {
                    List<ChargeEntity> mines = scattered(helper);
                    check(mines.size() == 5 && mines.stream().allMatch(Entity::onGround), "five on the ground, not " + mines);
                    check(mines.stream().allMatch(mine -> mine.position().subtract(burst).horizontalDistance() < 3.5), "right below where it opened: " + mines);
                    ServerPlayer player = GameTestFixtures.connectedPlayer(helper);
                    player.setShiftKeyDown(true);
                    mines.getFirst().interact(player, InteractionHand.MAIN_HAND, mines.getFirst().position());
                    check(!mines.getFirst().isRemoved() && player.getInventory().isEmpty(), "nobody picks one up");
                    player.discard();
                }).thenIdle(50).thenExecute(() -> {
                    List<ChargeEntity> mines = scattered(helper);
                    OverpressureBridge.detonateCharge(level, mines.getFirst().getX(), mines.getFirst().getY() + 1, mines.getFirst().getZ(), 3);
                }).thenIdle(30).thenExecute(() -> {
                    check(scattered(helper).size() < 5, "once armed, an explosion clears them");
                    scattered(helper).forEach(Entity::discard);
                    ChargeEntity.scatter(level, burst.add(0, -12, 0), Vec3.ZERO, level.getGameTime() + 60);
                }).thenIdle(50).thenExecute(() -> {
                    check(scattered(helper).size() == 1, "still there");
                    // As when the world is closed and opened again
                    ChargeEntity before = scattered(helper).getFirst();
                    var saved = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
                    before.saveWithoutId(saved);
                    before.discard();
                    ChargeEntity after = ChargeEntity.scatter(level, before.position(), Vec3.ZERO, Long.MAX_VALUE);
                    after.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
                    check(after.kind() == ChargeKind.SCATTERED_MINE, "still the same kind");
                })
                .thenIdle(20).thenExecute(() -> check(scattered(helper).isEmpty(), "its time is up")).thenSucceed();
    }

    /** One that comes down on a vehicle rolls off it, and one under a track goes off. */
    public void scatteredMineStopsATank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        VehicleEntity tank = VehicleEntity.create(level, Vehicles.BRADLEY);
        if (tank == null) {
            throw assertFail("there should be such a vehicle");
        }
        tank.park(helper.absoluteVec(new Vec3(4, 1, 4)), 0.0f);
        level.addFreshEntity(tank);
        long late = level.getGameTime() + 4000;
        ChargeEntity[] mine = new ChargeEntity[1];
        helper.startSequence().thenIdle(15).thenExecute(() -> mine[0] = ChargeEntity.scatter(level, tank.position().add(0, 9, 0), Vec3.ZERO, late))
                .thenIdle(50).thenExecute(() -> {
                    check(!mine[0].isRemoved() && mine[0].getY() > tank.getY() + 1, "it should be stopped by the roof, not at " + (mine[0].getY() - tank.getY()));
                    check(tank.damage().isUnhurt(), "and do nothing there");
                    mine[0].discard();
                    var wheel = tank.state().toWorld(tank.spec().wheels().getFirst().hub());
                    mine[0] = ChargeEntity.scatter(level, new Vec3(wheel.x(), tank.getY() + 0.02, wheel.z()), Vec3.ZERO, late);
                }).thenIdle(30).thenExecute(() -> check(!mine[0].isRemoved(), "not armed yet"))
                .thenIdle(60).thenExecute(() -> {
                    check(mine[0].isRemoved() && !tank.damage().isUnhurt(), "it should go off under the track");
                    tank.discard();
                }).thenSucceed();
    }
}
