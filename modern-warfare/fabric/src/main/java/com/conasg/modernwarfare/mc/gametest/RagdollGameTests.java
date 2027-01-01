package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class RagdollGameTests {

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static ServerPlayer somebody(GameTestHelper helper) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 8, 0, 8)) {
            helper.setBlock(p, Blocks.STONE);
        }
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 1, 4.5));
        player.teleportTo(at.x, at.y, at.z);
        player.setOnGround(true);
        return player;
    }

    /** A strong push from an explosion throws them over, a weak one does not, and they get up by themselves. */
    public void blastThrowsPeopleOver(GameTestHelper helper) {
        ServerPlayer player = somebody(helper);
        double floor = player.getY();
        helper.startSequence().thenExecute(() -> {
            player.pushFromExplosion(new Vec3(0.1, 0.05, 0));
            check(!Ragdolls.is(player), "a breeze fells nobody");
            player.pushFromExplosion(new Vec3(0.3, 0.1, 0.1));
            check(Ragdolls.is(player), "that should throw them over");
        }).thenWaitUntil(() -> {
            var pose = Ragdolls.pose(player);
            check(pose != null && pose.at(BodyPart.TORSO).y() < floor + 0.35, "waiting for them to lie on the ground");
        }).thenWaitUntil(() -> check(!Ragdolls.is(player), "waiting for them to get up")).thenExecute(() -> {
            check(Math.abs(player.getY() - Math.round(player.getY())) < 0.01, "on top of a block, not at " + (player.getY() - floor)); // some roll off the stones
            check(!Lying.wants(player), "with room to stand");
            player.discard();
        }).thenSucceed();
    }

    /** Whoever sits in a vehicle that blows up is thrown out of it dead. */
    public void blownUpVehicleThrowsItsCrewOut(GameTestHelper helper) {
        ServerPlayer player = somebody(helper);
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (truck == null) {
            throw assertFail("there should be such a vehicle");
        }
        truck.park(player.position(), 0);
        helper.getLevel().addFreshEntity(truck);
        check(player.startRiding(truck, true, true), "there is room");
        Vec3 from = player.position();
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            truck.hurtServer(helper.getLevel(), helper.getLevel().damageSources().lava(), 2000);
            check(truck.damage().isWreck(), "it should blow up");
            check(!player.isAlive() && !player.isPassenger() && Ragdolls.is(player), "and throw them out");
        }).thenIdle(5).thenExecute(() -> check(Ragdolls.pose(player).at(BodyPart.TORSO).y() > from.y + 0.4, "into the air")).thenIdle(50).thenExecute(() -> {
            check(player.position().distanceTo(from) > 1, "clear of it");
            player.discard();
            truck.discard();
        }).thenSucceed();
    }

    /** Under a low ceiling they cannot stand up, so they go on lying there. */
    public void nobodyStandsUpIntoACeiling(GameTestHelper helper) {
        ServerPlayer player = somebody(helper);
        helper.startSequence().thenExecute(() -> check(Ragdolls.knock(player, new Vec3(0, 0, 1), 0), "should fall")).thenIdle(24).thenExecute(() -> {
            for (BlockPos p : BlockPos.betweenClosed(0, 2, 0, 8, 2, 8)) {
                helper.setBlock(p, Blocks.STONE);
            }
        }).thenWaitUntil(() -> check(!Ragdolls.is(player), "waiting for them to come to")).thenExecute(() -> {
            check(Lying.wants(player), "they should lie there");
            player.discard();
        }).thenSucceed();
    }

    /** Whoever dies crumples, and the body stays. It is hit where it lies, and falls on if the ground goes. */
    public void theDeadStayWhereTheyFell(GameTestHelper helper) {
        ServerPlayer player = somebody(helper);
        double floor = player.getY();
        helper.startSequence().thenExecute(() -> player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000)).thenExecute(() -> {
            check(!player.isAlive(), "should be dead");
            check(Ragdolls.is(player), "and fall");
        }).thenIdle(80).thenExecute(() -> {
            check(!player.isRemoved() && Ragdolls.is(player), "the body should still be there");
            var torso = Ragdolls.pose(player).at(BodyPart.TORSO);
            check(torso.y() < floor + 0.4, "flat on the ground");
            check(player.position().distanceTo(Conv.mc(torso)) < 0.6, "and the game should think so too");
            Ragdolls.strike(player, Conv.mc(torso), new Vec3(0, 60, 0));
        }).thenIdle(4).thenExecute(() -> check(Ragdolls.pose(player).at(BodyPart.TORSO).y() > floor + 0.1, "a hit moves it")).thenExecute(player::discard).thenIdle(2)
                .thenExecute(() -> check(Ragdolls.pose(player) == null, "forgotten once it is gone")).thenSucceed();
    }
}
