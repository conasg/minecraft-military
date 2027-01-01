package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.grenade.FlashbangStun;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.api.OverpressureQueries;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** Hand grenades in the world. */
public final class GrenadeGameTests {

    private static final int SIZE = 8;

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    /** From the middle of the arena to its wall, two blocks high. */
    private static void wall(GameTestHelper helper, int x) {
        for (int z = 0; z < SIZE; z++) {
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            }
        }
    }

    private static GrenadeEntity put(GameTestHelper helper, GrenadeKind kind, double x, double z) {
        return GrenadeEntity.launch(helper.getLevel(), kind, helper.absoluteVec(new Vec3(x, 1.1, z)), Vec3.ZERO, null);
    }

    private static List<GrenadeEntity> grenades(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(GrenadeEntity.class, helper.getBounds().inflate(4));
    }

    /** Held and let go it leaves the hand; only tapped it does not. It comes back off a wall. */
    public void grenadeIsThrown(GameTestHelper helper) {
        floor(helper);
        wall(helper, 6);
        ServerLevel level = helper.getLevel();
        ServerPlayer player = GameTestFixtures.connectedPlayer(helper);
        Vec3 stands = helper.absoluteVec(new Vec3(1.5, 1, 4.5));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(stands);
        Vec3 way = helper.absoluteVec(new Vec3(6, 1, 4.5)).subtract(stands);
        player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        player.setXRot(0);
        ItemStack stack = new ItemStack(ModernWarfareRegistries.SMOKE_GRENADE_ITEM, 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        GrenadeEntity[] thrown = new GrenadeEntity[1];
        double[] farthest = {0};
        helper.onEachTick(() -> {
            if (thrown[0] != null) {
                farthest[0] = Math.max(farthest[0], thrown[0].position().subtract(stands).horizontalDistance());
            }
        });
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            player.setPos(stands);
            check(stack.getItem().use(level, player, InteractionHand.MAIN_HAND).consumesAction() && player.isUsingItem(), "it should be held back");
            stack.getItem().releaseUsing(stack, level, player, 72000 - 2);
            check(stack.getCount() == 3 && grenades(helper).isEmpty(), "a tap should not throw it");
            stack.getItem().releaseUsing(stack, level, player, 72000 - 22);
            player.stopUsingItem();
            check(stack.getCount() == 2, "one should have left the hand, not " + (3 - stack.getCount()));
        }).thenIdle(1).thenExecute(() -> {
            check(grenades(helper).size() == 1, "one should be on its way, not " + grenades(helper).size());
            thrown[0] = grenades(helper).getFirst();
        }).thenIdle(24).thenExecute(() -> {
            double now = thrown[0].position().subtract(stands).horizontalDistance();
            check(farthest[0] > 4 && farthest[0] < 4.6, "it should reach the wall and no farther, not " + farthest[0]);
            check(now < farthest[0] - 0.5, "it should come back off the wall, not lie at " + now);
            thrown[0].discard();
            player.discard();
        }).thenSucceed();
    }

    /** Splinters kill in the open, and a wall stops them. */
    public void fragGrenadeKillsInTheOpen(GameTestHelper helper) {
        floor(helper);
        wall(helper, 5);
        Pig open = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 1, 4));
        Pig covered = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(7, 1, 4));
        put(helper, GrenadeKind.FRAG, 3.5, 4.5);
        helper.startSequence().thenIdle(70).thenExecute(() -> check(open.isAlive() && open.getHealth() >= open.getMaxHealth(), "the fuse is not through yet"))
                .thenIdle(14).thenExecute(() -> OverpressureEngine.awaitPendingSolvers(5_000L))
                .thenWaitUntil(() -> check(!open.isAlive(), "it should be dead, not at " + open.getHealth()))
                .thenExecute(() -> {
                    check(covered.isAlive(), "the wall should have saved this one");
                    helper.assertBlockPresent(Blocks.STONE, new BlockPos(5, 1, 0));
                }).thenSucceed();
    }

    /** Whoever sees it stands there blinded; behind a wall they hardly notice, and it passes. */
    public void flashbangStunsMobs(GameTestHelper helper) {
        floor(helper);
        wall(helper, 5);
        helper.setBlock(new BlockPos(1, 5, 4), Blocks.STONE);
        // Husks, as an ordinary zombie that steps out from under the roof burns in the sun
        Husk open = helper.spawn(EntityTypes.HUSK, new BlockPos(1, 1, 4));
        Husk covered = helper.spawn(EntityTypes.HUSK, new BlockPos(7, 1, 4));
        GrenadeEntity grenade = put(helper, GrenadeKind.FLASHBANG, 3.5, 4.5);
        open.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, grenade.position());
        Vec3[] stood = new Vec3[1];
        helper.startSequence().thenWaitUntil(() -> check(grenade.isRemoved(), "it should go off")).thenExecute(() -> {
            check(FlashbangStun.isStunned(open), "it saw that");
            check(open.getHealth() >= open.getMaxHealth(), "it should not wound");
        }).thenIdle(10).thenExecute(() -> stood[0] = open.position()).thenIdle(25).thenExecute(() -> {
            check(FlashbangStun.isStunned(open) && open.position().distanceTo(stood[0]) < 0.05, "it should stand still");
            check(!FlashbangStun.isStunned(covered), "through the wall it should be over by now");
        }).thenWaitUntil(() -> check(!FlashbangStun.isStunned(open), "it should come round")).thenSucceed();
    }

    /** It sets the ground alight, lights it again when it is put out, and burns away in the end. */
    public void incendiaryGrenadeKeepsBurning(GameTestHelper helper) {
        floor(helper);
        BlockPos under = new BlockPos(3, 1, 4);
        Pig near = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 5));
        GrenadeEntity grenade = put(helper, GrenadeKind.INCENDIARY, 3.5, 4.5);
        helper.startSequence().thenIdle(50).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.FIRE, under);
            check(near.isOnFire() || !near.isAlive(), "it should set fire to whoever is near");
            helper.setBlock(under, Blocks.AIR);
        }).thenIdle(15).thenExecute(() -> helper.assertBlockPresent(Blocks.FIRE, under))
                .thenWaitUntil(() -> check(grenade.isRemoved(), "it should burn out")).thenExecute(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, SIZE - 1, 2, SIZE - 1)) {
                        if (helper.getBlockState(pos).is(Blocks.FIRE)) {
                            helper.setBlock(pos, Blocks.AIR);
                        }
                    }
                }).thenSucceed();
    }

    /** Thrown onto a vehicle it stays there and burns into it. */
    public void incendiaryBurnsAVehicle(GameTestHelper helper) {
        floor(helper);
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (truck == null) {
            throw assertFail("there should be such a vehicle");
        }
        truck.park(helper.absoluteVec(new Vec3(4, 1, 4)), 0.0f);
        helper.getLevel().addFreshEntity(truck);
        double[] whole = new double[1];
        GrenadeEntity[] grenade = new GrenadeEntity[1];
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            whole[0] = truck.damage().health();
            grenade[0] = GrenadeEntity.launch(helper.getLevel(), GrenadeKind.INCENDIARY, truck.position().add(0, 2.8, 0), Vec3.ZERO, null);
        }).thenIdle(140).thenExecute(() -> {
            check(grenade[0].getY() > truck.getY() + 1.2, "it should lie on the roof, not at " + (grenade[0].getY() - truck.getY()));
            check(truck.damage().health() < whole[0] - 0.05, "it should burn into it: " + truck.damage().health() + " of " + whole[0]);
            grenade[0].discard();
            truck.discard();
        }).thenSucceed();
    }

    /** Two thrown to the same spot make one cloud, as only two can be drawn. The gas gets to whoever has no mask. */
    public void grenadeCloudsJoin(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        Pig bare = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(2, 1, 4));
        Zombie masked = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(5, 1, 4));
        masked.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(IndustrialMachines.CAMO_CBRN_HELMET));
        var middle = Conv.core(helper.absoluteVec(new Vec3(4, 1, 4.5)));
        var here = new com.conasg.overpressure.core.math.Vec3(middle.x(), middle.y(), middle.z());
        put(helper, GrenadeKind.SMOKE, 3.5, 3.5);
        put(helper, GrenadeKind.SMOKE, 4.5, 5.5);
        put(helper, GrenadeKind.TEAR_GAS, 3.5, 4.5);
        Vec3 side = helper.absoluteVec(new Vec3(0.5, 2, 4.5));
        Vec3 other = helper.absoluteVec(new Vec3(7.5, 2, 4.5));
        helper.startSequence().thenExecuteAfter(34, () -> check(OverpressureEngine.cloudsNear(level, here, 8) == 2,
                "one cloud of each kind, not " + OverpressureEngine.cloudsNear(level, here, 8))).thenExecuteAfter(100, () -> {
            check(OverpressureQueries.isSmokeOccluded(level, side, other), "nobody should see through it");
            check(bare.hasEffect(MobEffects.BLINDNESS) && bare.hasEffect(MobEffects.SLOWNESS), "the gas should sting");
            check(!masked.hasEffect(MobEffects.BLINDNESS), "but not behind a mask");
            check(bare.getHealth() >= bare.getMaxHealth(), "and not wound");
        }).thenSucceed();
    }
}
