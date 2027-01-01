package com.conasg.modernwarfare.mc.gametest;

import com.conasg.overpressure.mc.api.OverpressureQueries;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flare.Flares;
import com.conasg.modernwarfare.mc.effects.SmokeEffects;
import com.conasg.modernwarfare.mc.ImpactEffects;
import com.conasg.modernwarfare.core.warhead.IlluminationWarhead;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.flare.Flare;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.mortar.MortarRound;
import com.conasg.modernwarfare.core.warhead.ThermiteWarhead;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.conasg.modernwarfare.mc.mortar.MortarEntity.Report;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Order;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Problem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BaseFireBlock;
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

    public void mortarFiresThermite(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        MortarEntity mortar = set(helper, player);
        ItemStack rounds = new ItemStack(ModernWarfareRegistries.MORTAR_INCENDIARY_ROUND, 2);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            use(player, rounds, mortar);
            check(rounds.getCount() == 1 && mortar.filling() == Filling.INCENDIARY, "one goes in");
        }).thenWaitUntil(() -> check(!rounds(helper).isEmpty(), "it should fire")).thenExecute(() -> {
            BallisticMissileEntity shell = rounds(helper).getFirst();
            check(shell.isClientMortarRound() && shell.clientFilling() == Filling.INCENDIARY && !shell.isClientTacticalMissile(), "it should look like what it is");
            shell.discard();
            player.discard();
            mortar.discard();
        }).thenSucceed();
    }

    /** Smoke and flares go down the same tube, and look like what they are. */
    public void mortarFiresSmokeAndFlares(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        MortarEntity mortar = set(helper, player);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            use(player, new ItemStack(ModernWarfareRegistries.MORTAR_SMOKE_ROUND), mortar);
            check(mortar.filling() == Filling.SMOKE && player.getMainHandItem().isEmpty(), "one goes in");
        }).thenWaitUntil(() -> check(!rounds(helper).isEmpty(), "it should fire")).thenExecute(() -> {
            BallisticMissileEntity shell = rounds(helper).getFirst();
            check(shell.isClientMortarRound() && shell.clientFilling() == Filling.SMOKE, "smoke, not " + shell.clientFilling());
            shell.discard();
        }).thenIdle(MortarRound.PAUSE + 2).thenExecute(() -> use(player, new ItemStack(ModernWarfareRegistries.MORTAR_ILLUMINATION_ROUND), mortar))
                .thenWaitUntil(() -> check(!rounds(helper).isEmpty(), "it should fire again")).thenExecute(() -> {
            BallisticMissileEntity shell = rounds(helper).getFirst();
            check(shell.clientFilling() == Filling.ILLUMINATION, "a flare, not " + shell.clientFilling());
            shell.discard();
            player.discard();
            mortar.discard();
        }).thenSucceed();
    }

    /** Its canisters fall, lie there and hide whoever is behind them. All of them feed the same cloud. */
    public void shellLaysSmoke(GameTestHelper helper) {
        pave(helper);
        Vec3 middle = helper.absoluteVec(new Vec3(4.5, 1, 4.5));
        var level = helper.getLevel();
        helper.startSequence().thenExecute(() -> {
            SmokeEffects.open(level, middle.x, middle.y + 8, middle.z, 5, 2);
            check(canisters(helper).size() == 5, "five fall out, not " + canisters(helper).size());
        }).thenWaitUntil(() -> check(canisters(helper).stream().allMatch(GrenadeEntity::onGround), "they land")).thenIdle(100).thenExecute(() -> {
            check(OverpressureQueries.isSmokeOccluded(level, middle.add(-9, 1, 0), middle.add(9, 1, 0)), "nobody sees through it");
            check(canisters(helper).size() == 5, "they go on smoking");
            canisters(helper).forEach(GrenadeEntity::discard);
        }).thenSucceed();
    }

    private static List<GrenadeEntity> canisters(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(GrenadeEntity.class, helper.getBounds().inflate(6, 12, 6));
    }

    /** An illumination shell leaves a flare in the sky and harms nothing below. */
    public void shellLightsFlare(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 40, 4.5));
        helper.startSequence().thenExecute(() -> {
            ImpactEffects.apply(level, ImpactReport.illumination(Conv.core(at), IlluminationWarhead.MORTAR.kind(), com.conasg.modernwarfare.core.math.Vec3.ZERO));
            check(flares(level, at) == 1, "one flare");
        }).thenIdle((int) (Flare.Kind.MORTAR.burns() * 20) + 5).thenExecute(() -> check(flares(level, at) == 0, "burnt out")).thenSucceed();
    }

    private static long flares(net.minecraft.server.level.ServerLevel level, Vec3 at) {
        return Flares.in(level).stream().filter(one -> Conv.mc(one.from()).distanceTo(at) < 1).count();
    }

    private static List<BlockPos> fires(GameTestHelper helper, BlockPos middle, int reach) {
        return BlockPos.betweenClosedStream(middle.offset(-reach, -4, -reach), middle.offset(reach, 6, reach))
                .filter(at -> helper.getLevel().getBlockState(at).getBlock() instanceof BaseFireBlock).map(BlockPos::immutable).toList();
    }

    private static void pave(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    /** Put out, it burns again, until there is nothing left of it. It leaves the ground whole. */
    public void thermiteLightsAgain(GameTestHelper helper) {
        pave(helper);
        ServerLevel level = helper.getLevel();
        BlockPos middle = helper.absolutePos(new BlockPos(4, 1, 4));
        helper.startSequence().thenIdle(5).thenExecute(() -> OverpressureBridge.detonateThermite(level, middle.getX() + 0.5, middle.getY() + 0.1,
                middle.getZ() + 0.5, ThermiteWarhead.MORTAR.megajoules())).thenIdle(80).thenExecute(() -> {
            check(fires(helper, middle, 14).size() >= 5, "it should burn in many places, not " + fires(helper, middle, 14).size());
            fires(helper, middle, 14).forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
            check(fires(helper, middle, 14).isEmpty(), "all put out");
        }).thenIdle(30).thenExecute(() -> check(fires(helper, middle, 14).size() >= 4, "it should be alight again, not " + fires(helper, middle, 14).size()))
                .thenIdle(850).thenExecute(() -> fires(helper, middle, 14).forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState())))
                .thenIdle(40).thenExecute(() -> {
                    check(fires(helper, middle, 14).isEmpty(), "by now it has burnt away");
                    for (int x = 0; x < 9; x++) {
                        helper.assertBlockPresent(Blocks.STONE, new BlockPos(x, 0, 4));
                    }
                }).thenSucceed();
    }

    /** Whoever stands beside it burns. Behind stone walls and under a roof nobody does. */
    public void thermiteStaysOutOfShelter(GameTestHelper helper) {
        pave(helper);
        ServerLevel level = helper.getLevel();
        for (BlockPos at : BlockPos.betweenClosed(new BlockPos(5, 1, 5), new BlockPos(8, 4, 8))) {
            boolean inside = at.getX() > 5 && at.getX() < 8 && at.getZ() > 5 && at.getZ() < 8 && at.getY() < 4;
            helper.setBlock(at, inside ? Blocks.AIR : Blocks.STONE);
        }
        LivingEntity outside = helper.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(2.5, 1, 4.5));
        LivingEntity sheltered = helper.spawnWithNoFreeWill(EntityTypes.COW, new Vec3(7, 1, 7));
        Vec3 burst = helper.absoluteVec(new Vec3(3.5, 1.1, 2.5));
        helper.startSequence().thenIdle(5).thenExecute(() -> OverpressureBridge.detonateThermite(level, burst.x, burst.y, burst.z,
                ThermiteWarhead.MORTAR.megajoules())).thenIdle(60).thenExecute(() -> {
            check(!outside.isAlive() || outside.isOnFire(), "whoever is outside burns");
            check(sheltered.isAlive() && !sheltered.isOnFire() && sheltered.getHealth() > sheltered.getMaxHealth() * 0.7,
                    "whoever is inside does not, health " + sheltered.getHealth());
        // Until all of it has burnt away, or it would set fire to whoever stands here in the next test
        }).thenIdle(850).thenExecute(() -> {
            BlockPos middle = BlockPos.containing(burst);
            fires(helper, middle, 14).forEach(at -> level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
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
