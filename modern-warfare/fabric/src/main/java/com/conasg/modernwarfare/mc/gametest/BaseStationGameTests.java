package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.core.comms.BaseLink;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.BaseStationBlock;
import com.conasg.modernwarfare.mc.comms.BaseStationBlockEntity;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

public final class BaseStationGameTests {

    private static final String TEAM = "t_base_station_test";

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    /** Built step by step, the way somebody would who follows what their tablet says. */
    public void tabletSaysWhatItsBaseStationLacks(GameTestHelper helper) {
        BlockPos at = new BlockPos(3, 2, 3);
        BlockPos mast = new BlockPos(6, 2, 3);
        Vec3 near = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 2, 6)));
        Vec3 far = near.add(120, 0, 0);
        helper.startSequence().thenExecute(() -> {
            check(state(helper, near) == BaseLink.State.NO_BASE, "there is none yet");
            helper.setBlock(at, ModernWarfareRegistries.BASE_STATION);
            helper.getBlockEntity(at, BaseStationBlockEntity.class).setTeamId(TEAM);
        }).thenIdle(25).thenExecute(() -> {
            check(state(helper, near) == BaseLink.State.NO_ANTENNA, "it has no antenna, not " + state(helper, near));
            helper.assertBlockProperty(at, BaseStationBlock.LIT, false);
            helper.setBlock(mast, ModernEngineeringRegistries.SHORT_ANTENNA);
            connectData(helper, at, mast);
        }).thenIdle(25).thenExecute(() -> {
            check(state(helper, near) == BaseLink.State.LINKED && state(helper, far) == BaseLink.State.LINKED, "it should work now, not " + state(helper, far));
            check(state(helper, near.add(5000, 0, 0)) == BaseLink.State.TOO_FAR, "but not everywhere");
            check(CommsWorldRegistry.linkToBase(helper.getLevel(), "t_somebody_else", near).state() == BaseLink.State.NO_BASE, "and not for others");
            helper.assertBlockProperty(at, BaseStationBlock.LIT, true);
            helper.getBlockEntity(at, BaseStationBlockEntity.class).applyEmpDisable(30);
            check(state(helper, near) == BaseLink.State.NO_POWER, "an EMP knocks it out");
        }).thenIdle(65).thenExecute(() -> {
            check(state(helper, near) == BaseLink.State.LINKED, "and it comes back");
            runsOnItsBattery(helper, at, near);
            helper.setBlock(at, Blocks.AIR);
            check(state(helper, near) == BaseLink.State.NO_BASE, "until somebody takes it away");
        }).thenSucceed();
    }

    private static void runsOnItsBattery(GameTestHelper helper, BlockPos at, Vec3 near) {
        BaseStationBlockEntity station = helper.getBlockEntity(at, BaseStationBlockEntity.class);
        ModernWarfareConfig.requirePowerOverride = true;
        try {
            station.check(helper.getLevel());
            check(state(helper, near) == BaseLink.State.NO_POWER, "an empty battery stops it");
            for (int i = 0; i < 4; i++) {
                try (Transaction tx = Transaction.openOuter()) {
                    station.energy().insert(1000, tx);
                    tx.commit();
                }
            }
            int seconds = 0;
            for (station.check(helper.getLevel()); state(helper, near) == BaseLink.State.LINKED && seconds < 100; seconds++) {
                station.check(helper.getLevel());
            }
            check(seconds >= 2 && seconds < 10, "it should go on for as long as the battery holds, not " + seconds + " s");
        } finally {
            ModernWarfareConfig.requirePowerOverride = null;
        }
        station.check(helper.getLevel());
    }

    private static BaseLink.State state(GameTestHelper helper, Vec3 where) {
        return CommsWorldRegistry.linkToBase(helper.getLevel(), TEAM, where).state();
    }
}
