package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

import com.conasg.modernwarfare.core.medic.Defibrillator;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.medic.DefibrillatorItem;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public final class WoundedGameTests {

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static void shoot(GameTestHelper helper, ServerPlayer player) {
        player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 30);
    }

    /** They lie there with all they carry, nothing more happens to them, and after their time they die. */
    public void theWoundedDieAfterTheirTime(GameTestHelper helper) {
        ServerPlayer player = RagdollGameTests.somebody(helper);
        player.getInventory().add(new ItemStack(Items.DIAMOND, 3));
        long fell = helper.getLevel().getGameTime();
        helper.startSequence().thenExecute(() -> {
            shoot(helper, player);
            check(Wounds.is(player) && player.isAlive() && Ragdolls.is(player), "should lie there wounded");
            check(!player.canBeSeenAsEnemy(), "creatures leave them alone");
        }).thenIdle(200).thenExecute(() -> {
            shoot(helper, player);
            check(Wounds.is(player) && player.isAlive() && Ragdolls.is(player), "still, and not hurt again");
            check(player.getInventory().countItem(Items.DIAMOND) == 3, "with what they carried");
        }).thenWaitUntil(() -> check(!player.isAlive(), "waiting for them to die")).thenExecute(() -> {
            long lasted = helper.getLevel().getGameTime() - fell;
            check(Math.abs(lasted - ModernWarfareConfig.woundedSeconds() * 20L) < 5, "after their time, not " + lasted);
            check(!Wounds.is(player) && Ragdolls.is(player), "and stay there dead");
            player.discard();
        }).thenSucceed();
    }

    /** Somebody with a defibrillator brings them back, by using it as a player does, and they get up. */
    public void aShockBringsThemBack(GameTestHelper helper) {
        ServerPlayer player = RagdollGameTests.somebody(helper);
        ServerPlayer medic = RagdollGameTests.somebody(helper);
        ItemStack paddles = new ItemStack(ModernWarfareRegistries.DEFIBRILLATOR);
        medic.setItemInHand(InteractionHand.MAIN_HAND, paddles);
        medic.teleportTo(medic.getX() + 1.6, medic.getY(), medic.getZ());
        helper.startSequence().thenExecute(() -> {
            medic.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.position());
            medic.gameMode.useItem(medic, helper.getLevel(), paddles, InteractionHand.MAIN_HAND);
            check(!medic.isUsingItem(), "nobody to revive yet");
            shoot(helper, player);
        }).thenIdle(40).thenExecute(() -> {
            medic.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.position());
            medic.gameMode.useItem(medic, helper.getLevel(), paddles, InteractionHand.MAIN_HAND);
            check(medic.isUsingItem(), "should charge");
            for (int i = 0; i < Defibrillator.CHARGES - 2; i++) {
                medic.doTick();
            }
            check(Wounds.is(player), "not before it has charged");
            for (int i = 0; i < 4; i++) {
                medic.doTick();
            }
            check(!Wounds.is(player) && player.isAlive() && player.getHealth() == Defibrillator.HEALTH, "should be back");
            check(DefibrillatorItem.shocks(paddles) == Defibrillator.SHOCKS - 1, "for one shock");
        }).thenWaitUntil(() -> check(!Ragdolls.is(player), "waiting for them to get up")).thenExecute(() -> {
            check(player.isAlive(), "alive");
            shoot(helper, player);
            check(Wounds.is(player), "and can be shot down again");
            player.discard();
            medic.discard();
        }).thenSucceed();
    }

    /** A cannon, lava and the void leave nothing to save, also while somebody lies there. A totem still works. */
    public void someThingsKillAtOnce(GameTestHelper helper) {
        ServerPlayer hard = RagdollGameTests.somebody(helper);
        ServerPlayer burnt = RagdollGameTests.somebody(helper);
        ServerPlayer lucky = RagdollGameTests.somebody(helper);
        lucky.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        helper.startSequence().thenExecute(() -> {
            var sources = helper.getLevel().damageSources();
            hard.hurtServer(helper.getLevel(), sources.generic(), 500);
            check(!hard.isAlive() && !Wounds.is(hard), "nothing left to save");
            shoot(helper, burnt);
            check(Wounds.is(burnt), "only wounded");
            burnt.hurtServer(helper.getLevel(), sources.lava(), 4);
            check(!burnt.isAlive() && !Wounds.is(burnt), "until the lava comes");
            shoot(helper, lucky);
            check(lucky.isAlive() && !Wounds.is(lucky) && lucky.getOffhandItem().isEmpty(), "the totem comes first");
            hard.discard();
            burnt.discard();
            lucky.discard();
        }).thenSucceed();
    }

    /** Whoever is shot in the seat of a parked vehicle falls out beside it. */
    public void theWoundedFallOutOfTheirSeat(GameTestHelper helper) {
        ServerPlayer player = RagdollGameTests.somebody(helper);
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (truck == null) {
            throw assertFail("there should be such a vehicle");
        }
        truck.park(player.position(), 0);
        helper.getLevel().addFreshEntity(truck);
        check(player.startRiding(truck, true, true), "there is room");
        Vec3 from = truck.position();
        helper.startSequence().thenIdle(3).thenExecute(() -> shoot(helper, player)).thenExecute(() -> check(Wounds.is(player) && !player.isPassenger() && Ragdolls.is(player),
                "should fall out")).thenIdle(40).thenExecute(() -> {
            check(Wounds.is(player) && player.position().distanceTo(from) > 0.9, "and lie beside it, not " + player.position().distanceTo(from) + " from its middle");
            player.discard();
            truck.discard();
        }).thenSucceed();
    }
}
