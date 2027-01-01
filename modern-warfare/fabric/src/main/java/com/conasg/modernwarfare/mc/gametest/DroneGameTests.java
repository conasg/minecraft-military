package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine integration tests for the drone subsystem. */
public class DroneGameTests {

    // --- FPV drone flight and combat ---

    /** Neutral sticks = altitude hold: the quad hovers where it was left. */
    public void droneHoversUnderNeutralInput(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 6, 6));
        double startY = drone.getY();
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        helper.runAfterDelay(50, () -> {
            if (!drone.isAlive()) {
                throw assertFail("drone should still be flying");
            }
            if (Math.abs(drone.getY() - startY) > 1.0) {
                throw assertFail("altitude hold drifted to " + (drone.getY() - startY));
            }
            helper.succeed();
        });
    }

    /** Full forward stick: the quad accelerates out along its heading. */
    public void droneFliesForwardOnStick(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 8, 6));
        Vec3 start = drone.position();
        // Fly down the arena's long axis (+X) — the GameTest framework encases the structure
        // in barriers, so the short axis hits a wall almost immediately.
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(1, 0, 0, 0), Math.PI / 2));
        helper.runAfterDelay(40, () -> {
            double travelled = drone.position().subtract(start).horizontalDistance();
            if (travelled < 12) {
                throw assertFail("expected a fast run, travelled " + travelled);
            }
            helper.succeed();
        });
    }

    /** Movement applied through engine collision is mirrored into the client telemetry channel. */
    public void droneMovementUpdatesVelocityTelemetry(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 8, 6));
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(1, 0, 0, 0), Math.PI / 2));

        helper.succeedWhen(() -> {
            Vec3 telemetry = drone.velocityPerTick();
            if (telemetry.horizontalDistance() < 0.05) {
                throw assertFail("drone has not accelerated yet");
            }
            if (telemetry.distanceToSqr(drone.getDeltaMovement()) > 1.0e-8) {
                throw assertFail("velocity telemetry diverged from entity movement");
            }
        });
    }

    /** Leaving a flying drone makes it land itself, switch off, and stay ready to fly again. */
    public void releasedDroneLandsAndSwitchesOff(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 7, 6));
        ServerPlayer pilot = helper.getLevel().getServer().getPlayerList().getPlayer(drone.operator());
        helper.runAfterDelay(10, () -> FpvSessions.end(pilot, ""));
        boolean[] takenOff = {false};
        helper.succeedWhen(() -> {
            if (!drone.isAlive()) {
                throw assertFail("a released drone must not crash");
            }
            if (!takenOff[0]) {
                if (!drone.isResting() || drone.isFlying() || drone.spool() > 0) {
                    throw assertFail("waiting for it to land and stop its motors");
                }
                FpvSessions.start(pilot, drone);
                takenOff[0] = true;
                throw assertFail("connected again");
            }
            drone.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 1, 0), 0);
            if (drone.isResting() || drone.velocityPerTick().y <= 0) {
                throw assertFail("waiting for it to take off again");
            }
            drone.discard();
        });
    }

    /** Losing the signal, as when jammed: it lands, switches off, and anyone can pick it up. */
    public void jammedDroneLandsAndCanBePickedUp(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(6, 8, 6));
        ServerPlayer finder = connectedPlayer(helper);
        drone.loseLink();
        if (!drone.hasLostLink() || drone.operator() != null) {
            throw assertFail("it should be out of the pilot's hands");
        }
        helper.succeedWhen(() -> {
            if (!drone.isAlive()) {
                throw assertFail("a jammed drone should land, not crash");
            }
            if (!drone.isResting() || drone.isFlying() || drone.hasLostLink()) {
                throw assertFail("waiting for it to land and switch off");
            }
            drone.interact(finder, net.minecraft.world.InteractionHand.MAIN_HAND, Vec3.ZERO);
            if (!drone.isRemoved() || !finder.getInventory().contains(new ItemStack(ModernWarfareRegistries.DRONE_ITEM))) {
                throw assertFail("an empty hand should pick up a landed drone");
            }
        });
    }

    /** Motors off on the ground with the pilot still watching, then set off when someone comes close. */
    public void strikeDroneLiesInWait(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(16, 8, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        var victim = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(19, 2, 6));
        helper.runAfterDelay(5, drone::landOrToggleMotors);
        helper.succeedWhen(() -> {
            if (drone.isRemoved()) {
                if (victim.isAlive()) {
                    throw assertFail("the charge should have killed what was beside it");
                }
                return;
            }
            if (!drone.isResting() || drone.isFlying() || drone.spool() > 0) {
                throw assertFail("waiting for silence");
            }
            if (drone.operator() == null) {
                throw assertFail("the pilot should still be connected");
            }
            if (!drone.detonateOnCommand()) {
                throw assertFail("the charge should be live this far from the pilot");
            }
            throw assertFail("waiting for the blast");
        });
    }

    /** Holding descend sets a live strike drone down without setting it off. */
    public void strikeDroneCanLand(GameTestHelper helper) {
        BlockPos padRel = new BlockPos(16, 3, 6);
        helper.setBlock(padRel, Blocks.DIRT);
        DroneEntity drone = pilotedDrone(helper, new BlockPos(16, 11, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, -1, 0), 0));
        helper.runAfterDelay(120, () -> {
            if (!drone.isAlive() || !drone.isResting() || !drone.isArmed()) {
                throw assertFail("it should be sitting on the pad, live: alive=" + drone.isAlive()
                        + " resting=" + drone.isResting() + " armed=" + drone.isArmed());
            }
            helper.assertBlockPresent(Blocks.DIRT, padRel);
            helper.succeed();
        });
    }

    private static void dive(GameTestHelper helper, DroneEntity drone) {
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0.4, 0, -1, 0), Math.PI / 2)); // +X
    }

    private static boolean dirtRowIntact(GameTestHelper helper, int from, int to) {
        for (int x = from; x <= to; x++) {
            if (!helper.getBlockState(new BlockPos(x, 3, 6)).is(Blocks.DIRT)) {
                return false;
            }
        }
        return true;
    }

    /** Two strike drones flying into each other both explode, whichever of them notices first. */
    public void collidingStrikeDronesBothExplode(GameTestHelper helper) {
        DroneEntity east = pilotedDrone(helper, new BlockPos(15, 9, 6), com.conasg.modernwarfare.mc.DroneType.STRIKE);
        DroneEntity west = pilotedDrone(helper, new BlockPos(33, 9, 6), com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> {
            east.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(1, 0, 0, 0), Math.PI / 2);
            west.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(1, 0, 0, 0), -Math.PI / 2);
        });
        helper.succeedWhen(() -> {
            if (!east.isRemoved() || !west.isRemoved()) {
                throw assertFail("waiting for them to meet");
            }
            if (!east.combat().hasExploded() || !west.combat().hasExploded()) {
                throw assertFail("both charges should go off");
            }
        });
    }

    private static com.conasg.modernwarfare.mc.vehicle.VehicleEntity truckAt(GameTestHelper helper, BlockPos at, float yaw) {
        for (int x = at.getX() - 5; x <= at.getX() + 5; x++) {
            for (int z = at.getZ() - 5; z <= at.getZ() + 5; z++) {
                helper.setBlock(new BlockPos(x, at.getY() - 1, z), Blocks.STONE);
            }
        }
        var truck = new com.conasg.modernwarfare.mc.vehicle.VehicleEntity(ModernWarfareRegistries.UTILITY_TRUCK,
                helper.getLevel(), com.conasg.modernwarfare.core.vehicle.Vehicles.UTILITY_TRUCK);
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(at)), yaw);
        helper.getLevel().addFreshEntity(truck);
        return truck;
    }

    private static boolean insideTruck(DroneEntity drone, com.conasg.modernwarfare.mc.vehicle.VehicleEntity truck) {
        return com.conasg.modernwarfare.core.vehicle.HullShape.touches(truck.spec(), truck.state(),
                com.conasg.modernwarfare.mc.flight.Conv.core(drone.position()).add(0, 0.01, 0),
                drone.getBbWidth() / 2 - 0.03, drone.getBbHeight() - 0.03);
    }

    /** Neither a gentle nudge nor a landing on the roof puts a drone inside a parked truck. */
    public void droneStaysOutsideAVehicle(GameTestHelper helper) {
        var truck = truckAt(helper, new BlockPos(20, 3, 6), 30.0f);
        DroneEntity pusher = pilotedDrone(helper, new BlockPos(15, 4, 6));
        DroneEntity lander = pilotedDrone(helper, new BlockPos(20, 9, 6));
        helper.onEachTick(() -> {
            pusher.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(0.25, 0, 0, 0), Math.PI / 2);
            lander.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, -1, 0), 0);
            for (DroneEntity drone : new DroneEntity[] {pusher, lander}) {
                if (drone.isAlive() && insideTruck(drone, truck)) {
                    throw assertFail("a drone got into the truck at "
                            + truck.state().toLocal(com.conasg.modernwarfare.mc.flight.Conv.core(drone.position())));
                }
            }
        });
        helper.runAfterDelay(140, () -> {
            if (!lander.isAlive() || !lander.isResting() || lander.getY() < truck.getY() + 1.4) {
                throw assertFail("it should be sitting on the truck: alive=" + lander.isAlive() + " height="
                        + (lander.getY() - truck.getY()));
            }
            truck.discard();
            helper.succeed();
        });
    }

    /** A fast hit anywhere on a truck, here a glancing one on the edge of its cab, sets off the charge. */
    public void strikeDroneHitsAVehicle(GameTestHelper helper) {
        var truck = truckAt(helper, new BlockPos(28, 3, 6), 0.0f);
        DroneEntity drone = pilotedDrone(helper, new BlockPos(14, 4, 7), com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(1, 0, 0, 0), Math.PI / 2));
        helper.succeedWhen(() -> {
            if (!drone.isRemoved()) {
                throw assertFail("waiting for the hit");
            }
            if (!drone.combat().hasExploded() || drone.getX() > truck.getX()) {
                throw assertFail("it should explode against the near side, not at "
                        + (drone.getX() - truck.getX()));
            }
            if (truck.damage().isUnhurt()) {
                throw assertFail("waiting for the blast to reach the truck");
            }
            truck.discard();
        });
    }

    /** Diving into open ground is a hit like any other. */
    public void strikeDroneDiveExplodes(GameTestHelper helper) {
        for (int x = 14; x <= 34; x++) {
            helper.setBlock(new BlockPos(x, 3, 6), Blocks.DIRT);
        }
        DroneEntity drone = pilotedDrone(helper, new BlockPos(15, 11, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        dive(helper, drone);
        helper.succeedWhen(() -> {
            if (!drone.isRemoved() || dirtRowIntact(helper, 14, 34)) {
                throw assertFail("the dive should end in an explosion");
            }
        });
    }

    /** The same crash beside the pilot only breaks the drone. */
    public void strikeDroneIsSafeNearItsPilot(GameTestHelper helper) {
        for (int x = 2; x <= 14; x++) {
            helper.setBlock(new BlockPos(x, 3, 6), Blocks.DIRT);
        }
        DroneEntity drone = pilotedDrone(helper, new BlockPos(3, 8, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        dive(helper, drone);
        helper.runAfterDelay(2, () -> {
            if (drone.detonateOnCommand()) {
                throw assertFail("the trigger must be dead beside the pilot");
            }
        });
        helper.succeedWhen(() -> {
            if (!drone.isRemoved()) {
                throw assertFail("waiting for the crash");
            }
            if (!dirtRowIntact(helper, 2, 14)) {
                throw assertFail("it must not explode beside the pilot");
            }
        });
    }

    /** Straight down on top of someone counts, even though landing is slow. */
    public void strikeDroneExplodesOnWhoeverIsBelow(GameTestHelper helper) {
        var victim = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(16, 2, 6));
        DroneEntity drone = pilotedDrone(helper, new BlockPos(16, 8, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, -1, 0), 0));
        helper.succeedWhen(() -> {
            if (!drone.isRemoved() || victim.isAlive()) {
                throw assertFail("landing on someone should set it off");
            }
        });
    }

    /** Abrupt logout releases the drone's operator lock as well as the session map entry. */
    public void disconnectedPilotReleasesDroneOwnership(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 7, 6));
        ServerPlayer pilot = helper.getLevel().getServer().getPlayerList().getPlayer(drone.operator());
        if (pilot == null) {
            throw assertFail("mock pilot missing");
        }
        FpvSessions.disconnect(pilot);
        if (drone.operator() != null) {
            throw assertFail("logout left the drone locked to its old operator");
        }
        if (FpvSessions.isActive(pilot.getUUID())) {
            throw assertFail("logout left an FPV session behind");
        }
        helper.succeed();
    }

    /** The motors spool up before the drone leaves the pad: full climb stick does nothing while the
     *  rotors wind up, then it lifts off once they're at speed. */
    public void droneSpoolsUpBeforeTakeoff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBlock(new BlockPos(4, 2, 6), Blocks.IRON_BLOCK); // a landing pad
        DroneEntity drone = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        BlockPos padTop = helper.absolutePos(new BlockPos(4, 3, 6));
        drone.setPos(padTop.getX() + 0.5, padTop.getY(), padTop.getZ() + 0.5);
        level.addFreshEntity(drone);
        final double padY = padTop.getY();

        ServerPlayer pilot = connectedPlayer(helper);
        Vec3 stand = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        pilot.setPos(stand.x, stand.y, stand.z);
        ItemStack controller = new ItemStack(ModernWarfareRegistries.DRONE_CONTROLLER);
        controller.set(ModernWarfareRegistries.PAIRED_DRONE, drone.getUUID());
        pilot.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, controller);

        // Let it settle onto the pad (so it's genuinely grounded), THEN take control + full climb.
        helper.runAfterDelay(5, () -> {
            if (!FpvSessions.start(pilot, drone)) {
                throw assertFail("FPV session should start");
            }
        });
        helper.onEachTick(() -> {
            if (drone.operator() != null) {
                // Full climb, easing off once it's clearly up so it doesn't ram the arena ceiling.
                double climbed = drone.getY() - padY;
                drone.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(
                        0, 0, climbed < 2.5 ? 1 : 0, 0), 0);
            }
        });
        // ~0.5 s after takeover — still inside the spin-up: it must NOT have left the pad.
        helper.runAfterDelay(15, () -> {
            if (drone.getY() > padY + 0.8) {
                throw assertFail("took off before the rotors were up: +" + (drone.getY() - padY));
            }
            if (com.conasg.modernwarfare.core.drone.MotorSpool.ready(drone.spool())) {
                throw assertFail("rotors reached speed too early: " + drone.spool());
            }
        });
        // Well past the spin-up — the gate has opened and it climbed off the pad.
        helper.runAfterDelay(70, () -> {
            if (!drone.isAlive()) {
                throw assertFail("drone should still be flying after takeoff");
            }
            if (drone.getY() < padY + 1.5) {
                throw assertFail("never climbed after spool-up: +" + (drone.getY() - padY));
            }
            helper.succeed();
        });
    }

    /** Flying out of link range: sustained dead link cuts the power and ends the session. */
    public void droneLosesLinkBeyondRange(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 6, 6));
        java.util.UUID pilotId = drone.operator();
        // Far outside the 200-block link envelope — straight UP, so it stays in loaded chunks.
        drone.setPos(drone.getX(), drone.getY() + 600, drone.getZ());
        helper.succeedWhen(() -> {
            if (!drone.hasLostLink() && !drone.isRemoved()) {
                throw assertFail("link should drop after the dwell");
            }
            if (drone.operator() != null) {
                throw assertFail("a dead link should clear the operator");
            }
            if (FpvSessions.isActive(pilotId)) {
                throw assertFail("a dead link should remove the FPV session");
            }
        });
    }

    /** A fast hit on a wall detonates (the wall gets holed). */
    public void strikeDroneDetonatesFrontOn(GameTestHelper helper) {
        BlockPos wallRel = new BlockPos(14, 5, 6);
        helper.setBlock(wallRel, Blocks.DIRT);
        helper.setBlock(wallRel.above(), Blocks.DIRT);
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 5, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(1, 0, 0, 0), Math.PI / 2)); // +X
        helper.succeedWhen(() -> {
            if (!drone.isRemoved()) {
                throw assertFail("drone has not reached the wall yet");
            }
            if (!helper.getBlockState(wallRel).isAir()) {
                throw assertFail("a front-on strike should blow the wall open");
            }
        });
    }

    /** Shot down with a live load = cook-off; the same hit on a camera drone just breaks it. */
    public void explosiveCargoCooksOffWhenShot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos padARel = new BlockPos(3, 4, 4);
        BlockPos padBRel = new BlockPos(10, 4, 9);
        helper.setBlock(padARel, Blocks.DIRT);
        helper.setBlock(padBRel, Blocks.DIRT);

        DroneEntity strike = pilotedDrone(helper, padARel.above(), com.conasg.modernwarfare.mc.DroneType.STRIKE);
        DroneEntity camera = pilotedDrone(helper, padBRel.above(), com.conasg.modernwarfare.mc.DroneType.SURVEILLANCE);
        strike.hurt(level.damageSources().generic(), 2.0f);
        camera.hurt(level.damageSources().generic(), 2.0f);

        helper.succeedWhen(() -> {
            if (!strike.isRemoved() || !camera.isRemoved()) {
                throw assertFail("both drones should be destroyed");
            }
            if (!helper.getBlockState(padARel).isAir()) {
                throw assertFail("the shot strike drone should cook off (pad gone)");
            }
            if (!helper.getBlockState(padBRel).is(Blocks.DIRT)) {
                throw assertFail("the camera drone must not explode (pad intact)");
            }
        });
    }

    /** Regression: a cook-off must not re-enter itself. The detonation blast damages the same
     *  drone, which routes back through hurt() → detonate(); without the re-entry guard that
     *  recursed into a StackOverflow (a bomblet dropped on a drone reproduced it in-game).
     *  Re-triggering a cooking/removed drone must be a safe no-op. */
    public void droneCookOffDoesNotRecurse(GameTestHelper helper) {
        DroneEntity strike = pilotedDrone(helper, new BlockPos(6, 4, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        strike.detonate(); // cooks off
        strike.detonate(); // re-entry — must be a no-op, not a second blast / recursion
        strike.hurt(helper.getLevel().damageSources().generic(), 80f); // post-mortem hit, also a no-op
        helper.succeedWhen(() -> {
            if (!strike.isRemoved()) {
                throw assertFail("the cooked-off strike drone should be gone");
            }
        });
    }

    /** The off switch (kill switch) cuts an airborne drone's motors — rotors stop and it drops. */
    public void offSwitchKillsAirborneDrone(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 7, 6));
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        helper.runAfterDelay(2, () -> {
            if (drone.onGround()) {
                throw assertFail("the drone should still be airborne when killed");
            }
            drone.powerOff();
        });
        helper.succeedWhen(() -> {
            if (drone.isFlying()) {
                throw assertFail("the kill switch should stop the rotors");
            }
            if (!drone.hasLostLink() && !drone.isRemoved()) {
                throw assertFail("a killed airborne drone should be falling or destroyed");
            }
        });
    }

    /** A scuttled strike drone is no dud: cut its motors in the air and it cooks off when it hits. */
    public void offSwitchDetonatesAStrikeDrone(GameTestHelper helper) {
        DroneEntity strike = pilotedDrone(helper, new BlockPos(4, 10, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> strike.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        var victim = helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(4, 2, 6));
        helper.runAfterDelay(2, strike::powerOff);
        helper.succeedWhen(() -> {
            if (!strike.isRemoved()) {
                throw assertFail("the scuttled strike drone should have crashed");
            }
            if (victim.isAlive()) {
                throw assertFail("a scuttled strike drone should cook off on impact, not dud");
            }
        });
    }

    /** The bomber's drop: one impact-fuzed bomblet — lethal beside the burst, gentle on terrain. */
    public void bomberDropFragmentsButSparesTerrain(GameTestHelper helper) {
        DroneEntity bomber = pilotedDrone(helper, new BlockPos(4, 10, 6),
                com.conasg.modernwarfare.mc.DroneType.BOMBER);
        bomber.loadPayload(DronePayload.BOMBLET);
        helper.onEachTick(() -> bomber.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));

        var victim = helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(4, 2, 6));
        BlockPos markerRel = new BlockPos(8, 2, 6); // ~4 blocks out: outside the tiny blast
        helper.setBlock(markerRel, Blocks.DIRT);

        helper.runAfterDelay(5, bomber::dropPayload);
        helper.succeedWhen(() -> {
            if (bomber.hasPayload()) {
                throw assertFail("payload flag should clear on release");
            }
            if (victim.isAlive()) {
                throw assertFail("fragments should kill the victim under the burst");
            }
            if (!helper.getBlockState(markerRel).is(Blocks.DIRT)) {
                throw assertFail("the bomblet must not crater 4 blocks out");
            }
            if (!bomber.isAlive()) {
                throw assertFail("the bomber itself flies home");
            }
        });
    }

    private static DroneEntity hovering(GameTestHelper helper, DronePayload payload, BlockPos at) {
        DroneEntity bomber = pilotedDrone(helper, at, com.conasg.modernwarfare.mc.DroneType.BOMBER);
        bomber.loadPayload(payload);
        helper.onEachTick(() -> bomber.acceptInputs(new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        helper.runAfterDelay(5, bomber::dropPayload);
        return bomber;
    }

    /** From higher up than its fuse lasts when thrown, a grenade still goes off where it lands, and not before. */
    public void bomberGrenadeGoesOffOnLanding(GameTestHelper helper) {
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.STONE);
        DroneEntity bomber = hovering(helper, DronePayload.INCENDIARY, new BlockPos(4, 16, 4));
        helper.onEachTick(() -> {
            for (GrenadeEntity grenade : helper.getLevel().getEntitiesOfClass(GrenadeEntity.class, bomber.getBoundingBox().inflate(3, 30, 3))) {
                if (bomber.getY() - grenade.getY() < 8) {
                    throw assertFail("it should fall all the way first");
                }
            }
        });
        helper.succeedWhen(() -> {
            var lit = helper.getLevel().getEntitiesOfClass(GrenadeEntity.class, bomber.getBoundingBox().inflate(3, 30, 3), GrenadeEntity::isWorking);
            if (bomber.hasPayload() || lit.isEmpty()) {
                throw assertFail("it should burn where it came down");
            }
            lit.forEach(net.minecraft.world.entity.Entity::discard);
        });
    }

    /** A mine does not go off: it lies there, and takes its time to arm. */
    public void bomberLaysAMine(GameTestHelper helper) {
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.STONE);
        DroneEntity bomber = hovering(helper, DronePayload.ANTI_TANK_MINE, new BlockPos(4, 10, 4));
        helper.succeedWhen(() -> {
            var mines = helper.getLevel().getEntitiesOfClass(ChargeEntity.class, bomber.getBoundingBox().inflate(2, 30, 2));
            if (mines.size() != 1 || mines.getFirst().kind() != com.conasg.modernwarfare.core.charge.ChargeKind.ANTI_TANK_MINE || !mines.getFirst().onGround()) {
                throw assertFail("there should be a mine on the ground");
            }
            mines.getFirst().discard();
        });
    }

    /** From above the roof is thin. */
    public void bomberWarheadGetsThroughARoof(GameTestHelper helper) {
        VehicleEntity truck = VehicleEntity.create(helper.getLevel(), Vehicles.UTILITY_TRUCK);
        if (truck == null) {
            throw assertFail("there should be such a vehicle");
        }
        for (int x = 1; x < 8; x++) {
            for (int z = 1; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        truck.park(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 2, 4.5)), 0.0f);
        helper.getLevel().addFreshEntity(truck);
        double whole = truck.damage().health();
        DroneEntity bomber = hovering(helper, DronePayload.ANTI_TANK_WARHEAD, new BlockPos(4, 15, 4));
        // Sinking along with it, the drone must not be what it hits
        helper.runAfterDelay(6, () -> helper.getLevel().getEntitiesOfClass(com.conasg.modernwarfare.mc.drone.DroppedPayloadEntity.class, bomber.getBoundingBox().inflate(3, 6, 3))
                .forEach(drop -> drop.setPos(bomber.position().add(0, 0.5, 0))));
        helper.succeedWhen(() -> {
            if (truck.damage().health() > 0.7 * whole) {
                throw assertFail("the truck should be hit hard: " + truck.damage().health() + " of " + whole);
            }
            if (!bomber.isAlive()) {
                throw assertFail("the drone should get away");
            }
            truck.discard();
        });
    }

    /** Right click hangs it there, and a second one changes it for something else. */
    public void bomberIsLoadedByHand(GameTestHelper helper) {
        DroneEntity bomber = new DroneEntity(ModernWarfareRegistries.DRONE, helper.getLevel());
        bomber.setDroneType(com.conasg.modernwarfare.mc.DroneType.BOMBER);
        bomber.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 2, 4.5)));
        helper.getLevel().addFreshEntity(bomber);
        var player = GameTestFixtures.connectedPlayer(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().clearContent();
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        net.minecraft.world.item.Item last = null;
        for (DronePayload payload : DronePayload.values()) {
            var item = com.conasg.modernwarfare.mc.drone.DroneDrops.item(payload);
            player.setItemInHand(hand, new net.minecraft.world.item.ItemStack(item, 2));
            com.conasg.modernwarfare.mc.drone.DroneInteractionHandler.interact(bomber, player, hand);
            com.conasg.modernwarfare.mc.drone.DroneInteractionHandler.interact(bomber, player, hand);
            if (bomber.payload() != payload || player.getMainHandItem().getCount() != 1) {
                throw assertFail(payload + " should go on once, not " + bomber.payload());
            }
            if (last != null && player.getInventory().countItem(last) != 1) {
                throw assertFail(last + " should come back");
            }
            player.getInventory().clearContent();
            last = item;
        }
        bomber.discard();
        helper.succeed();
    }

    /** Payload and endurance are durable airframe state, not transient FPV-session state. */
    public void dronePayloadAndBatterySurviveSaveAndReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DroneEntity original = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        original.setDroneType(com.conasg.modernwarfare.mc.DroneType.BOMBER);
        original.loadPayload(DronePayload.ANTI_TANK_MINE);
        original.setBatteryCharge(0.42f);

        CompoundTag tag = saveEntity(original);
        DroneEntity reloaded = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        loadEntity(reloaded, tag);

        if (reloaded.droneType() != com.conasg.modernwarfare.mc.DroneType.BOMBER) {
            throw assertFail("reloaded drone lost its airframe type");
        }
        if (reloaded.payload() != DronePayload.ANTI_TANK_MINE) {
            throw assertFail("reloaded bomber lost its payload");
        }
        if (Math.abs(reloaded.batteryCharge() - 0.42f) > 1.0e-4f) {
            throw assertFail("reloaded drone battery was " + reloaded.batteryCharge());
        }
        helper.succeed();
    }

    /** Endurance is a sortie, not a lease: a drained battery is a power cut — the drone falls. */
    public void deadBatteryDropsTheDrone(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 7, 6));
        drone.setBatteryCharge(0.002f); // a few hover-seconds of charge left
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        helper.succeedWhen(() -> {
            if (!drone.hasLostLink() && !drone.isRemoved()) {
                throw assertFail("battery should die and cut the power");
            }
        });
    }

    /**
     * Verifies both halves of the thermal vision equipment pipeline:
     * <ol>
     *   <li>Installing {@code mod_thermal_optics} into an FPV drone via the Assembly Bench persists
     *       in {@code MunitionConfig}, deploys onto {@link DroneEntity}, toggles ON/OFF cleanly,
     *       and survives save/reload.</li>
     *   <li>{@link com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem} toggles its flip-down
     *       goggle state cleanly on the worn helmet stack.</li>
     * </ol>
     */
    public void thermalHelmetAndFpvThermalModuleRoundTrip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);

        // 1. Thermal Helmet flip-up / flip-down state on worn head stack
        net.minecraft.world.item.ItemStack helmet =
                new net.minecraft.world.item.ItemStack(ModernWarfareRegistries.THERMAL_HELMET);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, helmet);
        if (com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.isThermalGogglesActive(player)) {
            throw assertFail("thermal helmet should default to stowed (up)");
        }
        boolean deployed = com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.toggleFlippedDown(
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD));
        if (!deployed || !com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.isThermalGogglesActive(player)) {
            throw assertFail("thermal helmet should deploy goggles down when toggled");
        }
        boolean stowed = com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.toggleFlippedDown(
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD));
        if (stowed || com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.isThermalGogglesActive(player)) {
            throw assertFail("thermal helmet should stow goggles back up when toggled again");
        }

        // 2. FPV drone Thermal Optics Module via Assembly Bench + entity toggle + persistence
        BlockPos benchPos = helper.absolutePos(new BlockPos(2, 2, 2));
        var menu = new com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu(0, player.getInventory(), benchPos);
        menu.setAirframeForTest(new net.minecraft.world.item.ItemStack(ModernWarfareRegistries.DRONE_ITEM));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.THERMAL,
                new net.minecraft.world.item.ItemStack(ModernWarfareRegistries.MOD_THERMAL_OPTICS));
        var cfg = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(menu.airframeStack());
        if (!cfg.thermal()) {
            throw assertFail("Assembly Bench THERMAL bay must write MunitionConfig.thermal=true");
        }

        DroneEntity drone = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        drone.setHasThermalOptics(cfg.thermal());
        if (!drone.hasThermalOptics() || drone.isThermalEnabled()) {
            throw assertFail("freshly deployed thermal drone should have optics installed and start OFF");
        }
        drone.setThermalEnabled(true);
        if (!drone.isThermalEnabled()) {
            throw assertFail("thermal drone must allow toggling FLIR mode ON");
        }

        CompoundTag tag = saveEntity(drone);
        DroneEntity reloaded = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        loadEntity(reloaded, tag);
        if (!reloaded.hasThermalOptics() || !reloaded.isThermalEnabled()) {
            throw assertFail("drone thermal module & enabled state must survive save/reload");
        }

        // Without the module, thermal mode must remain locked OFF
        DroneEntity plain = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        plain.setThermalEnabled(true);
        if (plain.isThermalEnabled()) {
            throw assertFail("drone without Thermal Optics module must not enable thermal mode");
        }

        helper.succeed();
    }
}
