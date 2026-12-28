package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.Support;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.gun.GunRest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** Guns that players carry. */
public final class GunGameTests {

    private static final int SIZE = 8;
    private static final GunKind RIFLE = GunKind.ASSAULT_RIFLE;

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    private static ServerPlayer shooter(GameTestHelper helper, int rounds, int loose) {
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 4.5));
        player.teleportTo(at.x, at.y, at.z);
        player.setOnGround(true);
        ItemStack rifle = new ItemStack(ModernWarfareRegistries.ASSAULT_RIFLE);
        rifle.set(ModernWarfareRegistries.GUN_ROUNDS, rounds);
        player.setItemInHand(InteractionHand.MAIN_HAND, rifle);
        if (loose > 0) {
            player.getInventory().setItem(20, new ItemStack(ModernWarfareRegistries.RIFLE_ROUNDS, loose));
        }
        return player;
    }

    /** Nobody ticks a mock player, so without that it would shoot from the hip and miss by chance. */
    private static void aims(ServerPlayer player) {
        check(player.getTicksUsingItem() >= 7, "aims for " + player.getTicksUsingItem() + " ticks");
    }

    private static void shootAt(ServerPlayer player, Vec3 target) {
        Vec3 way = target.subtract(player.getEyePosition());
        GunHandling.fire(player, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), 0);
    }

    private static double lost(LivingEntity who) {
        return who.getMaxHealth() - who.getHealth();
    }

    /** One in the body, one in the head, and nothing through a stone wall. */
    public void rifleHits(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 30, 0);
        player.startUsingItem(InteractionHand.MAIN_HAND);
        helper.setBlock(new BlockPos(5, 1, 6), Blocks.STONE);
        helper.setBlock(new BlockPos(5, 2, 6), Blocks.STONE);
        LivingEntity body = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(4, 1, 4));
        LivingEntity head = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(4, 1, 2));
        Cow covered = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 1, 6));
        helper.startSequence().thenExecuteFor(8, player::doTick).thenExecute(() -> aims(player)).thenExecute(() -> shootAt(player, body.position().add(0, 0.9, 0)))
                .thenIdle(5).thenExecute(() -> shootAt(player, head.getEyePosition()))
                .thenIdle(5).thenExecute(() -> shootAt(player, covered.getBoundingBox().getCenter()))
                .thenIdle(5).thenExecute(() -> {
                    double hurts = RIFLE.round().onBodies();
                    check(Math.abs(lost(body) - hurts) < 0.5, "the body lost " + lost(body));
                    check(Math.abs(lost(head) - hurts * GunKind.HEAD) < 0.5, "the head lost " + lost(head));
                    check(lost(covered) <= 0, "stone should stop it");
                    check(GunItem.rounds(player.getMainHandItem()) == 27, "three rounds are gone");
                }).thenExecute(player::discard).thenSucceed();
    }

    /** However often a game says it fires, it gets no more shots than the gun has in it. */
    public void rifleKeepsItsRate(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 30, 0);
        int[] fired = new int[1];
        helper.startSequence().thenIdle(5).thenExecuteFor(20, () -> {
            for (int i = 0; i < 5; i++) {
                fired[0] += GunHandling.fire(player, 0, -80, 0) ? 1 : 0;
            }
        }).thenExecute(() -> {
            check(fired[0] >= 10 && fired[0] <= 17, "it fired " + fired[0]);
            check(GunItem.rounds(player.getMainHandItem()) == 30 - fired[0], "each costs a round");
        }).thenExecute(player::discard).thenSucceed();
    }

    /** It takes what is there, takes its time, does not fire meanwhile, and stops if the gun is put away. */
    public void rifleReloads(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 4, 40);
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            check(GunHandling.reload(player), "there are rounds");
            check(!GunHandling.fire(player, 0, -80, 0), "not while reloading");
            check(GunHandling.reloadOf(player) == RIFLE.reloadTicks(false), "others see the hands at work");
        }).thenIdle(RIFLE.reloadTicks(false) - 5).thenExecute(() -> check(GunItem.rounds(player.getMainHandItem()) == 4, "not yet"))
                .thenIdle(10).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 30 && GunItem.carried(player, RIFLE) == 14, "26 of the 40 go in");
                    check(!GunHandling.reload(player), "it is full");
                    check(GunHandling.reloadOf(player) == 0, "others see it is over");
                    player.getMainHandItem().set(ModernWarfareRegistries.GUN_ROUNDS, 0);
                    check(GunHandling.reload(player), "there are 14 left");
                }).thenIdle(10).thenExecute(() -> player.getInventory().setSelectedSlot(3))
                .thenIdle(3).thenExecute(() -> player.getInventory().setSelectedSlot(0))
                .thenIdle(RIFLE.reloadTicks(true)).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 0, "it was put away half way through");
                    check(GunHandling.reload(player), "so it has to be done again");
                }).thenIdle(RIFLE.reloadTicks(true) + 3).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 14 && GunItem.carried(player, RIFLE) == 0, "the last 14");
                    player.getMainHandItem().set(ModernWarfareRegistries.GUN_ROUNDS, 3);
                    check(!GunHandling.reload(player), "nothing left to put in");
                }).thenExecute(player::discard).thenSucceed();
    }

    private static void giveMachineGun(ServerPlayer player, int rounds) {
        ItemStack gun = new ItemStack(ModernWarfareRegistries.LIGHT_MACHINE_GUN);
        gun.set(ModernWarfareRegistries.GUN_ROUNDS, rounds);
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
    }

    /** Eight hundred a minute, and no single shots. */
    public void machineGunFires(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        giveMachineGun(player, 200);
        int[] fired = new int[1];
        helper.startSequence().thenIdle(5).thenExecuteFor(60, () -> fired[0] += GunHandling.fire(player, 0, -80, 0) ? 1 : 0).thenExecute(() -> {
            check(fired[0] >= 40 && fired[0] <= 48, "fired " + fired[0]);
            check(GunItem.rounds(player.getMainHandItem()) == 200 - fired[0], "each shot takes a round");
            check(GunItem.isAutomatic(player.getMainHandItem()), "always automatic");
        }).thenExecute(player::discard).thenSucceed();
    }

    /** On a block or a wall it is steady, but not in the open, against something high, or on the move. */
    public void machineGunRestsAndReloads(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 99);
        player.getInventory().setItem(21, new ItemStack(ModernWarfareRegistries.RIFLE_ROUNDS, 99));
        giveMachineGun(player, 0);
        player.setYRot(-90); // toward +x
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            check(GunRest.supportOf(player, true, 0) == Support.STANDING, "nothing there");
            helper.setBlock(new BlockPos(2, 1, 4), Blocks.STONE);
            check(GunRest.supportOf(player, true, 0) == Support.RESTED, "a block holds it");
            check(GunRest.supportOf(player, false, 0) == Support.STANDING, "only while aiming");
            check(GunRest.supportOf(player, true, 0.2) == Support.STANDING, "not while walking");
            helper.setBlock(new BlockPos(2, 2, 4), Blocks.STONE);
            check(GunRest.supportOf(player, true, 0) == Support.STANDING, "a wall as high as the eye is in the way");
            check(GunHandling.reload(player), "there are 198");
        }).thenIdle(GunKind.LIGHT_MACHINE_GUN.reloadTicks(true) + 3).thenExecute(() -> {
            check(GunItem.rounds(player.getMainHandItem()) == 198, "it holds " + GunItem.rounds(player.getMainHandItem()));
            check(GunItem.carried(player, GunKind.LIGHT_MACHINE_GUN) == 0, "all are in the belt");
        }).thenExecute(player::discard).thenSucceed();
    }

    /** Through two planks into a cow, not through stone, and one to the head is enough. */
    public void marksmanRifleHits(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        ItemStack gun = new ItemStack(ModernWarfareRegistries.MARKSMAN_RIFLE);
        gun.set(ModernWarfareRegistries.GUN_ROUNDS, 20);
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        player.startUsingItem(InteractionHand.MAIN_HAND);
        // Only at the height of the eye, as the bullet comes down past a third one below
        helper.setBlock(new BlockPos(3, 2, 4), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.OAK_PLANKS);
        for (int y = 1; y <= 2; y++) {
            helper.setBlock(new BlockPos(5, y, 5), Blocks.STONE);
            helper.setBlock(new BlockPos(5, y, 6), Blocks.STONE);
        }
        Cow behindWood = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 1, 4));
        Cow behindStone = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(6, 1, 6));
        LivingEntity head = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(4, 1, 2));
        helper.startSequence().thenExecuteFor(10, player::doTick).thenExecute(() -> aims(player)).thenExecute(() -> shootAt(player, behindWood.getBoundingBox().getCenter()))
                .thenIdle(6).thenExecute(() -> shootAt(player, behindStone.getBoundingBox().getCenter()))
                .thenIdle(6).thenExecute(() -> shootAt(player, head.getEyePosition()))
                .thenIdle(6).thenExecute(() -> {
                    check(!behindWood.isAlive(), "a cow has 10, it lost " + lost(behindWood));
                    check(lost(behindStone) <= 0, "stone should stop it");
                    check(!head.isAlive(), "the head lost " + lost(head));
                    check(!GunItem.isAutomatic(player.getMainHandItem()), "single shots only");
                }).thenExecute(player::discard).thenSucceed();
    }

    private static ServerPlayer launcher(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.ANTI_TANK_LAUNCHER));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        return player;
    }

    /** Not from the hip, not armed so close by, and thrown away afterwards. */
    public void launcherStrikes(GameTestHelper helper) {
        ServerPlayer player = launcher(helper);
        LivingEntity target = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(6, 1, 4));
        for (int y = 1; y <= 2; y++) {
            helper.setBlock(new BlockPos(5, y, 6), Blocks.OAK_PLANKS);
        }
        Vec3 wall = helper.absoluteVec(new Vec3(5.5, 2.2, 6.5));
        shootAt(player, wall);
        check(GunItem.rounds(player.getMainHandItem()) == 1, "fired from the hip");
        helper.startSequence().thenExecuteFor(12, player::doTick).thenExecute(() -> shootAt(player, target.getBoundingBox().getCenter()))
                .thenIdle(4).thenExecute(() -> {
                    check(!target.isAlive(), "a direct hit kills, it lost " + lost(target));
                    helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(5, 1, 6)); // nothing went off
                    check(GunItem.rounds(player.getMainHandItem()) == 0, "one rocket");
                }).thenIdle(20).thenExecute(() -> {
                    check(player.getMainHandItem().isEmpty(), "thrown away, not " + player.getMainHandItem());
                    helper.assertItemEntityPresent(ModernWarfareRegistries.EMPTY_LAUNCHER_TUBE);
                }).thenExecute(player::discard).thenSucceed();
    }

    /** Whoever stands behind is hurt, whoever stands beside is not, and a wall behind throws it back. */
    public void launcherBlowsBack(GameTestHelper helper) {
        ServerPlayer player = launcher(helper);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket()); // nothing hurts them before
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 1, 4.5));
        player.teleportTo(at.x, at.y, at.z);
        LivingEntity behind = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(3, 1, 4));
        LivingEntity beside = helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(5, 1, 2));
        Vec3 up = at.add(20, 6, 0);
        helper.startSequence().thenExecuteFor(12, player::doTick).thenExecute(() -> shootAt(player, up)).thenIdle(2).thenExecute(() -> {
            check(!behind.isAlive(), "two blocks behind lost only " + lost(behind));
            check(lost(beside) <= 0, "beside it lost " + lost(beside));
            check(lost(player) <= 0, "in the open it lost " + lost(player));
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(new BlockPos(4, y, 4), Blocks.STONE);
            }
            player.stopUsingItem();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.ANTI_TANK_LAUNCHER));
            player.startUsingItem(InteractionHand.MAIN_HAND);
        }).thenExecuteFor(25, player::doTick).thenExecute(() -> shootAt(player, up)).thenIdle(2).thenExecute(() -> {
            check(lost(player) > 8 && player.isAlive(), "with a wall behind it lost " + lost(player));
        }).thenExecute(player::discard).thenSucceed();
    }
}
