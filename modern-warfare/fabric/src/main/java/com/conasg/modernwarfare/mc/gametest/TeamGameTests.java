package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.team.TeamSavedData;
import com.conasg.modernwarfare.mc.team.VanillaTeamMirror;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Team;

import java.util.Objects;
import java.util.UUID;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** Who hurts whom, and whose name they see. */
public final class TeamGameTests {

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    /** With a name of their own, unlike the game's mock players: its teams go by name. */
    private static ServerPlayer join(GameTestHelper helper, String name, Vec3 at) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        UUID id = UUID.randomUUID();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, name + id.toString().substring(0, 6)), false);
        ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket()); // nothing hurts them before
        player.setGameMode(GameType.SURVIVAL);
        Vec3 there = helper.absoluteVec(at);
        player.teleportTo(there.x, there.y, there.z);
        player.setOnGround(true);
        player.doTick(); // the locator bar leaves out whoever has not had one yet
        return player;
    }

    private static boolean hurts(ServerPlayer player, DamageSource source) {
        player.setHealth(player.getMaxHealth());
        player.damageCooldownTime = 0;
        player.hurtServer(player.level(), source, 4);
        boolean hurt = player.getHealth() < player.getMaxHealth();
        player.setHealth(player.getMaxHealth());
        player.damageCooldownTime = 0;
        return hurt;
    }

    private static Team.Visibility names(ServerPlayer player) {
        Team team = player.getTeam();
        return team == null ? Team.Visibility.ALWAYS : team.getNameTagVisibility();
    }

    private static void arm(ServerPlayer player, Item gun) {
        player.stopUsingItem();
        ItemStack stack = new ItemStack(gun);
        if (gun == ModernWarfareRegistries.ASSAULT_RIFLE) {
            stack.set(ModernWarfareRegistries.GUN_ROUNDS, 30);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.startUsingItem(InteractionHand.MAIN_HAND);
    }

    private static void shootAt(ServerPlayer player, Vec3 target) {
        Vec3 way = target.subtract(player.getEyePosition());
        GunHandling.fire(player, (float) Math.toDegrees(Math.atan2(-way.x, way.z)),
                (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), 0);
    }

    /** Off, it stops shots and blows at teammates and what they ride in. Explosions hurt them all the same. */
    public void friendlyFire(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        ServerLevel level = helper.getLevel();
        ServerPlayer shooter = join(helper, "Shooter", new Vec3(0.5, 1, 1.5));
        ServerPlayer friend = join(helper, "Friend", new Vec3(4.5, 1, 1.5));
        ServerPlayer enemy = join(helper, "Enemy", new Vec3(4.5, 1, 3.5));
        VehicleEntity truck = Objects.requireNonNull(VehicleEntity.create(level, Vehicles.UTILITY_TRUCK));
        truck.park(helper.absoluteVec(new Vec3(5, 1, 6)), 90);
        level.addFreshEntity(truck);
        var data = TeamSavedData.get(level);
        var teams = data.directory();
        String name = "Friends-" + shooter.getUUID().toString().substring(0, 6);
        check(teams.createTeam(shooter.getUUID(), "x", name, "FRD", TeamColor.RED, 0).ok(), "a team");
        check(teams.invitePlayer(shooter.getUUID(), "x", friend.getUUID(), 0).ok(), "an invitation");
        check(teams.acceptInvite(friend.getUUID(), friend.getName().getString(), "FRD", 0).ok(), "a teammate");
        teams.updatePlayerName(shooter.getUUID(), shooter.getName().getString());
        Runnable settings = () -> VanillaTeamMirror.syncAll(level.getServer(), teams);
        teams.updateSettings(shooter.getUUID(), null, null, null, false, true);
        settings.run();
        check(shooter.getTeam() == friend.getTeam() && shooter.getTeam() != enemy.getTeam(), "the game knows the teams");
        check(names(shooter) == Team.Visibility.HIDE_FOR_OTHER_TEAMS, "only teammates see names");
        check(names(enemy) == Team.Visibility.HIDE_FOR_OTHER_TEAMS, "nobody else sees the enemy's");

        check(friend.makeWaypointConnectionWith(shooter).isPresent() && shooter.makeWaypointConnectionWith(friend).isPresent(),
                "the locator bar points at teammates");
        check(enemy.makeWaypointConnectionWith(shooter).isEmpty() && shooter.makeWaypointConnectionWith(enemy).isEmpty(),
                "the locator bar gives away an enemy");

        DamageSource blow = level.damageSources().playerAttack(shooter);
        DamageSource blast = level.damageSources().explosion(null, shooter);
        check(!hurts(friend, blow), "a blow hurt a friend");
        check(hurts(enemy, blow), "a blow did nothing to an enemy");
        check(hurts(friend, blast) && hurts(shooter, blast) && hurts(enemy, blast), "explosions hurt everybody");
        teams.updateSettings(shooter.getUUID(), null, null, null, true, false);
        settings.run();
        check(hurts(friend, blow), "with friendly fire on, a blow hurts a friend");
        check(names(shooter) == Team.Visibility.NEVER, "names are off");
        teams.updateSettings(shooter.getUUID(), null, null, null, false, true);
        settings.run();

        double[] whole = new double[1];
        arm(shooter, ModernWarfareRegistries.ASSAULT_RIFLE);
        helper.startSequence().thenExecuteFor(8, shooter::doTick)
                .thenExecute(() -> shootAt(shooter, friend.getBoundingBox().getCenter())).thenIdle(5)
                .thenExecute(() -> shootAt(shooter, enemy.getBoundingBox().getCenter())).thenIdle(5).thenExecute(() -> {
                    check(friend.getHealth() >= friend.getMaxHealth(), "a bullet hurt a friend");
                    check(enemy.getHealth() < enemy.getMaxHealth(), "a bullet did nothing to an enemy");
                    check(friend.startRiding(truck, true, true), "room in the truck");
                    whole[0] = truck.damage().health();
                    truck.hurtServer(level, blow, 10);
                    shootAt(shooter, truck.getBoundingBox().getCenter());
                }).thenIdle(5).thenExecute(() -> {
                    check(truck.damage().health() >= whole[0], "shots hurt a truck with a friend in it");
                    check(enemy.startRiding(truck, true, true), "room for another");
                    truck.hurtServer(level, blow, 10);
                    check(truck.damage().health() < whole[0], "with an enemy aboard as well it is a target");
                    enemy.stopRiding();
                    whole[0] = truck.damage().health();
                    arm(shooter, ModernWarfareRegistries.ANTI_TANK_LAUNCHER);
                }).thenExecuteFor(12, shooter::doTick)
                .thenExecute(() -> shootAt(shooter, truck.getBoundingBox().getCenter())).thenIdle(10).thenExecute(() -> {
                    check(truck.damage().health() < whole[0], "a rocket hurts a truck with a friend in it");
                }).thenExecute(() -> {
                    truck.discard();
                    for (ServerPlayer one : new ServerPlayer[] {friend, shooter, enemy}) {
                        teams.leaveTeam(one.getUUID(), one.getName().getString(), 0);
                        level.getServer().getPlayerList().remove(one);
                    }
                }).thenSucceed();
    }
}
