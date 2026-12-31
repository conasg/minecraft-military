package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.mc.AbmBatteryBlockEntity;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import java.util.List;
import net.minecraft.world.level.block.Blocks;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.radar.TargetCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.clearTheAir;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine integration tests for the air defense subsystem. */
public class AirDefenseGameTests {
    public void radarAcquiresAndGlowsATarget(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);

        // A hovering (unlaunched) missile in range, above the floor — matches the default MISSILE category.
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(20, 5, 6));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            boolean tracked = radar.tracks().stream().anyMatch(t -> t.id() == target.getId());
            if (!tracked) {
                throw assertFail("radar has not acquired the target yet");
            }
            if (target.isCurrentlyGlowing()) {
                throw assertFail("acquired target must not receive a through-wall glowing outline");
            }
        });
    }

    /** The master POWER switch (EMCON): a powered-down radar drops all tracks immediately. */
    public void radarPowerOffStopsTracking(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(20, 5, 6));

        helper.runAfterDelay(60, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar missing");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == target.getId())) {
                throw assertFail("radar should have acquired the target before power-off");
            }
            radar.applyConfig(false, radar.categoryMask()); // EMCON: power down
        });
        helper.runAfterDelay(80, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar missing");
            }
            if (!radar.tracks().isEmpty()) {
                throw assertFail("a powered-down radar should hold no tracks");
            }
            if (target.isCurrentlyGlowing()) {
                throw assertFail("a powered-down radar should not leave any glow outline");
            }
            helper.succeed();
        });
    }

    /** The target switches: a radar with the relevant category disabled doesn't lock onto it. */
    public void categoryMaskFiltersTracking(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        if (blockEntity(helper, radarRel) instanceof RadarBlockEntity radar) {
            radar.applyConfig(true, 0); // powered, but every target category switched off
        }
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(20, 5, 6));

        helper.runAfterDelay(60, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar missing");
            }
            if (radar.tracks().stream().anyMatch(t -> t.id() == target.getId())) {
                throw assertFail("a radar with no categories enabled must not track the missile");
            }
            helper.succeed();
        });
    }

    /** Persisted and client-synced radar controls use the same state contract. */
    public void radarControlStateRoundTripsAcrossDiskAndClientSync(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
            throw assertFail("radar block entity missing");
        }
        int mask = TargetCategory.DRONE.bit() | TargetCategory.AIRCRAFT.bit();
        radar.applyConfig(false, mask);
        radar.setIffCode("KESTREL");
        insertEnergy(radar, 4096);
        insertEnergy(radar, 225);

        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = radar.saveWithoutMetadata(registries);
        RadarBlockEntity diskCopy = new RadarBlockEntity(
                ModernWarfareRegistries.RADAR_BE, radar.getBlockPos(), radar.getBlockState());
        loadBlockEntity(diskCopy, saved, registries);

        RadarBlockEntity clientCopy = new RadarBlockEntity(
                ModernWarfareRegistries.RADAR_BE, radar.getBlockPos(), radar.getBlockState());
        loadBlockEntity(clientCopy, radar.getUpdateTag(registries), registries);

        assertRadarControlState(diskCopy, mask);
        assertRadarControlState(clientCopy, mask);
        helper.succeed();
    }

    private static void assertRadarControlState(RadarBlockEntity radar, int expectedMask) {
        if (radar.isActive() || radar.categoryMask() != expectedMask
                || !"KESTREL".equals(radar.iffCode()) || radar.energyStored() != 4321) {
            throw assertFail("radar control state did not round-trip");
        }
    }

    /** Changing target policy invalidates the old picture immediately, before another sweep tick. */
    public void categoryChangeDropsStaleTracksImmediately(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(20, 5, 6));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar missing");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == target.getId())) {
                throw assertFail("waiting for initial track");
            }
            radar.applyConfig(true, 0);
            if (!radar.tracks().isEmpty()) {
                throw assertFail("policy change left an actionable stale track");
            }
            if (target.isCurrentlyGlowing()) {
                throw assertFail("policy change left the old target painted");
            }
        });
    }

    /** One radar going dark must not disturb tracks held by a second sensor, and neither paints a wall-hack glow. */
    public void radarGlowIsSharedAcrossSensors(GameTestHelper helper) {
        BlockPos radarARel = new BlockPos(4, 1, 5);
        BlockPos radarBRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarARel, ModernWarfareRegistries.RADAR);
        helper.setBlock(radarBRel, ModernWarfareRegistries.RADAR);
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(20, 5, 6));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarARel) instanceof RadarBlockEntity radarA)
                    || !(blockEntity(helper, radarBRel) instanceof RadarBlockEntity radarB)) {
                throw assertFail("radars missing");
            }
            boolean trackedByBoth = radarA.tracks().stream().anyMatch(t -> t.id() == target.getId())
                    && radarB.tracks().stream().anyMatch(t -> t.id() == target.getId());
            if (!trackedByBoth) {
                throw assertFail("waiting for both radars to acquire the target");
            }
            radarA.applyConfig(false, radarA.categoryMask());
            if (radarB.tracks().stream().noneMatch(t -> t.id() == target.getId())) {
                throw assertFail("one radar going dark must not clear another radar's track");
            }
            if (target.isCurrentlyGlowing()) {
                throw assertFail("detected threats must not glow through walls");
            }
            radarB.applyConfig(false, radarB.categoryMask());
            if (!radarB.tracks().isEmpty()) {
                throw assertFail("second radar should drop tracks in EMCON");
            }
        });
    }

    /** The radar reports its installation's aggregate ammo (loaded / capacity) for the console gauge. */
    public void radarReportsInstallationAmmo(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel);
        if (blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery) {
            loadRockets(battery, 3); // 3 of CAPACITY
        }

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            if (radar.ammoCapacity() != BatteryBlockEntity.CAPACITY) {
                throw assertFail("expected capacity " + BatteryBlockEntity.CAPACITY
                        + ", got " + radar.ammoCapacity());
            }
            if (radar.ammoLoaded() != 3) {
                throw assertFail("expected 3 loaded, got " + radar.ammoLoaded());
            }
        });
    }
    public void batteryInterceptsACruiseMissile(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();

        // The battery's interceptors must fly over the SAME synthetic ground as the threat — the test
        // arena's real heightmap sits above this injected scenario, so the world sampler would read the
        // interceptor as underground at launch. Production uses the real LevelTerrainSampler.
        // A radar wired to a battery through one cable segment; the battery resolves its radar over
        // the cable network each second.
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel);
        if (blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery) {
            battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(battery, BatteryBlockEntity.CAPACITY); // a full magazine
        }

        // An inbound cruise missile crossing the defended area at cruise altitude. It must spawn
        // INSIDE the arena's barrier encasement (the 48-wide structure is walled at x=48 and the
        // radar is line-of-sight gated): the flight path lies on the radar's own z-row, so its
        // bearing is a constant due-east that the 4 s sweep covers for only ~4 ticks per rotation —
        // a threat entering from outside the wall races that window and may never be acquired.
        // Its real target is far to the west — unreachable within the test window — so any removal
        // IS the interception, not a self-detonation at its own aimpoint. FlatTerrain keeps the
        // flight world-independent.
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(44, 6, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(-160, 2, 6)));
        CruiseMissileEntity threat = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        threat.setPos(spawn.x, spawn.y, spawn.z);
        threat.launch(target, demoConfig(), new MarkerWarhead(), new FlatTerrain(footY));
        level.addFreshEntity(threat);

        helper.succeedWhen(() -> {
            BlockEntity be = blockEntity(helper, batteryRel);
            if (!(be instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery block entity missing");
            }
            if (battery.launchCount() < 1) {
                throw assertFail("battery has not launched an interceptor yet");
            }
            if (battery.loadedCount() >= BatteryBlockEntity.CAPACITY) {
                throw assertFail("a launch should have consumed a rocket");
            }
            if (threat.isAlive()) {
                throw assertFail("threat acquired but not yet destroyed");
            }
        });
    }

    /** A battery with no rockets must track-but-hold-fire: detection without ammo never launches. */
    public void batteryOutOfAmmoHoldsFire(GameTestHelper helper) {
        clearTheAir(helper); // or a neighbour shoots the threat down, right onto the radar
        ServerLevel level = helper.getLevel();
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel); // deliberately NOT loaded
        if (blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery) {
            battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
        }

        // Spawned inside the barrier encasement so the LOS-gated sweep acquires it on its first
        // pass (see batteryInterceptsACruiseMissile) — the tick-100 assertion needs a track by then.
        Vec3 spawn = Vec3.atCenterOf(helper.absolutePos(new BlockPos(44, 6, 6)));
        Vec3 target = Vec3.atCenterOf(helper.absolutePos(new BlockPos(-160, 2, 6)));
        CruiseMissileEntity threat = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        threat.setPos(spawn.x, spawn.y, spawn.z);
        threat.launch(target, demoConfig(), new MarkerWarhead(), new FlatTerrain(footY));
        level.addFreshEntity(threat);

        // Give the radar plenty of time to acquire, then assert it tracked the threat yet never fired.
        helper.runAfterDelay(100, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == threat.getId())) {
                throw assertFail("radar should have tracked the threat by now");
            }
            if (!(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery block entity missing");
            }
            if (battery.launchCount() != 0) {
                throw assertFail("an empty battery must not launch");
            }
            helper.succeed();
        });
    }

    /** Two batteries sharing one radar must coordinate: one threat draws exactly one rocket, not two. */
    public void networkedBatteriesFireOneRocketPerThreat(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryARel = new BlockPos(4, 1, 8);
        BlockPos batteryBRel = new BlockPos(5, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryARel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(batteryBRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryARel);
        connectData(helper, radarRel, batteryBRel);
        if (blockEntity(helper, batteryARel) instanceof BatteryBlockEntity a) {
            a.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(a, BatteryBlockEntity.CAPACITY);
        }
        if (blockEntity(helper, batteryBRel) instanceof BatteryBlockEntity b) {
            b.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(b, BatteryBlockEntity.CAPACITY);
        }

        // Hovering, so the first rocket can always reach it in this small arena: a second launch then means
        // the batteries failed to coordinate, not that they rightly replaced a rocket that missed.
        CruiseMissileEntity threat = spawnHoverTarget(helper, new BlockPos(40, 6, 8));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, batteryARel) instanceof BatteryBlockEntity a)
                    || !(blockEntity(helper, batteryBRel) instanceof BatteryBlockEntity b)) {
                throw assertFail("battery block entity missing");
            }
            int total = a.launchCount() + b.launchCount();
            if (threat.isAlive()) {
                throw assertFail("threat not destroyed yet (launched " + total + ")");
            }
            if (total != 1) {
                throw assertFail("coordinated batteries should fire exactly one rocket, fired " + total);
            }
        });
    }

    /**
     * The configurable AIRCRAFT category: an entity whose type id matches the configured
     * patterns (here a floating armor stand standing in for a modded aircraft) is tracked;
     * an unlisted type at the same altitude is not.
     */
    public void configuredAircraftTypeIsTracked(GameTestHelper helper) {
        com.conasg.modernwarfare.mc.ModernWarfareConfig.aircraftTypesOverride =
                java.util.List.of("minecraft:armor_*");

        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);

        ServerLevel level = helper.getLevel();
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(20, 9, 6))); // well above the floor
        var aircraft = net.minecraft.world.entity.EntityTypes.ARMOR_STAND.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        aircraft.setPos(at.x, at.y, at.z);
        aircraft.setNoGravity(true);
        level.addFreshEntity(aircraft);
        var bystander = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        bystander.setPos(at.x, at.y, at.z + 4);
        bystander.setNoGravity(true);
        bystander.setNoAi(true);
        level.addFreshEntity(bystander);

        helper.runAfterDelay(100, () -> {
            try {
                if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                    throw assertFail("radar block entity missing");
                }
                if (radar.tracks().stream().noneMatch(t -> t.id() == aircraft.getId())) {
                    double ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            aircraft.getBlockX(), aircraft.getBlockZ());
                    throw assertFail("the configured aircraft type should be tracked"
                            + " [alive=" + aircraft.isAlive()
                            + " matches=" + com.conasg.modernwarfare.mc.radar.TargetCategory.AIRCRAFT.matches(aircraft)
                            + " y=" + aircraft.getY() + " ground=" + ground
                            + " tracks=" + radar.tracks().size() + "]");
                }
                if (radar.tracks().stream().anyMatch(t -> t.id() == bystander.getId())) {
                    throw assertFail("an unlisted type must not be tracked as aircraft");
                }
                helper.succeed();
            } finally {
                com.conasg.modernwarfare.mc.ModernWarfareConfig.aircraftTypesOverride = null;
            }
        });
    }

    /**
     * Iron Dome distribution: of two ready batteries on one installation, the one closer to the
     * threat (shorter intercept solution) takes the shot; the farther one holds.
     */
    public void bestPositionedBatteryTakesTheShot(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos farRel = new BlockPos(4, 1, 8);
        BlockPos nearRel = new BlockPos(14, 1, 8); // 10 blocks closer to the threat
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(farRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(nearRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, farRel);
        connectData(helper, farRel, nearRel);
        if (blockEntity(helper, farRel) instanceof BatteryBlockEntity far) {
            far.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(far, BatteryBlockEntity.CAPACITY);
        }
        if (blockEntity(helper, nearRel) instanceof BatteryBlockEntity near) {
            near.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(near, BatteryBlockEntity.CAPACITY);
        }

        CruiseMissileEntity threat = spawnHoverTarget(helper, new BlockPos(30, 5, 8));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, farRel) instanceof BatteryBlockEntity far)
                    || !(blockEntity(helper, nearRel) instanceof BatteryBlockEntity near)) {
                throw assertFail("battery block entity missing");
            }
            if (threat.isAlive()) {
                throw assertFail("threat not destroyed yet");
            }
            if (near.launchCount() != 1 || far.launchCount() != 0) {
                throw assertFail("the closer battery should take the shot (near="
                        + near.launchCount() + ", far=" + far.launchCount() + ")");
            }
        });
    }

    /** With a block over the nearer battery, the other one fires at once, and does not leave the shot to one that cannot fire. */
    public void coveredBatteryLeavesTheShot(GameTestHelper helper) {
        coveredBatteryLeavesTheShot(helper, false);
    }

    /** The same when an operator picks a target and leaves the choice of battery to the monitor. */
    public void operatorIsGivenAFreeBattery(GameTestHelper helper) {
        coveredBatteryLeavesTheShot(helper, true);
    }

    private static void coveredBatteryLeavesTheShot(GameTestHelper helper, boolean byHand) {
        BlockPos panelRel = new BlockPos(4, 1, 5);
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos farRel = new BlockPos(4, 1, 8);
        BlockPos nearRel = new BlockPos(14, 1, 8);
        helper.setBlock(panelRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(farRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(nearRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(nearRel.above(4), Blocks.STONE);
        connectData(helper, radarRel, farRel);
        connectData(helper, farRel, nearRel);
        PanelBlockEntity panel = (PanelBlockEntity) blockEntity(helper, panelRel);
        RadarBlockEntity radar = (RadarBlockEntity) blockEntity(helper, radarRel);
        BatteryBlockEntity far = (BatteryBlockEntity) blockEntity(helper, farRel);
        BatteryBlockEntity near = (BatteryBlockEntity) blockEntity(helper, nearRel);
        for (BatteryBlockEntity battery : List.of(far, near)) {
            battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(new BlockPos(0, 2, 0)).getY()));
            loadRockets(battery, BatteryBlockEntity.CAPACITY);
        }
        panel.relinkRadar();
        if (byHand) {
            panel.applyDoctrineToAll(FireDoctrine.TIGHT, LayerMode.AUTO, LayerMode.AUTO);
        }
        CruiseMissileEntity threat = spawnHoverTarget(helper, new BlockPos(30, 5, 8));
        long[] seen = {-1};
        helper.onEachTick(() -> {
            if (seen[0] < 0 && far.linkedRadar() != null && near.linkedRadar() != null
                    && radar.tracks().stream().anyMatch(track -> track.id() == threat.getId())) {
                seen[0] = helper.getTick();
                if (byHand) {
                    panel.engageTrack(helper.getLevel(), threat.getId(), null);
                }
            }
        });
        helper.succeedWhen(() -> {
            if (far.launchCount() == 0) {
                throw assertFail(seen[0] >= 0 && helper.getTick() - seen[0] > 20 ? "the battery with nothing over it should have fired by now" : "waiting for the radar");
            }
            if (near.launchCount() != 0 || helper.getTick() - seen[0] > 20) {
                throw assertFail("the free battery should fire at once, not after " + (helper.getTick() - seen[0]) + " ticks");
            }
            threat.discard();
        });
    }

    /**
     * The long-range array stares down its boresight: a contact in the 120° sector out of its
     * face is tracked; a contact behind it never is.
     */
    public void arrayRadarSeesOnlyItsSector(GameTestHelper helper) {
        BlockPos arrayRel = new BlockPos(24, 1, 6);
        helper.setBlock(arrayRel, ModernWarfareRegistries.RADAR_ARRAY.defaultBlockState()
                .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING,
                        net.minecraft.core.Direction.EAST)); // boresight +x

        CruiseMissileEntity inSector = spawnHoverTarget(helper, new BlockPos(40, 5, 6)); // due east
        CruiseMissileEntity behind = spawnHoverTarget(helper, new BlockPos(8, 5, 6));    // due west

        helper.runAfterDelay(80, () -> {
            if (!(blockEntity(helper, arrayRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("array radar block entity missing");
            }
            if (radar.range() != 768) {
                throw assertFail("array should carry the long-range spec, got " + radar.range());
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == inSector.getId())) {
                throw assertFail("in-sector contact should be tracked");
            }
            if (radar.tracks().stream().anyMatch(t -> t.id() == behind.getId())) {
                throw assertFail("a staring array must be blind behind its face");
            }
            helper.succeed();
        });
    }

    /**
     * Track fusion: a battery wired to several radars engages from any of their pictures. The
     * near radar is dark (the hilltop-radar scenario: the central dish can't see the contact),
     * so only the far dish holds the track — the battery must still fire.
     */
    public void fusedRadarsExtendTheBatterysEyes(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos nearRadarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 8);
        BlockPos farRadarRel = new BlockPos(8, 1, 8);
        helper.setBlock(nearRadarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(farRadarRel, ModernWarfareRegistries.RADAR);
        connectData(helper, nearRadarRel, batteryRel);
        connectData(helper, batteryRel, farRadarRel);

        if (blockEntity(helper, nearRadarRel) instanceof RadarBlockEntity near) {
            near.applyConfig(false, near.categoryMask()); // the near dish is dark — it sees nothing
        }
        if (blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery) {
            battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(battery, BatteryBlockEntity.CAPACITY);
        }
        CruiseMissileEntity threat = spawnHoverTarget(helper, new BlockPos(20, 5, 8));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery block entity missing");
            }
            if (battery.linkedRadars().size() != 2) {
                throw assertFail("battery should wire to BOTH radars, got "
                        + battery.linkedRadars().size());
            }
            if (battery.launchCount() < 1) {
                throw assertFail("battery should engage from the far radar's track");
            }
            if (threat.isAlive()) {
                throw assertFail("threat engaged but not yet destroyed");
            }
        });
    }

    /**
     * IFF: a contact squawking the installation's code is tracked (scope awareness) but never
     * engaged — and isn't painted with the hostile glow.
     */
    public void iffFriendlyIsTrackedButNotEngaged(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel);
        if (blockEntity(helper, radarRel) instanceof RadarBlockEntity radar) {
            radar.setIffCode("BLUFOR");
        }
        if (blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery) {
            loadRockets(battery, BatteryBlockEntity.CAPACITY);
        }

        CruiseMissileEntity friendly = spawnHoverTarget(helper, new BlockPos(20, 5, 6));
        friendly.setIffCode("BLUFOR"); // squawks the right code

        helper.runAfterDelay(100, () -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)
                    || !(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("radar/battery block entity missing");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == friendly.getId())) {
                throw assertFail("a friendly should still be TRACKED (scope awareness)");
            }
            if (!radar.isFriendly(friendly.getId())) {
                throw assertFail("the matching code should interrogate as friendly");
            }
            if (battery.launchCount() != 0) {
                throw assertFail("the battery must hold fire on a friendly");
            }
            if (friendly.isCurrentlyGlowing()) {
                throw assertFail("friendlies should not be painted with the hostile glow");
            }
            helper.succeed();
        });
    }

    /** IFF: the wrong code is no code — an enemy squawking their own code is engaged normally. */
    public void iffWrongCodeIsEngaged(GameTestHelper helper) {
        double footY = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 8);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        connectData(helper, radarRel, batteryRel);
        if (blockEntity(helper, radarRel) instanceof RadarBlockEntity radar) {
            radar.setIffCode("BLUFOR");
        }
        if (blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery) {
            battery.setInterceptorTerrainForTesting(new FlatTerrain(footY));
            loadRockets(battery, BatteryBlockEntity.CAPACITY);
        }

        CruiseMissileEntity intruder = spawnHoverTarget(helper, new BlockPos(20, 5, 6));
        intruder.setIffCode("REDFOR"); // the enemy's code — interrogation gets no valid answer

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, batteryRel) instanceof BatteryBlockEntity battery)) {
                throw assertFail("battery block entity missing");
            }
            if (battery.launchCount() < 1) {
                throw assertFail("a wrong-code contact must be engaged");
            }
        });
    }

    /** The radar tracks a virtual midcourse contact — no entity exists, the picture comes from the manager. */
    public void radarSeesAVirtualBallisticContact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);

        Vec3 overhead = Vec3.atCenterOf(helper.absolutePos(new BlockPos(20, 8, 6)));
        // Near-weightless config: the contact hangs in the radar's airspace for the whole test,
        // far above its (deep-below) handoff band, so it stays virtual throughout.
        BallisticConfig config = BallisticConfig.builder()
                .gravity(0.5).dragCoeff(0).burnTime(0).maxFlightTime(600).reentryHandoff(5)
                .minWorldY(-4096).build();
        BallisticMissile flight = new BallisticMissile(config, new MarkerWarhead(),
                (x, z) -> -2048, corePos(overhead).add(0, -2000, 0), 0, 0,
                new com.conasg.modernwarfare.core.MissileState(corePos(overhead),
                        new com.conasg.modernwarfare.core.math.Vec3(0.5, 0, 0)),
                10.0);

        BallisticFlightManager manager = BallisticFlightManager.get(level);
        int missionId = manager.register("");
        manager.adopt(missionId, flight, ModernWarfareRegistries.BALLISTIC_HE, null, "");

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            boolean tracked = radar.tracks().stream().anyMatch(t -> t.id() == missionId);
            if (!tracked) {
                throw assertFail("radar has not acquired the virtual contact yet");
            }
            manager.complete(missionId); // cleanup: don't leave the mission coasting after the test
        });
    }

    /**
     * The panel is a fused installation display: with a short dish (dark, EMCON) and a medium dish
     * on one run, the scope scales to the best operational radar and shows contacts the nearest
     * (dark) dish can't see. This is the "deleted a radar and the range jumped" fix — the picture
     * no longer depends on which dish happens to be closest along the cable.
     */
    public void panelFusesTheInstallationPicture(GameTestHelper helper) {
        BlockPos panelRel = new BlockPos(4, 1, 4);
        BlockPos shortRel = new BlockPos(4, 1, 6);   // nearest by cable: the short (160) dish
        BlockPos mediumRel = new BlockPos(7, 1, 6);  // further out: the medium (384) dish
        helper.setBlock(panelRel, ModernWarfareRegistries.PANEL);
        helper.setBlock(shortRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(mediumRel, ModernWarfareRegistries.RADAR_MEDIUM);
        connectData(helper, panelRel, shortRel);
        connectData(helper, panelRel, mediumRel);

        // The nearest dish is dark (EMCON) — only the medium holds the picture.
        if (blockEntity(helper, shortRel) instanceof RadarBlockEntity shortRadar) {
            shortRadar.applyConfig(false, shortRadar.categoryMask());
        }
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(24, 5, 6));

        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, panelRel) instanceof PanelBlockEntity panel)) {
                throw assertFail("panel block entity missing");
            }
            assertFusedPanelSnapshot(panel, target.getId());

            var registries = helper.getLevel().registryAccess();
            PanelBlockEntity diskCopy = new PanelBlockEntity(panel.getBlockPos(), panel.getBlockState());
            loadBlockEntity(diskCopy, panel.saveWithoutMetadata(registries), registries);
            assertFusedPanelSnapshot(diskCopy, target.getId());

            PanelBlockEntity clientCopy = new PanelBlockEntity(panel.getBlockPos(), panel.getBlockState());
            loadBlockEntity(clientCopy, panel.getUpdateTag(registries), registries);
            assertFusedPanelSnapshot(clientCopy, target.getId());
        });
    }

    private static void assertFusedPanelSnapshot(PanelBlockEntity panel, int targetId) {
        if (panel.radarCount() != 2) {
            throw assertFail("panel should be wired to both radars, has " + panel.radarCount());
        }
        if (!panel.anyOperational() || Math.abs(panel.displayRange() - 384.0) > 0.5) {
            throw assertFail("display range should be the best operational radar (384), got "
                    + panel.displayRange());
        }
        if (panel.scopeBlips().stream().noneMatch(blip -> blip.id() == targetId)) {
            throw assertFail("the medium dish's contact should be on the fused picture");
        }
    }

    /** A transponder-stamped drone reads friendly: tracked on the scope, never engaged. */
    public void stampedDroneIsTrackedButFriendly(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        if (blockEntity(helper, radarRel) instanceof RadarBlockEntity radar) {
            radar.setIffCode("KESTREL");
        }
        DroneEntity drone = pilotedDrone(helper, new BlockPos(20, 6, 6));
        drone.setIffCode("KESTREL");
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == drone.getId())) {
                throw assertFail("friendly drone should still be TRACKED");
            }
            if (!radar.isFriendly(drone.getId())) {
                throw assertFail("matching squawk should read friendly");
            }
        });
    }

    /** Drones are a radar category: small signature, but tracked once inside the scaled envelope. */
    public void radarTracksAFlyingDrone(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        DroneEntity drone = pilotedDrone(helper, new BlockPos(20, 6, 6));
        helper.onEachTick(() -> drone.acceptInputs(
                new com.conasg.modernwarfare.core.drone.DroneInputs(0, 0, 0, 0), 0));
        helper.succeedWhen(() -> {
            if (!(blockEntity(helper, radarRel) instanceof RadarBlockEntity radar)) {
                throw assertFail("radar block entity missing");
            }
            if (radar.tracks().stream().noneMatch(t -> t.id() == drone.getId())) {
                throw assertFail("the flying drone should be tracked");
            }
        });
    }

    /**
     * The ABM tier: a battery engaging a MISSION track — a virtual midcourse arc with no entity
     * anywhere — via the accelerating-target lead solve. The plain SAM battery beside it (which
     * can only resolve entity tracks) must hold its fire; the ABM kill closes the mission.
     */
    public void abmBatteryKillsAVirtualBallisticArc(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos abmRel = new BlockPos(4, 1, 7);
        BlockPos samRel = new BlockPos(4, 1, 5);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(abmRel, ModernWarfareRegistries.ABM_BATTERY);
        helper.setBlock(samRel, ModernWarfareRegistries.BATTERY);
        if (!(blockEntity(helper, abmRel) instanceof AbmBatteryBlockEntity abm)
                || !(blockEntity(helper, samRel) instanceof BatteryBlockEntity sam)) {
            throw assertFail("battery block entities missing");
        }
        FlatTerrain terrain = new FlatTerrain(helper.absolutePos(new BlockPos(0, 2, 0)).getY());
        abm.setInterceptorTerrainForTesting(terrain);
        sam.setInterceptorTerrainForTesting(terrain);
        abm.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.ABM_ROCKET_ITEM));
        loadRockets(sam, 2);

        // A slow-falling virtual arc overhead — high enough to stay airborne through the engagement.
        Vec3 overhead = Vec3.atCenterOf(helper.absolutePos(new BlockPos(24, 40, 6)));
        BallisticConfig config = BallisticConfig.builder()
                .gravity(2.0).dragCoeff(0).burnTime(0).maxFlightTime(600).reentryHandoff(5)
                .minWorldY(-4096).build();
        BallisticMissile flight = new BallisticMissile(config, new MarkerWarhead(),
                (x, z) -> -2048, corePos(overhead).add(0, -3000, 0), 0, 0,
                new com.conasg.modernwarfare.core.MissileState(corePos(overhead),
                        new com.conasg.modernwarfare.core.math.Vec3(2.0, 0, 0)),
                10.0);
        BallisticFlightManager manager = BallisticFlightManager.get(level);
        int missionId = manager.register("");
        manager.adopt(missionId, flight, ModernWarfareRegistries.BALLISTIC_HE, null, "");

        boolean[] sawAbm = new boolean[1];
        helper.succeedWhen(() -> {
            for (CruiseMissileEntity missile : level.getEntitiesOfClass(CruiseMissileEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(abmRel)).inflate(128.0),
                    m -> m.interceptMissionId() == missionId)) {
                sawAbm[0] |= missile.isAntiBallistic();
            }
            if (sam.launchCount() != 0) {
                throw assertFail("the SAM battery must not engage a mission track");
            }
            if (abm.launchCount() < 1) {
                throw assertFail("ABM battery has not fired yet");
            }
            if (manager.isLive(missionId)) {
                throw assertFail("mission still live — interceptor en route");
            }
            if (!sawAbm[0]) {
                throw assertFail("the ABM battery's interceptor should be shown as an ABM");
            }
        });
    }

    private record Site(RadarBlockEntity radar, BatteryBlockEntity battery, CiwsBlockEntity gun) {
    }

    /** A radar with a loaded battery and a loaded gun. */
    private static Site placeSite(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 7);
        BlockPos gunRel = new BlockPos(4, 1, 5);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        helper.setBlock(gunRel, ModernWarfareRegistries.CIWS);
        Site site = new Site((RadarBlockEntity) blockEntity(helper, radarRel),
                (BatteryBlockEntity) blockEntity(helper, batteryRel), (CiwsBlockEntity) blockEntity(helper, gunRel));
        loadRockets(site.battery, 2);
        site.battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(BlockPos.ZERO).getY()));
        site.gun.loadDrum(CiwsBlockEntity.DRUM_ROUNDS);
        site.battery.relinkRadar();
        site.gun.relinkRadar();
        return site;
    }

    /** A drone in the gun's reach is the gun's job. In a batch of its own, clear of other tests' cruise missiles. */
    public void gunsTakeTheDroneAndSaveTheRocket(GameTestHelper helper) {
        Site site = placeSite(helper);
        DroneEntity drone = pilotedDrone(helper, new BlockPos(18, 8, 7));
        helper.succeedWhen(() -> {
            if (site.battery.launchCount() > 0) {
                throw assertFail("a rocket was spent on a drone the gun could reach");
            }
            if (drone.isAlive() && !drone.isCrippled()) {
                throw assertFail("the gun should bring the drone down");
            }
        });
    }

    /** The operator can switch the saving off, and the setting survives a reload. */
    public void operatorCanHaveEveryWeaponFire(GameTestHelper helper) {
        Site site = placeSite(helper);
        BlockPos monitorRel = new BlockPos(3, 1, 6);
        helper.setBlock(monitorRel, ModernWarfareRegistries.PANEL);
        PanelBlockEntity monitor = (PanelBlockEntity) blockEntity(helper, monitorRel);
        monitor.relinkRadar();
        monitor.setWeaponPriority(helper.getLevel(), WeaponPriority.ALL);
        if (site.radar.weaponPriority() != WeaponPriority.ALL || monitor.weaponPriority() != WeaponPriority.ALL) {
            throw assertFail("the monitor's setting should reach the radar");
        }
        var saved = site.radar.saveWithoutMetadata(helper.getLevel().registryAccess());
        site.radar.setWeaponPriority(WeaponPriority.SMART);
        loadBlockEntity(site.radar, saved, helper.getLevel().registryAccess());
        if (site.radar.weaponPriority() != WeaponPriority.ALL) {
            throw assertFail("the setting should be saved");
        }
        pilotedDrone(helper, new BlockPos(18, 8, 7));
        helper.succeedWhen(() -> {
            if (site.battery.launchCount() == 0) {
                throw assertFail("with every weapon free the battery should fire too");
            }
        });
    }

    /** A cruise missile is worth a rocket, gun or no gun. */
    public void bigThreatsStillGetARocket(GameTestHelper helper) {
        Site site = placeSite(helper);
        spawnHoverTarget(helper, new BlockPos(24, 8, 6));
        helper.succeedWhen(() -> {
            if (site.battery.launchCount() == 0) {
                throw assertFail("waiting for the battery to fire");
            }
        });
    }

    /** Chaff works for whoever is flying beside it. In a batch of its own, as the clouds drift. */
    public void chaffProtectsAnyAircraft(GameTestHelper helper) {
        BlockPos radarRel = new BlockPos(4, 1, 6);
        BlockPos batteryRel = new BlockPos(4, 1, 7);
        helper.setBlock(radarRel, ModernWarfareRegistries.RADAR);
        helper.setBlock(batteryRel, ModernWarfareRegistries.BATTERY);
        BatteryBlockEntity battery = (BatteryBlockEntity) blockEntity(helper, batteryRel);
        loadRockets(battery, 1);
        battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(BlockPos.ZERO).getY()));
        battery.relinkRadar();
        CruiseMissileEntity target = spawnHoverTarget(helper, new BlockPos(30, 14, 6));
        helper.onEachTick(() -> {
            if (target.isAlive()) {
                for (int i = 0; i < 4; i++) {
                    ChaffDecoyManager.deployBurst(helper.getLevel(), target.position(), target.getDeltaMovement());
                }
            }
        });
        helper.succeedWhen(() -> {
            if (battery.launchCount() == 0 || !battery.engagedTargetIds().isEmpty()) {
                throw assertFail("waiting for the rocket to finish");
            }
            if (!target.isAlive() || target.isCrippled()) {
                throw assertFail("the chaff should have drawn the rocket away");
            }
        });
    }
}
