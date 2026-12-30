package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernengineering.mc.CoalGeneratorBlockEntity;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.mc.ConsoleBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.LauncherBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.ShotStatus;
import com.conasg.modernwarfare.mc.SirenBlockEntity;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShot;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.loadEntity;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.saveEntity;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine integration tests for the infrastructure subsystem. */
public class InfrastructureGameTests {

    /** A panel (the screen) wired mid-run between a radar and a battery must not break the link. */
    public void panelMidRunDoesNotBreakTheLink(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 2);
        BlockPos panelRel = new BlockPos(4, 1, 4);
        BlockPos batteryRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(panelRel, ModernWarfareRegistries.PANEL); // the screen, mid-run
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, panelRel);
        connectData(helper, panelRel, batteryRel);

        BlockPos radarAbs = helper.absolutePos(radarRel);
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery block entity missing");
            }
            if (!radarAbs.equals(battery.linkedRadar())) {
                throw assertFail("battery should reach the radar through the panel, got "
                        + battery.linkedRadar());
            }
        });
    }

    /** Data cables carry radar links; a Power-only cable stays isolated and carries no data. */
    public void channelMismatchSeversTheLink(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 2);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        // Arm 1 — Data cable: battery1 reaches the radar.
        BlockPos battery1 = new BlockPos(2, 1, 2);
        helper.setBlock(battery1, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, battery1);
        // Arm 2 — Power-only cable: carries no Data domain, so battery2 cannot reach the radar.
        BlockPos battery2 = new BlockPos(7, 1, 2);
        helper.setBlock(battery2, ModernWarfareRegistries.BATTERY);
        connectPower(helper, radarRel, battery2);

        BlockPos radarAbs = helper.absolutePos(radarRel);
        helper.runAfterDelay(40, () -> {
            if (!(blockEntity(helper, battery1) instanceof BatteryBlockEntity b1)
                    || !(blockEntity(helper, battery2) instanceof BatteryBlockEntity b2)) {
                throw assertFail("battery block entity missing");
            }
            if (!radarAbs.equals(b1.linkedRadar())) {
                throw assertFail("data cable arm should link, got " + b1.linkedRadar());
            }
            if (b2.linkedRadar() != null) {
                throw assertFail("a power-only cable should not carry data, got " + b2.linkedRadar());
            }
            helper.succeed();
        });
    }

    /** The radar's FE buffer accepts power (for a C&A wire to charge) and drains all-or-nothing. */
    public void radarAcceptsAndDrainsEnergy(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.runAfterDelay(2, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            insertEnergy(radar, 4096); // one tick's intake (capped at maxReceive)
            if (radar.energyStored() != 4096) {
                throw assertFail("expected 4096 FE stored, got " + radar.energyStored());
            }
            if (!radar.drainEnergy(1000) || radar.energyStored() != 3096) {
                throw assertFail("drain of 1000 should leave 3096, got " + radar.energyStored());
            }
            if (radar.drainEnergy(5000) || radar.energyStored() != 3096) {
                throw assertFail("over-drain must fail and leave the buffer untouched");
            }
            helper.succeed();
        });
    }

    /**
     * A battery wired to the radar by a multi-block cable run engages; a loaded battery with NO cable
     * to the radar never fires. Proves the link is the cable network, not proximity.
     */
    public void cableLinksDistantBatteryToRadar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos cabledRel = new BlockPos(4, 1, 9);   // 3 away, reached by a 2-segment cable run
        BlockPos uncabledRel = new BlockPos(10, 1, 9); // loaded but unwired -> must stay silent
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(cabledRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(uncabledRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, cabledRel);
        if (blockEntity(helper, cabledRel) instanceof BatteryBlockEntity a) {
            a.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(a, BatteryBlockEntity.CAPACITY);
        }
        if (blockEntity(helper, uncabledRel) instanceof BatteryBlockEntity b) {
            b.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(b, BatteryBlockEntity.CAPACITY);
        }

        // Spawned inside the barrier encasement so the LOS-gated sweep acquires it on its first
        // pass instead of racing the wall-crossing (see batteryInterceptsACruiseMissile) — that
        // race occasionally left the threat untracked and the cabled battery silent. The generous
        // timeout absorbs a rare first-pass interceptor miss + re-attack; the aimpoint sits far
        // enough west (~488 ticks away at terminal speed) that the threat cannot self-detonate
        // at its own target within the window — its removal still proves the kill.
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(44, 6, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(-300, 2, 6)));
        CruiseMissileEntity threat = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        threat.setPos(spawn.x, spawn.y, spawn.z);
        threat.launch(target, demoConfig(), new MarkerWarhead(), new FlatTerrain(footY));
        level.addFreshEntity(threat);

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, cabledRel) instanceof BatteryBlockEntity cabled)
                    || !(blockEntity(helper, uncabledRel) instanceof BatteryBlockEntity uncabled)) {
                throw assertFail("battery block entity missing");
            }
            if (uncabled.launchCount() != 0) {
                throw assertFail("an unwired battery must not fire");
            }
            if (cabled.launchCount() < 1 || threat.isAlive()) {
                throw assertFail("cabled battery should have destroyed the threat");
            }
        });
    }

    /** A battery touching another battery joins the network through it — no cable of its own needed. */
    public void touchingBatteriesShareTheNetwork(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos cabledRel = new BlockPos(4, 1, 8);   // wired to the radar via one cable
        BlockPos touchingRel = new BlockPos(5, 1, 8);  // only touches the cabled battery — no cable
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(cabledRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(touchingRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, cabledRel);

        BlockPos radarAbs = helper.absolutePos(radarRel);
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, touchingRel) instanceof BatteryBlockEntity touching)) {
                throw assertFail("battery block entity missing");
            }
            if (!radarAbs.equals(touching.linkedRadar())) {
                throw assertFail("touching battery should reach the radar through its neighbour, got "
                        + touching.linkedRadar());
            }
        });
    }

    /** A fire-control console salvo-fires a launch tube wired to it, consuming the tube's loaded missile. */
    public void consoleSalvoFiresWiredTube(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos consoleRel = new BlockPos(4, 1, 6);
        BlockPos tubeRel = new BlockPos(4, 1, 8);
        helper.setBlock(consoleRel, ModernWarfareRegistries.CONSOLE);
        helper.setBlock(tubeRel, ModernWarfareRegistries.LAUNCHER);
        connectData(helper, consoleRel, tubeRel);
        if (blockEntity(helper, tubeRel) instanceof LauncherBlockEntity tube) {
            tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.MISSILE_ITEM));
        }

        BlockPos target = helper.absolutePos(new BlockPos(40, 2, 6));
        helper.runAfterDelay(2, () -> {
            if (!(blockEntity(helper, consoleRel) instanceof ConsoleBlockEntity console)
                    || !(blockEntity(helper, tubeRel) instanceof LauncherBlockEntity tube)) {
                throw assertFail("console/tube block entity missing");
            }
            console.setTarget(target);
            int fired = console.launchAll(level);
            if (fired != 1) {
                throw assertFail("console should fire the one wired tube, fired " + fired);
            }
            if (tube.isLoaded()) {
                throw assertFail("firing should have consumed the tube's missile");
            }
            // The console should now be tracking that shot, and accept a reported outcome.
            if (console.shots().size() != 1) {
                throw assertFail("console should track its one launched shot");
            }
            ConsoleShot shot = console.shots().get(0);
            if (shot.status() != ShotStatus.IN_FLIGHT) {
                throw assertFail("a fresh shot should be IN_FLIGHT");
            }
            console.reportShot(shot.missileId(), ShotStatus.HIT);
            if (console.shots().get(0).status() != ShotStatus.HIT) {
                throw assertFail("reportShot(HIT) should update the shot's status");
            }
            helper.succeed();
        });
    }

    /** Ripple fire: a multi-tube salvo launches one round on the button press, the rest staggered. */
    public void salvoRipplesAcrossTubes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos consoleRel = new BlockPos(4, 1, 6);
        BlockPos tubeARel = new BlockPos(4, 1, 8);
        BlockPos tubeBRel = new BlockPos(4, 1, 9); // tubes relay, so B links through A
        helper.setBlock(consoleRel, ModernWarfareRegistries.CONSOLE);
        helper.setBlock(tubeARel, ModernWarfareRegistries.LAUNCHER);
        helper.setBlock(tubeBRel, ModernWarfareRegistries.LAUNCHER);
        connectData(helper, consoleRel, tubeARel);
        for (BlockPos rel : new BlockPos[]{tubeARel, tubeBRel}) {
            if (blockEntity(helper, rel) instanceof LauncherBlockEntity tube) {
                tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.MISSILE_ITEM));
            }
        }

        BlockPos target = helper.absolutePos(new BlockPos(40, 2, 6));
        helper.runAfterDelay(2, () -> {
            if (!(blockEntity(helper, consoleRel) instanceof ConsoleBlockEntity console)
                    || !(blockEntity(helper, tubeARel) instanceof LauncherBlockEntity tubeA)
                    || !(blockEntity(helper, tubeBRel) instanceof LauncherBlockEntity tubeB)) {
                throw assertFail("console/tube block entity missing");
            }
            console.setTarget(target);
            int scheduled = console.launchAll(level);
            if (scheduled != 2) {
                throw assertFail("salvo should schedule both tubes, got " + scheduled);
            }
            // The button press fires exactly ONE round; the second is rippled at least 6 ticks out.
            int loadedNow = (tubeA.isLoaded() ? 1 : 0) + (tubeB.isLoaded() ? 1 : 0);
            if (loadedNow != 1) {
                throw assertFail("ripple fire should leave one round loaded, has " + loadedNow);
            }
            helper.succeedWhen(() -> {
                if (tubeA.isLoaded() || tubeB.isLoaded()) {
                    throw assertFail("the rippled second round has not fired yet");
                }
                if (console.shots().size() != 2) {
                    throw assertFail("both salvo shots should be on the board");
                }
            });
        });
    }

    /** A Target Designator stores a coordinate (data component) and uploads it to a console's target. */
    public void designatorLocksAndUploadsToConsole(GameTestHelper helper) {
        BlockPos consoleRel = new BlockPos(4, 1, 6);
        helper.setBlock(consoleRel, ModernWarfareRegistries.CONSOLE);
        BlockPos targetAbs = helper.absolutePos(new BlockPos(20, 4, 6));

        ItemStack designator = new ItemStack(ModernWarfareRegistries.DESIGNATOR);
        designator.set(ModernWarfareRegistries.DESIGNATED_TARGET, targetAbs);
        if (!targetAbs.equals(designator.get(ModernWarfareRegistries.DESIGNATED_TARGET))) {
            throw assertFail("designated-target component did not round-trip");
        }

        helper.runAfterDelay(2, () -> {
            if (!(blockEntity(helper, consoleRel) instanceof ConsoleBlockEntity console)) {
                throw assertFail("console block entity missing");
            }
            console.setTarget(designator.get(ModernWarfareRegistries.DESIGNATED_TARGET));
            if (!targetAbs.equals(console.target())) {
                throw assertFail("console did not take the designated target");
            }
            helper.succeed();
        });
    }

    /**
     * Wires terminate directly on system blocks: radar ~ wire ~ battery across a 24-block air
     * gap, no conduit and no hubs — the battery must still find the radar.
     */
    public void wireBridgesDistantNetworks(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(2, 1, 6);
        BlockPos batteryRel = new BlockPos(26, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel);

        BlockPos radarAbs = helper.absolutePos(radarRel);
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery block entity missing");
            }
            if (!radarAbs.equals(battery.linkedRadar())) {
                throw assertFail("the wire should link battery straight to radar, got "
                        + battery.linkedRadar());
            }
        });
    }

    /**
     * The air-raid siren: wired to the radar network, it wails while a hostile is tracked and
     * falls silent once the track decays (the threat is gone).
     */
    public void sirenWailsWhileHostilesAreTracked(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos sirenRel = new BlockPos(4, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        // Drones that earlier tests left hovering would keep this siren wailing.
        com.conasg.modernwarfare.mc.DroneEntity.activeDrones().stream()
                .filter(drone -> drone.tickCount > 5).forEach(net.minecraft.world.entity.Entity::discard);
        helper.setBlock(sirenRel, ModernWarfareRegistries.SIREN);
        connectData(helper, radarRel, sirenRel);

        CruiseMissileEntity threat = spawnHoverTarget(helper, new BlockPos(20, 5, 6));

        // Phase 1: the radar acquires -> the siren must be wailing by t=100.
        helper.runAfterDelay(100, () -> {
            if (!(blockEntity(helper, sirenRel) instanceof SirenBlockEntity siren)) {
                throw assertFail("siren block entity missing");
            }
            if (!siren.isWailing()) {
                throw assertFail("siren should wail while a hostile is tracked");
            }
            threat.discard(); // threat leaves the picture; the track will decay
        });
        // Phase 2: after track decay (6 s) the siren falls silent.
        helper.runAfterDelay(280, () -> {
            if (!(blockEntity(helper, sirenRel) instanceof SirenBlockEntity siren)) {
                throw assertFail("siren block entity missing");
            }
            if (siren.isWailing()) {
                RadarBlockEntity radar = (RadarBlockEntity) blockEntity(helper, radarRel);
                throw assertFail("siren should fall silent once the track decays, still tracking " + radar.tracks()
                        + " from " + radar.getBlockPos());
            }
            helper.succeed();
        });
    }

    /** The coal generator burns furnace fuel into FE and feeds it through the cable to the radar. */
    public void generatorBurnsCoalAndChargesTheRadar(GameTestHelper helper) {
        BlockPos genRel = new BlockPos(4, 1, 6);
        BlockPos radarRel = new BlockPos(4, 1, 9);
        helper.setBlock(genRel, ModernEngineeringRegistries.COAL_GENERATOR);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        connectPower(helper, genRel, radarRel);
        if (blockEntity(helper, genRel) instanceof CoalGeneratorBlockEntity gen) {
            gen.fuelContainer().setItem(0, new ItemStack(net.minecraft.world.item.Items.COAL));
        }

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, genRel) instanceof CoalGeneratorBlockEntity gen)
                    || !(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("generator/radar block entity missing");
            }
            if (!gen.isBurning() && gen.energyStored() == 0 && radar.energyStored() == 0) {
                throw assertFail("generator has not lit its coal yet");
            }
            if (radar.energyStored() <= 0) {
                throw assertFail("radar should be receiving FE over the cable, has 0");
            }
        });
    }

    /** Custom-screen commands require a grant issued by a genuine block interaction. */
    public void controlSessionIsBoundToPlayerBlockAndScreen(GameTestHelper helper) {
        BlockPos consoleRel = new BlockPos(4, 1, 6);
        BlockPos panelRel = new BlockPos(5, 1, 6);
        helper.setBlock(consoleRel, ModernWarfareRegistries.CONSOLE);
        helper.setBlock(panelRel, ModernWarfareRegistries.PANEL);
        BlockPos console = helper.absolutePos(consoleRel);
        BlockPos panel = helper.absolutePos(panelRel);
        ServerPlayer player = connectedPlayer(helper);
        Vec3 nearby = Vec3.atCenterOf(console);
        player.setPos(nearby.x, nearby.y, nearby.z);

        if (ControlSessions.allows(player, console, ControlSessions.ScreenKind.CONSOLE)) {
            throw assertFail("an unsolicited console packet must be rejected");
        }
        if (!ControlSessions.authorize(player, console, ControlSessions.ScreenKind.CONSOLE)
                || !ControlSessions.allows(player, console, ControlSessions.ScreenKind.CONSOLE)) {
            throw assertFail("an authorized console screen should accept its action");
        }
        if (ControlSessions.allows(player, panel, ControlSessions.ScreenKind.CONSOLE)) {
            throw assertFail("a control grant must not transfer to another block");
        }
        if (!ControlSessions.authorize(player, panel, ControlSessions.ScreenKind.RADAR)) {
            throw assertFail("radar panel should issue a control grant");
        }
        player.setPos(nearby.x + 20, nearby.y, nearby.z);
        if (ControlSessions.allows(player, panel, ControlSessions.ScreenKind.RADAR)) {
            throw assertFail("moving out of reach must revoke the control grant");
        }
        ControlSessions.revoke(player.getUUID());
        helper.succeed();
    }

    /** Adjacent wall monitors merge into a single W×H rectangle and re-partition cleanly on break. */
    public void monitorMultiblockMergesAndSplitsCleanly(GameTestHelper helper) {
        net.minecraft.world.level.block.state.BlockState southPanel =
                ModernWarfareRegistries.PANEL.defaultBlockState().setValue(
                        net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING,
                        net.minecraft.core.Direction.SOUTH);
        // Place a 3×2 wall (x = 4..6, y = 1..2, z = 6)
        for (int dy = 0; dy < 2; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                BlockPos rel = new BlockPos(4 + dx, 1 + dy, 6);
                helper.setBlock(rel, southPanel);
                com.conasg.modernengineering.api.display.WallDisplayMultiblock.reconfigureAround(
                        helper.getLevel(), helper.absolutePos(rel), net.minecraft.core.Direction.SOUTH, null);
            }
        }
        BlockPos expectedMaster = helper.absolutePos(new BlockPos(4, 1, 6));
        for (int dy = 0; dy < 2; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                if (!(blockEntity(helper, new BlockPos(4 + dx, 1 + dy, 6)) instanceof PanelBlockEntity tile)) {
                    throw assertFail("monitor tile missing at " + dx + "," + dy);
                }
                if (!expectedMaster.equals(tile.masterPos())
                        || tile.displayWidth() != 3 || tile.displayHeight() != 2) {
                    throw assertFail("expected 3x2 merged monitor anchored at bottom-left, got "
                            + tile.displayWidth() + "x" + tile.displayHeight());
                }
            }
        }

        // Break the top-right tile -> remaining 5 tiles should partition into a 2x2 + 1x1 cleanly
        helper.destroyBlock(new BlockPos(6, 2, 6));
        if (!(blockEntity(helper, new BlockPos(4, 1, 6)) instanceof PanelBlockEntity master)) {
            throw assertFail("master missing after split");
        }
        if (master.displayWidth() * master.displayHeight() != 4) {
            throw assertFail("expected 2x2 (area 4) after removing top-right tile, got "
                    + master.displayWidth() + "x" + master.displayHeight());
        }
        if (!(blockEntity(helper, new BlockPos(6, 1, 6)) instanceof PanelBlockEntity single)
                || !single.isMaster() || single.displayWidth() != 1 || single.displayHeight() != 1) {
            throw assertFail("remaining corner tile should cleanly form a 1x1 monitor");
        }
        helper.succeed();
    }

    /** Sneak-placed (isolated) monitors stay separate 1×1 stations next to merged walls. */
    public void monitorIsolatedTileStaysSeparate(GameTestHelper helper) {
        net.minecraft.world.level.block.state.BlockState southPanel =
                ModernWarfareRegistries.PANEL.defaultBlockState().setValue(
                        net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING,
                        net.minecraft.core.Direction.SOUTH);
        BlockPos left = new BlockPos(4, 1, 6);
        BlockPos mid = new BlockPos(5, 1, 6);
        BlockPos right = new BlockPos(6, 1, 6);
        helper.setBlock(left, southPanel);
        helper.setBlock(mid, southPanel);
        com.conasg.modernengineering.api.display.WallDisplayMultiblock.reconfigureAround(
                helper.getLevel(), helper.absolutePos(mid), net.minecraft.core.Direction.SOUTH, null);
        helper.setBlock(right, southPanel);
        if (blockEntity(helper, right) instanceof PanelBlockEntity iso) {
            iso.setIsolated(true);
        }
        com.conasg.modernengineering.api.display.WallDisplayMultiblock.reconfigureAround(
                helper.getLevel(), helper.absolutePos(mid), net.minecraft.core.Direction.SOUTH, null);

        if (!(blockEntity(helper, left) instanceof PanelBlockEntity wall)
                || wall.displayWidth() != 2 || wall.displayHeight() != 1) {
            throw assertFail("left+mid should stay 2x1, not absorb isolated right tile");
        }
        if (!(blockEntity(helper, right) instanceof PanelBlockEntity station)
                || !station.isMaster() || station.displayWidth() != 1 || !station.isIsolated()) {
            throw assertFail("isolated tile should remain an independent 1x1 station");
        }
        helper.succeed();
    }

    /** Strike mode on a multi-block wall monitor scans launchers from any tile and fires a salvo. */
    public void monitorStrikeModeLaunchesWiredLaunchers(GameTestHelper helper) {
        net.minecraft.world.level.block.state.BlockState southPanel =
                ModernWarfareRegistries.PANEL.defaultBlockState().setValue(
                        net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING,
                        net.minecraft.core.Direction.SOUTH);
        BlockPos masterRel = new BlockPos(4, 1, 6);
        BlockPos rightRel = new BlockPos(5, 1, 6);
        BlockPos tubeRel = new BlockPos(7, 1, 6);

        helper.setBlock(masterRel, southPanel);
        helper.setBlock(rightRel, southPanel);
        com.conasg.modernengineering.api.display.WallDisplayMultiblock.reconfigureAround(
                helper.getLevel(), helper.absolutePos(rightRel), net.minecraft.core.Direction.SOUTH, null);
        helper.setBlock(tubeRel, ModernWarfareRegistries.LAUNCHER);
        connectData(helper, rightRel, tubeRel);

        if (blockEntity(helper, tubeRel) instanceof LauncherBlockEntity tube) {
            tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.MISSILE_ITEM));
        }

        if (!(blockEntity(helper, masterRel) instanceof PanelBlockEntity monitor)) {
            throw assertFail("monitor master missing");
        }
        monitor.setMode(com.conasg.modernwarfare.mc.monitor.MonitorMode.STRIKE);
        monitor.setStrikeTarget(helper.absolutePos(new BlockPos(40, 2, 6)));
        int fired = monitor.launchStrikeSalvo(helper.getLevel());
        if (fired != 1) {
            throw assertFail("expected 1 launcher fired via right tile cable, got " + fired);
        }
        if (monitor.strikeState().shots().isEmpty()) {
            throw assertFail("launched missile should appear on monitor salvo board");
        }
        helper.succeed();
    }

    /** A missile sent round by a corner goes there first, also after the world was closed, and stays home if that is too far. */
    public void strikeRouteIsFlown(GameTestHelper helper) {
        BlockPos screen = new BlockPos(4, 1, 6);
        BlockPos tubeAt = new BlockPos(7, 1, 6);
        helper.setBlock(screen, ModernWarfareRegistries.PANEL);
        helper.setBlock(tubeAt, ModernWarfareRegistries.LAUNCHER);
        connectData(helper, screen, tubeAt);
        if (!(blockEntity(helper, tubeAt) instanceof LauncherBlockEntity tube) || !(blockEntity(helper, screen) instanceof PanelBlockEntity monitor)) {
            throw assertFail("monitor or tube missing");
        }
        ItemStack fitted = new ItemStack(ModernWarfareRegistries.MISSILE_ITEM);
        com.conasg.modernwarfare.mc.munition.MunitionConfig.write(fitted, new com.conasg.modernwarfare.mc.munition.MunitionConfig(
                java.util.List.of(com.conasg.modernwarfare.mc.munition.WarheadKind.CLUSTER), false, false, false, false));
        tube.magazine().setItem(0, fitted);
        monitor.setMode(com.conasg.modernwarfare.mc.monitor.MonitorMode.STRIKE);
        monitor.setStrikeTarget(helper.absolutePos(tubeAt.offset(500, 0, 0)));
        monitor.setStrikeRoute(java.util.List.of(helper.absolutePos(tubeAt.offset(0, 0, 9000))));
        if (monitor.launchStrikeSalvo(helper.getLevel()) != 0 || !tube.isLoaded() || !monitor.strikeState().status().equals("NO RANGE")) {
            throw assertFail("it cannot fly that far, but the monitor says " + monitor.strikeState().status());
        }
        monitor.setStrikeRoute(java.util.List.of(helper.absolutePos(tubeAt.offset(0, 0, 400))));
        if (monitor.launchStrikeSalvo(helper.getLevel()) != 1) {
            throw assertFail("it should launch");
        }
        net.minecraft.world.phys.Vec3 from = net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(tubeAt));
        CruiseMissileEntity missile = helper.getLevel().getEntitiesOfClass(CruiseMissileEntity.class, new net.minecraft.world.phys.AABB(from, from).inflate(4))
                .stream().findFirst().orElseThrow(() -> assertFail("where is it?"));
        helper.succeedWhen(() -> {
            net.minecraft.world.phys.Vec3 moved = missile.position().subtract(from);
            // Not further, as the land out there takes longer to make than the test takes
            if (moved.z < 4 || Math.abs(moved.x) > 0.5) {
                throw assertFail("it should be on its way to the corner, but moved " + moved);
            }
            CompoundTag saved = saveEntity(missile);
            CompoundTag flight = saved.getCompoundOrEmpty("FlightData").getCompoundOrEmpty("OrdnanceFlight");
            if (flight.getIntOr("Corners", 0) != 3 || flight.getDoubleOr("Along", 0) < 2) {
                throw assertFail("the route should be saved: " + flight);
            }
            CruiseMissileEntity again = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, helper.getLevel());
            loadEntity(again, saved);
            if (!saveEntity(again).getCompoundOrEmpty("FlightData").getCompoundOrEmpty("OrdnanceFlight").equals(flight)) {
                throw assertFail("and be the same after loading");
            }
            if (!missile.warhead().id().equals("cluster") || !again.warhead().id().equals("cluster")) {
                throw assertFail("it should keep its warhead, not " + again.warhead().id());
            }
            again.discard();
            missile.discard();
        });
    }

    /** UAV mode on a monitor tracks nearby drones with live telemetry. */
    public void monitorUavModeTracksNearbyDrones(GameTestHelper helper) {
        BlockPos monRel = new BlockPos(4, 1, 6);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        if (blockEntity(helper, monRel) instanceof PanelBlockEntity monitor) {
            monitor.setMode(com.conasg.modernwarfare.mc.monitor.MonitorMode.UAV);
        }
        com.conasg.modernwarfare.mc.DroneEntity drone =
                new com.conasg.modernwarfare.mc.DroneEntity(ModernWarfareRegistries.DRONE, helper.getLevel());
        drone.setDroneType(com.conasg.modernwarfare.mc.DroneType.SURVEILLANCE);
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(12, 4, 6)));
        drone.setPos(at.x, at.y, at.z);
        helper.getLevel().addFreshEntity(drone);

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)) {
                throw assertFail("monitor missing");
            }
            if (monitor.drones().stream().noneMatch(t -> t.entityId() == drone.getId())) {
                throw assertFail("UAV monitor has not acquired the nearby surveillance drone yet");
            }
        });
    }

    /** WPN TIGHT suppresses automatic SAM launches until the operator manually engages from the monitor. */
    public void weaponsTightHoldsAutoFireUntilManualEngage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos monRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos btyRel = new BlockPos(4, 1, 7);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(btyRel, ModernWarfareRegistries.BATTERY);
        if (blockEntity(helper, btyRel) instanceof BatteryBlockEntity battery) {
            loadRockets(battery, 2);
            battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(BlockPos.ZERO).getY()));
        }

        if (blockEntity(helper, monRel) instanceof PanelBlockEntity monitor) {
            monitor.relinkRadar();
            monitor.applyDoctrineToAll(
                    com.conasg.modernwarfare.mc.airdefense.FireDoctrine.TIGHT,
                    com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO,
                    com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO);
        }
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(24, 6, 6));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)
                    || !(blockEntity(helper, btyRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("monitor or battery missing");
            }
            if (monitor.scopeBlips().stream().noneMatch(b -> b.id() == target.getId())) {
                throw assertFail("waiting for radar monitor to acquire target");
            }
            if (battery.launchCount() != 0) {
                throw assertFail("WPN TIGHT must hold automatic fire, but launched " + battery.launchCount());
            }
            boolean fired = monitor.engageTrack(level, target.getId(), battery.getBlockPos());
            if (!fired || battery.launchCount() != 1) {
                throw assertFail("manual engageTrack should launch 1 interceptor from selected battery");
            }
        });
    }

    /** ENGAGE ALL distributes saturation fire across wired batteries without double-targeting. */
    public void engageAllSpreadsAcrossMultipleThreats(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos monRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos btyARel = new BlockPos(4, 1, 7);
        BlockPos btyBRel = new BlockPos(5, 1, 7);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(btyARel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(btyBRel, ModernWarfareRegistries.BATTERY);
        if (blockEntity(helper, btyARel) instanceof BatteryBlockEntity battery) {
            loadRockets(battery, 2);
            battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(BlockPos.ZERO).getY()));
        }
        if (blockEntity(helper, btyBRel) instanceof BatteryBlockEntity battery) {
            loadRockets(battery, 2);
            battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(BlockPos.ZERO).getY()));
        }

        if (blockEntity(helper, monRel) instanceof PanelBlockEntity monitor) {
            monitor.relinkRadar();
            monitor.applyDoctrineToAll(
                    com.conasg.modernwarfare.mc.airdefense.FireDoctrine.TIGHT,
                    com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO,
                    com.conasg.modernwarfare.mc.airdefense.LayerMode.AUTO);
        }
        CruiseMissileEntity t1 = spawnHoverTarget(helper, new BlockPos(24, 6, 5));
        CruiseMissileEntity t2 = spawnHoverTarget(helper, new BlockPos(24, 6, 9));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)
                    || !(blockEntity(helper, btyARel) instanceof BatteryBlockEntity btyA)
                    || !(blockEntity(helper, btyBRel) instanceof BatteryBlockEntity btyB)) {
                throw assertFail("monitor or batteries missing");
            }
            boolean hasBoth = monitor.scopeBlips().stream().anyMatch(b -> b.id() == t1.getId())
                    && monitor.scopeBlips().stream().anyMatch(b -> b.id() == t2.getId());
            if (!hasBoth) {
                throw assertFail("waiting for monitor to track both hostile threats");
            }
            int fired = monitor.engageAllHostiles(level);
            if (fired != 2 || btyA.launchCount() != 1 || btyB.launchCount() != 1) {
                throw assertFail("ENGAGE ALL should spread 1 shot to each battery, got fired=" + fired
                        + " A=" + btyA.launchCount() + " B=" + btyB.launchCount());
            }
        });
    }

    /** Renaming a wired site and cycling its site mode syncs cleanly into the monitor's asset roster. */
    public void siteCallsignsAndAssetsSyncToMonitor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos monRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos btyRel = new BlockPos(4, 1, 7);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(btyRel, ModernWarfareRegistries.BATTERY);
        if (blockEntity(helper, btyRel) instanceof BatteryBlockEntity battery) {
            loadRockets(battery, 3);
        }

        BlockPos btyAbs = helper.absolutePos(btyRel);
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)) {
                throw assertFail("monitor missing");
            }
            if (monitor.siteAssets().size() < 2) {
                throw assertFail("waiting for radar and battery to register in siteAssets");
            }
            if (!monitor.renameAsset(level, btyAbs, "PATRIOT-N")) {
                throw assertFail("renameAsset returned false for wired battery");
            }
            if (!monitor.cycleSiteMode(level, btyAbs)) {
                throw assertFail("cycleSiteMode returned false for wired battery");
            }
            var asset = monitor.siteAssets().stream()
                    .filter(a -> a.pos().equals(btyAbs))
                    .findFirst()
                    .orElseThrow(() -> assertFail("battery missing from siteAssets"));
            if (!"PATRIOT-N".equals(asset.callsign())
                    || asset.siteMode() != com.conasg.modernwarfare.mc.airdefense.LayerMode.MANUAL
                    || asset.ammoLoaded() != 3) {
                throw assertFail("unexpected battery asset state: " + asset);
            }
        });
    }

    /** When contact is lost (e.g. radar enters EMCON or LOS breaks), the monitor retains a coasted memory track. */
    public void coastedTrackPersistsAfterContactLost(GameTestHelper helper) {
        BlockPos monRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(22, 6, 6));

        boolean[] switchedDark = {false};
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)) {
                throw assertFail("monitor missing");
            }
            if (!switchedDark[0]) {
                if (monitor.scopeBlips().stream().noneMatch(b -> b.id() == target.getId())) {
                    throw assertFail("waiting for initial live radar lock");
                }
                // Drop live contact (simulating radar gap / EMCON)
                monitor.applyConfigToAll(false, monitor.categoryMask());
                switchedDark[0] = true;
            }
            if (!monitor.scopeBlips().isEmpty()) {
                throw assertFail("live scopeBlips should be empty in EMCON");
            }
            if (monitor.coastedBlips().stream().noneMatch(cb -> cb.id() == target.getId())) {
                throw assertFail("lost contact should remain on the board as a coasted memory track");
            }
        });
    }

    /** A wired High-Energy Laser tracks an in-range UAV with clear LOS and burns it down. */
    public void laserBurnsDownUavWithClearLos(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos laserRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(laserRel, ModernWarfareRegistries.LASER_TURRET);

        com.conasg.modernwarfare.mc.DroneEntity drone = pilotedDrone(helper, new BlockPos(18, 6, 7));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, laserRel) instanceof com.conasg.modernwarfare.mc.LaserTurretBlockEntity laser)) {
                throw assertFail("laser turret missing");
            }
            if (laser.killCount() < 1) {
                throw assertFail("laser has not burned down the UAV yet (hp=" + drone.airframeHealth() + ")");
            }
        });
    }

    /** Even when a wired radar tracks a UAV, the HEL turret refuses to fire through solid cover. */
    public void laserHoldsFireWhenLosBlocked(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(12, 1, 9);
        BlockPos laserRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(laserRel, ModernWarfareRegistries.LASER_TURRET);
        // Wire the unobstructed flank radar to the baffled laser directly
        connectData(helper, radarRel, laserRel);
        if (blockEntity(helper, laserRel) instanceof com.conasg.modernwarfare.mc.LaserTurretBlockEntity laser) {
            laser.relinkRadar();
        }
        // Build a solid stone baffle wall right in front of the laser turret
        for (int y = 1; y <= 6; y++) {
            for (int z = 4; z <= 10; z++) {
                helper.setBlock(new BlockPos(8, y, z), net.minecraft.world.level.block.Blocks.STONE);
            }
        }

        com.conasg.modernwarfare.mc.DroneEntity drone = pilotedDrone(helper, new BlockPos(16, 4, 7));

        int[] trackedTicks = {0};
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)
                    || !(blockEntity(helper, laserRel) instanceof com.conasg.modernwarfare.mc.LaserTurretBlockEntity laser)) {
                throw assertFail("radar or laser missing");
            }
            if (laser.isFiring() || drone.airframeHealth() < com.conasg.modernwarfare.mc.DroneEntity.MAX_AIRFRAME_HEALTH) {
                throw assertFail("laser must not fire or damage target through solid cover");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == drone.getId())) {
                throw assertFail("waiting for flank radar to track the UAV");
            }
            if (++trackedTicks[0] < 15) {
                throw assertFail("confirming laser holds fire for 15 ticks while target is tracked behind cover");
            }
        });
    }

    /** A lethal point-defence hit rolling tumble cripples the missile into a ballistic fall before impact. */
    public void crippledMissileTumblesAndCrashes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 start = Vec3.atCenterOf(helper.absolutePos(new BlockPos(10, 10, 6)));
        CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        missile.setPos(start.x, start.y, start.z);
        missile.setDeltaMovement(0.6, 0.0, 0.0);
        level.addFreshEntity(missile);

        missile.applyPointDefenseDamage(level, 25.0f, 1.0);
        if (!missile.isAlive() || !missile.isCrippled()) {
            throw assertFail("100% tumble roll should cripple missile into a fall rather than instant airburst");
        }

        helper.succeedWhen(() -> {
            if (missile.isAlive()) {
                throw assertFail("crippled missile still falling (y=" + missile.getY() + ")");
            }
            if (missile.recordedImpact() == null) {
                throw assertFail("crippled missile should record its ground crash impact");
            }
        });
    }

    /** A loaded Phalanx CIWS shreds an in-range UAV with clear LOS and consumes 20mm rounds. */
    public void ciwsShredsInRangeUavAndConsumesAmmo(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos ciwsRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(ciwsRel, ModernWarfareRegistries.CIWS);
        if (blockEntity(helper, ciwsRel) instanceof com.conasg.modernwarfare.mc.CiwsBlockEntity ciws) {
            ciws.loadDrum(com.conasg.modernwarfare.mc.CiwsBlockEntity.DRUM_ROUNDS);
        }

        com.conasg.modernwarfare.mc.DroneEntity drone = pilotedDrone(helper, new BlockPos(20, 6, 7));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, ciwsRel) instanceof com.conasg.modernwarfare.mc.CiwsBlockEntity ciws)) {
                throw assertFail("CIWS turret missing");
            }
            if (ciws.killCount() < 1) {
                throw assertFail("CIWS has not shredded the UAV yet (hp=" + drone.airframeHealth()
                        + ", ammo=" + ciws.ammoRounds() + ")");
            }
            if (ciws.ammoRounds() >= com.conasg.modernwarfare.mc.CiwsBlockEntity.DRUM_ROUNDS) {
                throw assertFail("CIWS should consume 20mm rounds while engaging, still at " + ciws.ammoRounds());
            }
        });
    }

    /** An unloaded Phalanx CIWS holds fire even while a wired radar tracks a hostile UAV. */
    public void ciwsOutOfAmmoHoldsFire(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos ciwsRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(ciwsRel, ModernWarfareRegistries.CIWS);

        com.conasg.modernwarfare.mc.DroneEntity drone = pilotedDrone(helper, new BlockPos(20, 6, 7));

        int[] trackedTicks = {0};
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)
                    || !(blockEntity(helper, ciwsRel) instanceof com.conasg.modernwarfare.mc.CiwsBlockEntity ciws)) {
                throw assertFail("radar or CIWS missing");
            }
            if (ciws.isFiring() || drone.airframeHealth() < com.conasg.modernwarfare.mc.DroneEntity.MAX_AIRFRAME_HEALTH) {
                throw assertFail("unloaded CIWS must not fire or damage target");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == drone.getId())) {
                throw assertFail("waiting for radar to track the UAV");
            }
            if (++trackedTicks[0] < 15) {
                throw assertFail("confirming unloaded CIWS holds fire for 15 ticks while target is tracked");
            }
        });
    }

    /** A wired Phalanx CIWS syncs its callsign, ammo count, and site mode cleanly into the Air Defence Monitor. */
    public void ciwsAssetAndLayerSyncToMonitor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos monRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos ciwsRel = new BlockPos(4, 1, 7);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(ciwsRel, ModernWarfareRegistries.CIWS);
        if (blockEntity(helper, ciwsRel) instanceof com.conasg.modernwarfare.mc.CiwsBlockEntity ciws) {
            ciws.loadDrum(200);
        }

        BlockPos ciwsAbs = helper.absolutePos(ciwsRel);
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)) {
                throw assertFail("monitor missing");
            }
            if (monitor.siteAssets().stream().noneMatch(a -> a.pos().equals(ciwsAbs))) {
                throw assertFail("waiting for CIWS turret to register in monitor siteAssets");
            }
            if (!monitor.renameAsset(level, ciwsAbs, "PHALANX-1")) {
                throw assertFail("renameAsset returned false for wired CIWS");
            }
            if (!monitor.cycleSiteMode(level, ciwsAbs)) {
                throw assertFail("cycleSiteMode returned false for wired CIWS");
            }
            var asset = monitor.siteAssets().stream()
                    .filter(a -> a.pos().equals(ciwsAbs))
                    .findFirst()
                    .orElseThrow(() -> assertFail("CIWS missing from siteAssets"));
            if (asset.kind() != com.conasg.modernwarfare.mc.radar.SiteAsset.AssetKind.CIWS_TURRET
                    || !"PHALANX-1".equals(asset.callsign())
                    || asset.ammoLoaded() != 200
                    || asset.siteMode() != com.conasg.modernwarfare.mc.airdefense.LayerMode.MANUAL) {
                throw assertFail("unexpected CIWS asset state: " + asset);
            }
        });
    }

    /** A Phalanx CIWS shreds multiple living hostile flyers (Phantoms) cleanly without i-frame stall and sweeps across them. */
    public void ciwsShredsPhantomsAndSweepsMultiple(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos ciwsRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(ciwsRel, ModernWarfareRegistries.CIWS);
        if (blockEntity(helper, ciwsRel) instanceof com.conasg.modernwarfare.mc.CiwsBlockEntity ciws) {
            ciws.loadDrum(com.conasg.modernwarfare.mc.CiwsBlockEntity.DRUM_ROUNDS);
        }

        net.minecraft.world.entity.monster.Phantom p1 =
                new net.minecraft.world.entity.monster.Phantom(net.minecraft.world.entity.EntityTypes.PHANTOM, level);
        net.minecraft.world.entity.monster.Phantom p2 =
                new net.minecraft.world.entity.monster.Phantom(net.minecraft.world.entity.EntityTypes.PHANTOM, level);
        Vec3 pos1 = Vec3.atCenterOf(helper.absolutePos(new BlockPos(20, 8, 4)));
        Vec3 pos2 = Vec3.atCenterOf(helper.absolutePos(new BlockPos(20, 8, 10)));
        for (var entry : java.util.List.of(java.util.Map.entry(p1, pos1), java.util.Map.entry(p2, pos2))) {
            var p = entry.getKey();
            var at = entry.getValue();
            p.setPos(at.x, at.y, at.z);
            p.setNoAi(true);
            p.setNoGravity(true);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 400, 0, false, false));
            level.addFreshEntity(p);
        }

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, ciwsRel) instanceof com.conasg.modernwarfare.mc.CiwsBlockEntity ciws)) {
                throw assertFail("CIWS turret missing");
            }
            if (p1.isAlive() || p2.isAlive() || ciws.killCount() < 2) {
                throw assertFail("CIWS has not swept both Phantoms yet (kills=" + ciws.killCount()
                        + ", hp1=" + p1.getHealth() + ", hp2=" + p2.getHealth()
                        + ", ammo=" + ciws.ammoRounds() + ")");
            }
        });
    }

    /** The ModernWarfare Assembly Bench configures 6-RV MIRVs and stacked Cruise Missile modules without duping items. */
    public void assemblyBenchConfiguresModularMirvAndCruise(GameTestHelper helper) {
        BlockPos benchRel = new BlockPos(4, 1, 6);
        helper.setBlock(benchRel, ModernWarfareRegistries.ASSEMBLY_BENCH);
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var menu = new com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu(
                1, player.getInventory(), helper.absolutePos(benchRel));

        // 1. Configure a 6-RV MIRV (3 nuclear + 3 Dummy + MaRV)
        menu.setAirframeForTest(new ItemStack(ModernWarfareRegistries.MIRV_BALLISTIC_MISSILE_ITEM));
        menu.setSubSlotForTest(1, new ItemStack(ModernWarfareRegistries.WARHEAD_NUCLEAR));
        menu.setSubSlotForTest(2, new ItemStack(ModernWarfareRegistries.WARHEAD_NUCLEAR));
        menu.setSubSlotForTest(3, new ItemStack(ModernWarfareRegistries.WARHEAD_NUCLEAR));
        menu.setSubSlotForTest(4, new ItemStack(ModernWarfareRegistries.WARHEAD_DUMMY));
        menu.setSubSlotForTest(5, new ItemStack(ModernWarfareRegistries.WARHEAD_DUMMY));
        menu.setSubSlotForTest(6, new ItemStack(ModernWarfareRegistries.WARHEAD_DUMMY));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.MARV,
                new ItemStack(ModernWarfareRegistries.MOD_MARV));

        ItemStack mirv = menu.airframeStack().copy();
        var mirvCfg = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(mirv);
        if (mirvCfg.warheads().size() != 6 || !mirvCfg.marv()) {
            throw assertFail("expected 6 RVs + MaRV on MIRV, got " + mirvCfg);
        }
        // Removing airframe must clear sub-slots cleanly (zero duplication)
        menu.setAirframeForTest(ItemStack.EMPTY);
        if (!menu.slots.get(1).getItem().isEmpty() || !menu.slots.get(10).getItem().isEmpty()) {
            throw assertFail("removing airframe must clear bench sub-slots");
        }

        // 2. Configure a stacked Stealth + ECCM + Chaff + Cluster Cruise Missile, which takes no napalm
        menu.setAirframeForTest(new ItemStack(ModernWarfareRegistries.MISSILE_ITEM));
        if (menu.slots.get(1).mayPlace(new ItemStack(ModernWarfareRegistries.WARHEAD_NAPALM))
                || !menu.slots.get(1).mayPlace(new ItemStack(ModernWarfareRegistries.WARHEAD_CLUSTER))) {
            throw assertFail("a cruise missile takes cluster, but no napalm");
        }
        menu.setSubSlotForTest(1, new ItemStack(ModernWarfareRegistries.WARHEAD_CLUSTER));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.ECCM,
                new ItemStack(ModernWarfareRegistries.MOD_ECCM));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.STEALTH,
                new ItemStack(ModernWarfareRegistries.MOD_STEALTH));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.CHAFF,
                new ItemStack(ModernWarfareRegistries.MOD_CHAFF));

        ItemStack cruise = menu.airframeStack().copy();
        var cruiseCfg = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(cruise);
        if (!cruiseCfg.eccm() || !cruiseCfg.stealth() || !cruiseCfg.chaff()
                || !"cluster".equals(com.conasg.modernwarfare.mc.CruiseMissileItem.warheadOf(cruise).id())) {
            throw assertFail("expected stacked Cluster+ECCM+Stealth+Chaff cruise missile, got " + cruiseCfg);
        }
        helper.succeed();
    }

    /** A wired EM Jammer registers on the Air Defence Monitor, severs an unhardened UAV's link, and toggles via ECM. */
    public void emJammerDisruptsUnhardenedUavAndSyncsMonitor(GameTestHelper helper) {
        BlockPos monRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos jamRel = new BlockPos(4, 1, 7);
        helper.setBlock(monRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(jamRel, ModernWarfareRegistries.JAMMER);

        com.conasg.modernwarfare.mc.DroneEntity drone = pilotedDrone(helper, new BlockPos(12, 6, 7));
        BlockPos jamAbs = helper.absolutePos(jamRel);

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof PanelBlockEntity monitor)
                    || !(blockEntity(helper, jamRel) instanceof com.conasg.modernwarfare.mc.JammerBlockEntity jammer)) {
                throw assertFail("monitor or jammer missing");
            }
            boolean hasAsset = monitor.siteAssets().stream()
                    .anyMatch(a -> a.pos().equals(jamAbs)
                            && a.kind() == com.conasg.modernwarfare.mc.radar.SiteAsset.AssetKind.JAMMER);
            if (!hasAsset) {
                throw assertFail("waiting for EM Jammer asset to sync into Air Defence Monitor");
            }
            if (!drone.hasLostLink() || jammer.jamCount() < 1) {
                throw assertFail("waiting for EM Jammer to sever unhardened UAV link (interference="
                        + drone.jamInterference() + ", jams=" + jammer.jamCount() + ")");
            }
            // Verify Air Defence Monitor ECM OFF toggle silences the jammer
            monitor.applyDoctrineToAll(monitor.doctrine(), monitor.samMode(), monitor.abmMode(),
                    monitor.laserMode(), monitor.ciwsMode(), false);
            if (monitor.jammerEnabled()) {
                throw assertFail("ECM OFF toggle did not propagate to monitor snapshot");
            }
            helper.setBlock(jamRel, net.minecraft.world.level.block.Blocks.AIR);
        });
    }

    /** RAM Stealth Coating slashes radar signature so a stealth OWA drone stays unseen where a normal OWA is tracked. */
    public void stealthDroneEvadesRadarAtMidRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(2, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);

        Vec3 atA = Vec3.atCenterOf(helper.absolutePos(new BlockPos(42, 6, 5)));
        Vec3 atB = Vec3.atCenterOf(helper.absolutePos(new BlockPos(42, 6, 8)));

        com.conasg.modernwarfare.mc.OwaDroneEntity normal =
                new com.conasg.modernwarfare.mc.OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level);
        normal.setPos(atA.x, atA.y, atA.z);
        level.addFreshEntity(normal);

        com.conasg.modernwarfare.mc.OwaDroneEntity stealth =
                new com.conasg.modernwarfare.mc.OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level);
        stealth.setPos(atB.x, atB.y, atB.z);
        stealth.setMunitionConfig(new com.conasg.modernwarfare.mc.munition.MunitionConfig(
                java.util.List.of(), false, true, false, false));
        level.addFreshEntity(stealth);

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar missing");
            }
            boolean seesNormal = radar.tracks().stream().anyMatch(t -> t.id() == normal.getId());
            boolean seesStealth = radar.tracks().stream().anyMatch(t -> t.id() == stealth.getId());
            if (!seesNormal) {
                throw assertFail("waiting for radar to detect normal OWA drone at 40m");
            }
            if (seesStealth) {
                throw assertFail("stealth OWA drone (36.4m max detection) should not be detected at 40m");
            }
        });
    }

    /** Empty modular ballistics hold fire, and a 4-RV MIRV splits at apogee into 4 independent ballistic radar tracks. */
    public void mirvSplitsAtApogeeAndEmptyBallisticHoldsFire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos tubeRel = new BlockPos(4, 1, 6);
        helper.setBlock(tubeRel, ModernWarfareRegistries.BALLISTIC_LAUNCHER);
        if (!(blockEntity(helper, tubeRel) instanceof com.conasg.modernwarfare.mc.BallisticLauncherBlockEntity tube)) {
            throw assertFail("ballistic launcher missing");
        }

        // 1. Unconfigured base ballistic missile (no warhead) must hold fire
        tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.BALLISTIC_MISSILE_ITEM));
        if (tube.fireAt(helper.absolutePos(tubeRel.offset(300, 0, 0))) != null) {
            throw assertFail("empty modular ballistic missile without warhead should hold fire");
        }

        // 2. Adopt a descending 4-RV MIRV (2 HE + 2 Dummy + MaRV) at apogee and confirm it splits into 4 tracks
        var manager = com.conasg.modernwarfare.mc.BallisticFlightManager.get(level);
        var cfg = com.conasg.modernwarfare.mc.BallisticLauncherBlockEntity.ballisticConfig();
        var startPos = new com.conasg.modernwarfare.core.math.Vec3(
                helper.absolutePos(tubeRel).getX(), 380.0, helper.absolutePos(tubeRel).getZ());
        var targetPos = new com.conasg.modernwarfare.core.math.Vec3(
                startPos.x() + 260.0, 64.0, startPos.z());
        var busFlight = new com.conasg.modernwarfare.core.ballistic.BallisticMissile(
                cfg, new com.conasg.modernwarfare.core.warhead.InertWarhead(),
                new com.conasg.modernwarfare.mc.flight.LevelTerrainSampler(level),
                targetPos, Math.toRadians(45), Math.PI / 2.0,
                new com.conasg.modernwarfare.core.MissileState(startPos, new com.conasg.modernwarfare.core.math.Vec3(35.0, -2.0, 0.0)),
                10.0);
        int parentId = manager.register("MIRVTEST");
        var mirvCfg = new com.conasg.modernwarfare.mc.munition.MunitionConfig(
                java.util.List.of(
                        com.conasg.modernwarfare.mc.munition.WarheadKind.HE,
                        com.conasg.modernwarfare.mc.munition.WarheadKind.HE,
                        com.conasg.modernwarfare.mc.munition.WarheadKind.DUMMY,
                        com.conasg.modernwarfare.mc.munition.WarheadKind.DUMMY),
                false, false, false, true);
        manager.adopt(parentId, busFlight, ModernWarfareRegistries.MIRV_BALLISTIC_MISSILE_ITEM, null, "MIRVTEST", mirvCfg);

        helper.succeedWhen(() -> {
            if (manager.isLive(parentId)) {
                throw assertFail("waiting for MIRV bus to split at apogee");
            }
            long childRvs = manager.virtualContacts().stream()
                    .filter(c -> "MIRVTEST".equals(manager.squawk((int) c.id())))
                    .count();
            if (childRvs < 4) {
                throw assertFail("expected 4 separated MIRV RV radar contacts (2 HE + 2 Dummy), got " + childRvs);
            }
            // Clean up synthetic missions so they don't linger
            for (var c : manager.virtualContacts()) {
                if ("MIRVTEST".equals(manager.squawk((int) c.id()))) {
                    manager.complete((int) c.id());
                }
            }
        });
    }

    /** Power Monitor listens over Data/Combined cables and reads real Coal Generator +40 E/t without duplicates. */
    public void powerMonitorReadsRealGeneratorOverData(GameTestHelper helper) {
        BlockPos genRel = new BlockPos(4, 1, 4);
        BlockPos batRel = new BlockPos(6, 1, 4);
        BlockPos monRel = new BlockPos(8, 1, 4);

        helper.setBlock(genRel, ModernEngineeringRegistries.COAL_GENERATOR);
        helper.setBlock(batRel, ModernEngineeringRegistries.BATTERY_BANK);
        helper.setBlock(monRel, ModernEngineeringRegistries.POWER_MONITOR);

        // Wire Power+Data combined cables so the Power Monitor receives live power & grid telemetry
        connectCombined(helper, genRel, batRel);
        connectCombined(helper, batRel, monRel);
        connectCombined(helper, genRel, monRel);

        if (blockEntity(helper, genRel) instanceof CoalGeneratorBlockEntity gen) {
            gen.fuelContainer().setItem(0, new ItemStack(net.minecraft.world.item.Items.COAL, 4));
        }

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, monRel) instanceof com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity mon)) {
                throw assertFail("power monitor missing");
            }
            if (mon.powerGenRate() < 40L) {
                throw assertFail("expected Power Monitor to read real +40 E/t over Data cable, got " + mon.powerGenRate());
            }
            long genNodes = mon.powerNodes().stream()
                    .filter(n -> n.pos().equals(helper.absolutePos(genRel))).count();
            if (genNodes != 1L) {
                throw assertFail("expected exactly 1 deduplicated Coal Generator node, got " + genNodes);
            }
        });
    }

    /** VLAN + Encryption Key isolates two Modern Warfare subsystems sharing one Junction Hub trunk; mute cuts links. */
    public void vlanIsolatesSharedTrunkAndMuteCutsLink(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos hubRel = new BlockPos(5, 1, 5);
        BlockPos radarARel = new BlockPos(3, 1, 5);
        BlockPos batARel = new BlockPos(3, 1, 7);
        BlockPos radarBRel = new BlockPos(7, 1, 5);
        BlockPos batBRel = new BlockPos(7, 1, 7);

        helper.setBlock(hubRel, ModernEngineeringRegistries.JUNCTION_HUB);
        helper.setBlock(radarARel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batARel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(radarBRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batBRel, ModernWarfareRegistries.BATTERY);

        connectData(helper, radarARel, hubRel);
        connectData(helper, batARel, hubRel);
        connectData(helper, radarBRel, hubRel);
        connectData(helper, batBRel, hubRel);

        var idA = new com.conasg.modernengineering.core.NetworkIdentity("air-def", "alpha99");
        var idB = new com.conasg.modernengineering.core.NetworkIdentity("strike", "bravo77");
        com.conasg.modernengineering.api.EngineeringNetworkApi.setDeviceIdentity(level, helper.absolutePos(radarARel), idA);
        com.conasg.modernengineering.api.EngineeringNetworkApi.setDeviceIdentity(level, helper.absolutePos(batARel), idA);
        com.conasg.modernengineering.api.EngineeringNetworkApi.setDeviceIdentity(level, helper.absolutePos(radarBRel), idB);
        com.conasg.modernengineering.api.EngineeringNetworkApi.setDeviceIdentity(level, helper.absolutePos(batBRel), idB);

        helper.runAfterDelay(25, () -> {
            if (!(blockEntity(helper, batARel) instanceof BatteryBlockEntity bA)
                    || !(blockEntity(helper, batBRel) instanceof BatteryBlockEntity bB)) {
                throw assertFail("batteries missing");
            }
            if (!java.util.List.of(helper.absolutePos(radarARel)).equals(bA.linkedRadars())) {
                throw assertFail("Battery A should see ONLY Radar A on VLAN air-def, got " + bA.linkedRadars());
            }
            if (!java.util.List.of(helper.absolutePos(radarBRel)).equals(bB.linkedRadars())) {
                throw assertFail("Battery B should see ONLY Radar B on VLAN strike, got " + bB.linkedRadars());
            }
            // Now mute Radar A globally -> Battery A must drop link
            com.conasg.modernengineering.api.EngineeringNetworkApi.setDeviceDataEnabled(level, helper.absolutePos(radarARel), false);
            bA.relinkRadar();
            if (!bA.linkedRadars().isEmpty()) {
                throw assertFail("muting Radar A must sever Battery A's link, still has " + bA.linkedRadars());
            }
            helper.succeed();
        });
    }

    /** EMP pulse blacks out all monitors, disables generators/radios, drains Battery Banks to 0, and trips Breakers OFF. */
    public void empBlacksOutScreensDrainsBatteriesAndTripsBreakers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos genRel = new BlockPos(4, 1, 4);
        BlockPos batRel = new BlockPos(5, 1, 4);
        BlockPos brkRel = new BlockPos(6, 1, 4);
        BlockPos dataMonRel = new BlockPos(7, 1, 4);
        BlockPos radioRel = new BlockPos(8, 1, 4);
        BlockPos warMonRel = new BlockPos(9, 1, 4);

        helper.setBlock(genRel, ModernEngineeringRegistries.COAL_GENERATOR);
        helper.setBlock(batRel, ModernEngineeringRegistries.BATTERY_BANK);
        helper.setBlock(brkRel, ModernEngineeringRegistries.BREAKER_PANEL.defaultBlockState()
                .setValue(com.conasg.modernengineering.mc.BreakerPanelBlock.CLOSED, true));
        helper.setBlock(dataMonRel, ModernEngineeringRegistries.NETWORK_MONITOR);
        helper.setBlock(radioRel, ModernEngineeringRegistries.WIRELESS_TRANSCEIVER);
        helper.setBlock(warMonRel, ModernWarfareRegistries.PANEL);

        if (blockEntity(helper, batRel) instanceof com.conasg.modernengineering.mc.BatteryBankBlockEntity bat) {
            insertEnergy(bat.energyStorage(), 50_000L);
        }

        helper.runAfterDelay(2, () -> {
            int hit = com.conasg.modernengineering.api.EngineeringNetworkApi.applyEmpPulse(
                    level, helper.absolutePos(brkRel), 32.0, 200);
            if (blockEntity(helper, warMonRel) instanceof PanelBlockEntity panel) {
                panel.applyEmpDisable(200);
            }
            if (hit < 5) {
                throw assertFail("expected EMP pulse to hit at least 5 Modern Engineering blocks, hit " + hit);
            }
            if (!(blockEntity(helper, batRel) instanceof com.conasg.modernengineering.mc.BatteryBankBlockEntity bat)
                    || bat.storedEnergy() != 0L) {
                throw assertFail("EMP must drain Battery Bank to 0 E");
            }
            if (level.getBlockState(helper.absolutePos(brkRel))
                    .getValue(com.conasg.modernengineering.mc.BreakerPanelBlock.CLOSED)) {
                throw assertFail("EMP must trip Breaker Panel to OFF (CLOSED=false)");
            }
            if (!(blockEntity(helper, genRel) instanceof CoalGeneratorBlockEntity gen) || !gen.isEmpDisabled()) {
                throw assertFail("EMP must disable Coal Generator");
            }
            if (!(blockEntity(helper, dataMonRel) instanceof com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity mon)
                    || !mon.isEmpDisabled()) {
                throw assertFail("EMP must black out Data Monitor");
            }
            if (!(blockEntity(helper, radioRel) instanceof com.conasg.modernengineering.mc.WirelessTransceiverBlockEntity radio)
                    || !radio.isEmpDisabled()) {
                throw assertFail("EMP must jam Wireless Transceiver");
            }
            if (!(blockEntity(helper, warMonRel) instanceof PanelBlockEntity panel) || !panel.isEmpDisabled()) {
                throw assertFail("EMP must black out Modern Warfare Air Defence Monitor");
            }
            helper.succeed();
        });
    }

    /** Blast sphere severs a ModernEngineering Data span mid-air and breaks the Radar -> Battery link. */
    public void blastSeversOverheadCableAndBreaksLink(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(3, 1, 6);
        BlockPos batteryRel = new BlockPos(9, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel);

        helper.runAfterDelay(25, () -> {
            if (!(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery missing");
            }
            if (!helper.absolutePos(radarRel).equals(battery.linkedRadar())) {
                throw assertFail("expected initial cable link before blast");
            }
            BlockPos mid = helper.absolutePos(new BlockPos(6, 2, 6));
            int snapped = com.conasg.modernengineering.api.EngineeringNetworkApi.severCablesInSphere(
                    level, new com.conasg.modernengineering.core.Vec3d(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5), 4.0);
            if (snapped < 1) {
                throw assertFail("blast sphere should sever at least 1 cable, snapped " + snapped);
            }
            battery.relinkRadar();
            if (battery.linkedRadar() != null) {
                throw assertFail("battery must lose radar link after cable is severed, still linked to " + battery.linkedRadar());
            }
            helper.succeed();
        });
    }

    /** Reinforced Concrete has Obsidian hardness/blast resistance: stops standard Bunker Busters while DU punches through. */
    public void reinforcedConcreteBlocksStandardBunkerBusterButNotDu(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos stdRoof = new BlockPos(3, 5, 6);
        BlockPos duRoof = new BlockPos(9, 5, 6);
        helper.setBlock(stdRoof, ModernEngineeringRegistries.REINFORCED_CONCRETE);
        helper.setBlock(duRoof, ModernEngineeringRegistries.REINFORCED_CONCRETE);

        // Verify all 7 Reinforced Concrete shapes have Obsidian-grade hardness (50.0) & blast resistance (1200.0)
        net.minecraft.world.level.block.Block[] shapes = {
                ModernEngineeringRegistries.REINFORCED_CONCRETE,
                ModernEngineeringRegistries.REINFORCED_CONCRETE_SLAB,
                ModernEngineeringRegistries.REINFORCED_CONCRETE_STAIRS,
                ModernEngineeringRegistries.REINFORCED_CONCRETE_WALL,
                ModernEngineeringRegistries.REINFORCED_CONCRETE_FENCE,
                ModernEngineeringRegistries.REINFORCED_CONCRETE_PILLAR,
                ModernEngineeringRegistries.REINFORCED_CONCRETE_BARRIER
        };
        for (var b : shapes) {
            if (b.defaultDestroyTime() < 50.0f || b.getExplosionResistance() < 1200.0f) {
                throw assertFail("Reinforced Concrete shape must have Obsidian hardness >= 50 & blast >= 1200: " + b);
            }
        }

        // Hit stdRoof with a standard Bunker Buster (depth 8) and duRoof with a DU Bunker Buster (depth 14)
        BlockPos absStd = helper.absolutePos(stdRoof);
        BlockPos absDu = helper.absolutePos(duRoof);
        com.conasg.modernwarfare.mc.effects.BunkerBusterEffects.apply(level,
                com.conasg.modernwarfare.core.warhead.ImpactReport.bunkerBuster(
                        new com.conasg.modernwarfare.core.math.Vec3(absStd.getX() + 0.5, absStd.getY() + 0.5, absStd.getZ() + 0.5),
                        8.0, 7.0, com.conasg.modernwarfare.core.math.Vec3.ZERO));
        com.conasg.modernwarfare.mc.effects.BunkerBusterEffects.apply(level,
                com.conasg.modernwarfare.core.warhead.ImpactReport.bunkerBuster(
                        new com.conasg.modernwarfare.core.math.Vec3(absDu.getX() + 0.5, absDu.getY() + 0.5, absDu.getZ() + 0.5),
                        14.0, 10.5, com.conasg.modernwarfare.core.math.Vec3.ZERO));

        helper.runAfterDelay(35, () -> {
            if (!level.getBlockState(absStd).is(ModernEngineeringRegistries.REINFORCED_CONCRETE)) {
                throw assertFail("Standard Bunker Buster must be stopped by Reinforced Concrete roof");
            }
            if (level.getBlockState(absDu).is(ModernEngineeringRegistries.REINFORCED_CONCRETE)) {
                throw assertFail("DU Bunker Buster must punch straight through Reinforced Concrete roof");
            }
            helper.succeed();
        });
    }

    /** 1x2 & 3x3 Lockable Blast Doors enforce PINs, work outage-proof, and block enemy remote switch wiring while locked. */
    public void lockableBlastDoorsEnforcePinAndTamperProofSwitch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos door1x2Rel = new BlockPos(3, 1, 5);
        BlockPos door3x3Rel = new BlockPos(8, 1, 5);
        BlockPos authSwitchRel = new BlockPos(5, 2, 5);
        BlockPos rogueSwitchRel = new BlockPos(1, 2, 5);

        // Place 1x2 Personnel Blast Door (lower + upper)
        var lowerState = ModernEngineeringRegistries.BLAST_DOOR.defaultBlockState();
        helper.setBlock(door1x2Rel, lowerState);
        ModernEngineeringRegistries.BLAST_DOOR.setPlacedBy(level, helper.absolutePos(door1x2Rel), lowerState, null, ItemStack.EMPTY);

        // Place 3x3 Heavy Blast Door (bottom-center + all 8 surrounding vault tiles)
        var heavyState = ModernEngineeringRegistries.HEAVY_BLAST_DOOR.defaultBlockState();
        helper.setBlock(door3x3Rel, heavyState);
        ModernEngineeringRegistries.HEAVY_BLAST_DOOR.setPlacedBy(level, helper.absolutePos(door3x3Rel), heavyState, null, ItemStack.EMPTY);

        helper.setBlock(authSwitchRel, ModernEngineeringRegistries.LIGHT_SWITCH);
        helper.setBlock(rogueSwitchRel, ModernEngineeringRegistries.LIGHT_SWITCH);

        BlockPos absDoor1 = helper.absolutePos(door1x2Rel);
        BlockPos absDoor3 = helper.absolutePos(door3x3Rel);
        BlockPos absAuthSw = helper.absolutePos(authSwitchRel);
        BlockPos absRogueSw = helper.absolutePos(rogueSwitchRel);

        // Verify all 9 tiles of the 3x3 heavy door placed cleanly
        if (!level.getBlockState(absDoor3.above(2)).is(ModernEngineeringRegistries.HEAVY_BLAST_DOOR)
                || !level.getBlockState(absDoor3.east()).is(ModernEngineeringRegistries.HEAVY_BLAST_DOOR)
                || !level.getBlockState(absDoor3.west()).is(ModernEngineeringRegistries.HEAVY_BLAST_DOOR)) {
            throw assertFail("3x3 Heavy Blast Door must populate all 9 tiles from bottom-center");
        }

        var door1 = com.conasg.modernengineering.mc.BlastDoorBlockEntity.findMaster(level, absDoor1.above());
        var door3 = com.conasg.modernengineering.mc.BlastDoorBlockEntity.findMaster(level, absDoor3.above(2));
        if (door1 == null || door3 == null) {
            throw assertFail("BlastDoorBlockEntity.findMaster must resolve from any upper/slave tile");
        }

        // Pair authSwitch while door1 is unlocked -> must succeed!
        if (!com.conasg.modernengineering.mc.LightSwitchBlock.validateAndAuthorizeDoorLink(level, absAuthSw, absDoor1, null)) {
            throw assertFail("Wiring a Wall Switch to an unlocked Blast Door must be permitted");
        }
        com.conasg.modernengineering.mc.CableWorldManager.get(level).toggleConcealedLink(level, absAuthSw, absDoor1);

        // Lock door1 with 4-digit PIN "4829"
        if (!door1.setPin(level, "4829") || !door1.hasPin() || !door1.isLockedForWiring()) {
            throw assertFail("Setting PIN 4829 must lock Blast Door");
        }
        if (door1.verifyPin("0000") || !door1.verifyPin("4829")) {
            throw assertFail("PIN verification must reject 0000 and accept 4829");
        }
        if (!level.getBlockState(absDoor1.above()).getValue(com.conasg.modernengineering.mc.BlastDoorBlock.LOCKED)) {
            throw assertFail("Upper half of 1x2 Blast Door must mirror LOCKED=true");
        }

        // Attacker tries to wire a rogue switch while door1 is closed + PIN-locked -> MUST BE REJECTED!
        if (com.conasg.modernengineering.mc.LightSwitchBlock.validateAndAuthorizeDoorLink(level, absRogueSw, absDoor1, null)) {
            throw assertFail("Wiring a rogue switch to a PIN-locked closed Blast Door must be rejected");
        }
        if (door1.isSwitchAuthorized(level, absRogueSw)) {
            throw assertFail("Rogue switch must not be authorized");
        }
        if (!door1.isSwitchAuthorized(level, absAuthSw)) {
            throw assertFail("Previously paired Wall Switch must remain authorized after PIN lock");
        }

        // Open door3 with zero power connected (outage-proof) and verify all tiles open
        door3.setOpen(level, true);
        if (!level.getBlockState(absDoor3.above(2)).getValue(com.conasg.modernengineering.mc.HeavyBlastDoorBlock.OPEN)) {
            throw assertFail("3x3 Heavy Blast Door must open all tiles cleanly during power outage");
        }

        // Breaking the authorized switch must revoke its authorization
        level.destroyBlock(absAuthSw, false);
        if (door1.isSwitchAuthorized(level, absAuthSw)) {
            throw assertFail("Breaking an authorized Wall Switch must revoke its Blast Door authorization");
        }

        // Verify exterior climbing on both full Steel Truss and narrow Steel Truss Column
        BlockPos trussRel = new BlockPos(5, 1, 2);
        BlockPos colRel = new BlockPos(7, 1, 2);
        helper.setBlock(trussRel, ModernEngineeringRegistries.STEEL_TRUSS);
        helper.setBlock(colRel, ModernEngineeringRegistries.STEEL_TRUSS_COLUMN);
        BlockPos absTruss = helper.absolutePos(trussRel);
        BlockPos absCol = helper.absolutePos(colRel);
        var climber = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        // Pressed against west face of full truss (hitbox width 0.6 -> center at x - 0.3)
        climber.setPos(absTruss.getX() - 0.3, absTruss.getY(), absTruss.getZ() + 0.5);
        if (!climber.onClimbable()) {
            throw assertFail("Player pressed against Steel Truss exterior face must be climbable");
        }
        // Standing on top of truss must NOT trigger climbing
        climber.setPos(absTruss.getX() + 0.5, absTruss.getY() + 1.0, absTruss.getZ() + 0.5);
        if (climber.onClimbable()) {
            throw assertFail("Player standing on top of Steel Truss must not stick in climb state");
        }
        // Pressed against west face of narrow 8x16x8 truss column (edge at x + 0.25 -> center at x - 0.05)
        climber.setPos(absCol.getX() - 0.05, absCol.getY(), absCol.getZ() + 0.5);
        if (!climber.onClimbable()) {
            throw assertFail("Player pressed against Narrow Steel Truss Column must be climbable");
        }
        helper.succeed();
    }

    /** Electric Panel/Bulb lights obey room Wall Switches (0 E/t when OFF) while Emergency Red Lights auto-ignite on outage & EMP. */
    public void electricLightsWallSwitchAndEmergencyRedLights(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos genRel = new BlockPos(2, 1, 5);
        BlockPos swRel = new BlockPos(5, 2, 5);
        BlockPos panelRel = new BlockPos(7, 3, 5);
        BlockPos bulbRel = new BlockPos(9, 3, 5);
        BlockPos emergRel = new BlockPos(4, 3, 5);

        helper.setBlock(genRel, ModernEngineeringRegistries.COAL_GENERATOR);
        helper.setBlock(swRel, ModernEngineeringRegistries.LIGHT_SWITCH); // starts OFF (powered=false)
        helper.setBlock(panelRel, ModernEngineeringRegistries.PANEL_LIGHT);
        helper.setBlock(bulbRel, ModernEngineeringRegistries.INDUSTRIAL_BULB);
        helper.setBlock(emergRel, ModernEngineeringRegistries.EMERGENCY_LIGHT);

        if (!(blockEntity(helper, genRel) instanceof CoalGeneratorBlockEntity gen)) {
            throw assertFail("Coal Generator missing");
        }
        gen.fuelContainer().setItem(0, new ItemStack(net.minecraft.world.item.Items.COAL, 8));

        // Concealed wiring: Gen -> Emergency Light (main bus), and Gen -> Switch -> Panel -> Bulb (switched room loop)
        var mgr = com.conasg.modernengineering.mc.CableWorldManager.get(level);
        BlockPos absGen = helper.absolutePos(genRel);
        BlockPos absSw = helper.absolutePos(swRel);
        BlockPos absPanel = helper.absolutePos(panelRel);
        BlockPos absBulb = helper.absolutePos(bulbRel);
        BlockPos absEmerg = helper.absolutePos(emergRel);

        mgr.toggleConcealedLink(level, absGen, absEmerg);
        mgr.toggleConcealedLink(level, absGen, absSw);
        mgr.toggleConcealedLink(level, absSw, absPanel);
        mgr.toggleConcealedLink(level, absPanel, absBulb);

        // Phase A (t=15): Switch is OFF, Gen is ON -> Panel & Bulb OFF, Emergency Light in standby (LIT=false)!
        helper.runAfterDelay(15, () -> {
            if (level.getBlockState(absPanel).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)
                    || level.getBlockState(absBulb).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                throw assertFail("Panel Light & Industrial Bulb must remain OFF while Wall Switch is OFF");
            }
            if (level.getBlockState(absEmerg).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                throw assertFail("Emergency Red Light must stay in standby (LIT=false) while main bus power is live");
            }

            // Flip Wall Switch ON -> Panel & Bulb must ignite!
            level.setBlock(absSw, level.getBlockState(absSw).setValue(com.conasg.modernengineering.mc.LightSwitchBlock.ON, true), 3);

            helper.runAfterDelay(12, () -> {
                if (!level.getBlockState(absPanel).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)
                        || !level.getBlockState(absBulb).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                    throw assertFail("Panel Light & Industrial Bulb must ignite when Wall Switch is flipped ON");
                }
                if (level.getBlockState(absEmerg).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                    throw assertFail("Emergency Light must still be OFF while generator is running");
                }

                // Phase B: Switch Coal Generator OFF (blackout!) -> normal lights die AND Emergency Light auto-ignites RED!
                gen.setEnabled(false);

                helper.runAfterDelay(15, () -> {
                    if (level.getBlockState(absPanel).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)
                            || level.getBlockState(absBulb).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                        throw assertFail("Normal electric lights must go dark during generator blackout");
                    }
                    if (!level.getBlockState(absEmerg).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                        throw assertFail("Emergency Red Light must auto-ignite when grid power dies");
                    }

                    // Phase C: Restore power then fire an EMP -> normal lights die AND Emergency Light stays red!
                    gen.setEnabled(true);
                    com.conasg.modernengineering.api.EngineeringNetworkApi.applyEmpPulse(level, absEmerg, 12.0, 200);

                    helper.runAfterDelay(8, () -> {
                        if (level.getBlockState(absPanel).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                            throw assertFail("Panel Light must darken when hit by EMP");
                        }
                        if (!level.getBlockState(absEmerg).getValue(com.conasg.modernengineering.mc.LightFixtureBlock.LIT)) {
                            throw assertFail("Emergency Red Light must auto-ignite when hit by EMP");
                        }
                        helper.succeed();
                    });
                });
            });
        });
    }

    /** Phase 3: Satellite Uplink Dish enforces clear sky & global UAV links; Long Mast enforces 850m cap. */
    public void satcomDishEnforcesSkyClearanceAndGlobalUavUplink(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos txRel = new BlockPos(4, 2, 4);
        BlockPos dishRel = new BlockPos(4, 3, 7);
        BlockPos roofRel = new BlockPos(4, 6, 7);
        BlockPos mastBaseRel = new BlockPos(9, 2, 7);

        helper.setBlock(txRel, ModernEngineeringRegistries.WIRELESS_TRANSCEIVER);
        helper.setBlock(dishRel, ModernEngineeringRegistries.SATELLITE_DISH);

        BlockPos absTx = helper.absolutePos(txRel);
        BlockPos absDish = helper.absolutePos(dishRel);
        BlockPos absRoof = helper.absolutePos(roofRel);
        BlockPos absMastBase = helper.absolutePos(mastBaseRel);

        if (!(level.getBlockEntity(absTx) instanceof com.conasg.modernengineering.mc.WirelessTransceiverBlockEntity tx)) {
            throw assertFail("expected WirelessTransceiverBlockEntity");
        }
        // Charge transceiver and wire it to the Satellite Uplink Dish
        try (net.fabricmc.fabric.api.transfer.v1.transaction.Transaction tr =
                     net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            tx.energyStorage().insert(10_000L, tr);
            tr.commit();
        }
        connectData(helper, txRel, dishRel);

        helper.runAfterDelay(5, () -> {
            tx.refreshNow(level);
            if (tx.antennaTier() != com.conasg.modernengineering.core.RadioPropagation.AntennaTier.SATELLITE) {
                throw assertFail("transceiver wired to Satellite Dish must detect SATELLITE tier, got " + tx.antennaTier());
            }

            // 1. SATCOM-equipped UAV at 1,500m away links globally with clear sky
            BlockPos farUav = absTx.offset(1500, 40, 0);
            var satOk = com.conasg.modernengineering.api.EngineeringNetworkApi.evaluateUavLink(
                    level, absTx, farUav,
                    com.conasg.modernengineering.core.RadioPropagation.AntennaTier.SATELLITE, false);
            if (!satOk.linked() || satOk.activeTier() != com.conasg.modernengineering.core.RadioPropagation.AntennaTier.SATELLITE) {
                throw assertFail("expected global SATCOM lock at 1,500m, got " + satOk);
            }

            // 2. Place a single solid roof block directly above the dish -> breaks orbital lock!
            level.setBlock(absRoof, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            var satBlocked = com.conasg.modernengineering.api.EngineeringNetworkApi.evaluateUavLink(
                    level, absTx, farUav,
                    com.conasg.modernengineering.core.RadioPropagation.AntennaTier.SATELLITE, false);
            if (satBlocked.linked() || !"SKY OBSTRUCTED".equals(satBlocked.reason())) {
                throw assertFail("roof over Satellite Dish must break orbital lock with SKY OBSTRUCTED, got " + satBlocked);
            }

            // 3. Remove dish & roof, wire a Long-Range Mast -> 700m OK, 950m OUT OF RANGE
            level.setBlock(absRoof, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(absDish, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(absMastBase, ModernEngineeringRegistries.LONG_ANTENNA.defaultBlockState(), 3);
            level.setBlock(absMastBase.above(1), ModernEngineeringRegistries.LONG_ANTENNA.defaultBlockState()
                    .setValue(com.conasg.modernengineering.mc.LongRangeAntennaBlock.PART,
                            com.conasg.modernengineering.mc.LongRangeAntennaBlock.MastPart.MID), 3);
            level.setBlock(absMastBase.above(2), ModernEngineeringRegistries.LONG_ANTENNA.defaultBlockState()
                    .setValue(com.conasg.modernengineering.mc.LongRangeAntennaBlock.PART,
                            com.conasg.modernengineering.mc.LongRangeAntennaBlock.MastPart.TOP), 3);
            connectData(helper, txRel, mastBaseRel);

            tx.refreshNow(level);
            if (tx.antennaTier() != com.conasg.modernengineering.core.RadioPropagation.AntennaTier.LONG) {
                throw assertFail("expected LONG antenna tier, got " + tx.antennaTier());
            }
            var longOk = com.conasg.modernengineering.api.EngineeringNetworkApi.evaluateUavLink(
                    level, absTx, absTx.offset(700, 30, 0),
                    com.conasg.modernengineering.core.RadioPropagation.AntennaTier.LONG, false);
            var longTooFar = com.conasg.modernengineering.api.EngineeringNetworkApi.evaluateUavLink(
                    level, absTx, absTx.offset(950, 30, 0),
                    com.conasg.modernengineering.core.RadioPropagation.AntennaTier.LONG, false);
            if (!longOk.linked()) {
                throw assertFail("Radio UAV with Long Mast must link at 700m, got " + longOk);
            }
            if (longTooFar.linked() || !"OUT OF RANGE".equals(longTooFar.reason())) {
                throw assertFail("Radio UAV with Long Mast must drop at 950m (>850m), got " + longTooFar);
            }
            helper.succeed();
        });
    }

    /** Phase 3: Assembly Bench installs Warhead + Countermeasures + mutually-exclusive Comms Link on UAVs. */
    public void assemblyBenchLoadsWarheadAndMutuallyExclusiveCommsOnUav(GameTestHelper helper) {
        BlockPos benchRel = new BlockPos(4, 2, 4);
        helper.setBlock(benchRel, ModernWarfareRegistries.ASSEMBLY_BENCH);
        ServerPlayer player = connectedPlayer(helper);
        var menu = new com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu(
                1, player.getInventory(), helper.absolutePos(benchRel));

        // 1. OWA Strike Drone simultaneously carries a Warhead + ECCM + Stealth + SATCOM Uplink
        ItemStack owa = new ItemStack(ModernWarfareRegistries.OWA_DRONE_ITEM);
        menu.setAirframeForTest(owa);
        menu.setSubSlotForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.SLOT_WARHEAD_START,
                new ItemStack(ModernWarfareRegistries.WARHEAD_HE));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.ECCM,
                new ItemStack(ModernWarfareRegistries.MOD_ECCM));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.STEALTH,
                new ItemStack(ModernWarfareRegistries.MOD_STEALTH));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.COMMS,
                new ItemStack(ModernWarfareRegistries.MOD_SATCOM_LINK));

        var cfgSat = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(menu.airframeStack());
        if (cfgSat.primaryWarheadKind() != com.conasg.modernwarfare.mc.munition.WarheadKind.HE
                || !cfgSat.eccm() || !cfgSat.stealth()
                || cfgSat.comms() != com.conasg.modernwarfare.mc.munition.CommsLinkKind.SATCOM) {
            throw assertFail("OWA Strike Drone must hold Warhead + ECCM + Stealth + SATCOM simultaneously, got " + cfgSat);
        }
        if (cfgSat.ewResistance() < 0.94) {
            throw assertFail("ECCM + SATCOM combined EW resistance must be >= 95%, got " + cfgSat.ewResistance());
        }

        // 2. Swapping the single LINK bay to RADIO_LINK updates comms while keeping Warhead + ECCM + Stealth intact
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.COMMS,
                new ItemStack(ModernWarfareRegistries.MOD_RADIO_LINK));
        var cfgRadio = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(menu.airframeStack());
        if (cfgRadio.comms() != com.conasg.modernwarfare.mc.munition.CommsLinkKind.RADIO
                || cfgRadio.primaryWarheadKind() != com.conasg.modernwarfare.mc.munition.WarheadKind.HE
                || !cfgRadio.eccm() || !cfgRadio.stealth()) {
            throw assertFail("swapping LINK bay to Radio must preserve Warhead + ECCM + Stealth, got " + cfgRadio);
        }

        // 3. FPV Drone with SATCOM + ECCM + named IFF Card preserves all modules on deployment
        ItemStack fpv = new ItemStack(ModernWarfareRegistries.DRONE_ITEM);
        ItemStack iffCard = new ItemStack(ModernWarfareRegistries.TRANSPONDER);
        iffCard.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("BLUE-7"));
        menu.setAirframeForTest(fpv);
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.ECCM,
                new ItemStack(ModernWarfareRegistries.MOD_ECCM));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.COMMS,
                new ItemStack(ModernWarfareRegistries.MOD_SATCOM_LINK));
        menu.setBayForTest(com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu.ModuleBay.IFF, iffCard);
        var fpvCfg = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(menu.airframeStack());
        if (!fpvCfg.eccm()
                || fpvCfg.comms() != com.conasg.modernwarfare.mc.munition.CommsLinkKind.SATCOM
                || !"BLUE-7".equals(fpvCfg.iffCode())) {
            throw assertFail("FPV Drone must accept ECCM + SATCOM + IFF Card in Assembly Bench, got " + fpvCfg);
        }

        com.conasg.modernwarfare.mc.DroneEntity deployed =
                new com.conasg.modernwarfare.mc.DroneEntity(ModernWarfareRegistries.DRONE, helper.getLevel());
        deployed.setEccmHardened(fpvCfg.eccm());
        deployed.setCommsLink(fpvCfg.comms());
        deployed.setIffCode(fpvCfg.iffCode());
        if (deployed.commsLink() != com.conasg.modernwarfare.mc.munition.CommsLinkKind.SATCOM
                || deployed.ewResistance() < 0.94
                || !"BLUE-7".equals(deployed.iffCode())) {
            throw assertFail("deployed SATCOM+ECCM+IFF FPV Drone must retain SATCOM, EW & IFF squawk");
        }
        helper.succeed();
    }

    /**
     * End-to-end verification of the 5-phase Tactical Map, Team System, Unified Comms Mesh,
     * Hardware-Required Anvil-Free IFF, and Self-Contained Comms Slot.
     */
    public void tacticalMapTeamsCommsAndHardwareIff(GameTestHelper helper) {
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        java.util.UUID aliceId = java.util.UUID.randomUUID();

        // 1. Persistent team creation & silent vanilla PlayerTeam mirror (no sidebar objective)
        var data = com.conasg.modernwarfare.mc.team.TeamSavedData.get(level);
        var created = data.directory().createTeam(
                aliceId, "Alice", "Alpha-" + aliceId.toString().substring(0, 6), "ALP",
                com.conasg.modernwarfare.core.team.TeamColor.CYAN, level.getGameTime());
        if (!created.ok()) {
            throw assertFail("Team creation failed: " + created.error());
        }
        String teamId = created.value().id();
        com.conasg.modernwarfare.mc.team.VanillaTeamMirror.syncAll(level.getServer(), data.directory());
        if (level.getServer().getScoreboard().getPlayerTeam(created.value().vanillaScoreboardName()) == null) {
            throw assertFail("Vanilla PlayerTeam mirror must exist silently");
        }

        // 2. Hardware-required anvil-free IFF: bare missile launched from team tube squawks "" (blind fire!)
        BlockPos launcherRel = new BlockPos(4, 2, 4);
        helper.setBlock(launcherRel, ModernWarfareRegistries.LAUNCHER);
        LauncherBlockEntity tube = helper.getBlockEntity(launcherRel, LauncherBlockEntity.class);
        tube.setTeamId(teamId);
        tube.getItemHandler().insertItem(0, new ItemStack(ModernWarfareRegistries.MISSILE_ITEM), false);
        CruiseMissileEntity bareMissile = tube.fireAt(helper.absolutePos(new BlockPos(4, 2, 60)));
        if (bareMissile == null || !bareMissile.iffCode().isEmpty()) {
            throw assertFail("Bare missile without IFF Transponder must blind-fire with empty IFF, got: "
                    + (bareMissile != null ? bareMissile.iffCode() : "null"));
        }
        bareMissile.discard();

        // Transponder-equipped missile (anvil-free!) squawks the launching team's ID
        ItemStack equippedRound = new ItemStack(ModernWarfareRegistries.MISSILE_ITEM);
        com.conasg.modernwarfare.mc.munition.MunitionConfig.write(equippedRound,
                new com.conasg.modernwarfare.mc.munition.MunitionConfig(
                        java.util.List.of(com.conasg.modernwarfare.mc.munition.WarheadKind.HE),
                        false, false, false, false,
                        com.conasg.modernwarfare.mc.munition.CommsLinkKind.SHORT,
                        com.conasg.modernwarfare.mc.TransponderItem.TEAM_IFF_MARKER));
        tube.getItemHandler().insertItem(0, equippedRound, false);
        CruiseMissileEntity iffMissile = tube.fireAt(helper.absolutePos(new BlockPos(4, 2, 60)));
        if (iffMissile == null || !teamId.equals(iffMissile.iffCode())) {
            throw assertFail("Transponder-equipped missile must squawk team ID " + teamId + ", got: "
                    + (iffMissile != null ? iffMissile.iffCode() : "null"));
        }
        iffMissile.discard();

        // 3. Deployable Field Relay + CommsMesh live link (clear any leftover EW jammers from sibling test arenas)
        for (com.conasg.modernwarfare.mc.JammerBlockEntity leftover : com.conasg.modernwarfare.mc.JammerBlockEntity.activeJammers()) {
            if (leftover.getLevel() == level && !leftover.isRemoved()) {
                level.removeBlock(leftover.getBlockPos(), false);
            }
        }
        BlockPos relayRel = new BlockPos(6, 2, 4);
        helper.setBlock(relayRel, ModernWarfareRegistries.FIELD_RELAY);
        var relay = helper.getBlockEntity(relayRel, com.conasg.modernwarfare.mc.comms.FieldRelayBlockEntity.class);
        relay.setTeamId(teamId);
        var meshLink = com.conasg.modernwarfare.mc.comms.CommsWorldRegistry.evaluateToMesh(
                level, teamId, net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(new BlockPos(10, 2, 4))),
                280.0, 0.0);
        if (!meshLink.connected() || meshLink.snr() < 0.85) {
            throw assertFail("Field Relay must provide strong CommsMesh link, got snr=" + meshLink.snr());
        }

        // 4. Surface recon chunk sampling + TeamMapIndex + NATO POI + 2D surface-Y target lookup
        BlockPos abs = helper.absolutePos(launcherRel);
        var tile = com.conasg.modernwarfare.mc.map.LevelChunkSampler.sampleLoaded(
                level, abs.getX() >> 4, abs.getZ() >> 4, level.getGameTime());
        if (tile == null) {
            throw assertFail("Loaded chunk must sample cleanly into ChunkTile");
        }
        var map = com.conasg.modernwarfare.mc.map.ReconServerManager.mapOf(level, teamId);
        map.putTile(tile, true);
        int resolvedY = com.conasg.modernwarfare.mc.map.ReconServerManager.resolveTargetY(
                level, teamId, abs.getX(), abs.getZ(), -999);
        if (resolvedY == -999) {
            throw assertFail("2D resolveTargetY must recover surveyed surface height");
        }
        java.util.UUID poiId = java.util.UUID.randomUUID();
        map.upsertPoi(new com.conasg.modernwarfare.core.map.TacticalPoi(
                poiId, "SAM ALPHA", abs.getX(), abs.getZ(),
                com.conasg.modernwarfare.core.map.TacticalPoi.Priority.HIGH_HOSTILE,
                com.conasg.modernwarfare.core.map.TacticalPoi.Category.SAM,
                "Alice", level.getGameTime(), ""), true);
        if (map.getPoi(poiId) == null) {
            throw assertFail("TeamMapIndex must store NATO POI");
        }

        // 5. Self-contained Comms Slot accepts Transponder & Tactical Radio, rejects non-comms items
        net.minecraft.world.entity.player.Player mockPlayer = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var slotContainer = new com.conasg.modernwarfare.mc.comms.CommsSlotContainer(mockPlayer);
        if (slotContainer.canPlaceItem(0, new ItemStack(net.minecraft.world.item.Items.STONE))) {
            throw assertFail("Comms slot must reject non-comms items");
        }
        ItemStack radio = new ItemStack(ModernWarfareRegistries.TACTICAL_RADIO);
        if (!slotContainer.canPlaceItem(0, radio)) {
            throw assertFail("Comms slot must accept Tactical Radio");
        }
        slotContainer.setItem(0, radio);
        if (!com.conasg.modernwarfare.mc.team.PlayerCommsAccess.hasActiveTransponder(mockPlayer)) {
            throw assertFail("PlayerCommsAccess must detect Tactical Radio equipped in Comms slot");
        }
        helper.succeed();
    }

    /**
     * Nether and The End must scramble all RF/radio links, radar tracking, UAV datalinks, and
     * missile launchers while leaving Overworld operation unaffected.
     */
    public void netherAndEndScrambleAllSystems(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        if (com.conasg.modernengineering.api.DimensionInterference.isScrambled(overworld)) {
            throw assertFail("Overworld must NOT be scrambled");
        }

        net.minecraft.server.MinecraftServer server = overworld.getServer();
        ServerLevel nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        ServerLevel end = server.getLevel(net.minecraft.world.level.Level.END);
        if (nether == null || end == null) {
            throw assertFail("Expected Nether and End ServerLevels to be loaded");
        }

        for (ServerLevel dim : new ServerLevel[]{nether, end}) {
            String dimName = dim.dimension().identifier().toString();
            if (!com.conasg.modernengineering.api.DimensionInterference.isScrambled(dim)) {
                throw assertFail("Dimension must be scrambled: " + dimName);
            }
            BlockPos testPos = new BlockPos(0, 80, 0);
            if (!com.conasg.modernengineering.api.EngineeringNetworkApi.isPositionJammed(dim, testPos)
                    || com.conasg.modernengineering.api.EngineeringNetworkApi.jammingIntensity(dim, testPos) < 0.99) {
                throw assertFail("EngineeringNetworkApi must report full jamming in " + dimName);
            }
            var uavLink = com.conasg.modernengineering.api.EngineeringNetworkApi.evaluateUavLink(
                    dim, testPos, testPos.offset(5, 5, 0),
                    com.conasg.modernengineering.core.RadioPropagation.AntennaTier.SATELLITE, false);
            if (uavLink.linked() || uavLink.signalPercent() != 0) {
                throw assertFail("UAV datalink must fail in " + dimName);
            }

            var p2p = com.conasg.modernwarfare.mc.comms.CommsWorldRegistry.evaluatePointToPoint(
                    dim, "t_test",
                    net.minecraft.world.phys.Vec3.atCenterOf(testPos), 280.0, 0.0,
                    net.minecraft.world.phys.Vec3.atCenterOf(testPos.offset(4, 0, 0)), 280.0, 0.0);
            if (p2p.connected() || !p2p.signal().jamDominated()) {
                throw assertFail("Radio point-to-point comms must be scrambled in " + dimName);
            }
            var mesh = com.conasg.modernwarfare.mc.comms.CommsWorldRegistry.evaluateToMesh(
                    dim, "t_test", net.minecraft.world.phys.Vec3.atCenterOf(testPos), 280.0, 0.0);
            if (mesh.connected() || !mesh.signal().jamDominated()) {
                throw assertFail("Radio mesh link must be scrambled in " + dimName);
            }

            // Radar contact collection must return empty in Nether/End
            var contacts = com.conasg.modernwarfare.mc.radar.RadarWorldContacts.collect(
                    dim, testPos, com.conasg.modernwarfare.mc.radar.RadarSpec.SHORT,
                    com.conasg.modernwarfare.mc.radar.TargetCategory.defaultMask());
            if (!contacts.isEmpty()) {
                throw assertFail("RadarWorldContacts must return zero contacts in " + dimName);
            }

            // Loaded launcher must refuse to fire and retain its round
            net.minecraft.world.level.block.state.BlockState prevState = dim.getBlockState(testPos);
            dim.setBlock(testPos, ModernWarfareRegistries.LAUNCHER.defaultBlockState(), 3);
            try {
                if (!(dim.getBlockEntity(testPos) instanceof LauncherBlockEntity tube)) {
                    throw assertFail("LauncherBlockEntity missing in " + dimName);
                }
                tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.MISSILE_ITEM));
                CruiseMissileEntity shot = tube.fireAt(testPos.offset(60, 0, 0));
                if (shot != null || !tube.isLoaded()) {
                    throw assertFail("Launcher must refuse fire and keep round in " + dimName);
                }
            } finally {
                dim.setBlock(testPos, prevState, 3);
            }
        }
        helper.succeed();
    }
}
