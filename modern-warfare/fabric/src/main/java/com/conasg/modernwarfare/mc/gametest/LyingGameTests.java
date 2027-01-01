package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.Support;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.gun.GunRest;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.vehicle.Shells;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

public final class LyingGameTests {

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static ServerPlayer somebody(GameTestHelper helper, double x, double z) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 8, 0, 8)) {
            helper.setBlock(p, Blocks.STONE);
        }
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
        player.teleportTo(at.x, at.y, at.z);
        player.setOnGround(true);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setYBodyRot(0);
        return player;
    }

    private static void shoot(ServerPlayer gunner, Vec3 from, Vec3 at) {
        Shells.fireByHand(gunner.level(), gunner, GunKind.ASSAULT_RIFLE.round(), from, at.subtract(from).normalize(), false);
    }

    /** A bullet over somebody who lies there misses; one through the legs, far from the game's own box, does not. */
    public void bulletsMeetAllOfWhoeverLiesDown(GameTestHelper helper) {
        ServerPlayer target = somebody(helper, 4.5, 4.5);
        ServerPlayer gunner = somebody(helper, 1.5, 1.5);
        float[] health = new float[1];
        helper.startSequence().thenExecute(() -> Lying.want(target, true)).thenExecuteFor(4, target::doTick).thenExecute(() -> {
            check(target.hasPose(Pose.SWIMMING) && Lying.is(target), "should lie down, not " + target.getPose());
            check(target.getEyeY() - target.getY() < 0.5, "with the eyes low");
            health[0] = target.getHealth();
            Vec3 chest = target.position().add(0, 0.9, 0);
            shoot(gunner, chest.add(-3, 0, 0), chest);
        }).thenIdle(4).thenExecute(() -> {
            check(target.getHealth() == health[0], "that went over them");
            Vec3 legs = target.position().add(0, 0.2, -0.8);
            shoot(gunner, legs.add(-3, 0, 0), legs);
        }).thenIdle(4).thenExecute(() -> check(target.getHealth() < health[0], "that met their legs")).thenExecute(() -> {
            target.discard();
            gunner.discard();
        }).thenSucceed();
    }

    /** Somebody who dives is down at once, which others are told of until they have slid to a stop. */
    public void divingGoesDownAtOnce(GameTestHelper helper) {
        ServerPlayer player = somebody(helper, 4.5, 4.5);
        helper.startSequence().thenIdle(2).thenExecute(() -> {
            check(!Lying.isDiving(player), "not yet");
            player.setOnGround(false);
            Lying.dive(player);
            check(player.hasPose(Pose.SWIMMING) && player.getBbHeight() < 0.7, "flat in the air");
        }).thenIdle(8).thenExecute(() -> {
            check(Lying.isDiving(player), "still in the air");
            player.setOnGround(true);
        }).thenIdle(12).thenExecute(() -> {
            check(!Lying.isDiving(player), "it is over");
            check(Lying.wants(player), "and they stay down");
            player.setOnGround(false);
            Lying.want(player, false);
            Lying.dive(player);
            player.getAbilities().flying = true;
        }).thenIdle(3).thenExecute(() -> check(!Lying.isDiving(player) && !Lying.wants(player), "whatever gets them up ends it")).thenExecute(player::discard).thenSucceed();
    }

    /** The ground holds the gun up, a launcher needs somebody upright, and water gets people up. */
    public void lyingSteadiesTheGun(GameTestHelper helper) {
        ServerPlayer player = somebody(helper, 4.5, 4.5);
        ItemStack tube = new ItemStack(ModernWarfareRegistries.ANTI_TANK_LAUNCHER);
        helper.startSequence().thenExecute(() -> {
            ItemStack rifle = new ItemStack(ModernWarfareRegistries.ASSAULT_RIFLE);
            rifle.set(ModernWarfareRegistries.GUN_ROUNDS, 30);
            player.setItemInHand(InteractionHand.MAIN_HAND, rifle);
            Lying.want(player, true);
        }).thenExecuteFor(4, player::doTick).thenExecute(() -> {
            check(GunRest.supportOf(player, true, 0) == Support.RESTED, "the ground holds it");
            check(GunRest.supportOf(player, false, 0) == Support.LYING, "from the hip only the elbows do");
            check(GunRest.supportOf(player, true, 0.1) == Support.LYING, "not while crawling");
            check(GunHandling.fire(player, 0, 0, 0), "a rifle works down there");
            tube.set(ModernWarfareRegistries.GUN_ROUNDS, 1);
            player.setItemInHand(InteractionHand.MAIN_HAND, tube);
            player.startUsingItem(InteractionHand.MAIN_HAND);
        }).thenExecuteFor(GunKind.ANTI_TANK_LAUNCHER.aimTicks() + 2, player::doTick).thenExecute(() -> {
            check(!GunHandling.fire(player, 0, 0, 0) && GunItem.rounds(tube) == 1, "a launcher does not");
            player.getAbilities().flying = true;
            Lying.check(player);
            check(!Lying.wants(player), "nobody flies on their belly");
            player.getAbilities().flying = false;
        }).thenExecuteFor(3, player::doTick).thenExecute(() -> check(player.hasPose(Pose.STANDING), "and they are up again"))
                .thenExecute(player::discard).thenSucceed();
    }
}
