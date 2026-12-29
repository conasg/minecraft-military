package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.api.display.WallDisplayMultiblock;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.survey.Sighting;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlockEntity;
import com.conasg.modernwarfare.mc.survey.LandingPadBlock;
import com.conasg.modernwarfare.mc.survey.LandingPadBlockEntity;
import com.conasg.modernwarfare.mc.survey.SurveyDrone;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import com.conasg.modernwarfare.mc.survey.TerminalSessions;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine tests for the surveillance drone, its pad and its terminal. */
public class SurveyGameTests {

    private static final BlockPos PAD = new BlockPos(5, 1, 6);
    private static final BlockPos DESK = new BlockPos(3, 1, 3);
    /** The monitor is two blocks wide. This is its other half, and the one with the cable. */
    private static final BlockPos DESK_SIDE = DESK.west();
    /** Beyond what counts as home. */
    private static final int OUT = 140;

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static VehicleEntity vehicle(GameTestHelper helper, com.conasg.modernwarfare.core.vehicle.VehicleSpec spec, Vec3 at) {
        VehicleEntity one = VehicleEntity.create(helper.getLevel(), spec);
        if (one == null) {
            throw assertFail("there should be such a vehicle");
        }
        one.park(at, 0);
        helper.getLevel().addFreshEntity(one);
        return one;
    }

    /** A drone on a pad with fuel in it, cabled to a terminal that somebody has just opened. */
    private static final class Base {
        final GameTestHelper helper;
        final ServerPlayer player;
        final VehicleEntity drone;
        final SurveyDrone survey;
        final LandingPadBlockEntity pad;
        final Vec3 stand;

        Base(GameTestHelper helper) {
            this.helper = helper;
            for (int x = 1; x <= 12; x++) {
                for (int z = 1; z <= 11; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            helper.setBlock(PAD, ModernWarfareRegistries.LANDING_PAD);
            BlockPos laid = helper.absolutePos(PAD);
            ModernWarfareRegistries.LANDING_PAD.setPlacedBy(helper.getLevel(), laid, helper.getLevel().getBlockState(laid), null, ItemStack.EMPTY);
            for (BlockPos tile : List.of(DESK, DESK_SIDE)) {
                helper.setBlock(tile, ModernWarfareRegistries.DRONE_TERMINAL);
                WallDisplayMultiblock.reconfigureAround(helper.getLevel(), helper.absolutePos(tile), Direction.NORTH, null);
            }
            connectData(helper, DESK_SIDE, PAD.south()); // any part of it will do
            pad = (LandingPadBlockEntity) blockEntity(helper, PAD);
            stand = LandingPadBlock.middle(laid, helper.getLevel().getBlockState(laid));
            drone = vehicle(helper, Vehicles.VBAT, stand);
            SurveyDrone one = drone.survey();
            if (one == null) {
                throw assertFail("it should be a drone");
            }
            survey = one;
            player = connectedPlayer(helper);
            Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(DESK.south()));
            player.setPos(at.x, at.y, at.z);
        }

        void open() {
            check(blockEntity(helper, DESK) instanceof DroneTerminalBlockEntity one && one.isMaster() && one.displayWidth() == 2, "the two halves should be one monitor");
            BlockPos side = helper.absolutePos(DESK_SIDE);
            helper.getLevel().getBlockState(side).useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(side), Direction.NORTH, side, false));
        }

        void order(SurveyPayloads.Act act, double a, double b, @Nullable Route route) {
            order(act, a, b, route, null);
        }

        void order(SurveyPayloads.Act act, double a, double b, @Nullable Route route, @Nullable Vec3 eye) {
            TerminalSessions.handle(player, new SurveyPayloads.Order(helper.absolutePos(DESK), helper.absolutePos(PAD), act, (float) a, (float) b, 0, Optional.ofNullable(route), Optional.ofNullable(eye)));
        }

        Route out(double... offsets) {
            List<com.conasg.modernwarfare.core.math.Vec3> points = new java.util.ArrayList<>();
            for (int i = 0; i + 1 < offsets.length; i += 2) {
                points.add(new com.conasg.modernwarfare.core.math.Vec3(stand.x + offsets[i], 0, stand.z + offsets[i + 1]));
            }
            return new Route(points, Route.Shape.PATH, 1, Route.Height.LOW);
        }

        List<TacticalPoi> marks() {
            return ReconServerManager.mapOf(helper.getLevel(), TeamManager.teamIdOf(player)).allPois().stream().filter(p -> p.ownerName().equals(Sighting.FROM)).toList();
        }
    }

    /** Four blocks that come and go together, level with the ground in a hole of their size and a plate on top of it otherwise. */
    public void landingPadIsLaid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 1; x <= 10; x++) {
            for (int z = 1; z <= 6; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 1, z), x > 6 || z > 4 || x == 1 || z == 1 || x == 4 ? Blocks.STONE : Blocks.AIR);
            }
        }
        ServerPlayer player = connectedPlayer(helper);
        // A hole of two by two, clicked in its far corner, and a wider one
        for (BlockPos floor : List.of(new BlockPos(3, 0, 3), new BlockPos(9, 1, 3))) {
            BlockPos at = helper.absolutePos(floor);
            ItemStack stack = new ItemStack(ModernWarfareRegistries.LANDING_PAD_ITEM);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            helper.setBlock(new BlockPos(3, 1, 4), Blocks.STONE);
            helper.setBlock(new BlockPos(2, 1, 4), Blocks.STONE);
            stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(0.3, 0.5, 0.3), Direction.UP, at, false)));
        }
        BlockPos hole = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos open = helper.absolutePos(new BlockPos(9, 2, 3));
        check(LandingPadBlock.middle(hole, level.getBlockState(hole)).y == hole.getY() + 1, "in the hole it should be level with the ground");
        check(LandingPadBlock.middle(open, level.getBlockState(open)).y < open.getY() + 0.2, "on the ground it should be thin");
        for (BlockPos one : List.of(hole, open)) {
            for (BlockPos part : BlockPos.betweenClosed(one, one.offset(1, 0, 1))) {
                check(level.getBlockState(part).is(ModernWarfareRegistries.LANDING_PAD), "all four of it should be there");
            }
            level.destroyBlock(one.offset(1, 0, 1), true);
            for (BlockPos part : BlockPos.betweenClosed(one, one.offset(1, 0, 1))) {
                check(level.getBlockState(part).isAir(), "and go together");
            }
            int left = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(one).inflate(2)).stream().mapToInt(i -> i.getItem().getCount()).sum();
            check(left == 1, "it should leave one pad, not " + left);
        }
        helper.succeed();
    }

    /** All of it: paired and filled up by the pad, sent off, finds a truck, is taken over, marks it, comes back and lands. */
    public void droneFliesItsRouteAndLands(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        ServerLevel level = helper.getLevel();
        CompoundTag full = base.pad.saveWithFullMetadata(level.registryAccess());
        full.putDouble("Litres", 60);
        loadBlockEntity(base.pad, full, level.registryAccess());
        BlockPos far = BlockPos.containing(base.stand).offset(0, 0, -OUT);
        level.getChunk(far);
        VehicleEntity truck = vehicle(helper, Vehicles.UTILITY_TRUCK, Vec3.atBottomCenterOf(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, far)));
        UUID mark = new Sighting("entity/" + truck.getUUID(), Sighting.Kind.VEHICLE, 0, 0, 0).mark(TeamManager.teamIdOf(base.player));
        helper.runAfterDelay(30, () -> {
            check(base.drone.fuel().litres() > 0.2, "the pad should fill it up, not leave it at " + base.drone.fuel().litres());
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(0, -OUT));
            check(!base.survey.isAway(), "nobody has opened the terminal yet");
            base.drone.fillUp();
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(0, -OUT));
            check(base.survey.isAway(), "it should take off");
            check(Iff.isFriendly(TeamManager.teamIdOf(base.player), base.drone), "its own guns should know it");
        });
        double[] highest = new double[1];
        boolean[] marked = new boolean[1];
        helper.onEachTick(() -> {
            highest[0] = Math.max(highest[0], base.drone.getY() - base.stand.y);
            if (!marked[0] && base.survey.isAway() && base.marks().stream().anyMatch(p -> p.id().equals(mark))) {
                marked[0] = true;
                TacticalPoi found = base.marks().stream().filter(p -> p.id().equals(mark)).findFirst().orElseThrow();
                double off = Math.hypot(found.x() - truck.getX(), found.z() - truck.getZ());
                check(off > 2 && off <= Sighting.ROUGH + 1, "it only knows roughly where, not to " + off);
                check(Sighting.isOpen(found), "somebody has to look closer");
                base.open();
                base.order(SurveyPayloads.Act.TAKE, 0, 0, null);
                check(base.survey.pilot().phase() != SurveyPilot.Phase.HOMING, "still on its way");
                Vec3 way = truck.position().add(0, 0.8, 0).subtract(base.survey.eyePosition());
                base.order(SurveyPayloads.Act.LOOK, Math.toDegrees(Math.atan2(-way.x, way.z)), Math.toDegrees(Math.atan2(-way.y, way.horizontalDistance())), null);
                base.order(SurveyPayloads.Act.MARK, 0, 0, null);
                TacticalPoi exact = ReconServerManager.mapOf(level, TeamManager.teamIdOf(base.player)).allPois().stream().filter(p -> p.title().equals("TARGET")).findFirst()
                        .orElseThrow(() -> assertFail("the operator should have marked it"));
                check(Math.hypot(exact.x() + 0.5 - truck.getX(), exact.z() + 0.5 - truck.getZ()) < 4, "exactly this time, not at " + exact.x() + " " + exact.z() + " for " + truck.position());
                base.order(SurveyPayloads.Act.LET_GO, 0, 0, null);
            }
        });
        helper.succeedWhen(() -> {
            check(marked[0], "it has not found the truck, at " + base.drone.position().subtract(base.stand) + " " + base.survey.pilot().phase());
            check(!base.survey.isAway(), "still away, at " + base.drone.position().subtract(base.stand) + " " + base.survey.pilot().phase());
            check(highest[0] > 35 && highest[0] < 80, "it should fly low, not at " + highest[0]);
            check(base.drone.position().distanceTo(base.stand) < 0.6, "back on its pad, not " + base.drone.position().subtract(base.stand));
            check(base.drone.damage().health() > 0.98 && base.drone.state().up().y() > 0.98, "upright and whole");
            check(base.drone.fuel().litres() < 12 && base.drone.fuel().litres() > 9, "it has used a little, and has " + base.drone.fuel().litres());
            truck.discard();
            base.drone.discard();
        });
    }

    /** Somebody clicks a spot in a picture that is a moment old: the drone has flown on since. */
    public void droneCameraGoesWhereClicked(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        base.drone.fillUp();
        helper.runAfterDelay(30, () -> {
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(-OUT, 0));
        });
        Vec3[] seen = new Vec3[1];
        helper.runAfterDelay(200, () -> seen[0] = Conv.mc(base.survey.camera().eye()));
        helper.runAfterDelay(215, () -> {
            double flown = seen[0].distanceTo(Conv.mc(base.survey.camera().eye()));
            check(flown > 4, "it should have flown on, not only " + flown);
            BlockPos below = BlockPos.containing(seen[0].add(-25, 0, 10));
            Vec3 spot = Vec3.atBottomCenterOf(helper.getLevel().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, below));
            Vec3 way = spot.subtract(seen[0]);
            double yaw = Math.toDegrees(Math.atan2(-way.x, way.z));
            double pitch = Math.toDegrees(Math.atan2(-way.y, way.horizontalDistance()));
            base.open();
            base.order(SurveyPayloads.Act.LOOK, yaw, pitch, null);
            check(offFrom(base, spot) > 3, "from where it is now, that way leads somewhere else");
            base.order(SurveyPayloads.Act.LOOK, yaw, pitch, null, seen[0]);
            check(offFrom(base, spot) < 1, "it should look at what was clicked, not " + offFrom(base, spot) + " blocks beside it");
            base.drone.discard();
            helper.succeed();
        });
    }

    private static double offFrom(Base base, Vec3 spot) {
        com.conasg.modernwarfare.core.math.Vec3 watched = base.survey.camera().watched();
        return watched == null ? Double.POSITIVE_INFINITY : Conv.mc(watched).distanceTo(spot);
    }

    /** With the world closed and opened again it goes on where it was. */
    public void droneGoesOnAfterAReload(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        base.drone.fillUp();
        VehicleEntity[] again = new VehicleEntity[1];
        helper.runAfterDelay(30, () -> {
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(-120, 0, -120, -60));
        });
        helper.runAfterDelay(260, () -> {
            check(base.survey.pilot().phase() == SurveyPilot.Phase.ROUTE && base.drone.getY() > base.stand.y + 20, "it should be on its way, not " + base.survey.pilot().phase());
            CompoundTag kept = saveEntity(base.drone);
            base.drone.discard();
            VehicleEntity next = VehicleEntity.create(helper.getLevel(), Vehicles.VBAT);
            if (next == null) {
                throw assertFail("there should be such a vehicle");
            }
            loadEntity(next, kept);
            next.setUUID(UUID.randomUUID());
            helper.getLevel().addFreshEntity(next);
            again[0] = next;
        });
        helper.runAfterDelay(262, () -> check(again[0].survey() != null && again[0].survey().pilot().phase() == SurveyPilot.Phase.ROUTE && again[0].state().velocity().length() > 3,
                "it should fly on, not at " + again[0].state().velocity().length()));
        helper.succeedWhen(() -> {
            check(again[0] != null && again[0].survey() != null && !again[0].survey().isAway(), "still away");
            check(again[0].position().distanceTo(base.stand) < 0.6 && again[0].damage().health() > 0.98, "back on its pad, not " + again[0].position().subtract(base.stand));
            again[0].discard();
        });
    }

    /** A handheld jammer cuts it off, so it comes home by itself. */
    public void droneComesHomeWhenJammed(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        base.drone.fillUp();
        ServerPlayer[] enemy = new ServerPlayer[1];
        boolean[] cut = new boolean[1];
        helper.runAfterDelay(30, () -> {
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(-120, 0, -120, -60));
        });
        helper.runAfterDelay(200, () -> {
            check(base.survey.isAway() && base.survey.isLinked(), "it should be on its way");
            base.order(SurveyPayloads.Act.TAKE, 0, 0, null);
            enemy[0] = JammerGameTests.jammer(helper, base.stand.add(-6, 0, -3), 120);
        });
        helper.onEachTick(() -> {
            if (enemy[0] == null || cut[0]) {
                return;
            }
            GunGameTests.lookAt(enemy[0], base.drone.position());
            DroneJamming.transmit(enemy[0], true);
            if (!base.survey.isLinked()) {
                cut[0] = true;
                enemy[0].discard();
                DroneJamming.transmit(enemy[0], false);
            }
        });
        helper.succeedWhen(() -> {
            check(cut[0], "not cut off yet");
            check(!base.survey.isAway(), "it should come home, not be at " + base.survey.pilot().phase());
            check(base.drone.damage().health() > 0.98, "in one piece");
            base.drone.discard();
        });
    }

    /** Out of touch it flies on and takes no orders. What it finds arrives once it is heard again. */
    public void droneKeepsWhatItFindsUntilHeard(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        base.drone.fillUp();
        ServerLevel level = helper.getLevel();
        String team = TeamManager.teamIdOf(base.player);
        BlockPos far = BlockPos.containing(base.stand).offset(0, 0, OUT);
        level.getChunk(far);
        VehicleEntity truck = vehicle(helper, Vehicles.UTILITY_TRUCK, Vec3.atBottomCenterOf(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, far)));
        UUID mark = new Sighting("entity/" + truck.getUUID(), Sighting.Kind.VEHICLE, 0, 0, 0).mark(team);
        boolean[] silent = new boolean[1];
        helper.runAfterDelay(30, () -> {
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(0, OUT));
        });
        // As if its people were 5000 blocks away
        helper.runAfterDelay(60, () -> base.survey.belongTo(team, helper.absolutePos(PAD).offset(5000, 0, 0)));
        helper.onEachTick(() -> {
            if (!silent[0] && base.survey.pilot().isFinished()) {
                silent[0] = true;
                check(!base.survey.isLinked() && base.survey.isAway(), "it should be out of touch and on its way back");
                check(base.marks().stream().noneMatch(p -> p.id().equals(mark)), "nobody can know yet");
                base.open();
                base.order(SurveyPayloads.Act.TAKE, 0, 0, null);
                base.order(SurveyPayloads.Act.STEER, 1, 0, null);
                check(base.survey.pilot().phase() == SurveyPilot.Phase.HOMING, "it cannot hear orders");
                base.survey.belongTo(team, helper.absolutePos(PAD));
            }
        });
        helper.succeedWhen(() -> {
            check(silent[0] && base.survey.isLinked(), "not back in touch yet, " + base.survey.pilot().phase());
            check(base.marks().stream().anyMatch(p -> p.id().equals(mark)), "now they should know");
            truck.discard();
            base.drone.discard();
        });
    }

    /** Somebody walks it off the pad, and it stands still again once let go. Under a roof it will not take off. */
    public void droneIsPushedByHand(GameTestHelper helper) {
        Base base = new Base(helper);
        base.drone.fillUp();
        helper.runAfterDelay(20, () -> {
            base.player.setPos(base.stand.x - 2.6, base.stand.y - 0.1, base.stand.z);
            base.player.setYRot(-90);
            base.drone.interact(base.player, InteractionHand.MAIN_HAND, base.drone.position());
            check(!base.player.isPassenger(), "nobody sits in it");
            base.player.setPos(base.stand.x + 1.4, base.stand.y - 0.1, base.stand.z);
        });
        double[] rests = new double[1];
        helper.runAfterDelay(70, () -> {
            check(Math.abs(base.drone.getX() - base.stand.x - 4) < 0.5, "it should have come along, not " + (base.drone.getX() - base.stand.x));
            check(base.drone.getY() < base.stand.y - 0.05, "down off the pad");
            base.drone.interact(base.player, InteractionHand.MAIN_HAND, base.drone.position());
            base.player.setPos(base.stand.x - 3, base.stand.y - 0.1, base.stand.z);
            rests[0] = base.drone.getX();
            BlockPos roof = BlockPos.containing(base.drone.position()).above(5);
            helper.getLevel().setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        });
        helper.runAfterDelay(100, () -> {
            check(Math.abs(base.drone.getX() - rests[0]) < 0.05 && base.drone.state().up().y() > 0.99 && base.drone.damage().health() > 0.98, "left alone it stands where it is");
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(0, -OUT));
            check(!base.survey.isAway(), "not through a roof");
            base.player.setPos(base.stand.x + 6.6, base.stand.y - 0.1, base.stand.z + 0.7);
            base.player.setYRot(90);
            base.drone.interact(base.player, InteractionHand.MAIN_HAND, base.drone.position());
        });
        helper.runAfterDelay(110, () -> base.player.setPos(base.stand.x + 3.6, base.stand.y - 0.1, base.stand.z + 0.7));
        helper.runAfterDelay(160, () -> {
            check(base.drone.position().distanceTo(base.stand) < 0.1, "near its pad it should roll into place, not stand at " + base.drone.position().subtract(base.stand));
            base.drone.discard();
            helper.succeed();
        });
    }

    /** Pushed along or turned round beside a wall, its wings stay out of it. */
    public void droneKeepsItsWingsOutOfWalls(GameTestHelper helper) {
        for (int x = 1; x <= 12; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                for (int y = 1; y <= 4 && z == 9; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
        Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 7))).add(0, 0, 0.3); // 1.2 from the wall
        VehicleEntity drone = vehicle(helper, Vehicles.VBAT, start);
        ServerPlayer player = connectedPlayer(helper);
        player.setPos(start.x - 2.6, start.y, start.z);
        player.setYRot(-90);
        double wall = helper.absolutePos(new BlockPos(1, 1, 9)).getZ();
        helper.runAfterDelay(10, () -> drone.interact(player, InteractionHand.MAIN_HAND, drone.position()));
        helper.runAfterDelay(30, () -> player.setPos(start.x + 1.4, start.y, start.z)); // along the wall
        helper.runAfterDelay(70, () -> {
            check(drone.getX() > start.x + 3.5, "along the wall there is room, but it only got to " + (drone.getX() - start.x));
            player.setPos(start.x + 4, start.y, start.z - 2.6); // now into it
            player.setYRot(0);
        });
        helper.onEachTick(() -> {
            for (int side = -1; side <= 1; side += 2) {
                double tip = drone.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(side * 1.9, 1.3, 0)).z();
                check(tip < wall + 0.08, "a wing is " + (tip - wall) + " deep in the wall");
            }
        });
        helper.runAfterDelay(110, () -> {
            drone.discard();
            helper.succeed();
        });
    }

    /** Shot down it comes down as a wreck, and its pad is free for another. */
    public void droneIsShotDown(GameTestHelper helper) {
        Base base = new Base(helper);
        keepTheAirClear(helper);
        base.drone.fillUp();
        VehicleEntity[] next = new VehicleEntity[1];
        helper.runAfterDelay(30, () -> {
            base.open();
            base.order(SurveyPayloads.Act.FLY, 0, 0, base.out(0, -OUT));
        });
        helper.runAfterDelay(200, () -> {
            check(base.drone.isWorthShootingDown() && base.drone.getY() > base.stand.y + 10, "it should be up there, not " + base.drone.position().subtract(base.stand));
            for (int i = 0; i < 6 && !base.drone.damage().isWreck(); i++) {
                base.drone.pepper(helper.getLevel(), base.drone.position().add(1.5, 1, 0));
            }
        });
        helper.runAfterDelay(210, () -> {
            check(base.survey.pilot().phase() == SurveyPilot.Phase.STANDING || base.drone.damage().isWreck(), "nothing flies it any more");
            base.open();
            next[0] = vehicle(helper, Vehicles.VBAT, base.stand);
        });
        helper.succeedWhen(() -> {
            check(base.drone.isRemoved() || base.drone.onGround() || base.drone.getY() < base.stand.y + 2, "it should fall");
            check(next[0] != null && next[0].survey() != null && next[0].survey().team().equals(TeamManager.teamIdOf(base.player)), "the pad should take the next one");
            next[0].discard();
            base.drone.discard();
        });
    }
}
