package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.MissileOutcomeReporter;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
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
        removeForeignGuns(helper);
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
            check(plane.mayLeave(pilot), "the seat still works");
            pilot.stopRiding();
        });
        helper.runAfterDelay(5, () -> {
            check(pilot.hasEffect(MobEffects.SLOW_FALLING) && pilot.getDeltaMovement().y > 0.8, "thrown clear");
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
            visitor.stopRiding();
            check(!visitor.hasEffect(MobEffects.SLOW_FALLING), "on the ground they just climb out");
            check(plane.isFlying(), "it should be flying");
            out[0] = (Player) plane.getPassengers().getFirst();
            out[0].stopRiding();
        });
        helper.runAfterDelay(8, () -> {
            check(!visitor.hasEffect(MobEffects.SLOW_FALLING), "still no parachute on the ground");
            check(out[0].hasEffect(MobEffects.SLOW_FALLING), "a parachute");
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
        if (vehicle.seatOf(player) != seat) {
            vehicle.nextSeat(player);
        }
        check(vehicle.seatOf(player) == seat, "in seat " + seat + ", not " + vehicle.seatOf(player));
    }

    /** What a crew member's own game sends each tick. */
    private static void aim(ServerPlayer crew, VehicleEntity vehicle, Vec3 at, boolean fire, ShellKind kind) {
        Vec3 way = at.subtract(Conv.mc(arms(vehicle).sight(1.0f)));
        arms(vehicle).hold(crew, Math.toDegrees(Math.atan2(-way.x, way.z)), -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), fire, kind);
    }

    /** From the pilot's seat, with nobody else aboard: the gun, rockets and a missile, each at something else. */
    public void aircraftPilotAloneFiresEverything(GameTestHelper helper) {
        removeForeignGuns(helper);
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
        helper.startSequence().thenExecute(() -> sit(pilot, hunter, 0)).thenExecuteFor(80, () -> {
            aim(pilot, hunter, hunted.position().add(0, 2, 0), helper.getTick() > 40, ShellKind.HUNTER);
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
}
