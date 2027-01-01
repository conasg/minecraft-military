package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.radar.RadarInstallationSnapshot;
import com.conasg.modernwarfare.mc.radar.HeardBlip;
import com.conasg.modernwarfare.mc.radar.Emitters;
import java.util.List;
import java.util.ArrayList;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.flight.BombFall;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.FlakAim;
import com.conasg.modernwarfare.core.vehicle.FlakControl;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.MissileOutcomeReporter;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.team.TeamSavedData;
import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.conasg.modernwarfare.mc.vehicle.FireControl;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.SeatKeeper;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/**
 * In-engine tests for aircraft. How they fly is tested in {@code RotorTest}. They stay above the arena, whose walls are
 * closer together than the blades are long.
 */
public class AircraftGameTests {

    private static final int HIGH = 32;

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw assertFail(message);
        }
    }

    /** In the air with its blades at full speed, and somebody aboard who touches nothing. */
    private static VehicleEntity hovering(GameTestHelper helper, int x) {
        return flying(helper, Vehicles.APACHE, x);
    }

    private static VehicleEntity flying(GameTestHelper helper, VehicleSpec spec, int x) {
        clearTheAir(helper);
        VehicleEntity apache = VehicleEntity.create(helper.getLevel(), spec);
        if (apache == null) {
            throw assertFail("there should be such a vehicle");
        }
        apache.fillUp();
        CompoundTag saved = saveEntity(apache);
        saved.putDouble("Rotor", 1);
        loadEntity(apache, saved);
        apache.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, HIGH, 6))), -90);
        helper.getLevel().addFreshEntity(apache);
        Player pilot = helper.makeMockPlayer(GameType.SURVIVAL);
        pilot.setPos(apache.position());
        check(pilot.startRiding(apache, true, true), "there is room");
        return apache;
    }

    public void aircraftHoversWithHandsOff(GameTestHelper helper) {
        VehicleEntity apache = hovering(helper, 24);
        Vec3 from = apache.position();
        helper.runAfterDelay(160, () -> {
            check(apache.isFlying() && apache.isWorthShootingDown(), "it should still fly");
            check(apache.position().distanceTo(from) < 3, "moved " + apache.position().subtract(from));
            check(apache.damage().isUnhurt(), "nothing should have hurt it");
            helper.succeed();
        });
    }

    public void aircraftBladesCutLeavesAndBreakOnStone(GameTestHelper helper) {
        VehicleEntity apache = hovering(helper, 24);
        BlockPos leaves = new BlockPos(24, HIGH + 3, 1);
        helper.setBlock(leaves, Blocks.OAK_LEAVES);
        helper.runAfterDelay(20, () -> {
            check(helper.getBlockState(leaves).isAir(), "the leaves should be gone");
            check(apache.damage().isUnhurt(), "leaves should not hurt it");
            helper.setBlock(leaves, Blocks.STONE);
        });
        helper.runAfterDelay(60, () -> {
            check(!helper.getBlockState(leaves).isAir(), "stone should stay");
            check(apache.damage().isLost(PartSpec.Kind.ROTOR), "the rotor should have broken");
            helper.setBlock(leaves, Blocks.AIR);
            apache.discard();
            helper.succeed();
        });
    }

    private static VehicleEntity flownChinook(GameTestHelper helper) {
        VehicleEntity chinook = flying(helper, Vehicles.CHINOOK, 24);
        var pilot = chinook.getPassengers().getFirst();
        for (int i = 0; i < 5 && chinook.seatOf(pilot) != 0; i++) {
            chinook.nextSeat(pilot);
        }
        check(chinook.seatOf(pilot) == 0, "at the controls");
        return chinook;
    }

    /** Somebody gets up in the air, walks about while it flies, and it waits for its pilot in a hover. */
    public void chinookIsOneRoomInTheAir(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        Vec3 from = chinook.position();
        ServerPlayer pilot = connectedPlayer(helper);
        pilot.setGameMode(GameType.SURVIVAL);
        chinook.ejectPassengers();
        sit(pilot, chinook, 0);
        helper.runAfterDelay(4, () -> {
            check(chinook.isRunning() && !chinook.isHoldingHover(), "the pilot flies it");
            chinook.nextSeat(pilot);
            check(chinook.seatOf(pilot) == 2, "from the controls to a gun, not to seat " + chinook.seatOf(pilot));
        });
        helper.runAfterDelay(70, () -> {
            check(chinook.isHoldingHover() && chinook.isRunning(), "it holds its hover");
            check(chinook.position().distanceTo(from) < 3, "moved " + chinook.position().subtract(from));
            chinook.work(pilot, VehiclePayloads.Control.GET_OUT);
            check(pilot.getVehicle() == null, "they get up");
            check(!chinook.isCrew(chinook.seatOf(pilot)), "and have no seat");
            var at = chinook.state().toLocal(Conv.core(pilot.position()));
            check(Math.abs(at.x()) < 0.7 && at.y() > 0.7 && at.y() < 0.9 && at.z() > -4.7 && at.z() < 5.3, "in the cabin, not at " + at);
        });
        for (int tick = 72; tick < 130; tick++) {
            helper.runAfterDelay(tick, () -> { // a player's own game does this for them
                pilot.setPos(pilot.position().add(Conv.mc(chinook.state().rotation().rotate(new com.conasg.modernwarfare.core.math.Vec3(0, 0, -0.05)))));
                chinook.keepOut(pilot);
            });
        }
        helper.runAfterDelay(130, () -> {
            check(chinook.holds(pilot) && !VehicleEntity.isUnderLowRoof(pilot), "standing up inside");
            check(chinook.isHoldingHover() && chinook.position().distanceTo(from) < 3, "it waits while they walk about");
            var at = chinook.state().toLocal(Conv.core(pilot.position()));
            check(at.z() < 2 && at.y() > 0.7, "walked to " + at);
            sit(pilot, chinook, 0);
            check(pilot.getVehicle() == chinook, "and back to the controls");
        });
        helper.runAfterDelay(134, () -> {
            check(!chinook.isHoldingHover() && chinook.damage().isUnhurt(), "flown again");
            pilot.stopRiding();
            pilot.discard();
            chinook.discard();
            helper.succeed();
        });
    }

    /** Whoever sits up front alone flies it, and keeps the controls until the other pilot takes them or is left alone. */
    public void chinookFliesFromEitherFrontSeat(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        ServerPlayer left = connectedPlayer(helper);
        ServerPlayer right = connectedPlayer(helper);
        left.setGameMode(GameType.SURVIVAL);
        right.setGameMode(GameType.SURVIVAL);
        chinook.ejectPassengers();
        sit(left, chinook, 1);
        helper.runAfterDelay(4, () -> {
            check(chinook.hasControls(1) && chinook.driverSeat() == left && !chinook.isHoldingHover(), "alone in the other front seat they fly it");
            sit(right, chinook, 0);
        });
        helper.runAfterDelay(8, () -> {
            check(chinook.driverSeat() == left && !chinook.hasControls(0), "nobody loses the controls because somebody sits down");
            chinook.work(right, VehiclePayloads.Control.TAKE_CONTROLS);
            check(chinook.driverSeat() == right && !chinook.hasControls(1), "until they are taken");
        });
        helper.runAfterDelay(12, () -> {
            check(chinook.driverSeat() == right, "and stay taken");
            chinook.work(right, VehiclePayloads.Control.GET_OUT);
            check(right.getVehicle() == null && chinook.holds(right), "up on their feet inside");
        });
        helper.runAfterDelay(16, () -> {
            check(chinook.driverSeat() == left && !chinook.isHoldingHover(), "the other one has them again");
            left.stopRiding();
            left.discard();
            right.discard();
            chinook.discard();
            helper.succeed();
        });
    }

    /** The server hears a little late where people inside are. It must not run them over with the walls around them. */
    public void chinookDoesNotRunOverItsOwnPeople(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        ServerPlayer walker = connectedPlayer(helper);
        walker.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        walker.setGameMode(GameType.SURVIVAL);
        walker.setPos(Conv.mc(chinook.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, 0.75, 0))));
        helper.runAfterDelay(5, () -> {
            check(chinook.holds(walker), "inside");
            chinook.push(new Vec3(Vehicles.CHINOOK.mass() * 14.0, 0, Vehicles.CHINOOK.mass() * 14.0), chinook.position().add(0, 1.9, 0));
        });
        helper.runAfterDelay(12, () -> {
            check(walker.getHealth() == walker.getMaxHealth(), "left with " + walker.getHealth());
            walker.discard();
            chinook.discard();
            helper.succeed();
        });
    }

    /** Whoever stands in there stays there on the server too, and looks and reaches the way the floor tilts them. */
    public void chinookTiltsWhoeverStandsInIt(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        ServerPlayer walker = connectedPlayer(helper);
        walker.setGameMode(GameType.SURVIVAL);
        var feet = new com.conasg.modernwarfare.core.math.Vec3(0, 0.75, 4.8);
        var none = com.conasg.modernwarfare.core.math.Vec3.ZERO;
        walker.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        walker.setPos(helper.absoluteVec(Vec3.ZERO));
        check(!chinook.hear(walker, feet, none, 0, true), "nobody gets in from down there by saying so");
        walker.setPos(Conv.mc(chinook.state().toWorld(feet)));
        check(!chinook.hear(walker, feet.add(3, 0, 0), none, 0, true), "nor stands in a wall");
        for (int tick = 1; tick < 30; tick++) {
            helper.runAfterDelay(tick, () -> chinook.hear(walker, feet, none, 33, true));
        }
        helper.runAfterDelay(8, () -> com.conasg.modernwarfare.mc.vehicle.Shells.fireByHand(helper.getLevel(), walker,
                com.conasg.modernwarfare.core.vehicle.ShellKind.RIFLE_ROUND, walker.getEyePosition(), walker.getLookAngle(), false));
        helper.runAfterDelay(12, () -> check(walker.getHealth() >= walker.getMaxHealth(), "a shot fired in there must not hurt whoever fires it"));
        helper.runAfterDelay(3, () -> chinook.push(new Vec3(0, 0, Vehicles.CHINOOK.mass() * 3.0), chinook.position().add(0, 5.5, 0)));
        helper.runAfterDelay(14, () -> {
            var now = chinook.state();
            check(now.up().y() < 0.98 && now.up().y() > 0.6, "it should lean, not " + now.up().y());
            check(now.toLocal(Conv.core(walker.position())).distance(feet) < 0.01, "carried along, not at " + now.toLocal(Conv.core(walker.position())));
            var eyes = now.toLocal(Conv.core(walker.getEyePosition()));
            check(Math.abs(eyes.x()) < 0.01 && Math.abs(eyes.z() - 4.8) < 0.01, "eyes above their feet: " + eyes);
            var look = now.rotation().inverse().rotate(Conv.core(walker.getLookAngle()));
            check(Math.abs(Math.toDegrees(Math.atan2(-look.x(), look.z())) - 33) < 0.5 && Math.abs(look.y()) < 0.01, "looks " + look);
            chinook.getPassengers().getFirst().stopRiding();
            walker.setXRot(38);
            chinook.interact(walker, InteractionHand.MAIN_HAND, Vec3.ZERO);
            check(chinook.seatOf(walker) == 0, "sits down at the controls it looks at, not in " + chinook.seatOf(walker));
        });
        helper.runAfterDelay(32, () -> {
            check(com.conasg.modernwarfare.mc.vehicle.OnFoot.of(walker) == null, "no longer on their feet");
            walker.stopRiding();
            walker.discard();
            chinook.discard();
            helper.succeed();
        });
    }

    /** With everybody gone it does not hang in the air for ever. */
    public void chinookComesDownWithoutAnybody(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        double from = chinook.getY();
        helper.runAfterDelay(10, chinook::ejectPassengers);
        helper.runAfterDelay(100, () -> {
            check(!chinook.isHoldingHover() && !chinook.isRunning() && chinook.getY() < from - 5, "sinks, from " + from + " to " + chinook.getY());
            chinook.discard();
            helper.succeed();
        });
    }

    /** Each gun fires to its own side, the one at the back only over an open ramp, and all from the same belts. */
    public void chinookDoorGunsFire(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        VehicleArms arms = arms(chinook);
        ServerPlayer gunner = connectedPlayer(helper);
        gunner.setGameMode(GameType.SURVIVAL);
        arms.store().setRounds(ShellKind.BULLET, 600);
        int[] before = new int[4];
        int[] seats = {2, 3, 4, 4};
        for (int i = 0; i < seats.length; i++) {
            int which = i;
            int start = 5 + i * 40;
            helper.runAfterDelay(start, () -> {
                before[which] = arms.store().rounds(ShellKind.BULLET);
                sit(gunner, chinook, seats[which]);
                if (which == 3) {
                    chinook.workRampForTesting(gunner);
                }
            });
            for (int tick = 1; tick < 30; tick++) {
                boolean pull = tick > 8;
                helper.runAfterDelay(start + tick, () -> {
                    double facing = arms.spec().doors().get(seats[which] - 2).facing();
                    var out = chinook.state().toWorld(com.conasg.modernwarfare.core.vehicle.LauncherSpec.direction(facing, -15).scale(40).add(0, 2, 0));
                    aim(gunner, chinook, Conv.mc(out), pull, ShellKind.BULLET);
                });
            }
            helper.runAfterDelay(start + 35, () -> {
                int fired = before[which] - arms.store().rounds(ShellKind.BULLET);
                check(which == 2 ? fired == 0 : fired >= 9 && fired <= 15, "seat " + seats[which] + ", ramp " + chinook.isRampDown() + ": fired " + fired);
                check(chinook.damage().isUnhurt(), "it should not hit itself");
            });
        }
        helper.runAfterDelay(175, () -> {
            gunner.stopRiding();
            gunner.discard();
            chinook.discard();
            helper.succeed();
        });
    }

    /** Clicks, shells and blasts all ask the game what is in a box, and it only knows where the middle of something is. */
    public void chinookIsFoundFromEndToEnd(GameTestHelper helper) {
        VehicleEntity chinook = flownChinook(helper);
        helper.runAfterDelay(3, () -> {
            for (int step = -14; step <= 14; step++) {
                double z = step * 0.52;
                AABB small = AABB.ofSize(Conv.mc(chinook.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, 2.4, z))), 0.4, 0.4, 0.4);
                check(helper.getLevel().getEntities((net.minecraft.world.entity.Entity) null, small, e -> e == chinook).size() == 1, "found once at " + z);
                check(helper.getLevel().getEntitiesOfClass(VehicleEntity.class, small).size() == 1, "and as a vehicle at " + z);
                check(helper.getLevel().getEntities(chinook, small, e -> e == chinook).isEmpty(), "but not by itself");
            }
            chinook.discard();
            helper.succeed();
        });
    }

    /** Something parked in the hold is tied down, flies along, also after a new start, and is let go when the plane is gone. */
    public void atlasCarriesATruck(GameTestHelper helper) {
        VehicleEntity atlas = flying(helper, Vehicles.A400M, 6);
        atlas.ejectPassengers();
        ServerPlayer pilot = connectedPlayer(helper);
        pilot.setGameMode(GameType.SURVIVAL);
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (truck == null) {
            throw assertFail("there should be such a vehicle");
        }
        var place = new com.conasg.modernwarfare.core.math.Vec3(0, 1.15, 2);
        truck.fillUp();
        truck.park(Conv.mc(atlas.state().toWorld(place)), atlas.getYRot());
        helper.getLevel().addFreshEntity(truck);
        helper.runAfterDelay(6, () -> {
            check(truck.hold().carrier() == atlas, "tied down, as the ramp is shut");
            CompoundTag saved = saveEntity(atlas);
            saved.putDouble("SpeedX", 38);
            saved.putDouble("SpeedY", 0);
            saved.putBoolean("Gear", false);
            loadEntity(atlas, saved);
            pilot.setPos(truck.position());
            check(pilot.startRiding(truck, true, true), "in the cab");
        });
        VehicleEntity[] again = new VehicleEntity[1];
        com.conasg.modernwarfare.core.math.Vec3[] tied = new com.conasg.modernwarfare.core.math.Vec3[1];
        helper.runAfterDelay(8, () -> tied[0] = atlas.state().toLocal(Conv.core(truck.position())));
        helper.runAfterDelay(16, () -> {
            check(atlas.state().velocity().length() > 25 && atlas.isHoldingHover(), "the autopilot flies it at " + atlas.state().velocity().length());
            check(atlas.state().toLocal(Conv.core(truck.position())).distance(tied[0]) < 0.01, "carried at " + atlas.state().toLocal(Conv.core(truck.position())));
            check(truck.damage().isUnhurt() && atlas.damage().isUnhurt(), "neither has hurt the other");
            pilot.stopRiding();
            pilot.discard();
            // As after a new start of the world
            CompoundTag saved = saveEntity(truck);
            truck.discard();
            again[0] = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
            loadEntity(again[0], saved);
            again[0].setUUID(java.util.UUID.randomUUID());
            helper.getLevel().addFreshEntity(again[0]);
        });
        helper.runAfterDelay(22, () -> {
            check(again[0].hold().carrier() == atlas, "tied down again");
            check(atlas.state().toLocal(Conv.core(again[0].position())).distance(tied[0]) < 0.01, "in its place");
            atlas.discard();
        });
        helper.runAfterDelay(24, () -> {
            check(!again[0].hold().isTied(), "nothing to be tied down in");
            again[0].discard();
            helper.succeed();
        });
    }

    /** Twenty chests or twenty soldiers. */
    public void chinookCarriesChests(GameTestHelper helper) {
        for (int x = 14; x <= 34; x++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        VehicleEntity chinook = VehicleEntity.create(helper.getLevel(), Vehicles.CHINOOK);
        if (chinook == null) {
            throw assertFail("there should be such a vehicle");
        }
        chinook.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(24, 1, 6))), -90);
        helper.getLevel().addFreshEntity(chinook);
        ServerPlayer loader = connectedPlayer(helper);
        loader.setGameMode(GameType.SURVIVAL);
        helper.runAfterDelay(10, () -> {
            loader.setPos(Conv.mc(chinook.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, 0.75, 0))));
            loader.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.CHEST, 21));
            Vec3 at = Conv.mc(chinook.state().toWorld(chinook.spec().cargo().get(6).box().middle()));
            loader.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            for (int i = 0; i < 21; i++) {
                loader.setShiftKeyDown(true);
                chinook.interact(loader, InteractionHand.MAIN_HAND, Vec3.ZERO);
            }
            int full = 0;
            for (int i = 0; i < 20; i++) {
                full += chinook.cargo(i).isAir() ? 0 : 1;
            }
            check(full == 20 && loader.getMainHandItem().getCount() == 1, full + " chests aboard, " + loader.getMainHandItem().getCount() + " left");
            VehicleEntity copy = VehicleEntity.create(helper.getLevel(), Vehicles.CHINOOK);
            if (copy == null) {
                throw assertFail("there should be such a vehicle");
            }
            loadEntity(copy, saveEntity(chinook));
            check(!copy.cargo(19).isAir(), "still there when the world is loaded again");
            loader.discard();
            chinook.discard();
            helper.succeed();
        });
    }

    /** Destroyed in the air, it keeps the speed it had, and burns where it lands. */
    public void aircraftWreckFliesOnAndBurns(GameTestHelper helper) {
        fliesOnAndBurns(helper, Vehicles.APACHE, 14);
    }

    public void planeWreckFliesOnAndBurns(GameTestHelper helper) {
        fliesOnAndBurns(helper, Vehicles.GRIPEN, 16);
    }

    private static void fliesOnAndBurns(GameTestHelper helper, VehicleSpec spec, double speed) {
        for (int x = 1; x <= 46; x++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        VehicleEntity apache = flying(helper, spec, 6);
        double from = apache.getX();
        apache.push(new Vec3(spec.mass() * speed, 0, 0), Conv.mc(apache.state().toWorld(spec.balance())));
        boolean[] hit = new boolean[1];
        double[] carried = new double[1];
        helper.runAfterDelay(3, () -> {
            for (int i = 0; i < 40 && !apache.damage().isWreck(); i++) {
                apache.pepper(helper.getLevel(), apache.besideHull(apache.position().add(0, -9, 0)));
            }
            check(apache.damage().isWreck() && apache.isFlying(), "destroyed while flying");
            check(!apache.getPassengers().isEmpty(), "it has not blown up yet");
            hit[0] = true;
        });
        helper.succeedWhen(() -> {
            check(hit[0], "waiting for the hit");
            carried[0] = Math.max(carried[0], apache.getX() - from);
            check(!apache.isFlying() && apache.getPassengers().isEmpty(), "waiting for the ground, whichever way up it lies");
            check(carried[0] > 10, "it should be carried on, not " + carried[0]);
            int fires = 0;
            for (int x = 1; x <= 46; x++) {
                for (int z = 1; z <= 10; z++) {
                    for (int y = 1; y <= 3; y++) {
                        fires += helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.FIRE) ? 1 : 0;
                    }
                }
            }
            check(fires > 5, "fires: " + fires);
        });
    }

    /** Water is hard for somebody who is fast, and lets a slow one down gently. */
    public void planeBreaksOnWaterAtSpeed(GameTestHelper helper) {
        for (int x = 1; x <= 46; x++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, HIGH - 24, z), Blocks.STONE);
                for (int y = HIGH - 23; y <= HIGH - 19; y++) {
                    helper.setBlock(new BlockPos(x, y, z), x == 1 || x == 46 || z == 1 || z == 10 ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
        VehicleEntity fast = flying(helper, Vehicles.GRIPEN, 12);
        VehicleEntity slow = flying(helper, Vehicles.GRIPEN, 34);
        for (ShellKind kind : arms(fast).spec().kinds()) { // or its own bombs would take the other one with it
            arms(fast).store().setRounds(kind, 0);
        }
        fast.push(new Vec3(Vehicles.GRIPEN.mass() * 26, -Vehicles.GRIPEN.mass() * 26, 0), Conv.mc(fast.state().toWorld(Vehicles.GRIPEN.balance())));
        helper.runAfterDelay(50, () -> {
            check(fast.damage().isWreck(), "it should be in pieces");
            check(!slow.damage().isWreck(), "it should only be wet");
            fast.discard();
            slow.discard();
            helper.succeed();
        });
    }

    /** Shot down, the pilot can still get out before it lands. */
    public void planePilotEjectsFromAWreck(GameTestHelper helper) {
        VehicleEntity plane = flying(helper, Vehicles.GRIPEN, 12);
        Player pilot = (Player) plane.getPassengers().getFirst();
        helper.runAfterDelay(3, () -> {
            for (int i = 0; i < 60 && !plane.damage().isWreck(); i++) {
                plane.pepper(helper.getLevel(), plane.besideHull(plane.position().add(0, -9, 0)));
            }
            check(plane.damage().isWreck() && plane.isFlying() && pilot.getVehicle() == plane, "shot down with the pilot aboard");
            plane.work(pilot, VehiclePayloads.Control.GET_OUT);
            check(pilot.getVehicle() == plane, "nobody climbs out up there");
            plane.work(pilot, VehiclePayloads.Control.EJECT);
        });
        helper.runAfterDelay(5, () -> {
            check(Parachutes.of(pilot) != null && pilot.getDeltaMovement().y > 0.8, "thrown clear");
            plane.discard();
            helper.succeed();
        });
    }

    /** Its wheels only fold in the air, and whoever leaves it there goes up and floats down. */
    public void planePilotEjects(GameTestHelper helper) {
        VehicleEntity parked = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
        if (parked == null) {
            throw assertFail("there should be such a vehicle");
        }
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        parked.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 1, 6))), -90);
        helper.getLevel().addFreshEntity(parked);
        VehicleEntity plane = flying(helper, Vehicles.GRIPEN, 6);
        plane.push(new Vec3(Vehicles.GRIPEN.mass() * 30, 0, 0), Conv.mc(plane.state().toWorld(Vehicles.GRIPEN.balance())));
        ServerPlayer visitor = connectedPlayer(helper);
        visitor.setGameMode(GameType.SURVIVAL);
        Player[] out = new Player[1];
        helper.runAfterDelay(6, () -> {
            sit(visitor, parked, 0);
            parked.work(visitor, VehiclePayloads.Control.GEAR);
            check(parked.wantsWheels(), "it stands on them");
            parked.work(visitor, VehiclePayloads.Control.GET_OUT);
            check(visitor.getVehicle() == null && Parachutes.of(visitor) == null, "on the ground they just climb out");
            check(plane.isFlying(), "it should be flying");
            out[0] = (Player) plane.getPassengers().getFirst();
            plane.work(out[0], VehiclePayloads.Control.GET_OUT);
            check(out[0].getVehicle() == plane, "in the air that key does nothing");
            plane.work(out[0], VehiclePayloads.Control.EJECT);
            check(out[0].getVehicle() == null, "but the seat goes");
        });
        helper.runAfterDelay(8, () -> {
            check(Parachutes.of(visitor) == null, "still no parachute on the ground");
            check(Parachutes.isSeated(out[0]), "on the seat");
            check(out[0].getDeltaMovement().y > 0.8, "thrown up, not " + out[0].getDeltaMovement());
            check(out[0].getY() > plane.getY() + 4, "clear of the plane");
            check(plane.damage().isUnhurt(), "leaving should not hurt it");
            sit(visitor, plane, 0);
            plane.work(visitor, VehiclePayloads.Control.GEAR);
            check(!plane.wantsWheels(), "in the air they fold");
            VehicleEntity copy = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
            if (copy == null) {
                throw assertFail("there should be such a vehicle");
            }
            loadEntity(copy, saveEntity(plane));
            check(!copy.wantsWheels() && copy.gear(1) == 0, "and stay so when the world is loaded again");
            visitor.discard();
            plane.discard();
            parked.discard();
            helper.succeed();
        });
    }

    /** The seat works from the ground too, takes a little health but never the last of it, and lets go for the parachute. */
    public void ejectionSeatHurtsButDoesNotKill(GameTestHelper helper) {
        VehicleEntity plane = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
        if (plane == null) {
            throw assertFail("there should be such a vehicle");
        }
        plane.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 1, 6))), -90);
        helper.getLevel().addFreshEntity(plane);
        ServerPlayer pilot = connectedPlayer(helper);
        pilot.setGameMode(GameType.SURVIVAL);
        int loaded = 65; // until then the game lets nothing hurt somebody who has just joined
        helper.runAfterDelay(loaded, () -> {
            sit(pilot, plane, 0);
            pilot.setHealth(3);
            plane.work(pilot, VehiclePayloads.Control.EJECT);
        });
        helper.runAfterDelay(loaded + 3, () -> {
            check(pilot.getHealth() == 1, "it should leave them a little, but left " + pilot.getHealth());
            check(pilot.getDeltaMovement().y > 0.8 && Parachutes.isSeated(pilot), "up they go");
        });
        helper.runAfterDelay(loaded + 5 + Parachutes.SEAT_TICKS, () -> {
            check(Parachutes.of(pilot) != null && !Parachutes.isSeated(pilot), "the parachute opens by itself");
            pilot.discard();
            plane.discard();
            helper.succeed();
        });
    }

    /** One worn on the back opens once in the air, not on the ground, and wears a little each time. */
    public void parachuteOpensOnlyInTheAir(GameTestHelper helper) {
        ServerPlayer player = connectedPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack pack = new ItemStack(ModernWarfareRegistries.PARACHUTE);
        Vec3 up = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 12, 4)));
        player.setPos(up);
        player.setOnGround(false);
        Parachutes.open(player);
        check(Parachutes.of(player) == null, "without one there is nothing to open");
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModernWarfareRegistries.BODY_ARMOUR));
        player.setItemInHand(InteractionHand.MAIN_HAND, pack);
        pack.use(player.level(), player, InteractionHand.MAIN_HAND);
        check(player.getMainHandItem().isEmpty() && Parachutes.isWorn(player), "using it puts it on, over the armour");
        player.setOnGround(true);
        Parachutes.open(player);
        check(Parachutes.of(player) == null, "it stays shut on the ground");
        player.setOnGround(false);
        player.fallDistance = 30;
        Parachutes.open(player);
        check(Parachutes.of(player) != null && Parachutes.worn(player).getDamageValue() == 1, "it opens, and wears");
        Parachutes.tick(player);
        check(player.fallDistance == 0, "falling no longer counts");
        helper.runAfterDelay(12, () -> {
            player.setOnGround(true);
            Parachutes.tick(player);
            check(Parachutes.of(player) == null, "landing folds it up");
            player.discard();
            helper.succeed();
        });
    }

    /** A plane that its pilot has left flies on by itself, but always comes down. */
    public void planeWithoutPilotGoesOver(GameTestHelper helper) {
        VehicleEntity plane = flying(helper, Vehicles.GRIPEN, 22);
        plane.push(new Vec3(Vehicles.GRIPEN.mass() * 30, 0, 0), Conv.mc(plane.state().toWorld(Vehicles.GRIPEN.balance())));
        double[] high = new double[1];
        helper.runAfterDelay(4, () -> {
            plane.work((Player) plane.getPassengers().getFirst(), VehiclePayloads.Control.EJECT);
            high[0] = plane.getY();
        });
        helper.runAfterDelay(34, () -> {
            check(plane.isRemoved() || plane.getY() < high[0] - 1, "it should be going down, but is at " + (plane.getY() - high[0]));
            plane.discard();
            helper.succeed();
        });
    }

    /** The whole chain: radar, launcher, rocket, fuse. What it breaks is luck. */
    public void aircraftIsHitByARealMissile(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radar = new BlockPos(4, 1, 6);
        BlockPos tube = new BlockPos(4, 1, 8);
        helper.setBlock(radar, ModernWarfareRegistries.RADAR);
        helper.setBlock(tube, ModernWarfareRegistries.BATTERY);
        connectData(helper, radar, tube);
        if (!(blockEntity(helper, tube) instanceof BatteryBlockEntity battery)) {
            throw assertFail("battery missing");
        }
        battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
        loadRockets(battery, 1);
        VehicleEntity apache = hovering(helper, 34);
        helper.succeedWhen(() -> {
            check(battery.launchCount() == 1, "waiting for the launch");
            check(!apache.damage().isUnhurt(), "waiting for the hit");
            apache.discard();
        });
    }

    private static VehicleArms arms(VehicleEntity vehicle) {
        VehicleArms arms = vehicle.arms();
        if (arms == null) {
            throw assertFail("it should have weapons");
        }
        return arms;
    }

    private static void sit(ServerPlayer player, VehicleEntity vehicle, int seat) {
        player.setPos(vehicle.position());
        check(player.getVehicle() == vehicle || player.startRiding(vehicle, true, true), "there is room");
        for (int i = 0; i < vehicle.spec().seats().size() && vehicle.seatOf(player) != seat; i++) {
            vehicle.nextSeat(player);
        }
        check(vehicle.seatOf(player) == seat, "in seat " + seat + ", not " + vehicle.seatOf(player));
    }

    /** What a crew member's own game sends each tick. */
    private static void aim(ServerPlayer crew, VehicleEntity vehicle, Vec3 at, boolean fire, ShellKind kind) {
        Vec3 way = at.subtract(Conv.mc(arms(vehicle).sight(vehicle.seatOf(crew), 1.0f)));
        arms(vehicle).hold(crew, Math.toDegrees(Math.atan2(-way.x, way.z)), -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), fire, kind);
    }

    /** From the pilot's seat, with nobody else aboard: the gun, rockets and a missile, each at something else. */
    public void aircraftPilotAloneFiresEverything(GameTestHelper helper) {
        clearTheAir(helper);
        VehicleEntity apache = VehicleEntity.create(helper.getLevel(), Vehicles.APACHE);
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (apache == null || truck == null) {
            throw assertFail("there should be such vehicles");
        }
        apache.fillUp();
        apache.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, HIGH, 6))), -90);
        helper.getLevel().addFreshEntity(apache);
        for (int x = 34; x <= 42; x++) {
            for (int z = 3; z <= 9; z++) {
                helper.setBlock(new BlockPos(x, HIGH - 8, z), Blocks.OBSIDIAN);
            }
        }
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(38, HIGH - 7, 6))), 0);
        helper.getLevel().addFreshEntity(truck);
        ServerPlayer pilot = connectedPlayer(helper);
        ServerPlayer gunner = connectedPlayer(helper);
        VehicleArms arms = arms(apache);
        BlockPos first = new BlockPos(30, HIGH - 2, 3);
        BlockPos second = new BlockPos(30, HIGH - 2, 8);
        helper.setBlock(first, Blocks.STONE);
        helper.setBlock(second, Blocks.STONE);
        Vec3 stone = Vec3.atCenterOf(helper.absolutePos(first));
        Vec3 other = Vec3.atCenterOf(helper.absolutePos(second));
        int[] left = new int[1];
        helper.startSequence().thenExecuteAfter(5, () -> {
            sit(pilot, apache, 0);
            pilot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.HUNTER_MISSILE, 4));
            arms.store().setRounds(ShellKind.HUNTER, 7);
            pilot.getMainHandItem().use(helper.getLevel(), pilot, InteractionHand.MAIN_HAND);
            check(arms.store().rounds(ShellKind.HUNTER) == 7, "nobody hangs missiles on it in the air");
        }).thenExecuteFor(20, () -> aim(pilot, apache, stone, false, ShellKind.CHAIN_GUN)).thenExecute(() -> {
            check(arms.store().rounds(ShellKind.CHAIN_GUN) == 300, "it waits for the trigger");
            check(Math.abs(arms.range(0) - stone.distanceTo(Conv.mc(arms.sight(1)))) < 1, "measured " + arms.range(0));
        }).thenExecuteFor(20, () -> aim(pilot, apache, stone, true, ShellKind.CHAIN_GUN)).thenIdle(5).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.AIR, first);
            check(arms.store().rounds(ShellKind.CHAIN_GUN) <= 290 && arms.store().rounds(ShellKind.CHAIN_GUN) > 285, "ten a second, leaving " + arms.store().rounds(ShellKind.CHAIN_GUN));
        }).thenExecuteFor(10, () -> aim(pilot, apache, other, false, ShellKind.ROCKET)).thenExecute(() ->
            apache.park(apache.position(), (float) -Math.toDegrees(Math.atan2(other.x - apache.getX(), other.z - apache.getZ())))
        ).thenExecuteFor(12, () -> aim(pilot, apache, other, true, ShellKind.ROCKET)).thenIdle(8).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.AIR, second);
            check(arms.store().rounds(ShellKind.ROCKET) <= 34 && arms.store().rounds(ShellKind.ROCKET) >= 32, "leaving " + arms.store().rounds(ShellKind.ROCKET));
            check(truck.damage().health() > 0.5, "the truck is further on");
        }).thenExecuteFor(5, () -> aim(pilot, apache, truck.position().add(0, 1, 0), false, ShellKind.HUNTER)).thenExecute(() -> {
            check(arms.target(0) == truck.getId(), "it has seen the truck");
            check(arms.store().rounds(ShellKind.HUNTER) == 7, "but does not know it yet");
        }).thenExecuteFor(20, () -> aim(pilot, apache, truck.position().add(0, 1, 0), true, ShellKind.HUNTER)).thenExecute(() ->
            check(arms.store().rounds(ShellKind.HUNTER) == 6, "one for one pull, leaving " + arms.store().rounds(ShellKind.HUNTER))
        ).thenExecuteFor(40, () -> aim(pilot, apache, stone, false, ShellKind.HUNTER)).thenExecute(() -> {
            check(truck.damage().isWreck(), "it finds its own way, not leaving " + truck.damage().health());
            check(apache.damage().isUnhurt(), "it does its own machine no harm");
            sit(gunner, apache, 1);
            left[0] = arms.store().rounds(ShellKind.CHAIN_GUN);
        }).thenExecuteFor(10, () -> {
            aim(pilot, apache, stone, true, ShellKind.CHAIN_GUN);
            aim(gunner, apache, stone, false, ShellKind.CHAIN_GUN);
        }).thenExecute(() -> {
            check(arms.store().rounds(ShellKind.CHAIN_GUN) == left[0], "with a gunner aboard, the gun is theirs");
            check(arms.kind(0) != ShellKind.CHAIN_GUN, "the pilot gets something else");
        }).thenExecuteFor(20, () -> {
            aim(gunner, apache, stone, true, ShellKind.CHAIN_GUN);
            aim(pilot, apache, other, false, ShellKind.ROCKET);
        }).thenExecute(() -> {
            check(arms.store().rounds(ShellKind.CHAIN_GUN) < left[0], "the gunner fires");
            gunner.stopRiding();
        }).thenExecuteFor(20, () -> aim(pilot, apache, stone, false, ShellKind.CHAIN_GUN)).thenExecute(() -> {
            check(arms.kind(0) == ShellKind.CHAIN_GUN, "and once they have gone, the pilot has it back");
            apache.work(pilot, VehiclePayloads.Control.SMOKE);
            check(arms.store().decoys() == 7, "decoys are the pilot's too");
        }).thenIdle(3).thenExecute(() -> {
            check(ChaffDecoyManager.hasActiveCloudNear(helper.getLevel(), apache.position(), 10), "there they are");
            apache.discard();
            truck.discard();
            pilot.discard();
            gunner.discard();
        }).thenSucceed();
    }

    /** Boxes, rockets, missiles and decoys all go in from outside, and are still there after a reload of the world. */
    public void aircraftIsLoadedOnTheGround(GameTestHelper helper) {
        for (int x = 20; x <= 28; x++) {
            for (int z = 2; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, HIGH - 2, z), Blocks.STONE);
            }
        }
        VehicleEntity apache = VehicleEntity.create(helper.getLevel(), Vehicles.APACHE);
        if (apache == null) {
            throw assertFail("there should be such a vehicle");
        }
        apache.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(24, HIGH - 1, 5))), 0);
        helper.getLevel().addFreshEntity(apache);
        ServerPlayer player = connectedPlayer(helper);
        player.setPos(apache.position().add(3, 0, 0));
        helper.runAfterDelay(20, () -> {
            check(!apache.isFlying(), "it stands");
            for (net.minecraft.world.item.Item item : new net.minecraft.world.item.Item[] {ModernWarfareRegistries.CHAIN_GUN_ROUNDS,
                    ModernWarfareRegistries.AIRCRAFT_ROCKETS, ModernWarfareRegistries.HUNTER_MISSILE, ModernWarfareRegistries.MOD_CHAFF}) {
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                apache.interact(player, InteractionHand.MAIN_HAND, apache.position());
            }
            VehicleEntity copy = VehicleEntity.create(helper.getLevel(), Vehicles.APACHE);
            if (copy == null) {
                throw assertFail("there should be such a vehicle");
            }
            loadEntity(copy, saveEntity(apache));
            check(arms(copy).store().packed().equals(java.util.List.of(50, 7, 1, 4)), "loaded: " + arms(copy).store().packed());
            apache.discard();
            player.discard();
            helper.succeed();
        });
    }

    private static boolean warnsOf(VehicleEntity vehicle, Threat.Kind kind) {
        return arms(vehicle).threats().all().stream().anyMatch(one -> one.kind() == kind);
    }

    private static void throwDecoys(VehicleEntity vehicle, Player crew) {
        arms(vehicle).store().setDecoys(8);
        vehicle.work(crew, VehiclePayloads.Control.SMOKE);
    }

    /** A real battery against somebody who will not stop throwing. The crew are warned of the radar, then of the rocket. */
    public void aircraftDecoysDrawRocketsAway(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radar = new BlockPos(4, 1, 6);
        BlockPos tube = new BlockPos(4, 1, 8);
        helper.setBlock(radar, ModernWarfareRegistries.RADAR);
        helper.setBlock(tube, ModernWarfareRegistries.BATTERY);
        connectData(helper, radar, tube);
        if (!(blockEntity(helper, tube) instanceof BatteryBlockEntity battery)) {
            throw assertFail("battery missing");
        }
        battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
        loadRockets(battery, 1);
        VehicleEntity apache = hovering(helper, 34);
        boolean[] warned = new boolean[2];
        helper.onEachTick(() -> {
            if (!apache.isRemoved() && apache.getFirstPassenger() instanceof Player crew) {
                throwDecoys(apache, crew);
                // Each cloud works by chance. With this many, all of them failing is next to impossible
                ChaffDecoyManager.throwFlare(helper.getLevel(), apache.position(), Vec3.ZERO);
                warned[0] |= warnsOf(apache, Threat.Kind.RADAR);
                warned[1] |= warnsOf(apache, Threat.Kind.MISSILE);
            }
        });
        helper.succeedWhen(() -> {
            check(battery.launchCount() == 1 && battery.engagedTargetIds().isEmpty(), "waiting for the rocket to finish");
            check(warned[0], "nobody spoke of the radar");
            check(warned[1], "nobody spoke of the rocket");
            check(!warnsOf(apache, Threat.Kind.MISSILE), "waiting for the warning to end");
            check(apache.damage().isUnhurt(), "the decoys should have drawn it away");
            apache.discard();
        });
    }

    /** A rocket fooled at the last moment bursts short, and that must be far enough. */
    public void aircraftIsUnhurtByAFooledRocket(GameTestHelper helper) {
        VehicleEntity apache = hovering(helper, 24);
        helper.runAfterDelay(5, () -> {
            Vec3 burst = MissileOutcomeReporter.shortOf(apache.besideHull(apache.position().add(-9, 0, 0)), new Vec3(4, 0, 0));
            OverpressureBridge.detonateIntercept(helper.getLevel(), burst.x, burst.y, burst.z);
        });
        helper.runAfterDelay(40, () -> {
            check(apache.damage().isUnhurt(), "it was hurt from so far off");
            apache.discard();
            helper.succeed();
        });
    }

    /** Decoys against another helicopter's missile, which warns already while it is being aimed. */
    public void aircraftDecoysDrawMissilesAway(GameTestHelper helper) {
        VehicleEntity hunter = hovering(helper, 3);
        VehicleEntity hunted = hovering(helper, 41);
        hunter.ejectPassengers();
        arms(hunter).store().setRounds(ShellKind.HUNTER, 1);
        ServerPlayer pilot = connectedPlayer(helper);
        int[] first = new int[2];
        // Each cloud works by chance, so there must be plenty of them before the shot
        helper.startSequence().thenExecute(() -> sit(pilot, hunter, 0)).thenExecuteFor(130, () -> {
            aim(pilot, hunter, hunted.position().add(0, 2, 0), helper.getTick() > 90, ShellKind.HUNTER);
            if (hunted.getFirstPassenger() instanceof Player crew) {
                throwDecoys(hunted, crew);
            }
            first[0] += warnsOf(hunted, Threat.Kind.LOCK) ? 1 : 0;
            first[1] += warnsOf(hunted, Threat.Kind.MISSILE) ? 1 : 0;
        }).thenExecute(() -> {
            check(first[0] > 10, "warned of the lock for " + first[0] + " ticks");
            check(first[1] > 1, "warned of the missile for " + first[1] + " ticks");
            check(arms(hunter).store().rounds(ShellKind.HUNTER) == 0, "it was never fired");
            check(hunted.damage().isUnhurt(), "the decoys should have drawn it away");
            hunter.discard();
            hunted.discard();
            pilot.discard();
        }).thenSucceed();
    }

    /** A pilot whose game drops out comes back to their seat, and to a parachute if there is no aircraft any more. */
    public void aircraftPilotComesBack(GameTestHelper helper) {
        VehicleEntity apache = hovering(helper, 20);
        apache.ejectPassengers();
        ServerPlayer pilot = connectedPlayer(helper);
        sit(pilot, apache, 1);
        SeatKeeper.leave(pilot);
        pilot.stopRiding();
        SeatKeeper.tick(pilot);
        check(pilot.getVehicle() == apache && apache.seatOf(pilot) == 1, "back in the same seat, not " + apache.seatOf(pilot));
        SeatKeeper.leave(pilot);
        pilot.stopRiding();
        apache.discard();
        pilot.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(20, HIGH, 6))));
        pilot.setOnGround(false);
        for (int i = 0; i < 10; i++) {
            SeatKeeper.tick(pilot);
        }
        check(Parachutes.of(pilot) != null, "a parachute should have opened");
        pilot.discard();
        helper.succeed();
    }

    public void aircraftKeepsItsSpeedWhenSaved(GameTestHelper helper) {
        VehicleEntity gripen = flying(helper, Vehicles.GRIPEN, 20);
        gripen.push(new Vec3(0, 0, gripen.spec().mass() * 60), Conv.mc(gripen.state().toWorld(gripen.spec().balance())));
        double before = gripen.state().velocity().length();
        CompoundTag saved = saveEntity(gripen);
        VehicleEntity again = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
        if (again == null) {
            throw assertFail("there should be such a vehicle");
        }
        loadEntity(again, saved);
        check(before > 50 && Math.abs(again.state().velocity().length() - before) < 0.01, "had " + before + ", has " + again.state().velocity().length());
        gripen.discard();
        helper.succeed();
    }

    // --- A plane's weapons ---------------------------------------------------------------------

    /** A plane with a player at the controls, whose game says that it flies along the arena at a steady speed. */
    private static final class Sortie {
        private final VehicleEntity plane;
        private final ServerPlayer pilot;
        private final double speed;

        Sortie(GameTestHelper helper, double x, double y, double speed) {
            this.speed = speed;
            clearTheAir(helper);
            VehicleEntity made = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
            if (made == null) {
                throw assertFail("there should be such a vehicle");
            }
            plane = made;
            plane.fillUp();
            Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 0, 6))).add(x, y, 0);
            plane.park(start, -90);
            helper.getLevel().addFreshEntity(plane);
            pilot = connectedPlayer(helper);
            sit(pilot, plane, 0);
        }

        /** One tick of flying, with the trigger held or not. */
        void fly(boolean moving, Vec3 at, boolean fire, ShellKind kind) {
            var now = plane.state();
            var ahead = new com.conasg.modernwarfare.core.math.Vec3(speed, 0, 0);
            plane.driveTo(pilot, new VehicleState(moving ? now.position().add(ahead.scale(0.05)) : now.position(), VehicleState.facing(-90), ahead,
                    com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0.8));
            aim(pilot, plane, at, fire, kind);
        }

        int left(ShellKind kind) {
            return arms(plane).store().rounds(kind);
        }

        void end() {
            plane.discard();
            pilot.discard();
        }
    }

    /** Against a helicopter that nobody warns: it is told of the lock and of the missile, and then hit. */
    public void planeMissileHitsAnAircraft(GameTestHelper helper) {
        VehicleEntity prey = hovering(helper, 42);
        Sortie sortie = new Sortie(helper, 1, HIGH, 40);
        boolean[] warned = new boolean[2];
        helper.onEachTick(() -> {
            warned[0] |= warnsOf(prey, Threat.Kind.LOCK);
            warned[1] |= warnsOf(prey, Threat.Kind.MISSILE);
        });
        helper.startSequence().thenExecuteFor(30, () -> sortie.fly(false, prey.position().add(0, 2, 0), false, ShellKind.SEEKER)).thenExecute(() -> {
            check(arms(sortie.plane).target(0) == prey.getId() && arms(sortie.plane).locked(0) >= VehicleArms.LOCK_TICKS, "it should have locked on");
            check(!arms(sortie.plane).isOutOfReach(0), "it hangs still, well within reach");
            check(sortie.left(ShellKind.SEEKER) == 4, "it waits for the trigger");
        }).thenExecuteFor(4, () -> sortie.fly(true, prey.position().add(0, 2, 0), true, ShellKind.SEEKER)).thenExecute(() -> {
            check(sortie.left(ShellKind.SEEKER) == 3, "one for one pull, leaving " + sortie.left(ShellKind.SEEKER));
            check(sortie.plane.damage().isUnhurt(), "its own missile did it harm");
            sortie.end();
        }).thenWaitUntil(() -> check(!prey.damage().isUnhurt(), "waiting for the missile")).thenExecute(() -> {
            check(warned[0], "nobody spoke of the lock");
            check(warned[1], "nobody spoke of the missile");
            prey.discard();
        }).thenSucceed();
    }

    /** The gun fires along the nose, and with the pilot's eye where the ring is, the shells and the target meet. */
    public void planeGunHitsAnAircraft(GameTestHelper helper) {
        VehicleEntity prey = hovering(helper, 42);
        Sortie sortie = new Sortie(helper, 1, HIGH, 40);
        var arms = arms(sortie.plane);
        java.util.function.Supplier<Vec3> ring = () -> Conv.mc(arms.sight(1).add(
                arms.lead(prey.state().toWorld(prey.spec().balance()), prey.state().velocity(), 1).way().scale(40)));
        helper.startSequence().thenExecuteFor(12, () -> sortie.fly(false, ring.get(), false, ShellKind.FIGHTER_GUN)).thenExecute(() -> {
            check(arms.target(0) == prey.getId(), "it should know what it is shooting at");
            check(sortie.left(ShellKind.FIGHTER_GUN) == 120 && prey.damage().isUnhurt(), "it waits for the trigger");
        }).thenExecuteFor(10, () -> sortie.fly(false, ring.get(), true, ShellKind.FIGHTER_GUN)).thenExecute(() -> {
            int left = sortie.left(ShellKind.FIGHTER_GUN);
            check(left <= 111 && left >= 109, "twenty a second, leaving " + left);
            check(sortie.plane.damage().isUnhurt(), "it hit itself");
            sortie.end();
        }).thenWaitUntil(() -> check(!prey.damage().isUnhurt(), "not one shell hit")).thenExecute(prey::discard).thenSucceed();
    }

    /** Silent, a plane hears others and nobody hears it. With its radar on it sees them, and they hear it. */
    public void planeRadarSeesAndIsHeard(GameTestHelper helper) {
        VehicleEntity other = hovering(helper, 42);
        List<RadarBlockEntity> site = new ArrayList<>();
        for (BlockPos at : List.of(new BlockPos(36, 1, 1), new BlockPos(36, 1, 11))) {
            helper.setBlock(at, ModernWarfareRegistries.RADAR);
            if (blockEntity(helper, at) instanceof RadarBlockEntity radar) {
                site.add(radar);
            }
        }
        List<BlockPos> places = site.stream().map(RadarBlockEntity::getBlockPos).toList();
        Sortie sortie = new Sortie(helper, 1, HIGH, 40);
        AirSensors sensors = java.util.Objects.requireNonNull(arms(sortie.plane).sensors());
        long id = sortie.plane.getId();
        helper.startSequence().thenExecuteFor(25, () -> sortie.fly(false, other.position(), false, ShellKind.SEEKER)).thenExecute(() -> {
            check(sensors.picture().heard().stream().filter(one -> !one.flies()).count() >= 2, "it hears both radars on the ground");
            check(!sensors.isOn() && sensors.picture().contacts().isEmpty(), "its own is off");
            site.forEach(radar -> radar.applyConfig(false, radar.categoryMask()));
            sortie.plane.work(sortie.pilot, VehiclePayloads.Control.RADAR);
            check(sensors.isOn(), "and now it is on");
        }).thenExecuteFor(75, () -> sortie.fly(false, other.position(), false, ShellKind.SEEKER)).thenExecute(() -> {
            check(sensors.picture().contacts().stream().anyMatch(one -> one.id() == other.getId()), "it should see the helicopter");
            check(sensors.picture().heard().stream().noneMatch(one -> !one.quiet() && places.stream().anyMatch(at -> Emitters.idOf(at) == one.id())), "the site has fallen silent");
            check(warnsOf(other, Threat.Kind.RADAR), "whose crew are warned");
            HeardBlip one = heardBy(helper, site.subList(0, 1), places, id);
            check(one != null && !one.placed() && one.flies(), "a silent radar hears which way the plane is");
            HeardBlip both = heardBy(helper, site, places, id);
            check(both != null && both.placed(), "two know where");
            sortie.plane.work(sortie.pilot, VehiclePayloads.Control.RADAR);
        }).thenExecuteFor(12, () -> sortie.fly(false, other.position(), false, ShellKind.SEEKER)).thenExecute(() -> {
            check(heardBy(helper, site, places, id) == null, "off again, there is nothing to hear");
            sortie.end();
            other.discard();
        }).thenSucceed();
    }

    /** The Gepard: its radar goes up, sees a helicopter and warns its crew. With the cross on the ring, both guns hit it. */
    public void flakGunsHitAnAircraft(GameTestHelper helper) {
        VehicleEntity prey = hovering(helper, 24);
        VehicleEntity gepard = java.util.Objects.requireNonNull(VehicleEntity.create(helper.getLevel(), Vehicles.GEPARD));
        for (int x = 2; x <= 14; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        gepard.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 1, 6))), -90);
        helper.getLevel().addFreshEntity(gepard);
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        gunner.setGameMode(GameType.SURVIVAL);
        gunner.setPos(gepard.position());
        VehicleTurret turret = java.util.Objects.requireNonNull(gepard.turret());
        AirSensors sensors = java.util.Objects.requireNonNull(turret.sensors());
        java.util.function.Consumer<Boolean> aim = fire -> {
            var lead = FlakAim.lead(ShellKind.FLAK, turret.sight(1), new FlakAim.Target(prey.getId(), prey.state().toWorld(prey.spec().balance()), prey.state().velocity())).way();
            turret.hold(gunner, Math.toDegrees(Math.atan2(-lead.x(), lead.z())), -Math.toDegrees(Math.asin(lead.y())), fire, false, ShellKind.FLAK);
        };
        java.util.Set<Boolean> sides = new java.util.HashSet<>();
        helper.startSequence().thenExecuteAfter(5, () -> {
            check(gunner.startRiding(gepard, true, true), "there is room");
            for (int i = 0; i < 3 && gepard.seatOf(gunner) != 0; i++) {
                gepard.nextSeat(gunner);
            }
            check(gepard.seatOf(gunner) == 0, "at the wheel");
            gepard.work(gunner, VehiclePayloads.Control.RADAR);
            check(!sensors.isOn(), "the driver has no switch for it");
            gepard.nextSeat(gunner);
            check(gepard.seatOf(gunner) == 1, "then the guns, not " + gepard.seatOf(gunner));
            gepard.fuel().set(0);
            gepard.work(gunner, VehiclePayloads.Control.RADAR);
            check(!sensors.isOn(), "a dry tank gives it no power");
            gepard.fillUp();
            gepard.work(gunner, VehiclePayloads.Control.RADAR);
            check(sensors.isOn() && !gepard.isRunning(), "it needs nobody at the wheel");
            turret.gun().setRounds(ShellKind.FLAK, 0);
            gunner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModernWarfareRegistries.FLAK_ROUNDS));
            gunner.getMainHandItem().use(helper.getLevel(), gunner, InteractionHand.MAIN_HAND);
            check(turret.gun().rounds(ShellKind.FLAK) == 80, "a box is eighty, not " + turret.gun().rounds(ShellKind.FLAK));
        }).thenExecuteAfter(20, () -> check(sensors.picture().contacts().isEmpty(), "it is still on its way up"))
        .thenExecuteFor(60, () -> aim.accept(false)).thenExecute(() -> {
            check(gepard.isRadarOn(), "everybody sees it up");
            check(sensors.picture().contacts().stream().anyMatch(one -> one.id() == prey.getId()), "it should see the helicopter");
            check(warnsOf(prey, Threat.Kind.RADAR), "whose crew are warned");
            check(turret.gun().rounds(ShellKind.FLAK) == 80 && prey.damage().isUnhurt(), "it waits for the trigger");
        }).thenExecuteFor(12, () -> {
            aim.accept(true);
            sides.add(turret.firedLeft());
        }).thenExecute(() -> {
            int left = turret.gun().rounds(ShellKind.FLAK);
            check(left >= 67 && left <= 70, "twenty a second, leaving " + left);
            check(sides.size() == 2, "the two take turns");
        }).thenWaitUntil(() -> check(!prey.damage().isUnhurt(), "not one shell hit")).thenExecute(() -> {
            check(gepard.damage().isUnhurt(), "it hit itself");
            gunner.discard();
            gepard.discard();
            prey.discard();
        }).thenSucceed();
    }

    /** Unmanned Gepard in AUTO mode: raises radar, slews, acquires tracking lock (RWR LOCK), and shoots down a hostile helicopter. */
    public void gepardAutoEngagesUnmanned(GameTestHelper helper) {
        VehicleEntity prey = hovering(helper, 24);
        VehicleEntity gepard = java.util.Objects.requireNonNull(VehicleEntity.create(helper.getLevel(), Vehicles.GEPARD));
        for (int x = 2; x <= 14; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        gepard.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 1, 6))), -90);
        gepard.fillUp();
        helper.getLevel().addFreshEntity(gepard);
        ServerPlayer operator = GameTestFixtures.connectedPlayer(helper);
        operator.setGameMode(GameType.SURVIVAL);
        operator.setPos(gepard.position());
        VehicleTurret turret = java.util.Objects.requireNonNull(gepard.turret());
        AirSensors sensors = java.util.Objects.requireNonNull(turret.sensors());
        FlakControl flak = java.util.Objects.requireNonNull(turret.flak());
        helper.startSequence().thenExecuteAfter(5, () -> {
            check(operator.startRiding(gepard, true, true), "there is room");
            while (gepard.seatOf(operator) != 1) {
                gepard.nextSeat(operator);
            }
            gepard.work(operator, VehiclePayloads.Control.RADAR);
            check(sensors.isOn(), "radar switched on");
            // MANUAL -> TRACK -> AUTO
            gepard.work(operator, VehiclePayloads.Control.FLAK_MODE);
            check(flak.mode() == FlakControl.Mode.TRACK, "switched to TRACK");
            gepard.work(operator, VehiclePayloads.Control.FLAK_MODE);
            check(flak.mode() == FlakControl.Mode.AUTO, "switched to AUTO");
            turret.gun().setRounds(ShellKind.FLAK, 120);
            // Step out: Gepard must stay active unmanned
            operator.stopRiding();
            check(gepard.getPassengers().isEmpty(), "nobody aboard");
        }).thenWaitUntil(() -> {
            check(sensors.isOn(), "radar stays on while unmanned in AUTO");
            check(warnsOf(prey, Threat.Kind.LOCK), "target receives hard tracking-radar LOCK warning");
            check(!prey.damage().isUnhurt(), "unmanned AUTO Gepard hits the helicopter");
        }).thenExecute(() -> {
            check(turret.gun().rounds(ShellKind.FLAK) < 120, "HE flak rounds spent");
            check(gepard.damage().isUnhurt(), "it did not hit itself");
            operator.discard();
            gepard.discard();
            prey.discard();
        }).thenSucceed();
    }

    /** A teammate's helicopter answers as a friend while somebody aboard has a radio, and is unknown without one. */
    public void flakRadarKnowsItsFriends(GameTestHelper helper) {
        VehicleEntity friend = hovering(helper, 24);
        VehicleEntity gepard = java.util.Objects.requireNonNull(VehicleEntity.create(helper.getLevel(), Vehicles.GEPARD));
        gepard.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 1, 6))), -90);
        gepard.fillUp();
        helper.getLevel().addFreshEntity(gepard);
        ServerPlayer gunner = GameTestFixtures.connectedPlayer(helper);
        ServerPlayer mate = GameTestFixtures.connectedPlayer(helper);
        gunner.setPos(gepard.position());
        mate.setPos(friend.position());
        AirSensors sensors = java.util.Objects.requireNonNull(gepard.sensors());
        CommsSlotContainer radio = new CommsSlotContainer(mate);
        java.util.function.BooleanSupplier answers = () -> sensors.picture().contacts().stream()
                .filter(one -> one.id() == friend.getId()).findFirst().orElseThrow(() -> assertFail("the radar should see it")).friendly();
        helper.startSequence().thenExecuteAfter(5, () -> {
            check(gunner.startRiding(gepard, true, true) && mate.startRiding(friend, true, true), "there is room");
            for (int i = 0; i < 3 && gepard.seatOf(gunner) != 1; i++) {
                gepard.nextSeat(gunner);
            }
            gepard.work(gunner, VehiclePayloads.Control.RADAR);
            radio.setItem(0, new ItemStack(ModernWarfareRegistries.TACTICAL_RADIO));
        }).thenExecuteAfter(70, () -> {
            check(!answers.getAsBoolean(), "somebody of another team is no friend, radio or not");
            var teams = TeamSavedData.get(helper.getLevel()).directory();
            String name = "Flak-" + gunner.getUUID().toString().substring(0, 6);
            check(teams.createTeam(gunner.getUUID(), "Gunner", name, "FLK", TeamColor.CYAN, 0).ok(), "a new team");
            check(teams.invitePlayer(gunner.getUUID(), "Gunner", mate.getUUID(), 0).ok(), "an invitation");
            check(teams.acceptInvite(mate.getUUID(), "Mate", name, 0).ok(), "and both are in it");
            check(answers.getAsBoolean(), "now it answers as a friend");
            radio.setItem(0, ItemStack.EMPTY);
            check(!answers.getAsBoolean(), "nothing answers without a radio");
            gunner.discard();
            mate.discard();
            gepard.discard();
            friend.discard();
        }).thenSucceed();
    }

    @org.jspecify.annotations.Nullable
    private static HeardBlip heardBy(GameTestHelper helper, List<RadarBlockEntity> radars, List<BlockPos> places, long id) {
        return RadarInstallationSnapshot.capture(helper.getLevel(), places.getFirst(), radars, places).heard().stream()
                .filter(one -> one.id() == id).findFirst().orElse(null);
    }

    /** It hears a radar that is switched on, and takes it out. */
    public void planeMissileFindsARadar(GameTestHelper helper) {
        BlockPos radar = new BlockPos(42, 4, 6);
        helper.setBlock(radar, ModernWarfareRegistries.RADAR);
        Vec3 there = Vec3.atCenterOf(helper.absolutePos(radar));
        Sortie sortie = new Sortie(helper, 1, HIGH, 20);
        helper.startSequence().thenExecuteFor(30, () -> sortie.fly(false, there, false, ShellKind.HARM)).thenExecute(() ->
            check(arms(sortie.plane).locked(0) >= VehicleArms.LOCK_TICKS, "it should hear it")
        ).thenExecuteFor(4, () -> sortie.fly(true, there, true, ShellKind.HARM)).thenExecute(() -> {
            check(sortie.left(ShellKind.HARM) == 1, "one for one pull, leaving " + sortie.left(ShellKind.HARM));
            sortie.end();
        }).thenWaitUntil(() -> check(!helper.getBlockState(radar).is(ModernWarfareRegistries.RADAR), "waiting for the missile")).thenSucceed();
    }

    /** Switching the radar off in time saves it. Nothing hears it then, either. */
    public void planeMissileMissesASilentRadar(GameTestHelper helper) {
        BlockPos place = new BlockPos(42, 4, 6);
        helper.setBlock(place, ModernWarfareRegistries.RADAR);
        Vec3 there = Vec3.atCenterOf(helper.absolutePos(place));
        Sortie sortie = new Sortie(helper, 1, HIGH, 20);
        helper.startSequence().thenExecuteFor(30, () -> sortie.fly(false, there, false, ShellKind.HARM))
                .thenExecuteFor(4, () -> sortie.fly(true, there, true, ShellKind.HARM)).thenExecute(() -> {
            check(sortie.left(ShellKind.HARM) == 1, "it was fired");
            if (!(blockEntity(helper, place) instanceof RadarBlockEntity radar)) {
                throw assertFail("the radar is gone already");
            }
            radar.applyConfig(false, radar.categoryMask());
        }).thenExecuteFor(60, () -> sortie.fly(false, there, false, ShellKind.HARM)).thenExecute(() -> {
            check(helper.getLevel().getEntities(ModernWarfareRegistries.RADAR_MISSILE_ENTITY, e -> true).isEmpty(), "it should have come down");
            helper.assertBlockPresent(ModernWarfareRegistries.RADAR, place);
            check(arms(sortie.plane).locked(0) == 0, "there is nothing to hear");
            sortie.end();
        }).thenSucceed();
    }

    /** A bomb with the warhead it was given comes down where the sight says, and one without only makes a hole. */
    public void planeBombLandsWhereItShould(GameTestHelper helper) {
        for (int x = 1; x <= 46; x++) {
            for (int z = 1; z <= 10; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        Sortie sortie = new Sortie(helper, 4, HIGH, 14);
        Vec3 below = Vec3.atCenterOf(helper.absolutePos(new BlockPos(40, 1, 6)));
        BombFall.Landing[] landing = new BombFall.Landing[1];
        helper.startSequence().thenExecuteFor(3, () -> sortie.fly(false, below, false, ShellKind.BOMB)).thenExecute(() -> {
            check(arms(sortie.plane).nextWarhead(ShellKind.BOMB) == null || sortie.left(ShellKind.BOMB) == 4, "filled up");
            sortie.fly(false, below, true, ShellKind.BOMB);
        }).thenExecuteAfter(1, () -> {
            sortie.fly(false, below, false, ShellKind.BOMB);
            check(sortie.left(ShellKind.BOMB) == 3, "one bomb, leaving " + sortie.left(ShellKind.BOMB));
            var now = sortie.plane.state();
            var rack = now.toWorld(java.util.Objects.requireNonNull(Vehicles.GRIPEN.arms().orElseThrow().rails().get(ShellKind.BOMB)).places().get(3));
            landing[0] = BombFall.landing(new MissileState(rack, BombFall.letGo(now.rotation(), now.velocity())),
                    new LevelTerrainSampler(helper.getLevel())).orElseThrow();
            check(landing[0].isArmed(), "high enough");
        }).thenWaitUntil(() -> {
            BlockPos hole = BlockPos.containing(Conv.mc(landing[0].at())).below();
            check(helper.getLevel().getBlockState(hole).isAir(), "waiting for the bomb at " + helper.relativePos(hole));
        }).thenExecute(() -> {
            // It may crack the glass a little from this low, but no more
            var damage = sortie.plane.damage();
            check(damage.health() > 0.99 && java.util.stream.IntStream.range(0, Vehicles.GRIPEN.parts().size()).noneMatch(damage::isBroken),
                    "the plane should be out of its reach, but has " + damage.health());
            sortie.end();
        }).thenSucceed();
    }

    /** What is in each cruise missile and bomb stays with it, from the ground through a reload of the world into the air. */
    public void planeIsLoadedAndSendsCruiseMissiles(GameTestHelper helper) {
        for (int x = 14; x <= 34; x++) {
            for (int z = 1; z <= 11; z++) {
                helper.setBlock(new BlockPos(x, HIGH - 2, z), Blocks.STONE);
            }
        }
        VehicleEntity parked = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
        VehicleEntity copy = VehicleEntity.create(helper.getLevel(), Vehicles.GRIPEN);
        if (parked == null || copy == null) {
            throw assertFail("there should be such a vehicle");
        }
        parked.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(24, HIGH - 1, 5))), -90);
        helper.getLevel().addFreshEntity(parked);
        ServerPlayer player = connectedPlayer(helper);
        player.setPos(parked.position().add(3, 0, 0));
        helper.runAfterDelay(20, () -> {
            check(!parked.isFlying(), "it stands");
            ItemStack bunker = new ItemStack(ModernWarfareRegistries.MISSILE_ITEM);
            MunitionConfig.write(bunker, new MunitionConfig(java.util.List.of(WarheadKind.BUNKER_BUSTER), true, false, true, false));
            ItemStack napalm = new ItemStack(ModernWarfareRegistries.GRAVITY_BOMB_ITEM);
            MunitionConfig.write(napalm, new MunitionConfig(java.util.List.of(WarheadKind.NAPALM), false, false, false, false));
            for (ItemStack stack : new ItemStack[] {new ItemStack(ModernWarfareRegistries.INTERCEPTOR_ROCKET_ITEM), new ItemStack(ModernWarfareRegistries.RADAR_MISSILE),
                    bunker, new ItemStack(ModernWarfareRegistries.GRAVITY_BOMB_ITEM), napalm, new ItemStack(ModernWarfareRegistries.FIGHTER_GUN_ROUNDS)}) {
                player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(stack));
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                parked.interact(player, InteractionHand.MAIN_HAND, parked.position());
            }
            loadEntity(copy, saveEntity(parked));
            check(arms(copy).store().packed().equals(java.util.List.of(1, 1, 1, 2, 60, 0)), "loaded: " + arms(copy).store().packed());
            CompoundTag old = saveEntity(parked);
            old.putIntArray("Arms", new int[] {4, 2, 1, 2, 3}); // from before there was a gun
            loadEntity(copy, old);
            check(arms(copy).store().packed().equals(java.util.List.of(4, 2, 1, 2, 0, 3)), "from an old world: " + arms(copy).store().packed());
            parked.discard();
            player.discard();
            Sortie sortie = new Sortie(helper, 6, HIGH + 6, 30);
            java.util.UUID id = sortie.plane.getUUID();
            loadEntity(sortie.plane, saveEntity(copy));
            sortie.plane.setUUID(id); // or a tablet would look for the other one
            sit(sortie.pilot, sortie.plane, 0);
            sortie.plane.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, HIGH + 6, 6))), -90);
            FireControl strike = sortie.plane.fireControl();
            if (strike == null) {
                throw assertFail("the map should know its cruise missiles");
            }
            strike.fire(1);
            check(sortie.left(ShellKind.CRUISE) == 1, "it has no target yet");
            int x = sortie.plane.getBlockX() - 400;
            strike.aimAt(sortie.pilot, x, sortie.plane.getBlockZ());
            ItemStack tablet = new ItemStack(ModernWarfareRegistries.TACTICAL_TABLET);
            FirePayloads.pair(tablet, sortie.plane);
            CommsSlotContainer.setTabletItem(sortie.pilot, tablet);
            BlockPos corner = new BlockPos(x + 150, 0, sortie.plane.getBlockZ() + 250);
            FirePayloads.setWay(sortie.pilot, java.util.List.of(corner));
            FirePayloads.Status told = FirePayloads.answer(sortie.pilot, new FirePayloads.Ask(FirePayloads.Order.ASK, 0, 0));
            check(told.route().equals(java.util.List.of(corner)) && told.seconds() * 74 > told.range() + 50, "the way round is known and longer: " + told);
            sortie.fly(true, sortie.plane.position().add(60, 0, 0), false, ShellKind.CRUISE);
            strike.fire(1);
            check(sortie.left(ShellKind.CRUISE) == 0, "it should be gone");
            CruiseMissileEntity missile = helper.getLevel().getEntitiesOfClass(CruiseMissileEntity.class, sortie.plane.getBoundingBox().inflate(6)).getFirst();
            check(missile.munitionConfig().primaryWarheadKind() == WarheadKind.BUNKER_BUSTER && missile.munitionConfig().eccm(), "with what was in it");
            check(missile.getType() == ModernWarfareRegistries.CRUISE_MISSILE, "a cruise missile");
            check(saveEntity(missile).toString().contains("Corner1"), "it goes round by the corner");
            missile.discard();
            helper.runAfterDelay(2, () -> sortie.fly(true, sortie.plane.position().add(60, -20, 0), true, ShellKind.BOMB));
            helper.runAfterDelay(4, () -> {
                GravityBombEntity bomb = helper.getLevel().getEntitiesOfClass(GravityBombEntity.class, sortie.plane.getBoundingBox().inflate(20)).getFirst();
                check(bomb.munitionConfig().primaryWarheadKind() == WarheadKind.NAPALM, "the last one on goes first");
                bomb.discard();
                check(sortie.left(ShellKind.BOMB) == 1, "one is left");
                sortie.end();
                helper.succeed();
            });
        });
    }

    /** A plane's pilot hears of a radar that has seen it, and one key throws decoys out. */
    public void planePilotIsWarnedAndThrowsDecoys(GameTestHelper helper) {
        helper.setBlock(new BlockPos(4, 1, 6), ModernWarfareRegistries.RADAR);
        Sortie sortie = new Sortie(helper, 34, HIGH, 40);
        helper.onEachTick(() -> {
            if (!sortie.plane.isRemoved()) {
                sortie.fly(false, sortie.plane.position().add(60, 0, 0), false, ShellKind.SEEKER);
            }
        });
        helper.startSequence().thenWaitUntil(() -> check(warnsOf(sortie.plane, Threat.Kind.RADAR), "waiting for the radar to see it")).thenExecute(() ->
            sortie.plane.work(sortie.pilot, VehiclePayloads.Control.SMOKE)
        ).thenIdle(3).thenExecute(() -> {
            check(arms(sortie.plane).store().decoys() == 7, "one salvo gone, leaving " + arms(sortie.plane).store().decoys());
            check(ChaffDecoyManager.hasActiveCloudNear(helper.getLevel(), sortie.plane.position(), 12), "there they are");
            sortie.end();
        }).thenSucceed();
    }
}
