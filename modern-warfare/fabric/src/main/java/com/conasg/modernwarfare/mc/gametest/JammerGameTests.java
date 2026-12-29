package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.mc.BatteryBankBlockEntity;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.jammer.LinkStrain;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.pilotedDrone;

/** The handheld drone jammer. */
public final class JammerGameTests {

    private static final int FULL = GunKind.DRONE_JAMMER.magazine();

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    /** Somebody with a jammer, and how much is in its battery. */
    static ServerPlayer jammer(GameTestHelper helper, Vec3 at, int charge) {
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(at.x, at.y, at.z);
        player.setOnGround(true);
        ItemStack jammer = new ItemStack(ModernWarfareRegistries.DRONE_JAMMER);
        check(GunItem.rounds(jammer) == FULL, "a new one has a full battery");
        jammer.set(ModernWarfareRegistries.GUN_ROUNDS, charge);
        player.setItemInHand(InteractionHand.MAIN_HAND, jammer);
        return player;
    }

    /** The picture gets worse, then the link breaks and the drone lands itself. One to the side notices nothing. */
    public void breaksTheLink(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(12, 8, 6));
        DroneEntity beside = pilotedDrone(helper, new BlockPos(5, 8, 14));
        ServerPlayer player = jammer(helper, helper.absoluteVec(new Vec3(3.5, 1, 6.5)), FULL);
        ServerPlayer pilot = helper.getLevel().getServer().getPlayerList().getPlayer(drone.operator());
        float[] before = new float[1];
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            before[0] = drone.signal();
            check(before[0] > 0.8, "the link is good at first, " + before[0]);
            GunGameTests.lookAt(player, HunterMissileEntity.middle(drone));
            check(DroneJamming.transmit(player, true) && DroneJamming.isOn(player), "it should be on");
        }).thenExecuteFor(30, () -> GunGameTests.lookAt(player, HunterMissileEntity.middle(drone))).thenExecute(() -> {
            check(drone.signal() < 0.6f * before[0] && drone.signal() > 0, "the picture should be bad by now, " + drone.signal());
            check(drone.activeLinkLabel().equals(DroneEntity.JAMMED), "and its pilot told why");
            check(FpvSessions.isPiloting(pilot), "but they can still fly it");
        }).thenExecuteFor(LinkStrain.BREAKS_AFTER - 22, () -> GunGameTests.lookAt(player, HunterMissileEntity.middle(drone))).thenExecute(() -> {
            check(drone.operator() == null && !FpvSessions.isPiloting(pilot), "the link should be broken");
            check(beside.operator() != null && beside.signal() > 0.8, "the one beside it is none of its business");
            check(GunItem.rounds(player.getMainHandItem()) < FULL, "that takes something out of the battery");
        }).thenWaitUntil(() -> {
            check(drone.isAlive(), "it should land, not crash");
            check(drone.isResting() && !drone.isFlying(), "waiting for it to land");
        }).thenExecute(() -> {
            DroneJamming.transmit(player, false);
            check(!DroneJamming.isOn(player), "it should be off");
            drone.discard();
            beside.discard();
            player.discard();
        }).thenSucceed();
    }

    /** A wall keeps the beam out, and leaves and glass do not. An empty battery ends it. */
    public void wallsStopIt(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(12, 3, 6));
        ServerPlayer player = jammer(helper, helper.absoluteVec(new Vec3(3.5, 1, 6.5)), 7);
        for (int y = 1; y < 7; y++) {
            for (int z = 3; z < 11; z++) {
                helper.setBlock(new BlockPos(7, y, z), Blocks.STONE);
            }
        }
        helper.startSequence().thenIdle(5).thenExecute(() -> check(DroneJamming.transmit(player, true), "it should be on"))
                .thenExecuteFor(30, () -> GunGameTests.lookAt(player, HunterMissileEntity.middle(drone))).thenExecute(() -> {
                    check(DroneJamming.interference(drone) == 0, "nothing should get through stone");
                    for (int y = 1; y < 7; y++) {
                        for (int z = 3; z < 11; z++) {
                            helper.setBlock(new BlockPos(7, y, z), (y + z) % 2 == 0 ? Blocks.GLASS : Blocks.OAK_LEAVES);
                        }
                    }
                }).thenExecuteFor(20, () -> GunGameTests.lookAt(player, HunterMissileEntity.middle(drone))).thenExecute(() -> {
                    check(DroneJamming.interference(drone) > 0.2, "leaves and glass should not stop it, " + DroneJamming.interference(drone));
                }).thenIdle(25).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 0 && !DroneJamming.isOn(player), "the battery is empty, so it is off");
                    check(!DroneJamming.transmit(player, true), "and stays off");
                }).thenIdle(LinkStrain.RECOVERS_IN).thenExecute(() -> {
                    check(drone.operator() != null && drone.signal() > 0.8, "the drone has got its signal back, " + drone.signal());
                    drone.discard();
                    player.discard();
                }).thenSucceed();
    }

    /** The old battery comes out with what is left in it, and a Battery Bank fills both up. */
    public void batteriesAreSwappedAndCharged(GameTestHelper helper) {
        ServerPlayer player = jammer(helper, helper.absoluteVec(new Vec3(3.5, 1, 6.5)), 30);
        ItemStack worse = new ItemStack(ModernWarfareRegistries.JAMMER_BATTERY);
        worse.set(ModernWarfareRegistries.GUN_ROUNDS, 20);
        player.getInventory().setItem(20, worse);
        check(!GunHandling.reload(player), "nobody puts in a battery that is worse");
        ItemStack fresh = new ItemStack(ModernWarfareRegistries.JAMMER_BATTERY);
        player.getInventory().setItem(21, fresh);
        BlockPos at = new BlockPos(5, 1, 6);
        helper.setBlock(at, ModernEngineeringRegistries.BATTERY_BANK);
        BatteryBankBlockEntity bank = helper.getBlockEntity(at, BatteryBankBlockEntity.class);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(at)), Direction.UP, helper.absolutePos(at), false);
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            check(GunHandling.reload(player), "there is a full one");
            check(!DroneJamming.transmit(player, true), "not while the battery is out");
        }).thenIdle(GunKind.DRONE_JAMMER.reloadTicks(false) + 5).thenExecute(() -> {
            check(GunItem.rounds(player.getMainHandItem()) == FULL, "the full one should be in");
            check(GunItem.rounds(player.getInventory().getItem(21)) == 30 && GunItem.rounds(player.getInventory().getItem(20)) == 20, "and the old one kept");
            player.getMainHandItem().set(ModernWarfareRegistries.GUN_ROUNDS, 0);
            check(use(player, hit) == InteractionResult.SUCCESS && GunItem.rounds(player.getMainHandItem()) == 0, "an empty bank gives nothing");
            for (int i = 0; i < 40; i++) {
                try (Transaction transaction = Transaction.openOuter()) {
                    bank.energyStorage().insert(BatteryBankBlockEntity.MAX_IO, transaction);
                    transaction.commit();
                }
            }
            long had = bank.storedEnergy();
            check(had > 5000, "the bank has " + had);
            use(player, hit);
            check(GunItem.rounds(player.getMainHandItem()) == FULL && bank.storedEnergy() == had - 2400, "it should be full, and the bank has " + bank.storedEnergy());
            check(use(player, hit) == InteractionResult.PASS, "a full one is left alone, so that the bank can say how full it is");
            player.discard();
        }).thenSucceed();
    }

    /** An attack drone listens to satellites only. It takes longer, and then the drone wanders off and comes down. */
    public void turnsAnAttackDroneAway(GameTestHelper helper) {
        GameTestFixtures.clearTheAir(helper);
        OwaDroneEntity drone = new OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, helper.getLevel());
        drone.setPos(helper.absoluteVec(new Vec3(14, 9, 6)));
        helper.getLevel().addFreshEntity(drone);
        ServerPlayer player = jammer(helper, helper.absoluteVec(new Vec3(3.5, 1, 6.5)), FULL);
        helper.startSequence().thenIdle(3).thenExecute(() -> check(DroneJamming.transmit(player, true), "it should be on"))
                .thenExecuteFor(LinkStrain.BREAKS_AFTER + 10, () -> GunGameTests.lookAt(player, HunterMissileEntity.middle(drone)))
                .thenExecute(() -> check(!drone.isJamSpoofed(), "it should hold out longer than a small drone"))
                .thenWaitUntil(() -> {
                    if (!drone.isRemoved()) {
                        GunGameTests.lookAt(player, HunterMissileEntity.middle(drone));
                    }
                    check(drone.isJamSpoofed(), "not lost yet");
                }).thenExecute(() -> {
                    drone.discard();
                    player.discard();
                }).thenSucceed();
    }

    private static InteractionResult use(ServerPlayer player, BlockHitResult hit) {
        return UseBlockCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, hit);
    }

    public void canBeMade(GameTestHelper helper) {
        String plate = "modern_engineering:steel_plate";
        String aerial = "modern_engineering:short_antenna";
        String board = "modern_engineering:circuit_board";
        GunGameTests.makes(helper, ModernWarfareRegistries.JAMMER_BATTERY, "copper_ingot", plate, "copper_ingot", plate, "redstone_block", plate, plate, "redstone_block", plate);
        GunGameTests.makes(helper, ModernWarfareRegistries.DRONE_JAMMER, aerial, aerial, plate, aerial, "modern_warfare:guidance_computer", board, plate, "modern_warfare:jammer_battery", plate);
        helper.succeed();
    }
}
