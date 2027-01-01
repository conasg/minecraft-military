package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.sensing.FarShape;
import com.conasg.modernwarfare.core.sensing.GroundLight;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.QuietFlights;
import com.conasg.modernwarfare.mc.airfield.RunwayLightBlock;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FarFlights;
import com.conasg.modernwarfare.mc.flight.FarFlightsPayload;
import com.conasg.modernwarfare.mc.flight.FarLights;
import com.conasg.modernwarfare.mc.flight.FarLightsPayload;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.network.ChangedLandPayload;
import com.conasg.overpressure.mc.world.LandNews;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.connectedPlayer;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.loadRockets;

/** Missiles on their way over land where nobody is, far from the arenas and from each other. */
final class QuietFlightGameTests {

    private static final double FAR = 1500;

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static int ground(ServerLevel level, double x, double z) {
        BlockPos at = BlockPos.containing(x, 0, z);
        level.getChunk(at);
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
    }

    /**
     * Tests run minutes of the game in a second, but land takes as long to make as ever. Without this a missile on its way over
     * land that nobody has been to stands still until the test is over. A real server finishes land in what is left of each
     * tick, so this does too.
     */
    private static void leaveTimeForLand(ServerLevel level, CruiseMissileEntity missile, int milliseconds) {
        long until = System.nanoTime() + milliseconds * 1_000_000L;
        while (!missileIsOver(missile) && System.nanoTime() < until) {
            if (!level.getChunkSource().pollTask()) {
                LockSupport.parkNanos(100_000);
            }
        }
    }

    /** The world is kept from one run to the next, so what a failed one built still stands. */
    private static void removeLeftovers(ServerLevel level, double x, double z) {
        BlockPos top = BlockPos.containing(x, ground(level, x, z) - 1, z);
        while (level.getBlockEntity(top) != null) {
            level.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState());
            top = top.below();
        }
    }

    /** One that flies to the east. */
    private static CruiseMissileEntity launch(ServerLevel level, double x, double z) {
        return launch(level, x, z, new MarkerWarhead());
    }

    private static CruiseMissileEntity launch(ServerLevel level, double x, double z, Warhead warhead) {
        FlightChunkTickets.prewarmMissileLaunch(level, ChunkPos.containing(BlockPos.containing(x, 0, z)), 4);
        CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        missile.setPos(x, ground(level, x, z) + 1, z);
        missile.launch(new Vec3(x + FAR, ground(level, x + FAR, z), z), CruiseMissileItem.STORM_SHADOW_CONFIG, warhead);
        level.addFreshEntity(missile);
        return missile;
    }

    private static boolean isLoaded(ServerLevel level, double x, double z) {
        return level.getChunkSource().getChunkNow((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4) != null;
    }

    public void needsNoLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double x = 40_000;
        double z = 40_000;
        CruiseMissileEntity missile = launch(level, x, z);
        boolean[] was = new boolean[2];
        helper.onEachTick(() -> {
            was[0] |= QuietFlights.isAway(level, missile.getId());
            was[1] |= isLoaded(level, x + FAR * 0.55, z);
        });
        helper.succeedWhen(() -> {
            check(missile.flightStatus() != FlightStatus.FLYING, "still flying at " + missile.position() + ", away " + QuietFlights.isAway(level, missile.getId()) + ", removed " + missile.isRemoved()
                    + ", ticking " + level.isPositionEntityTicking(missile.blockPosition()) + ", was away " + was[0]);
            check(missile.flightStatus() == FlightStatus.HIT, "it should hit, not " + missile.flightStatus());
            check(was[0], "it should have been out of the world for a while");
            check(!was[1], "nobody needed the land half way");
        });
    }

    /** All the land that a nuclear blast reaches has to be there when it goes off. */
    public void nukeFindsItsLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double x = 40_000;
        double clean = 120_000;
        while (ground(level, x + FAR, clean) != ground(level, x, clean)) { // the crater of the last run
            clean += 1000;
        }
        double z = clean;
        Warhead warhead = WarheadKind.NUCLEAR.createWarhead(WarheadKind.AirframeKind.CRUISE);
        CruiseMissileEntity missile = launch(level, x, z, warhead);
        // The world is kept from one run to the next, crater and all, so look for something put there anew
        BlockPos wall = BlockPos.containing(x + FAR + 12, ground(level, x + FAR + 12, z), z);
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        int reach = Math.min(180, (int) FlightChunkTickets.expectedBlastRadiusBlocks(warhead));
        boolean[] away = new boolean[1];
        int[] missing = {-1};
        helper.onEachTick(() -> {
            leaveTimeForLand(level, missile, 50); // what a real tick lasts, as a slow computer needs all of it
            away[0] |= QuietFlights.isAway(level, missile.getId());
            if (missing[0] < 0 && missileIsOver(missile)) {
                missing[0] = 0;
                for (int dx = -reach; dx <= reach; dx += 16) {
                    for (int dz = -reach; dz <= reach; dz += 16) {
                        if (dx * dx + dz * dz <= reach * reach && !isLoaded(level, x + FAR + dx, z + dz)) {
                            missing[0]++;
                        }
                    }
                }
            }
        });
        helper.succeedWhen(() -> {
            check(missing[0] >= 0, "still flying");
            check(away[0], "it should have been out of the world for a while");
            check(missile.flightStatus() == FlightStatus.HIT, "it should hit, not " + missile.flightStatus());
            check(missing[0] == 0, missing[0] + " chunks within " + reach + " blocks were missing");
            // Not whether there is air: ash may have settled in its place
            check(!level.getBlockState(wall).is(Blocks.STONE), "waiting for the blast");
        });
    }

    public void isThereForAJet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double z = 60_000;
        CruiseMissileEntity missile = launch(level, 40_000, z);
        double view = level.getServer().getPlayerList().getViewDistance() * 16;
        VehicleEntity[] jet = new VehicleEntity[1];
        Vec3[] from = new Vec3[1];
        ServerPlayer pilot = connectedPlayer(helper);
        double[] nearest = {Double.POSITIVE_INFINITY};
        String[] wrong = new String[1];
        helper.onEachTick(() -> {
            Vec3 at = missile.position();
            if (from[0] == null && QuietFlights.isAway(level, missile.getId())) {
                // It comes from ahead and a little to the side, right at it
                from[0] = at.add(1000, 60, 350);
                pilot.setPos(from[0]);
                level.getChunkSource().move(pilot);
            }
            if (jet[0] == null && from[0] != null && level.isPositionEntityTicking(BlockPos.containing(from[0]))) {
                VehicleEntity plane = VehicleEntity.create(level, Vehicles.GRIPEN);
                if (plane == null) {
                    throw assertFail("there should be such a plane");
                }
                plane.fillUp();
                plane.park(from[0], 0);
                level.addFreshEntity(plane);
                check(pilot.startRiding(plane, true, true), "there is room");
                jet[0] = plane;
            }
            if (jet[0] != null && !missileIsOver(missile)) {
                Vec3 to = at.subtract(jet[0].position()).multiply(1, 0, 1);
                Vec3 way = to.normalize().scale(4);
                Vec3 next = jet[0].position().add(way);
                jet[0].driveTo(pilot, new VehicleState(new com.conasg.modernwarfare.core.math.Vec3(next.x, next.y, next.z),
                        VehicleState.facing(Math.toDegrees(Math.atan2(way.x, way.z))), new com.conasg.modernwarfare.core.math.Vec3(way.x * 20, 0, way.z * 20),
                        com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0.8));
                level.getChunkSource().move(pilot);
                nearest[0] = Math.min(nearest[0], to.length());
                if (to.length() < view + 16 && (missile.isRemoved() || QuietFlights.isAway(level, missile.getId())) && wrong[0] == null) {
                    wrong[0] = "a pilot " + (int) to.length() + " blocks away should see it";
                }
            }
        });
        helper.succeedWhen(() -> {
            check(nearest[0] < 120 || missileIsOver(missile), "waiting for the jet, " + (int) nearest[0]);
            boolean seated = pilot.isPassenger();
            pilot.stopRiding();
            if (jet[0] != null) {
                jet[0].discard();
            }
            missile.discard();
            level.getServer().getPlayerList().remove(pilot);
            check(wrong[0] == null, String.valueOf(wrong[0]));
            check(nearest[0] < 120, "the jet never got there: " + nearest[0] + ", missile " + missile.flightStatus() + missile.position() + ", jet " + (jet[0] == null ? "none" : jet[0].position() + " " + jet[0].damage().isWreck() + seated));
        });
    }

    private static boolean missileIsOver(CruiseMissileEntity missile) {
        return missile.flightStatus() != FlightStatus.FLYING;
    }

    /** Nothing is loaded for it, and nobody hears of what they could not see. */
    public void isSeenFromAfar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double x = 40_000;
        double z = 140_000;
        CruiseMissileEntity missile = launch(level, x, z);
        BlockPos stand = new BlockPos((int) (x + FAR / 2), 200, (int) z + 900);
        ServerPlayer near = connectedPlayer(helper);
        ServerPlayer farther = connectedPlayer(helper);
        ServerPlayer beside = connectedPlayer(helper);
        ServerPlayer behindAWall = connectedPlayer(helper);
        String[] wrong = new String[1];
        helper.onEachTick(() -> {
            if (wrong[0] != null || !QuietFlights.isAway(level, missile.getId()) || isLoaded(level, missile.getX(), missile.getZ())) {
                return;
            }
            FarShape seen = sees(level, near, Vec3.atCenterOf(stand), missile);
            FarShape seenFarther = sees(level, farther, Vec3.atCenterOf(stand).add(0, 0, 3000), missile);
            int sight = level.getServer().getPlayerList().getViewDistance() * 16;
            FarShape seenBeside = sees(level, beside, missile.position().add(0, 0, sight * 0.4), missile);
            boolean loaded = isLoaded(level, missile.getX(), missile.getZ()); // before the wall, whose land may bring other land with it
            level.getChunk(stand);
            for (BlockPos wall : BlockPos.betweenClosed(stand.offset(-20, -10, -3), stand.offset(20, 25, -3))) {
                level.setBlock(wall, Blocks.STONE.defaultBlockState(), 2);
            }
            FarShape hidden = sees(level, behindAWall, Vec3.atCenterOf(stand), missile);
            wrong[0] = seen != FarShape.CRUISE ? "from 900 blocks it should be seen, not " + seen
                    : loaded ? "no land should be loaded for that"
                    : seenFarther != null ? "nobody sees so small a thing from 3900 blocks"
                    : seenBeside != null ? "from this close the game shows the real one, which it does up to " + sight
                    : hidden != null ? "a wall should hide it" : "";
            for (BlockPos wall : BlockPos.betweenClosed(stand.offset(-20, -10, -3), stand.offset(20, 25, -3))) {
                level.setBlock(wall, Blocks.AIR.defaultBlockState(), 2);
            }
        });
        helper.succeedWhen(() -> {
            check(wrong[0] != null, "waiting for it to be over land that is not loaded");
            check(wrong[0].isEmpty(), wrong[0]);
        });
    }

    /** What a player who stands there for a moment is told of a missile. */
    @Nullable
    private static FarShape sees(ServerLevel level, ServerPlayer player, Vec3 from, CruiseMissileEntity missile) {
        Vec3 before = player.position();
        player.setPos(from);
        FarShape seen = FarFlights.seenBy(level, player).stream().filter(one -> one.id() == missile.getId()).map(FarFlightsPayload.Far::shape).findFirst().orElse(null);
        player.setPos(before);
        return seen;
    }

    /** A lorry is nothing to see from a thousand blocks away, until it burns. */
    public void fireIsSeenFromAfar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VehicleEntity truck = new VehicleEntity(ModernWarfareRegistries.UTILITY_TRUCK, level, Vehicles.UTILITY_TRUCK);
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 6))), 0.0f);
        level.addFreshEntity(truck);
        ServerPlayer player = connectedPlayer(helper);
        Vec3 hill = truck.position().add(0, 1000, 50); // steep, as the walls of the arena hide it from the side
        helper.startSequence().thenExecuteAfter(5, () -> {
            check(seesVehicle(level, player, hill, truck) == null, "nobody makes out a parked lorry from there");
            truck.hurtServer(level, level.damageSources().lava(), 1000);
            check(truck.damage().isWreck() && truck.damage().isBurning(), "it should burn, not be at " + truck.damage().health());
        }).thenExecuteAfter(2, () -> {
            check(seesVehicle(level, player, hill, truck) == FarShape.WRECK, "the fire shows, not " + seesVehicle(level, player, hill, truck));
            int sight = level.getServer().getPlayerList().getViewDistance() * 16;
            check(seesVehicle(level, player, truck.position().add(0, 0, sight * 0.4), truck) == null, "from close by the game shows it");
            truck.discard();
        }).thenSucceed();
    }

    @Nullable
    private static FarShape seesVehicle(ServerLevel level, ServerPlayer player, Vec3 from, VehicleEntity vehicle) {
        Vec3 before = player.position();
        player.setPos(from);
        FarShape seen = FarFlights.seenBy(level, player).stream().filter(one -> one.id() == vehicle.getId()).map(FarFlightsPayload.Far::shape).findFirst().orElse(null);
        player.setPos(before);
        return seen;
    }

    /** Somebody far away who watches a camera sees what the camera sees. */
    public void cameraSeesFireFromAfar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VehicleEntity truck = new VehicleEntity(ModernWarfareRegistries.UTILITY_TRUCK, level, Vehicles.UTILITY_TRUCK);
        truck.park(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 1, 6))), 0.0f);
        level.addFreshEntity(truck);
        ServerPlayer player = connectedPlayer(helper);
        Vec3 away = truck.position().add(20_000, 100, 0);
        BlockPos camera = truck.blockPosition().above(300);
        helper.startSequence().thenExecuteAfter(5, () -> truck.hurtServer(level, level.damageSources().lava(), 1000)).thenExecuteAfter(2, () -> {
            check(seesVehicle(level, player, away, truck) == null, "nobody sees that far");
            FeedSessions.watch(player, camera, new CameraView(Conv.core(Vec3.atCenterOf(camera)), 0, 80, 60, 1.78, 96));
            check(seesVehicle(level, player, away, truck) == FarShape.WRECK, "the camera above it should show the fire");
            truck.discard();
        }).thenSucceed();
    }

    /** From steeply above, as the walls of the arena hide it from the side. */
    public void runwayIsSeenFromAfar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos lamp = helper.absolutePos(new BlockPos(6, 1, 6));
        BlockPos power = lamp.east();
        ServerPlayer player = connectedPlayer(helper);
        Vec3 plane = Vec3.atCenterOf(lamp).add(0, 1500, 60);
        Block light = BuiltInRegistries.BLOCK.getValue(ModernWarfare.id("runway_light"));
        level.setBlockAndUpdate(lamp, light.defaultBlockState().setValue(RunwayLightBlock.COLOUR, RunwayLightBlock.Colour.GREEN));
        helper.startSequence().thenExecuteAfter(25, () -> {
            check(seesLamp(level, player, plane, lamp) == GroundLight.RUNWAY_GREEN, "a pilot should see it green, not " + seesLamp(level, player, plane, lamp));
            check(seesLamp(level, player, plane.add(9000, 0, 0), lamp) == null, "but not from nine thousand blocks away");
            level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
        }).thenExecuteAfter(25, () -> {
            check(seesLamp(level, player, plane, lamp) == null, "it is switched off");
            level.setBlockAndUpdate(power, Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(25, () -> {
            check(seesLamp(level, player, plane, lamp) != null, "it is on again");
            level.setBlockAndUpdate(lamp, Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(25, () -> check(seesLamp(level, player, plane, lamp) == null, "it is gone")).thenSucceed();
    }

    @Nullable
    private static GroundLight seesLamp(ServerLevel level, ServerPlayer player, Vec3 from, BlockPos lamp) {
        Vec3 before = player.position();
        player.setPos(from);
        GroundLight seen = FarLights.seenBy(level, player).stream().filter(one -> one.pos().equals(lamp)).map(FarLightsPayload.Light::kind).findFirst().orElse(null);
        player.setPos(before);
        return seen;
    }

    /** What the game's own explosions leave behind reaches those who are too far away to see it. */
    public void craterIsNewsFarAway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos middle = new BlockPos(40_008, 200, 180_008);
        ChunkPos chunk = ChunkPos.containing(middle);
        level.getChunk(middle);
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-5, -4, -5), middle.offset(5, 0, 5))) {
            level.setBlock(pos, Blocks.DIRT.defaultBlockState(), 2);
        }
        ServerPlayer player = connectedPlayer(helper);
        Vec3 home = player.position();
        Vec3 hill = Vec3.atCenterOf(middle).add(0, 0, 900);
        level.explode(null, middle.getX() + 0.5, middle.getY() + 1, middle.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
        check(level.getBlockState(middle).isAir(), "there should be a hole");
        helper.succeedWhen(() -> {
            level.getChunk(middle);
            player.setPos(hill);
            boolean near = LandNews.isNews(level, player, chunk);
            player.setPos(hill.add(0, 0, 9000));
            boolean far = LandNews.isNews(level, player, chunk);
            player.setPos(home);
            check(near, "waiting for the crater to settle");
            check(!far, "nobody makes out a crater from there");
            ChangedLandPayload told = ChangedLandPayload.of(level, level.getChunk(chunk.x(), chunk.z()), middle.getY() >> 4, middle.getY() >> 4);
            ChangedLandPayload.Section section = told.read(level.palettedContainerFactory()).getFirst();
            check(section.blocks().getBlockState(8, 200 & 15, 8).isAir(), "the hole should be in what they are told");
            check(section.blocks().getBlockState(4, 200 & 15, 4).is(Blocks.DIRT), "and the ground beside it");
            check(section.skyLight().get(8, 200 & 15, 8) > 10, "with daylight in the hole, not " + section.skyLight().get(8, 200 & 15, 8));
        });
    }

    public void survivesClosing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double x = 40_000;
        double z = 80_000;
        CruiseMissileEntity missile = launch(level, x, z);
        boolean[] closed = new boolean[1];
        CruiseMissileEntity[] back = new CruiseMissileEntity[1];
        helper.onEachTick(() -> {
            if (!closed[0] && QuietFlights.isAway(level, missile.getId())) {
                closed[0] = true;
                QuietFlights.reopen(level);
            }
            if (closed[0] && back[0] == null) {
                List<CruiseMissileEntity> there = level.getEntitiesOfClass(CruiseMissileEntity.class, new net.minecraft.world.phys.AABB(x, -64, z - 50, x + FAR + 50, 320, z + 50));
                back[0] = there.isEmpty() ? null : there.getFirst();
            }
            leaveTimeForLand(level, back[0] == null ? missile : back[0], 10);
        });
        helper.succeedWhen(() -> {
            check(back[0] != null, "waiting for it to come back, closed: " + closed[0]);
            check(missileIsOver(back[0]), "still flying");
            check(back[0].flightStatus() == FlightStatus.HIT, "it should hit, not " + back[0].flightStatus());
        });
    }

    /** A radar and a battery with nobody near, whose land is not even loaded when the missile is launched. */
    public void sleepingBaseShoots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        double x = 40_000;
        double z = 100_000;
        int bx = (int) (x + FAR / 2);
        removeLeftovers(level, bx, z + 30);
        removeLeftovers(level, bx, z + 33);
        BlockPos radar = new BlockPos(bx, ground(level, bx, z + 30), (int) z + 30);
        BlockPos battery = new BlockPos(bx, ground(level, bx, z + 33), (int) z + 33);
        level.setBlockAndUpdate(radar, ModernWarfareRegistries.RADAR_MEDIUM.defaultBlockState());
        level.setBlockAndUpdate(battery, ModernWarfareRegistries.BATTERY.defaultBlockState());
        EngineeringNetworkApi.connectBlocks(level, radar, battery, CableType.DATA);
        if (level.getBlockEntity(battery) instanceof BatteryBlockEntity one) {
            loadRockets(one, BatteryBlockEntity.CAPACITY);
        }
        // Its radar turns once in 120 ticks, and a missile is through the stretch where a battery can meet it in about 38. So a
        // single one often gets by, at a base that never slept too. Of these at least one is there when the beam comes round.
        List<CruiseMissileEntity> missiles = new ArrayList<>();
        long[] next = {100};
        boolean[] fired = new boolean[1];
        helper.onEachTick(() -> {
            long time = helper.getTick();
            if (time < 100) { // long enough for it to be remembered
                FlightChunkTickets.prewarmReentry(level, ChunkPos.containing(radar), 4);
            } else if (missiles.size() < 4 && time >= next[0] && (!missiles.isEmpty() || !isLoaded(level, bx, z))) {
                missiles.add(launch(level, x, z));
                next[0] = time + 30;
            }
            fired[0] |= isLoaded(level, bx, z + 33) && level.getBlockEntity(battery) instanceof BatteryBlockEntity one && one.launchCount() > 0;
            missiles.stream().filter(one -> !missileIsOver(one)).findFirst().ifPresent(one -> leaveTimeForLand(level, one, 10));
        });
        helper.succeedWhen(() -> {
            check(missiles.size() == 4, "the base is still loaded");
            boolean shotDown = missiles.stream().anyMatch(one -> one.isCrippled() || (one.isRemoved() && !QuietFlights.isAway(level, one.getId()) && one.flightStatus() != FlightStatus.HIT));
            check(shotDown || missiles.stream().allMatch(QuietFlightGameTests::missileIsOver), "still flying");
            level.getChunk(radar);
            level.setBlockAndUpdate(radar, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(battery, Blocks.AIR.defaultBlockState());
            missiles.forEach(CruiseMissileEntity::discard);
            check(fired[0], "nobody shot at them");
            check(shotDown, "all of them got through");
        });
    }
}
