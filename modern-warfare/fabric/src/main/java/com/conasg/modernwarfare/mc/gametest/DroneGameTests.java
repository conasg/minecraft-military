package com.conasg.modernwarfare.mc.gametest;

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

    /** Releasing control mid-air is NOT a power cut: the drone holds its hover where it was. */
    public void releasedDroneHoldsItsHover(GameTestHelper helper) {
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 7, 6));
        double startY = drone.getY();
        helper.runAfterDelay(10, () -> drone.setOperator(null)); // the X-key release path
        helper.runAfterDelay(60, () -> {
            if (!drone.isAlive()) {
                throw assertFail("a released drone must not crash");
            }
            if (Math.abs(drone.getY() - startY) > 1.5) {
                throw assertFail("hover hold drifted " + (drone.getY() - startY));
            }
            helper.succeed();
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

    /** The strike fuze is in the nose: a fast front-on impact detonates (the wall gets holed). */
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

    /** Other faces are duds: pancaking in vertically breaks the airframe with NO detonation. */
    public void strikeDroneIsADudOnAVerticalCrash(GameTestHelper helper) {
        BlockPos padRel = new BlockPos(4, 4, 6);
        helper.setBlock(padRel, Blocks.DIRT);
        DroneEntity drone = pilotedDrone(helper, new BlockPos(4, 9, 6),
                com.conasg.modernwarfare.mc.DroneType.STRIKE);
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, -1, 0), 0)); // full descend
        helper.succeedWhen(() -> {
            if (!drone.isRemoved()) {
                throw assertFail("drone should have pancaked by now");
            }
            if (!helper.getBlockState(padRel).is(Blocks.DIRT)) {
                throw assertFail("a vertical crash must NOT detonate the charge");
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
        bomber.loadPayload();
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

    /** Payload and endurance are durable airframe state, not transient FPV-session state. */
    public void dronePayloadAndBatterySurviveSaveAndReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DroneEntity original = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        original.setDroneType(com.conasg.modernwarfare.mc.DroneType.BOMBER);
        original.loadPayload();
        original.setBatteryCharge(0.42f);

        CompoundTag tag = saveEntity(original);
        DroneEntity reloaded = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        loadEntity(reloaded, tag);

        if (reloaded.droneType() != com.conasg.modernwarfare.mc.DroneType.BOMBER) {
            throw assertFail("reloaded drone lost its airframe type");
        }
        if (!reloaded.hasPayload()) {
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
