package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.mortar.MortarRound;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.conasg.modernwarfare.mc.mortar.MortarEntity.Report;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Order;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Problem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** The mortar: set down, aimed, fired and picked up. */
public final class MortarGameTests {

    private static void check(boolean fine, String wrong) {
        if (!fine) {
            throw assertFail(wrong);
        }
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = GameTestFixtures.connectedPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(4.5, 1, 2.5)));
        player.setYRot(0);
        player.setXRot(0);
        return player;
    }

    private static MortarEntity set(GameTestHelper helper, ServerPlayer player) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            }
        }
        ItemStack stack = new ItemStack(ModernWarfareRegistries.MORTAR);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(helper.absoluteVec(new Vec3(4.5, 1, 4.5)), Direction.UP, helper.absolutePos(new BlockPos(4, 0, 4)), false)));
        List<MortarEntity> there = helper.getLevel().getEntitiesOfClass(MortarEntity.class, helper.getBounds());
        check(stack.isEmpty() && there.size() == 1, "it should stand there and have left the hand");
        return there.getFirst();
    }

    private static void use(ServerPlayer player, ItemStack held, MortarEntity mortar) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        mortar.interact(player, InteractionHand.MAIN_HAND, mortar.position());
    }

    private static List<BallisticMissileEntity> rounds(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(BallisticMissileEntity.class, helper.getBounds().inflate(4, 60, 4));
    }

    /** One round at a time, up and ahead, and only under open sky. */
    public void mortarFires(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        MortarEntity mortar = set(helper, player);
        ItemStack rounds = new ItemStack(ModernWarfareRegistries.MORTAR_ROUND, 3);
        BlockPos roof = new BlockPos(4, 7, 5);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            for (BlockPos at : BlockPos.betweenClosed(roof.offset(-2, 0, -2), roof.offset(2, 0, 3))) {
                helper.setBlock(at, Blocks.STONE);
            }
            use(player, rounds, mortar);
            check(rounds.getCount() == 3, "not under a roof");
            for (BlockPos at : BlockPos.betweenClosed(roof.offset(-2, 0, -2), roof.offset(2, 0, 3))) {
                helper.setBlock(at, Blocks.AIR);
            }
            use(player, rounds, mortar);
            use(player, rounds, mortar);
            check(rounds.getCount() == 2, "one goes in, not " + rounds.getCount() + " left");
        }).thenWaitUntil(() -> check(!rounds(helper).isEmpty(), "it should fire")).thenExecute(() -> {
            BallisticMissileEntity shell = rounds(helper).getFirst();
            Vec3 way = shell.getDeltaMovement();
            check(way.y > 0 && way.z > 0 && way.y > way.z, "steeply, the way it was set down: " + way);
            check(shell.isClientMortarRound() && !shell.isClientGuidedRocket(), "it should look like what it is");
            check(mortar.report() == Report.FLYING, "in the air, not " + mortar.report());
            shell.discard();
        }).thenIdle(MortarRound.PAUSE + 2).thenExecute(() -> {
            use(player, rounds, mortar);
            check(rounds.getCount() == 1, "and then the next");
        }).thenWaitUntil(() -> check(!rounds(helper).isEmpty(), "it should fire again")).thenExecute(() -> {
            rounds(helper).forEach(BallisticMissileEntity::discard);
            player.discard();
            mortar.discard();
        }).thenSucceed();
    }

    /** Someone at the sight turns it, nobody else can meanwhile, and it goes back into the pocket. */
    public void mortarIsAimedAndPickedUp(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        ServerPlayer other = player(helper);
        MortarEntity mortar = set(helper, player);
        double before = mortar.distance(1);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            use(player, ItemStack.EMPTY, mortar);
            check(mortar.isGunner(player), "at the sight");
            use(other, ItemStack.EMPTY, mortar);
            check(mortar.isGunner(player), "one at a time");
        }).thenExecuteFor(40, () -> {
            mortar.hold(player, 1, 1, false);
            mortar.hold(other, -1, -1, true);
        }).thenExecute(() -> {
            check(mortar.turned() > Math.toRadians(2), "to the left: " + mortar.turned());
            check(mortar.answer(player, ask(Order.ASK, BlockPos.ZERO)).wheels().distance() > before + 10, "and further");
        }).thenIdle(25).thenExecute(() -> {
            check(mortar.gunner() < 0, "whoever says nothing has left");
            player.setShiftKeyDown(true);
            use(player, ItemStack.EMPTY, mortar);
            check(mortar.isRemoved() && player.getInventory().contains(new ItemStack(ModernWarfareRegistries.MORTAR)), "back in the pocket");
            player.discard();
            other.discard();
        }).thenSucceed();
    }

    /** The tablet says how to turn it and turns nothing itself. */
    public void mortarListensToTheTablet(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        MortarEntity mortar = set(helper, player);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            ItemStack tablet = new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET);
            use(player, tablet, mortar);
            CommsSlotContainer.setTabletItem(player, tablet.copy());
            BlockPos here = mortar.blockPosition();
            FirePayloads.Status aimed = FirePayloads.answer(player, ask(Order.TARGET, here.offset(60, 0, 200)));
            check(aimed.wheels() != null && aimed.problem() == Problem.NONE, "in range, not " + aimed);
            check(aimed.wheels().turn() > 14 && aimed.wheels().turn() < 19 && aimed.wheels().reaches(), "a little to the left: " + aimed.wheels());
            check(Math.abs(mortar.turned()) < 1e-6 && !aimed.onAim(), "but nothing turns by itself");
            check(FirePayloads.answer(player, ask(Order.TARGET, here.offset(0, 0, 20))).problem() == Problem.TOO_NEAR, "too near");
            check(FirePayloads.answer(player, ask(Order.TARGET, here.offset(0, 0, MortarArc.FURTHEST + 100))).problem() == Problem.TOO_FAR, "too far");
            check(!FirePayloads.answer(player, ask(Order.TARGET, here.offset(-100, 0, -100))).wheels().reaches(), "behind it");
            check(FirePayloads.answer(player, ask(Order.STOW, here)).problem() == Problem.NO_TARGET, "forgotten");
            player.discard();
            mortar.discard();
        }).thenSucceed();
    }

    /** What nobody saw is not told. What somebody did see is. */
    public void mortarRoundsAreSpotted(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        MortarEntity mortar = set(helper, player);
        BlockPos hit = mortar.blockPosition().offset(1, 0, 3); // within the walls of the arena
        ItemStack round = new ItemStack(ModernWarfareRegistries.MORTAR_ROUND, 1);
        helper.startSequence().thenIdle(5).thenExecute(() -> use(player, round, mortar))
                .thenWaitUntil(() -> check(!rounds(helper).isEmpty(), "it should fire")).thenExecute(() -> {
                    rounds(helper).forEach(BallisticMissileEntity::discard);
                    player.setYRot(180);
                    mortar.landed(helper.getLevel(), hit);
                    check(mortar.report() == Report.UNSEEN, "they looked away: " + mortar.report());
                    player.setYRot(0);
                    mortar.landed(helper.getLevel(), hit);
                    check(mortar.report() == Report.SEEN, "in plain sight: " + mortar.report());
                    check(!mortar.landing().marked() && mortar.landing().along() == 3 && mortar.landing().left() == 1, "3 away and 1 to the left: " + mortar.landing());
                    player.discard();
                    mortar.discard();
                }).thenSucceed();
    }

    private static FirePayloads.Ask ask(Order order, BlockPos at) {
        return new FirePayloads.Ask(order, at.getX(), at.getZ());
    }
}
