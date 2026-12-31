package com.conasg.modernwarfare.mc.gametest;

import net.minecraft.core.component.DataComponents;
import com.conasg.modernwarfare.mc.uniform.CbrnItem;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import com.conasg.modernwarfare.mc.uniform.Insignia;
import com.conasg.modernwarfare.mc.uniform.UniformItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.Direction;
import com.conasg.modernwarfare.mc.flag.Flags;
import com.conasg.modernwarfare.mc.flag.FlagPoleBlock;
import com.conasg.modernwarfare.mc.flag.FlagBlockEntity;
import java.util.List;
import net.minecraft.nbt.NbtOps;
import com.conasg.modernwarfare.mc.emblem.Emblems;
import com.conasg.modernwarfare.mc.emblem.EmblemSavedData;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamDirectory;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.EmblemDesign;
import com.conasg.modernwarfare.core.emblem.Emblem;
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

    private static Picture stripes(EmblemKind kind, int colour) {
        int[] dots = new int[kind.dots()];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = i / kind.width() / 8 % 2 == 0 ? 0xFF000000 | colour : 0xFFFFFFFF;
        }
        return new Picture(kind.width(), kind.height(), dots);
    }

    /** Only the General changes what the team shows, all of it is saved, and the operators have the last word. */
    public void flags(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer general = join(helper, "General", new Vec3(1.5, 1, 1.5));
        ServerPlayer soldier = join(helper, "Soldier", new Vec3(3.5, 1, 1.5));
        TeamDirectory teams = TeamSavedData.get(server).directory();
        String name = "Flags-" + general.getUUID().toString().substring(0, 6);
        check(teams.createTeam(general.getUUID(), "x", name, "FLG", TeamColor.RED, 0).ok(), "a team");
        check(teams.invitePlayer(general.getUUID(), "x", soldier.getUUID(), 0).ok()
                && teams.acceptInvite(soldier.getUUID(), "y", "FLG", 0).ok(), "a soldier in it");
        TeamRecord team = teams.teamOf(general.getUUID()).orElseThrow();
        Emblem standard = Emblem.standard(EmblemKind.FLAG, TeamColor.RED.argb());
        check(Emblems.of(server, team, EmblemKind.FLAG).equals(standard), "a new team has a flag in its colour");

        Emblem peaks = new Emblem.Design(EmblemDesign.PEAKS, List.of(1, 2, 3));
        // Another one each time: the world is kept between runs, and this one ends up banned
        Picture own = stripes(EmblemKind.SYMBOL, general.getUUID().hashCode() & 0xFFFFFF);
        Emblems.choose(soldier, EmblemKind.FLAG, peaks);
        Emblems.send(soldier, EmblemKind.FLAG, stripes(EmblemKind.FLAG, 5).toBytes());
        check(Emblems.of(server, team, EmblemKind.FLAG).equals(standard), "a private changed the flag");
        Emblems.choose(general, EmblemKind.FLAG, peaks);
        Emblems.send(general, EmblemKind.SYMBOL, own.toBytes());
        check(Emblems.of(server, team, EmblemKind.FLAG).equals(peaks), "the General's flag");
        check(Emblems.of(server, team, EmblemKind.SYMBOL).equals(new Emblem.Own(own.fingerprint())), "the General's own symbol");
        Emblems.send(general, EmblemKind.FLAG, new byte[7]);
        Emblems.choose(general, EmblemKind.FLAG, null);
        check(Emblems.of(server, team, EmblemKind.FLAG).equals(peaks), "nonsense changed the flag");

        EmblemSavedData data = EmblemSavedData.get(server);
        EmblemSavedData loaded = EmblemSavedData.CODEC.parse(NbtOps.INSTANCE,
                EmblemSavedData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow()).getOrThrow();
        check(loaded.book().chosen().equals(data.book().chosen()), "flags are saved");
        Picture back = loaded.book().picture(EmblemKind.SYMBOL, own.fingerprint());
        check(back != null && back.fingerprint().equals(own.fingerprint()), "pictures are saved");

        check(Emblems.takeAway(server, team.id()), "an operator takes them away");
        Emblems.send(general, EmblemKind.SYMBOL, own.toBytes());
        check(Emblems.of(server, team, EmblemKind.SYMBOL) instanceof Emblem.Design, "a banned picture came back");
        for (ServerPlayer one : new ServerPlayer[] {soldier, general}) {
            teams.leaveTeam(one.getUUID(), "z", 0);
            server.getPlayerList().remove(one);
        }
        Emblems.tellAll(server);
        check(!data.book().chosen().containsKey(team.id()), "a team that is gone is forgotten");
        helper.succeed();
    }

    private static InteractionResult place(ServerPlayer player, Item flag, BlockPos on, Direction side) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(flag));
        return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(on).relative(side, 0.5), side, on, false));
    }

    private static int poles(GameTestHelper helper, Block block, BlockPos foot) {
        int found = 0;
        for (int y = 0; y < FlagPoleBlock.Large.HEIGHT; y++) {
            found += helper.getBlockState(foot.above(y)).is(block) ? 1 : 0;
        }
        return found;
    }

    /** A flag belongs to the team of whoever puts it up, needs room above, and comes down whole. */
    public void raiseFlags(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 9; x++) {
            helper.setBlock(new BlockPos(x, 0, 2), Blocks.STONE);
        }
        ServerPlayer player = join(helper, "Flagman", new Vec3(3.5, 1, 4.5));
        BlockPos small = new BlockPos(1, 1, 2);
        check(place(player, Flags.SMALL_ITEM, helper.absolutePos(small.below()), Direction.UP).consumesAction(), "a small flag");
        check(poles(helper, Flags.SMALL, small) == FlagPoleBlock.Small.HEIGHT, "all of its pole");
        check(!helper.getBlockEntity(small, FlagBlockEntity.class).isTaken(player),
                "somebody who plays alone has no team's flag");

        TeamDirectory teams = TeamSavedData.get(level).directory();
        check(teams.createTeam(player.getUUID(), "x", "Poles-" + player.getUUID().toString().substring(0, 6), "POL", TeamColor.RED, 0).ok(), "a team");
        String team = teams.teamOf(player.getUUID()).orElseThrow().id();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos middle = helper.absolutePos(small.above());
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(middle), Direction.SOUTH, middle, false));
        check(helper.getBlockEntity(small, FlagBlockEntity.class).team().equals(team), "a click makes it the team's");

        BlockPos large = new BlockPos(4, 1, 2);
        helper.setBlock(large.above(5), Blocks.STONE);
        place(player, Flags.LARGE_ITEM, helper.absolutePos(large.below()), Direction.UP);
        check(poles(helper, Flags.LARGE, large) == 0, "a large flag went up under a roof");
        helper.setBlock(large.above(5), Blocks.AIR);
        place(player, Flags.LARGE_ITEM, helper.absolutePos(large.below()), Direction.UP);
        check(poles(helper, Flags.LARGE, large) == FlagPoleBlock.Large.HEIGHT, "a large flag");
        BlockPos post = new BlockPos(7, 1, 2);
        helper.setBlock(post, Blocks.STONE);
        place(player, Flags.BANNER_ITEM, helper.absolutePos(post), Direction.SOUTH);
        helper.assertBlockPresent(Flags.WALL_BANNER, post.south());
        check(helper.getBlockEntity(post.south(), FlagBlockEntity.class).team().equals(team), "the banner's team");

        level.destroyBlock(helper.absolutePos(large.above(6)), true);
        level.destroyBlock(helper.absolutePos(small), true);
        helper.setBlock(post, Blocks.AIR);
        helper.runAfterDelay(5, () -> {
            check(poles(helper, Flags.LARGE, large) == 0 && poles(helper, Flags.SMALL, small) == 0, "part of a pole was left standing");
            helper.assertBlockPresent(Blocks.AIR, post.south());
            helper.assertItemEntityCountIs(Flags.LARGE_ITEM, large, 12, 1);
            helper.assertItemEntityCountIs(Flags.SMALL_ITEM, small, 12, 1);
            helper.assertItemEntityCountIs(Flags.BANNER_ITEM, post, 12, 1);
            teams.leaveTeam(player.getUUID(), "z", 0);
            level.getServer().getPlayerList().remove(player);
            helper.succeed();
        });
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

    /** A kit changes all that is worn and nothing else, and everybody can see team, rank and radio. */
    public void uniforms(GameTestHelper helper) {
        ServerPlayer player = join(helper, "Dressed", new Vec3(3.5, 1, 3.5));
        ItemStack kit = new ItemStack(ModernWarfareRegistries.ARCTIC_CAMO_KIT);
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        kit.use(player.level(), player, InteractionHand.MAIN_HAND);
        check(kit.getDamageValue() == 0, "a kit was used up on nothing");

        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(IndustrialMachines.CAMO_CBRN_HELMET));
        check(CbrnItem.isRespirator(player.getItemBySlot(EquipmentSlot.HEAD)) && !ThermalHelmetItem.isWearingThermalHelmet(player), "a mask leaves no room for goggles");
        kit.use(player.level(), player, InteractionHand.MAIN_HAND);
        check(UniformItem.camoOf(player.getItemBySlot(EquipmentSlot.HEAD)) == CamoPattern.ARCTIC, "a kit works on the CBRN suit too");
        check(player.getItemBySlot(EquipmentSlot.HEAD).get(DataComponents.EQUIPPABLE).cameraOverlay().isPresent(), "its wearer sees the edge of the mask");
        kit.setDamageValue(0);

        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModernWarfareRegistries.THERMAL_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModernWarfareRegistries.BODY_ARMOUR));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(ModernWarfareRegistries.COMBAT_BOOTS));
        ThermalHelmetItem.toggleFlippedDown(player.getItemBySlot(EquipmentSlot.HEAD));
        kit.use(player.level(), player, InteractionHand.MAIN_HAND);
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.FEET)) {
            check(UniformItem.camoOf(player.getItemBySlot(slot)) == CamoPattern.ARCTIC, slot + " kept its old camouflage");
        }
        check(!player.getItemBySlot(EquipmentSlot.LEGS).has(ModernWarfareRegistries.CAMO), "diamond has no camouflage");
        check(ThermalHelmetItem.isThermalGogglesActive(player), "the goggles stay down");
        check(kit.getDamageValue() == 1, "one use for the whole uniform");
        kit.use(player.level(), player, InteractionHand.MAIN_HAND);
        check(kit.getDamageValue() == 1, "a kit was used up on a uniform that has its pattern already");

        TeamManager.ensurePlayerTeam(player);
        Insignia.update(player);
        check(!Objects.requireNonNull(Insignia.of(player)).isInTeam(), "somebody who plays alone wears no rank");
        TeamDirectory teams = TeamSavedData.get(helper.getLevel()).directory();
        check(teams.createTeam(player.getUUID(), "x", "Dress-" + player.getUUID().toString().substring(0, 6), "DRS", TeamColor.AMBER, 0).ok(), "a team");
        CommsSlotContainer.setCommsItem(player, new ItemStack(ModernWarfareRegistries.TACTICAL_RADIO));
        Insignia.update(player);
        check(new Insignia(teams.teamOf(player.getUUID()).orElseThrow().id(), TeamColor.AMBER.argb(), TeamRank.GENERAL, true, false).equals(Insignia.of(player)),
                "all of it can be seen: " + Insignia.of(player));

        VehicleEntity tank = Objects.requireNonNull(VehicleEntity.create(helper.getLevel(), Vehicles.LEOPARD));
        tank.park(helper.absoluteVec(new Vec3(3.5, 1, 6)), 0);
        ItemStack paint = new ItemStack(ModernWarfareRegistries.FACTORY_PAINT_KIT, 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, paint);
        tank.interact(player, InteractionHand.MAIN_HAND, tank.position());
        check(tank.markedFor().equals(teams.teamOf(player.getUUID()).orElseThrow().id()) && paint.getCount() == 2, "whoever paints it puts their team's markings on it");
        tank.interact(player, InteractionHand.MAIN_HAND, tank.position());
        check(paint.getCount() == 2, "it has both already");

        for (String name : List.of("combat_helmet", "thermal_helmet", "body_armour", "combat_trousers", "combat_boots", "woodland_camo_kit",
                "desert_camo_kit", "arctic_camo_kit")) {
            check(helper.getLevel().getServer().getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, ModernWarfare.id(name))).isPresent(),
                    "no recipe for " + name);
        }
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }
}
