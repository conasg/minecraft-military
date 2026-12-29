package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.api.display.WallDisplayMultiblock;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.strike.StrikePilot;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.strike.StrikeDrone;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlockEntity;
import com.conasg.modernwarfare.mc.strike.StrikePayloads;
import com.conasg.modernwarfare.mc.strike.StrikePayloads.Act;
import com.conasg.modernwarfare.mc.strike.StrikeSessions;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.WallScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine tests for the combat drone and the screen it is flown from. */
public class StrikeGameTests {

    private static final BlockPos DESK = new BlockPos(3, 1, 3);
    private static final double SPEED = 24;
    private static final int ABOVE = 60;

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static VehicleEntity vehicle(GameTestHelper helper, VehicleSpec spec, Vec3 at) {
        VehicleEntity one = VehicleEntity.create(helper.getLevel(), spec);
        if (one == null) {
            throw assertFail("there should be such a vehicle");
        }
        one.fillUp();
        one.park(at, 0);
        helper.getLevel().addFreshEntity(one);
        return one;
    }

    private static StrikeDrone remote(VehicleEntity drone) {
        if (drone.remote() instanceof StrikeDrone one) {
            return one;
        }
        throw assertFail("it should be a drone");
    }

    /** A monitor with somebody at it, and a drone. */
    private static final class Base {
        final GameTestHelper helper;
        final ServerPlayer player;
        final VehicleEntity drone;
        final StrikeDrone remote;

        Base(GameTestHelper helper) {
            this.helper = helper;
            for (int x = 1; x <= 12; x++) {
                for (int z = 1; z <= 11; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            // The monitors of finished tests still stand next door, and would claim this drone for their own teams
            for (WallScreenBlockEntity old : WallScreenBlockEntity.activeScreens()) {
                if (old instanceof StrikeMonitorBlockEntity monitor && old.getLevel() == helper.getLevel()) {
                    monitor.setTeamId("");
                }
            }
            helper.setBlock(DESK, ModernWarfareRegistries.COMBAT_DRONE_MONITOR);
            WallDisplayMultiblock.reconfigureAround(helper.getLevel(), helper.absolutePos(DESK), Direction.NORTH, null);
            drone = vehicle(helper, Vehicles.TB2, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 7))));
            remote = remote(drone);
            player = sitter(helper);
        }

        static ServerPlayer sitter(GameTestHelper helper) {
            ServerPlayer one = connectedPlayer(helper);
            Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(DESK.south()));
            one.setPos(at.x, at.y, at.z);
            return one;
        }

        /** As if it had been flying for a while, to the south. */
        void inFlight(double high, double south) {
            drone.receive(new VehicleState(drone.state().position().add(0, high, south), VehicleState.facing(0), new com.conasg.modernwarfare.core.math.Vec3(0, 0, SPEED),
                    com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0.6), true);
        }

        void open(ServerPlayer who) {
            check(blockEntity(helper, DESK) instanceof StrikeMonitorBlockEntity, "there should be a monitor");
            BlockPos at = helper.absolutePos(DESK);
            helper.getLevel().getBlockState(at).useWithoutItem(helper.getLevel(), who, new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
            order(who, Act.STAY, StrikePayloads.View.CAMERA.ordinal(), 0, 0);
        }

        void order(ServerPlayer who, Act act, double a, double b, double c) {
            order(who, act, a, b, c, null);
        }

        void order(ServerPlayer who, Act act, double a, double b, double c, @Nullable CameraView seen) {
            StrikeSessions.handle(who, new StrikePayloads.Order(helper.absolutePos(DESK), drone.getId(), act, (float) a, (float) b, (float) c,
                    Optional.ofNullable(seen).map(view -> com.conasg.modernwarfare.mc.flight.Conv.mc(view.pos()))));
        }

        void lookAt(ServerPlayer who, Vec3 at) {
            Vec3 way = at.subtract(com.conasg.modernwarfare.mc.flight.Conv.mc(remote.camera().eye()));
            order(who, Act.LOOK, Math.toDegrees(Math.atan2(-way.x, way.z)), Math.toDegrees(Math.atan2(-way.y, way.horizontalDistance())), 1);
        }

        void end(Entity... others) {
            drone.discard();
            player.discard();
            for (Entity one : others) {
                one.discard();
            }
        }
    }

    /** One that nobody owns joins the team at the screen. A click with an empty hand gives it to another. */
    public void droneJoinsATeam(GameTestHelper helper) {
        Base base = new Base(helper);
        clearTheAir(helper);
        ServerPlayer other = Base.sitter(helper);
        java.util.Objects.requireNonNull(base.drone.arms()).store().setRounds(ShellKind.GUIDED_BOMB, 0);
        Vec3 parked = base.drone.position();
        helper.runAfterDelay(30, () -> {
            base.open(base.player);
            String team = TeamManager.teamIdOf(base.player);
            check(base.remote.team().equals(team), "it should have joined");
            check(Iff.isFriendly(team, base.drone), "and answer its team's air defence");
            base.order(base.player, Act.DROP, 0, 0, 0);
            base.open(other);
            base.order(other, Act.TAKE, 0, 0, 0);
            check(!base.remote.isAway(), "it is not theirs to fly");
            base.drone.interact(other, InteractionHand.MAIN_HAND, base.drone.position());
            check(base.remote.team().equals(TeamManager.teamIdOf(other)), "now it is");
        });
        helper.runAfterDelay(40, () -> {
            other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.GUIDED_BOMB, 2));
            base.drone.interact(other, InteractionHand.MAIN_HAND, base.drone.position());
            check(base.remote.bombs() == 1, "a bomb should hang there");
            base.open(other);
            base.order(other, Act.TAKE, 0, 0, 0);
            base.order(other, Act.STEER, 0, 0, 1);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() > 40 && helper.getTick() < 120) {
                base.order(other, Act.STAY, 1, 0, 0);
            }
        });
        helper.runAfterDelay(120, () -> {
            check(base.remote.pilot().phase() == StrikePilot.Phase.FLOWN && base.drone.isRunning(), "its engine should run");
            check(base.drone.position().distanceTo(parked) > 1, "it should have rolled, not only " + base.drone.position().distanceTo(parked));
            base.order(other, Act.STEER, 0, 0, 0);
            base.order(other, Act.LET_GO, 0, 0, 0);
        });
        helper.runAfterDelay(240, () -> {
            check(!base.remote.isAway(), "left on its wheels it stops and switches off, not " + base.remote.pilot().phase() + " at " + base.drone.state().velocity());
            base.end(other);
            helper.succeed();
        });
    }

    /** One flies it, another drops the bombs. Left alone it circles, and with little fuel it goes home. */
    public void droneIsFlownByTwo(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        ServerPlayer friend = Base.sitter(helper);
        double high = base.drone.getY() + 70;
        helper.runAfterDelay(30, () -> {
            base.inFlight(70, 0);
            base.open(base.player);
            base.order(base.player, Act.TAKE, 0, 0, 0);
        });
        helper.onEachTick(() -> {
            if (helper.getTick() > 30 && helper.getTick() < 130) {
                base.order(base.player, Act.STAY, 1, 0, 0);
                base.order(base.player, Act.STEER, helper.getTick() < 90 ? 1 : 0, 0, 1);
            }
        });
        helper.runAfterDelay(50, () -> {
            check(base.remote.pilot().phase() == StrikePilot.Phase.FLOWN && base.remote.isLinked(), "somebody flies it");
            base.lookAt(base.player, base.drone.position().add(30, -70, 60));
            check(base.remote.guide() != null, "whoever flies it alone has the camera");
            base.remote.join(friend); // in the air nobody takes it away
            check(!base.remote.team().equals(TeamManager.teamIdOf(friend)), "it changed sides in the air");
        });
        helper.runAfterDelay(120, () -> {
            check(Math.abs(base.drone.getY() - high) < 12, "it should hold its height, not " + (base.drone.getY() - high));
            check(Math.abs(base.drone.state().yawDegrees()) > 25, "it should have turned, not " + base.drone.state().yawDegrees());
        });
        helper.runAfterDelay(200, () -> {
            check(base.remote.pilot().phase() == StrikePilot.Phase.HOLDING, "nobody has said a word for a while, but " + base.remote.pilot().phase());
            base.drone.takeFuel(1 - base.drone.fuel().litres());
        });
        helper.runAfterDelay(215, () -> {
            check(base.remote.pilot().phase() == StrikePilot.Phase.RETURNING, "it should go home while it can");
            check(base.drone.isWorthShootingDown(), "and air defences may shoot at it");
            for (int i = 0; i < 6 && !base.drone.damage().isWreck(); i++) {
                base.drone.pepper(helper.getLevel(), base.drone.position().add(1.5, 1, 0));
            }
            base.end(friend);
            helper.succeed();
        });
    }

    /** The camera follows a lorry that drives, and the bomb finds it. */
    public void droneBombHitsWhatMoves(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 8))).add(0, ABOVE, 0); // the walls of the arena would hide it
        VehicleEntity lorry = vehicle(helper, Vehicles.UTILITY_TRUCK, start);
        helper.onEachTick(() -> {
            if (helper.getTick() > 30 && !base.drone.isRemoved()) {
                base.order(base.player, Act.STAY, 2, 0, 0);
                base.order(base.player, Act.STEER, 0, 0, 1);
            }
            if (!lorry.damage().isWreck()) { // to the east at a walking pace, whatever is under it
                Vec3 at = start.add(Math.clamp((helper.getTick() - 30) * 0.05, 0.0, 5.0), 0, 0);
                lorry.receive(new VehicleState(com.conasg.modernwarfare.mc.flight.Conv.core(at), VehicleState.facing(0), new com.conasg.modernwarfare.core.math.Vec3(1, 0, 0),
                        com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0), true);
            }
        });
        helper.startSequence().thenExecuteAfter(30, () -> {
            base.inFlight(75 + ABOVE, -40);
            base.open(base.player);
            base.order(base.player, Act.TAKE, 0, 0, 0);
        }).thenExecuteAfter(4, () -> {
            base.order(base.player, Act.DROP, 0, 0, 0);
            check(base.remote.bombs() == 4, "there is nothing to aim at yet");
            base.lookAt(base.player, lorry.position().add(0.6, 1, 0.6));
            check(base.remote.target() == lorry, "the camera should follow it, not " + base.remote.target());
        }).thenExecuteAfter(6, () -> {
            base.order(base.player, Act.DROP, 0, 0, 0);
            check(base.remote.bombs() == 3, "one bomb, leaving " + base.remote.bombs());
        }).thenWaitUntil(() -> check(!lorry.damage().isUnhurt() || lorry.isRemoved(), "waiting for the bomb"))
                .thenExecute(() -> {
                    check(lorry.damage().isWreck() || lorry.damage().health() < 0.5, "it should have struck the lorry, health " + lorry.damage().health());
                    check(base.drone.damage().isUnhurt(), "it is far above");
                    base.end(lorry);
                }).thenSucceed();
    }

    /** Somebody clicks a lorry in a picture that is a moment old: the drone has flown on since. */
    public void droneCameraFollowsWhatIsClicked(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        VehicleEntity lorry = vehicle(helper, Vehicles.UTILITY_TRUCK, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 8))).add(0, ABOVE, 0));
        CameraView[] seen = new CameraView[1];
        Vec3[] start = new Vec3[1];
        helper.onEachTick(() -> {
            if (!lorry.isRemoved()) { // it hangs in the air, above the walls of the arena
                lorry.receive(new VehicleState(lorry.state().position(), VehicleState.facing(0), com.conasg.modernwarfare.core.math.Vec3.ZERO, com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0), true);
            }
        });
        helper.startSequence().thenExecuteAfter(30, () -> {
            base.inFlight(75 + ABOVE, -40);
            base.open(base.player);
            base.order(base.player, Act.TAKE, 0, 0, 0);
            base.order(base.player, Act.ZOOM, 8, 0, 0);
            start[0] = base.drone.position();
        }).thenWaitUntil(() -> check(base.drone.position().distanceTo(start[0]) > 1, "waiting for the land under it to load")).thenExecuteAfter(4, () -> {
            base.lookAt(base.player, lorry.position().add(9, 0, 0));
            check(base.remote.target() == null, "nothing is there");
        }).thenExecuteAfter(4, () -> seen[0] = base.remote.camera().view()).thenExecuteAfter(6, () -> {
            Vec3 way = lorry.position().add(0, 1, 0).subtract(com.conasg.modernwarfare.mc.flight.Conv.mc(seen[0].pos()));
            double flown = seen[0].pos().distance(base.remote.camera().eye());
            check(flown > 4, "it should have flown on, not only " + flown);
            base.order(base.player, Act.LOOK, Math.toDegrees(Math.atan2(-way.x, way.z)), Math.toDegrees(Math.atan2(-way.y, way.horizontalDistance())), 1, seen[0]);
            check(base.remote.target() == lorry, "the camera should follow what was clicked, " + flown + " blocks ago, not " + base.remote.target());
        }).thenExecuteAfter(20, () -> {
            check(base.remote.target() == lorry, "and stay on it");
            base.end(lorry);
        }).thenSucceed();
    }

    /** A flight goes on after the world has been closed. */
    public void droneCirclesAfterAReload(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        helper.runAfterDelay(30, () -> {
            base.inFlight(70, 0);
            base.open(base.player);
            base.order(base.player, Act.TAKE, 0, 0, 0);
        });
        VehicleEntity[] again = new VehicleEntity[1];
        helper.runAfterDelay(45, () -> {
            CompoundTag kept = saveEntity(base.drone);
            base.drone.discard();
            VehicleEntity next = VehicleEntity.create(helper.getLevel(), Vehicles.TB2);
            if (next == null) {
                throw assertFail("there should be such a vehicle");
            }
            loadEntity(next, kept);
            next.setUUID(UUID.randomUUID());
            again[0] = next;
            helper.getLevel().addFreshEntity(again[0]);
        });
        helper.runAfterDelay(110, () -> {
            check(remote(again[0]).pilot().phase() == StrikePilot.Phase.HOLDING && again[0].isFlying(), "it should circle");
            check(remote(again[0]).team().equals(TeamManager.teamIdOf(base.player)), "and remember its team");
            base.end(again[0]);
            helper.succeed();
        });
    }
}
