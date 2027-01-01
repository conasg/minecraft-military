package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.core.gun.Attachment.Place;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.core.gun.SeekerLock;
import com.conasg.modernwarfare.core.gun.Support;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.gun.AttachmentItem;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.gun.WeaponBenchMenu;
import com.conasg.modernwarfare.mc.gun.GunRest;
import com.conasg.modernwarfare.mc.gun.GunSeeker;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.Shells;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.stream.Stream;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.spawnHoverTarget;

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

    private static ServerPlayer target(GameTestHelper helper, boolean armoured) {
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 1, 4.5));
        player.teleportTo(at.x, at.y, at.z);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setYBodyRot(0);
        if (armoured) {
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModernWarfareRegistries.COMBAT_HELMET));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModernWarfareRegistries.BODY_ARMOUR));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(ModernWarfareRegistries.COMBAT_TROUSERS));
        }
        return player;
    }

    /** From straight ahead of somebody who faces south. */
    private static void strike(ServerPlayer target, ShellKind kind, double across, double up) {
        Vec3 from = target.position().add(across, up, 2);
        Shells.fireByHand(target.level(), target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(20), e -> e != target).getFirst(), kind, from, new Vec3(0, 0, -1), false);
    }

    /** Bullets hurt by where they strike. A plate holds for a while and a helmet too, and a leg never costs a life at once. */
    public void gunshotsHurtByWhereTheyStrike(GameTestHelper helper) {
        helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(1, 1, 1));
        ServerPlayer bare = target(helper, false);
        ServerPlayer[] armoured = new ServerPlayer[1];
        ShellKind round = RIFLE.round();
        helper.startSequence().thenExecute(() -> strike(bare, round, 0.12, 0.3)).thenIdle(3).thenExecute(() -> {
            check(Math.abs(lost(bare) - round.onBodies() * 0.7) < 0.1, "the leg lost " + lost(bare));
            strike(bare, round, 0, 1.7);
        }).thenIdle(3).thenExecute(() -> {
            check(Wounds.is(bare), "a shot to a bare head should bring them down");
            bare.discard();
            armoured[0] = target(helper, true);
            strike(armoured[0], round, 0, 1.1);
        }).thenIdle(3).thenExecute(() -> {
            check(lost(armoured[0]) > 1 && lost(armoured[0]) < 3, "through the plate came " + lost(armoured[0]));
            strike(armoured[0], round, 0, 1.7);
        }).thenIdle(3).thenExecute(() -> {
            check(armoured[0].isAlive() && lost(armoured[0]) < 7, "the helmet should hold, lost " + lost(armoured[0]));
            armoured[0].setHealth(20);
            for (int i = 0; i < 7; i++) { // with the one before, as many as it takes
                strike(armoured[0], round, 0, 1.1);
            }
        }).thenIdle(3).thenExecute(() -> {
            check(armoured[0].isAlive(), "the plate should hold until it breaks");
            check(armoured[0].getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "and be gone by now");
            armoured[0].setHealth(20);
            strike(armoured[0], round, 0, 1.1);
            strike(armoured[0], round, 0, 1.1);
        }).thenIdle(3).thenExecute(() -> {
            check(Wounds.is(armoured[0]), "two in the chest without it");
            armoured[0].discard();
        }).thenSucceed();
    }

    /** What a cannon fires goes through any plate and kills, also in the leg. */
    public void cannonRoundsKillThroughArmour(GameTestHelper helper) {
        helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(1, 1, 1));
        ServerPlayer player = target(helper, true);
        helper.startSequence().thenExecute(() -> strike(player, ShellKind.ARMOUR_PIERCING, 0.12, 0.3)).thenIdle(3).thenExecute(() -> {
            check(!player.isAlive(), "lost only " + lost(player));
            player.discard();
        }).thenSucceed();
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

    /** Changing rounds swaps the magazine and gives back what was in it. With the last of one kind gone, the other goes in. */
    public void marksmanChangesRounds(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        GunKind kind = GunKind.MARKSMAN_RIFLE;
        ItemStack gun = new ItemStack(ModernWarfareRegistries.MARKSMAN_RIFLE);
        gun.set(ModernWarfareRegistries.GUN_ROUNDS, 20);
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        check(!GunHandling.reload(player, true), "there are no others");
        player.getInventory().setItem(20, new ItemStack(ModernWarfareRegistries.PIERCING_ROUNDS, 7));
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            check(!GunHandling.reload(player), "it is full");
            check(GunHandling.reload(player, true), "a full one can be changed too");
        }).thenIdle(kind.reloadTicks(false) - 5).thenExecute(() -> check(!GunItem.isPiercing(player.getMainHandItem()) && GunItem.rounds(player.getMainHandItem()) == 20, "not yet"))
                .thenIdle(10).thenExecute(() -> {
                    ItemStack now = player.getMainHandItem();
                    check(GunItem.isPiercing(now) && GunItem.rounds(now) == 7 && GunItem.carried(player, kind, true) == 0, "the seven go in");
                    check(GunItem.carried(player, kind, false) == 20, "and the twenty come out, not " + GunItem.carried(player, kind, false));
                    check(GunItem.loaded(kind, now) == ShellKind.PIERCING_ROUND, "it fires them");
                    check(!GunHandling.reload(player), "no more of these");
                    now.set(ModernWarfareRegistries.GUN_ROUNDS, 0);
                    check(GunHandling.reload(player), "then the ordinary ones");
                }).thenIdle(kind.reloadTicks(true) + 3).thenExecute(() -> {
                    check(!GunItem.isPiercing(player.getMainHandItem()) && GunItem.rounds(player.getMainHandItem()) == 20, "all twenty are back in");
                    check(GunItem.carried(player, kind, false) == 0 && GunItem.carried(player, kind, true) == 0, "and none are made of nothing");
                }).thenExecute(player::discard).thenSucceed();
    }

    /** What goes on a gun comes out of the pockets and what comes off goes back there. Nothing else in the gun changes. */
    public void benchFitsAttachments(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, ModernWarfareRegistries.WEAPON_BENCH);
        var inventory = player.getInventory();
        inventory.clearContent();
        ItemStack gun = new ItemStack(ModernWarfareRegistries.MARKSMAN_RIFLE);
        gun.set(ModernWarfareRegistries.GUN_ROUNDS, 11);
        gun.set(ModernWarfareRegistries.GUN_PIERCING, true);
        inventory.setItem(20, gun);
        inventory.setItem(21, new ItemStack(ModernWarfareRegistries.ASSAULT_RIFLE));
        inventory.setItem(5, new ItemStack(ModernWarfareRegistries.MOD_THERMAL_OPTICS, 2));
        WeaponBenchMenu menu = new WeaponBenchMenu(1, inventory, helper.absolutePos(at));
        check(!fit(menu, player, 21, Place.FRONT, Attachment.THERMAL_OPTICS), "no thermal camera without a scope");
        check(!fit(menu, player, 20, Place.MUZZLE, Attachment.SUPPRESSOR), "nor anything that is not there");
        check(fit(menu, player, 20, Place.FRONT, Attachment.THERMAL_OPTICS) && setup(player, 20).thermal(), "the marksman rifle takes it");
        check(inventory.countItem(ModernWarfareRegistries.MOD_THERMAL_OPTICS) == 1, "one of the two");
        check(fit(menu, player, 20, Place.SIGHT, null) && setup(player, 20).sight() == null && !setup(player, 20).thermal(), "without its scope only iron sights are left");
        check(inventory.countItem(ModernWarfareRegistries.GUN_LONG_SCOPE) == 1 && inventory.countItem(ModernWarfareRegistries.MOD_THERMAL_OPTICS) == 2, "both are back in the pockets");
        check(GunItem.rounds(inventory.getItem(20)) == 11 && GunItem.isPiercing(inventory.getItem(20)), "its rounds stay in it");
        check(fit(menu, player, 21, Place.SIGHT, Attachment.LONG_SCOPE) && setup(player, 21).hasScope(), "the same scope goes on the other rifle");
        check(inventory.countItem(ModernWarfareRegistries.GUN_RED_DOT) == 1 && inventory.countItem(ModernWarfareRegistries.GUN_LONG_SCOPE) == 0, "in place of its red dot");
        check(fit(menu, player, 20, Place.SIGHT, Attachment.RED_DOT), "which goes on the first");
        check(!fit(menu, player, 5, Place.SIGHT, null) && !menu.clickMenuButton(player, -1) && !menu.clickMenuButton(player, 1 << 20), "nonsense does nothing");
        fit(menu, player, 20, Place.SIGHT, null);
        fit(menu, player, 21, Place.SIGHT, null);
        fit(menu, player, 20, Place.SIGHT, Attachment.LONG_SCOPE);
        ItemStack made = new ItemStack(ModernWarfareRegistries.MARKSMAN_RIFLE);
        check(ItemStack.isSameItem(inventory.getItem(20), made) && inventory.getItem(20).get(ModernWarfareRegistries.GUN_SIGHT) == null, "a gun as it was made is like new");
        inventory.clearContent();
        ItemStack rifle = new ItemStack(ModernWarfareRegistries.ASSAULT_RIFLE);
        rifle.set(ModernWarfareRegistries.GUN_ROUNDS, 30);
        inventory.setItem(20, rifle);
        for (Attachment part : new Attachment[] {Attachment.ASSAULT_RIFLE_SHORT_MAGAZINE, Attachment.MARKSMAN_RIFLE_SHORT_MAGAZINE, Attachment.HEAVY_STOCK, Attachment.BIPOD}) {
            inventory.add(new ItemStack(AttachmentItem.of(part)));
        }
        check(!fit(menu, player, 20, Place.MAGAZINE, Attachment.MARKSMAN_RIFLE_SHORT_MAGAZINE), "the magazine of another gun does not fit");
        check(!fit(menu, player, 20, Place.STOCK, Attachment.BIPOD), "nor does a bipod for a stock");
        check(fit(menu, player, 20, Place.MAGAZINE, Attachment.ASSAULT_RIFLE_SHORT_MAGAZINE) && GunItem.rounds(inventory.getItem(20)) == 20, "a short magazine holds 20");
        check(inventory.countItem(ModernWarfareRegistries.RIFLE_ROUNDS) == 10, "the other ten are back in the pockets");
        check(fit(menu, player, 20, Place.STOCK, Attachment.HEAVY_STOCK) && setup(player, 20).at(Place.STOCK) == Attachment.HEAVY_STOCK, "a stock goes on");
        check(fit(menu, player, 20, Place.LOWER_RAIL, Attachment.BIPOD) && inventory.countItem(AttachmentItem.of(Attachment.FOREGRIP)) == 1, "the bipod takes the place of the foregrip");
        check(setup(player, 20).at(Place.MAGAZINE) == Attachment.ASSAULT_RIFLE_SHORT_MAGAZINE, "and everything else stays");
        inventory.add(new ItemStack(AttachmentItem.of(Attachment.LASER)));
        check(!GunItem.toggle(inventory.getItem(20)), "nothing there to switch on");
        check(fit(menu, player, 20, Place.SIDE_RAIL, Attachment.LASER) && !GunItem.isShining(inventory.getItem(20)), "a laser goes on, and is off");
        check(GunItem.toggle(inventory.getItem(20)) && GunItem.isShining(inventory.getItem(20)), "until it is switched on");
        check(fit(menu, player, 20, Place.SIDE_RAIL, null) && inventory.getItem(20).get(ModernWarfareRegistries.GUN_SHINES) == null, "without it nothing shines");
        check(fit(menu, player, 20, Place.MAGAZINE, null) && fit(menu, player, 20, Place.STOCK, null) && fit(menu, player, 20, Place.LOWER_RAIL, Attachment.FOREGRIP), "all comes off again");
        check(inventory.getItem(20).get(ModernWarfareRegistries.GUN_PARTS) == null && GunItem.rounds(inventory.getItem(20)) == 20, "and leaves no trace");
        helper.setBlock(at, Blocks.AIR);
        check(!fit(menu, player, 20, Place.SIGHT, null), "no bench, no change");
        player.discard();
        helper.succeed();
    }

    /** It takes longer and 45 go in. */
    public void largeMagazinesTakeMore(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().clearContent();
        ItemStack gun = new ItemStack(ModernWarfareRegistries.ASSAULT_RIFLE);
        GunItem.fit(gun, GunSetup.of(GunKind.ASSAULT_RIFLE).with(Place.MAGAZINE, Attachment.ASSAULT_RIFLE_EXTENDED_MAGAZINE));
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        player.getInventory().setItem(9, new ItemStack(ModernWarfareRegistries.RIFLE_ROUNDS, 60));
        int takes = GunItem.setup(GunKind.ASSAULT_RIFLE, gun).reloadTicks(true);
        check(takes > GunKind.ASSAULT_RIFLE.reloadTicks(true) + 5, "it takes longer, not " + takes);
        helper.startSequence().thenExecute(() -> check(GunHandling.reload(player), "it can be loaded")).thenIdle(takes - 3)
                .thenExecute(() -> check(GunItem.rounds(player.getMainHandItem()) == 0, "not yet")).thenIdle(5).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 45, "45 go in, not " + GunItem.rounds(player.getMainHandItem()));
                    check(player.getInventory().countItem(ModernWarfareRegistries.RIFLE_ROUNDS) == 15, "out of the pockets");
                    check(!GunHandling.reload(player), "and then it is full");
                    player.discard();
                }).thenSucceed();
    }

    private static boolean fit(WeaponBenchMenu menu, ServerPlayer player, int slot, Place place, Attachment attachment) {
        return menu.clickMenuButton(player, WeaponBenchMenu.button(slot, place, attachment));
    }

    private static GunSetup setup(ServerPlayer player, int slot) {
        return GunItem.setup(player.getInventory().getItem(slot));
    }

    /** A plate is no help against them: two in the chest, or one through the helmet. */
    public void piercingRoundsGoThroughPlates(GameTestHelper helper) {
        helper.spawnWithNoFreeWill(EntityTypes.PILLAGER, new BlockPos(1, 1, 1));
        ServerPlayer chest = target(helper, true);
        ServerPlayer[] head = new ServerPlayer[1];
        ShellKind round = ShellKind.PIERCING_ROUND;
        helper.startSequence().thenExecute(() -> strike(chest, round, 0, 1.1)).thenIdle(3).thenExecute(() -> {
            check(Math.abs(lost(chest) - round.onBodies() * 1.7) < 0.1, "through the plate came " + lost(chest));
            check(!Wounds.is(chest), "one is not enough");
            strike(chest, round, 0, 1.1);
        }).thenIdle(3).thenExecute(() -> {
            check(Wounds.is(chest), "two are");
            chest.discard();
            head[0] = target(helper, true);
            strike(head[0], round, 0, 1.7);
        }).thenIdle(3).thenExecute(() -> {
            check(Wounds.is(head[0]), "the helmet should not help, lost " + lost(head[0]));
            head[0].discard();
        }).thenSucceed();
    }

    private static ServerPlayer launcher(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.ANTI_TANK_LAUNCHER));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        return player;
    }

    /** Not from the hip, explodes on impact, and thrown away afterwards. */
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
                .thenIdle(10).thenExecute(() -> {
                    check(!target.isAlive(), "a direct hit kills, it lost " + lost(target));
                    check(helper.getBlockState(new BlockPos(5, 1, 6)).isAir(), "explosion should break nearby planks");
                    check(GunItem.rounds(player.getMainHandItem()) == 0, "one rocket");
                }).thenIdle(14).thenExecute(() -> {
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

    /** One tube goes on, takes its time, and no more while that is on. */
    public void javelinReloads(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        GunKind kind = GunKind.JAVELIN;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.JAVELIN));
        check(GunItem.rounds(player.getMainHandItem()) == 0, "a new one is only the sight");
        check(!GunHandling.reload(player), "there is no tube");
        player.getInventory().setItem(20, new ItemStack(ModernWarfareRegistries.JAVELIN_TUBE, 2));
        helper.startSequence().thenIdle(3).thenExecute(() -> check(GunHandling.reload(player), "there are two"))
                .thenIdle(kind.reloadTicks(true) - 5).thenExecute(() -> check(GunItem.rounds(player.getMainHandItem()) == 0, "not yet"))
                .thenIdle(10).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 1 && GunItem.carried(player, kind) == 1, "one of the two goes on");
                    check(!GunHandling.reload(player), "there is one on it");
                }).thenExecute(player::discard).thenSucceed();
    }

    private static ServerPlayer javelinShooter(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        ItemStack javelin = new ItemStack(ModernWarfareRegistries.JAVELIN);
        javelin.set(ModernWarfareRegistries.GUN_ROUNDS, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, javelin);
        player.startUsingItem(InteractionHand.MAIN_HAND);
        return player;
    }

    private static VehicleEntity parkLeopard(GameTestHelper helper, int distance) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                helper.setBlock(new BlockPos(1 + distance + dx, 0, 4 + dz), Blocks.STONE);
            }
        }
        VehicleEntity tank = new VehicleEntity(ModernWarfareRegistries.LEOPARD, helper.getLevel(), Vehicles.LEOPARD);
        tank.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + distance, 1, 4))), 0f);
        helper.getLevel().addFreshEntity(tank);
        return tank;
    }

    static void lookAt(ServerPlayer player, Vec3 target) {
        Vec3 way = target.subtract(player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(pitch);
    }

    /** Refuses to fire without a lock. */
    public void javelinNeedsLock(GameTestHelper helper) {
        ServerPlayer player = javelinShooter(helper);
        helper.startSequence()
                .thenExecuteFor(GunKind.JAVELIN.aimTicks() + 2, player::doTick)
                .thenExecute(() -> {
                    check(!GunHandling.fire(player, player.getYRot(), player.getXRot(), 0), "must not fire without a lock");
                    check(GunItem.rounds(player.getMainHandItem()) == 1, "tube must stay loaded");
                })
                .thenExecute(player::discard)
                .thenSucceed();
    }

    /** Smoke between shooter and target breaks the lock and stops firing. */
    public void javelinSmokeStopsLock(GameTestHelper helper) {
        ServerPlayer player = javelinShooter(helper);
        VehicleEntity tank = parkLeopard(helper, 36);
        helper.startSequence()
                .thenExecuteFor(GunKind.JAVELIN.aimTicks() + SeekerLock.TAKES + 4, () -> {
                    lookAt(player, HunterMissileEntity.middle(tank));
                    player.doTick();
                })
                .thenExecute(() -> {
                    check(GunSeeker.lockedTarget(player) == tank, "should be locked before smoke, status=" + GunSeeker.statusOf(player));
                    Vec3 mid = player.getEyePosition().lerp(HunterMissileEntity.middle(tank), 0.5);
                    PlumeSpec smoke = PlumeSpec.builder(mid.x, mid.y, mid.z, PlumeSpec.Kind.SMOKE)
                            .radiusBlocks(10)
                            .durationTicks(200)
                            .emitterTicks(80)
                            .seed(11L)
                            .build();
                    OverpressureEngine.releasePlume(helper.getLevel(), smoke);
                })
                .thenExecuteFor(25, () -> {
                    lookAt(player, HunterMissileEntity.middle(tank));
                    player.doTick();
                })
                .thenExecute(() -> {
                    check(GunSeeker.lockedTarget(player) == null, "smoke must break lock");
                    check(GunSeeker.statusOf(player) == GunSeeker.Status.SMOKE, "expected SMOKE status, got " + GunSeeker.statusOf(player));
                    check(!GunHandling.fire(player, player.getYRot(), player.getXRot(), 0), "must not fire through smoke");
                })
                .thenExecute(() -> {
                    tank.discard();
                    player.discard();
                })
                .thenSucceed();
    }

    /** One shot empties the sight, keeps the sight in hand, and drops an empty tube. */
    public void javelinEmptiesAndDropsTube(GameTestHelper helper) {
        ServerPlayer player = javelinShooter(helper);
        VehicleEntity tank = parkLeopard(helper, 40);
        helper.startSequence()
                .thenExecuteFor(GunKind.JAVELIN.aimTicks() + SeekerLock.TAKES + 4, () -> {
                    lookAt(player, HunterMissileEntity.middle(tank));
                    player.doTick();
                })
                .thenExecute(() -> {
                    check(GunSeeker.lockedTarget(player) == tank, "should be locked before firing");
                    check(GunHandling.fire(player, player.getYRot(), player.getXRot(), 0), "locked javelin should fire");
                    check(player.getMainHandItem().is(ModernWarfareRegistries.JAVELIN), "sight should stay in hand");
                    check(GunItem.rounds(player.getMainHandItem()) == 0, "sight should be empty after shot");
                    check(GunSeeker.lockedTarget(player) == null, "lock should clear after firing");
                    helper.assertItemEntityPresent(ModernWarfareRegistries.EMPTY_LAUNCHER_TUBE);
                })
                .thenExecute(() -> {
                    tank.discard();
                    player.discard();
                })
                .thenSucceed();
    }

    /** A locked top-attack shot climbs and destroys a parked Leopard tank. */
    public void javelinHitsVehicle(GameTestHelper helper) {
        ServerPlayer player = javelinShooter(helper);
        VehicleEntity tank = parkLeopard(helper, 45);
        helper.startSequence()
                .thenExecuteFor(GunKind.JAVELIN.aimTicks() + SeekerLock.TAKES + 4, () -> {
                    lookAt(player, HunterMissileEntity.middle(tank));
                    player.doTick();
                })
                .thenExecute(() -> {
                    check(GunSeeker.lockedTarget(player) == tank, "should be locked before firing");
                    check(GunHandling.fire(player, player.getYRot(), player.getXRot(), 0), "locked javelin should fire");
                })
                .thenWaitUntil(() -> check(tank.damage().isBurning() || tank.damage().isWreck(),
                        "tank still has " + tank.damage().health() + " health"))
                .thenExecute(() -> {
                    tank.discard();
                    player.discard();
                })
                .thenSucceed();
    }

    /** One Stinger tube clips onto the gripstock, takes its time, and no more while loaded. */
    public void stingerReloads(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        GunKind kind = GunKind.STINGER;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.STINGER));
        check(GunItem.rounds(player.getMainHandItem()) == 0, "a new gripstock is empty");
        check(!GunHandling.reload(player), "there is no tube");
        player.getInventory().setItem(20, new ItemStack(ModernWarfareRegistries.STINGER_TUBE, 2));
        helper.startSequence().thenIdle(3).thenExecute(() -> check(GunHandling.reload(player), "there are two"))
                .thenIdle(kind.reloadTicks(true) - 5).thenExecute(() -> check(GunItem.rounds(player.getMainHandItem()) == 0, "not yet"))
                .thenIdle(10).thenExecute(() -> {
                    check(GunItem.rounds(player.getMainHandItem()) == 1 && GunItem.carried(player, kind) == 1, "one of the two goes on");
                    check(!GunHandling.reload(player), "there is one on it");
                }).thenExecute(player::discard).thenSucceed();
    }

    /** What lies on the crafting table makes the right thing. */
    public void launchersCanBeMade(GameTestHelper helper) {
        String plate = "modern_engineering:steel_plate";
        String board = "modern_engineering:circuit_board";
        String computer = "modern_warfare:guidance_computer";
        String motor = "modern_warfare:rocket_motor";
        String copper = "copper_ingot";
        makes(helper, ModernWarfareRegistries.STINGER, plate, "modern_warfare:iff_transponder", plate, board, computer, board, plate, "redstone_block", plate);
        makes(helper, ModernWarfareRegistries.STINGER_TUBE, "glass_pane", computer, plate, copper, "gunpowder", copper, plate, motor, plate);
        makes(helper, ModernWarfareRegistries.JAVELIN, plate, "modern_engineering:optical_assembly", plate, board, "modern_warfare:mod_thermal_optics", computer, plate, "redstone_block", plate);
        makes(helper, ModernWarfareRegistries.JAVELIN_TUBE, plate, computer, plate, copper, "tnt", copper, plate, motor, plate);
        helper.succeed();
    }

    static void makes(GameTestHelper helper, Item wanted, String... table) {
        CraftingInput input = CraftingInput.of(3, 3, Stream.of(table).map(id -> new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)))).toList());
        ItemStack made = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
                .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
        check(made.is(wanted) && made.getCount() == 1, "should make " + wanted + ", not " + made);
    }

    /** Ignores ground vehicles, locks onto an airborne target, empties the gripstock, and intercepts it. */
    public void stingerLocksAirOnly(GameTestHelper helper) {
        ServerPlayer player = shooter(helper, 0, 0);
        ItemStack stinger = new ItemStack(ModernWarfareRegistries.STINGER);
        stinger.set(ModernWarfareRegistries.GUN_ROUNDS, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, stinger);
        player.startUsingItem(InteractionHand.MAIN_HAND);
        VehicleEntity tank = parkLeopard(helper, 36);
        CruiseMissileEntity airTarget = spawnHoverTarget(helper, new BlockPos(40, 18, 4));

        helper.startSequence()
                .thenExecuteFor(GunKind.STINGER.aimTicks() + SeekerLock.TAKES + 2, () -> {
                    lookAt(player, HunterMissileEntity.middle(tank));
                    player.doTick();
                })
                .thenExecute(() -> {
                    check(GunSeeker.lockedTarget(player) == null, "Stinger must ignore parked ground tank");
                    check(!GunHandling.fire(player, player.getYRot(), player.getXRot(), 0), "must not fire at ground tank");
                })
                .thenExecuteFor(SeekerLock.TAKES + 4, () -> {
                    lookAt(player, HunterMissileEntity.middle(airTarget));
                    player.doTick();
                })
                .thenExecute(() -> {
                    check(GunSeeker.lockedTarget(player) == airTarget, "Stinger should lock onto airborne target, status=" + GunSeeker.statusOf(player));
                    check(GunHandling.fire(player, player.getYRot(), player.getXRot(), 0), "locked Stinger should fire");
                    check(player.getMainHandItem().is(ModernWarfareRegistries.STINGER), "gripstock stays in hand");
                    check(GunItem.rounds(player.getMainHandItem()) == 0, "gripstock is empty after shot");
                    helper.assertItemEntityPresent(ModernWarfareRegistries.EMPTY_LAUNCHER_TUBE);
                })
                .thenWaitUntil(() -> check(airTarget.isRemoved() || !airTarget.isAlive() || airTarget.isCrippled(),
                        "airborne target should be intercepted"))
                .thenExecute(() -> {
                    tank.discard();
                    airTarget.discard();
                    player.discard();
                })
                .thenSucceed();
    }
}
