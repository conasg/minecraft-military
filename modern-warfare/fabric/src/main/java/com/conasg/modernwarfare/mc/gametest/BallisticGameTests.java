package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.BallisticLauncherBlockEntity;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.MlrsBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.BallisticFlightSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine integration tests for the ballistic subsystem. */
public class BallisticGameTests {

    // --- Ballistic missiles (boost -> virtual midcourse -> reentry) ---

    /** The full solve→boost→arc→impact profile on a live server (small enough to stay an entity). */
    public void ballisticArcStrikesItsMark(GameTestHelper helper) {
        // Again during the flight: old test sites can load as the missile nears them, still armed.
        helper.onEachTick(() -> {
            if (helper.getTick() % 10 == 0) {
                silenceForeignRadars(helper);
            }
        });
        silenceForeignRadars(helper);
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 5, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(41, 2, 6)));
        BallisticConfig config = demoBallisticConfig();

        BallisticSolver.Solution solution =
                BallisticSolver.solve(corePos(spawn), corePos(target), config)
                        .orElseThrow(() -> assertFail("no fire solution in the arena envelope"));

        BallisticMissileEntity missile =
                new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
        missile.setPos(spawn.x, spawn.y, spawn.z);
        missile.launchBallistic(0, solution, corePos(target), config,
                ModernWarfareRegistries.BALLISTIC_HE, new MarkerWarhead(), new FlatTerrain(footY));
        level.addFreshEntity(missile);

        helper.succeedWhen(() -> {
            FlightStatus status = missile.flightStatus();
            if (status != FlightStatus.HIT) {
                throw assertFail("ballistic arc not on target yet (status=" + status + ")");
            }
        });
    }

    /** A visible boost-phase ballistic entity restores both its flight and manager mission. */
    public void ballisticBoostSurvivesSaveAndReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 5, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(41, 2, 6)));
        BallisticConfig config = demoBallisticConfig();
        BallisticSolver.Solution solution = BallisticSolver.solve(corePos(spawn), corePos(target), config)
                .orElseThrow(() -> assertFail("no fire solution in the arena envelope"));
        BallisticFlightManager manager = BallisticFlightManager.get(level);
        int missionId = manager.register("BLUFOR");

        BallisticMissileEntity missile =
                new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
        missile.setPos(spawn.x, spawn.y, spawn.z);
        missile.launchBallistic(missionId, solution, corePos(target), config,
                ModernWarfareRegistries.BALLISTIC_HE, new MarkerWarhead(), new FlatTerrain(footY));
        level.addFreshEntity(missile);
        for (int i = 0; i < 5; i++) {
            missile.tick();
        }

        CompoundTag tag = saveEntity(missile);
        missile.discard();
        BallisticMissileEntity reloaded =
                new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
        loadEntity(reloaded, tag);

        if (!reloaded.isLaunched() || reloaded.flightStatus() != FlightStatus.FLYING) {
            throw assertFail("reloaded ballistic missile did not resume flight");
        }
        if (reloaded.missionId() != missionId || !manager.isLive(missionId)) {
            throw assertFail("reloaded ballistic missile did not restore its mission");
        }
        helper.succeed();
    }

    /** Entity and virtual-manager snapshots retain their established, save-compatible envelopes. */
    public void ballisticSnapshotSupportsBothPersistenceFormats(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        com.conasg.modernwarfare.core.math.Vec3 start = corePos(
                Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 5, 6))));
        com.conasg.modernwarfare.core.math.Vec3 target = corePos(
                Vec3.atCenterOf(helper.absolutePos(new BlockPos(41, 2, 6))));
        BallisticConfig config = demoBallisticConfig();
        BallisticSolver.Solution solution = BallisticSolver.solve(start, target, config)
                .orElseThrow(() -> assertFail("no snapshot-test fire solution"));
        BallisticMissile flight = new BallisticMissile(
                config, new MarkerWarhead(), new FlatTerrain(footY), target,
                solution.loftRad(), solution.azimuthRad(), start);
        BlockPos console = helper.absolutePos(new BlockPos(2, 2, 2));
        BallisticFlightSnapshot snapshot = BallisticFlightSnapshot.captureEntity(
                -17, flight, ModernWarfareRegistries.BALLISTIC_HE, start.y(), console, "BLUFOR");

        CompoundTag entityOwner = new CompoundTag();
        snapshot.writeEntity(entityOwner);
        CompoundTag entityTag = entityOwner.getCompound("OrdnanceBallistic").orElseThrow();
        BallisticFlightSnapshot entityCopy = BallisticFlightSnapshot.readEntity(entityOwner)
                .orElseThrow(() -> assertFail("entity snapshot did not decode"));
        CompoundTag missionTag = snapshot.writeMission();
        BallisticFlightSnapshot missionCopy = BallisticFlightSnapshot.readMission(missionTag)
                .orElseThrow(() -> assertFail("manager snapshot did not decode"));

        if (!entityTag.contains("MissionId") || entityTag.contains("Id")
                || !entityTag.contains("LaunchY")) {
            throw assertFail("entity snapshot envelope changed");
        }
        if (!missionTag.contains("Id") || missionTag.contains("MissionId")
                || missionTag.contains("LaunchY")) {
            throw assertFail("manager snapshot envelope changed");
        }
        if (entityCopy.missionId() != -17 || missionCopy.missionId() != -17
                || entityCopy.round() != ModernWarfareRegistries.BALLISTIC_HE
                || !console.equals(entityCopy.originConsole())
                || !"BLUFOR".equals(missionCopy.iffCode())
                || entityCopy.launchY() != start.y()
                || !missionCopy.state().equals(snapshot.state())
                || !missionCopy.target().equals(target)) {
            throw assertFail("snapshot state or metadata did not round-trip");
        }
        helper.succeed();
    }

    /** A virtual midcourse mission descending into terminal airspace re-materialises as an entity and lands. */
    public void ballisticMidcourseHandsBackToAnEntity(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        Vec3 targetMc = Vec3.atCenterOf(helper.absolutePos(new BlockPos(30, 2, 6)));
        com.conasg.modernwarfare.core.math.Vec3 target = corePos(targetMc);
        BallisticConfig config = BallisticConfig.builder()
                .gravity(20).boostAccel(30).burnTime(2.0).pitchOverStart(0.4)
                .dragCoeff(0.0001).ejectSpeed(8)
                .hitRadius(4).maxFlightTime(60).minWorldY(-2048).reentryHandoff(25)
                .build();

        // A post-burnout arc 80 blocks above the target, falling straight onto it.
        BallisticMissile flight = new BallisticMissile(config, new MarkerWarhead(), new FlatTerrain(footY),
                target, Math.toRadians(80), 0,
                new com.conasg.modernwarfare.core.MissileState(target.withY(target.y() + 80),
                        new com.conasg.modernwarfare.core.math.Vec3(0, -30, 0)),
                10.0);

        BallisticFlightManager manager = BallisticFlightManager.get(level);
        int missionId = manager.register("");
        manager.adopt(missionId, flight, ModernWarfareRegistries.BALLISTIC_HE, null, "");

        boolean[] sawReentryEntity = {false};
        helper.succeedWhen(() -> {
            if (manager.isLive(missionId)) {
                for (BallisticMissileEntity e : level.getEntities(
                        ModernWarfareRegistries.BALLISTIC_MISSILE,
                        new net.minecraft.world.phys.AABB(targetMc, targetMc).inflate(128), x -> true)) {
                    if (e.missionId() == missionId) {
                        sawReentryEntity[0] = true;
                    }
                }
                throw assertFail("mission still in flight");
            }
            if (!sawReentryEntity[0]) {
                throw assertFail("mission ended without a reentry entity flying the terminal leg");
            }
        });
    }

    /**
     * The MLRS fire mission: an in-arena target is inside the flat branch's minimum range (the
     * rack refuses and keeps its rockets); a valid fire mission ripples the WHOLE rack — every
     * rocket leaves over the following ticks, each on its own scattered trajectory.
     */
    public void mlrsRipplesTheWholeRack(GameTestHelper helper) {
        BlockPos rackRel = new BlockPos(4, 1, 6);
        helper.setBlock(rackRel, ModernWarfareRegistries.MLRS);
        if (!(blockEntity(helper, rackRel) instanceof MlrsBlockEntity rack)) {
            throw assertFail("MLRS block entity missing");
        }
        for (int i = 0; i < 4; i++) {
            rack.magazine().setItem(i, new ItemStack(ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM));
        }

        // Inside even the mortar shot's minimum range: refuse, keep the rack.
        if (rack.fireAt(helper.absolutePos(rackRel.offset(5, 0, 0))) != null) {
            throw assertFail("a too-close fire mission must be refused");
        }
        if (rack.rocketsLoaded() != 4) {
            throw assertFail("a refused mission must not consume rockets");
        }

        // A valid fire mission: the first rocket leaves on the trigger, the rest ripple out.
        CruiseMissileEntity first = rack.fireAt(helper.absolutePos(rackRel.offset(400, 0, 0)));
        if (!(first instanceof BallisticMissileEntity)) {
            throw assertFail("the rack should fire ballistic artillery rockets");
        }
        if (rack.rocketsLoaded() != 3) {
            throw assertFail("the trigger pull fires exactly one rocket");
        }
        helper.succeedWhen(() -> {
            if (rack.rocketsLoaded() != 0) {
                throw assertFail("the ripple should empty the rack, "
                        + rack.rocketsLoaded() + " left");
            }
        });
    }

    /** The ballistic tube holds fire (and its round) when the solver has no solution. */
    public void ballisticTubeRejectsAnOutOfEnvelopeShot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos tubeRel = new BlockPos(4, 1, 6);
        helper.setBlock(tubeRel, ModernWarfareRegistries.BALLISTIC_LAUNCHER);
        if (!(blockEntity(helper, tubeRel) instanceof BallisticLauncherBlockEntity tube)) {
            throw assertFail("ballistic launcher block entity missing");
        }
        tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.BALLISTIC_HE));

        // Inside minimum range: even a near-vertical shot overflies a target 2 blocks away.
        if (tube.fireAt(helper.absolutePos(tubeRel.offset(2, 0, 0))) != null) {
            throw assertFail("tube fired at a target inside minimum range");
        }
        if (!tube.isLoaded()) {
            throw assertFail("a refused shot must not consume the round");
        }

        // A valid mid-envelope shot fires, consumes the round, and opens a live mission.
        CruiseMissileEntity missile = tube.fireAt(helper.absolutePos(tubeRel.offset(300, 0, 0)));
        if (!(missile instanceof BallisticMissileEntity ballistic)) {
            throw assertFail("valid shot should have fired a ballistic missile");
        }
        if (tube.isLoaded()) {
            throw assertFail("firing should have consumed the round");
        }
        BallisticFlightManager manager = BallisticFlightManager.get(level);
        if (ballistic.missionId() >= 0 || !manager.isLive(ballistic.missionId())) {
            throw assertFail("a fired shot should hold a live (negative) mission id");
        }
        ballistic.discard();
        if (manager.isLive(ballistic.missionId())) {
            throw assertFail("discarding the boost entity should close the mission");
        }
        helper.succeed();
    }
}
