package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.core.cctv.CameraDrive;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.cctv.CameraControl;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlock;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.conasg.modernwarfare.mc.cctv.CctvNetwork;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.cctv.FieldCameraBlockEntity;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import com.conasg.modernwarfare.mc.comms.RadioRegistry;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Optional;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine tests for security cameras, CCTV screens and the feeds between them. */
public class CameraGameTests {

    private static SecurityCameraBlockEntity placeCamera(GameTestHelper helper, BlockPos at, ServerPlayer placer) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(at);
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at, ModernWarfareRegistries.SECURITY_CAMERA);
        ModernWarfareRegistries.SECURITY_CAMERA.setPlacedBy(level, pos, level.getBlockState(pos), placer, ItemStack.EMPTY);
        return (SecurityCameraBlockEntity) level.getBlockEntity(pos);
    }

    private static CctvMonitorBlockEntity placeScreen(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModernWarfareRegistries.CCTV_MONITOR.defaultBlockState()
                .setValue(CctvMonitorBlock.FACING, Direction.SOUTH));
        return (CctvMonitorBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(at));
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    /** Land far from the viewer loads, runs and is sent while a feed shows it, and only that long. */
    public void feedLoadsOnlyWhatIsWatched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer viewer = connectedPlayer(helper);
        BlockPos far = helper.absolutePos(new BlockPos(2, 2, 2)).offset(3000, 40, 0);
        ChunkPos watched = ChunkPos.containing(far.offset(0, 0, 32));
        CameraView view = new CameraView(new Vec3(far.getX(), far.getY(), far.getZ()), 0, 10, 50, 1, 48);
        FeedSessions.watch(viewer, far, view);
        check(FeedSessions.watches(viewer, watched.x(), watched.z())
                && !FeedSessions.watches(viewer, watched.x(), watched.z() - 6),
                "the feed should cover land in front of the camera and none behind it");
        boolean[] lookedAway = {false};
        helper.succeedWhen(() -> {
            boolean running = level.isPositionEntityTicking(watched.getWorldPosition());
            if (!lookedAway[0]) {
                FeedSessions.watch(viewer, far, view);
                check(running && FeedSessions.hasSent(viewer, watched.x(), watched.z()), "watched land is not running yet");
                lookedAway[0] = true;
            }
            check(!FeedSessions.watches(viewer, watched.x(), watched.z()) && !running,
                    "land is still running after everyone looked away");
        });
    }

    /** A screen on a group takes in new cameras by itself, and keeps the place of one that is destroyed. */
    public void screenFollowsAGroupAndShowsLostCameras(GameTestHelper helper) {
        ServerPlayer owner = connectedPlayer(helper);
        BlockPos gateAt = new BlockPos(2, 2, 2);
        BlockPos roadAt = new BlockPos(6, 2, 2);
        BlockPos screenAt = new BlockPos(4, 2, 6);
        SecurityCameraBlockEntity gate = placeCamera(helper, gateAt, owner);
        SecurityCameraBlockEntity road = placeCamera(helper, roadAt, owner);
        check(!gate.callsign().isEmpty() && !gate.callsign().equals(road.callsign()), "new cameras get different names");
        gate.rename("Gate", "North");
        CctvMonitorBlockEntity screen = placeScreen(helper, screenAt);
        connectData(helper, screenAt, gateAt);
        connectData(helper, screenAt, roadAt);
        helper.runAfterDelay(30, () -> {
            check(screen.cameras().size() == 2, "both wired cameras are listed, got " + screen.cameras());
            screen.followGroup("North");
            check(screen.plan().size() == 1 && screen.isLive(0), "the group's only camera is live");
            road.rename("Road", "North");
        });
        helper.runAfterDelay(34, () -> {
            check(screen.plan().size() == 2 && screen.isLive(1), "a camera added to the group appears by itself");
            helper.setBlock(gateAt, Blocks.AIR);
        });
        helper.runAfterDelay(38, () -> {
            check(CameraRegistry.get(helper.getLevel()).at(helper.absolutePos(gateAt)) == null, "destroyed camera is forgotten");
            check(!screen.isLive(0) && screen.isLive(1), "only the destroyed camera loses its signal");
            check("Gate".equals(screen.plan().cell(0).name()), "the screen still says which camera was lost");
            helper.setBlock(roadAt.below(), Blocks.AIR);
        });
        helper.runAfterDelay(55, () -> {
            check(!screen.isLive(1), "a camera falls when what it is fixed to goes");
            helper.succeed();
        });
    }

    /** An electromagnetic pulse or a cut cable stops the picture; the pulse wears off, the cut does not. */
    public void cameraSignalNeedsPowerAndACable(GameTestHelper helper) {
        BlockPos cameraAt = new BlockPos(2, 2, 2);
        BlockPos screenAt = new BlockPos(8, 2, 2);
        SecurityCameraBlockEntity camera = placeCamera(helper, cameraAt, connectedPlayer(helper));
        CctvMonitorBlockEntity screen = placeScreen(helper, screenAt);
        connectData(helper, screenAt, cameraAt);
        helper.runAfterDelay(30, () -> {
            screen.assign(0, camera.getBlockPos().asLong());
            check(screen.isLive(0), "camera should be live");
            camera.applyEmpDisable(20);
        });
        helper.runAfterDelay(34, () -> check(!screen.isLive(0), "a pulse should cut the picture"));
        helper.runAfterDelay(65, () -> {
            check(screen.isLive(0), "the picture should come back after the pulse");
            BlockPos middle = helper.absolutePos(new BlockPos(5, 2, 2));
            int cut = EngineeringNetworkApi.severCablesInSphere(helper.getLevel(),
                    new Vec3d(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5), 4.0);
            check(cut > 0, "the cable should be cut");
        });
        helper.runAfterDelay(95, () -> {
            check(!screen.isLive(0) && screen.plan().cell(0) != null, "a cut cable should cut the picture");
            helper.succeed();
        });
    }

    /** A camera runs only while someone can actually see it on a screen. */
    public void screenWakesCamerasOnlyForViewers(GameTestHelper helper) {
        BlockPos cameraAt = new BlockPos(2, 2, 2);
        BlockPos screenAt = new BlockPos(5, 2, 2);
        ServerPlayer viewer = connectedPlayer(helper);
        SecurityCameraBlockEntity camera = placeCamera(helper, cameraAt, viewer);
        CctvMonitorBlockEntity screen = placeScreen(helper, screenAt);
        BlockPos s = helper.absolutePos(screenAt);
        viewer.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() + 5.5, 180f, 0f);
        check(screen.canSee(viewer), "in front and looking at it");
        viewer.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() + 5.5, 0f, 0f);
        check(!screen.canSee(viewer), "looking away");
        viewer.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() + 1.5, 0f, 0f);
        check(!screen.canSee(viewer), "looking away close up");
        viewer.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() - 4.5, 0f, 0f);
        check(!screen.canSee(viewer), "behind it");
        viewer.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() + 5.5, 180f, 0f);
        for (int x = 1; x < 10; x++) {
            for (int y = 1; y < 6; y++) {
                helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
            }
        }
        check(!screen.canSee(viewer), "through a wall");
        for (int x = 1; x < 10; x++) {
            for (int y = 1; y < 6; y++) {
                helper.setBlock(new BlockPos(x, y, 4), Blocks.AIR);
            }
        }
        connectData(helper, screenAt, cameraAt);
        ChunkPos inView = ChunkPos.containing(camera.getBlockPos());
        helper.runAfterDelay(30, () -> {
            check(!FeedSessions.watches(viewer, inView.x(), inView.z()), "nothing to watch until a camera is picked");
            screen.assign(0, camera.getBlockPos().asLong());
            check(FeedSessions.watches(viewer, inView.x(), inView.z()), "a viewer in front starts the feed");
            helper.succeed();
        });
    }

    /** One player at a time turns and zooms a camera, only from a screen showing it, and it is freed when they go quiet. */
    public void oneOperatorSteersACameraFromItsScreen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cameraAt = new BlockPos(2, 2, 2);
        BlockPos screenAt = new BlockPos(5, 2, 2);
        ServerPlayer first = connectedPlayer(helper);
        ServerPlayer second = connectedPlayer(helper);
        SecurityCameraBlockEntity camera = placeCamera(helper, cameraAt, first);
        CctvMonitorBlockEntity screen = placeScreen(helper, screenAt);
        connectData(helper, screenAt, cameraAt);
        BlockPos s = helper.absolutePos(screenAt);
        BlockPos c = camera.getBlockPos();
        for (ServerPlayer p : new ServerPlayer[] {first, second}) {
            p.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() + 3.5, 180f, 0f);
        }
        CameraDrive.Aim start = camera.aim();
        helper.runAfterDelay(30, () -> {
            CameraControl.handle(first, CctvNetwork.Steer.take(s, c));
            check(CameraControl.operatorOf(level, c).isEmpty(), "control needs the screen to be open");
            check(ControlSessions.authorize(first, s, ControlSessions.ScreenKind.CCTV)
                    && ControlSessions.authorize(second, s, ControlSessions.ScreenKind.CCTV), "both open the screen");
            CameraControl.handle(first, CctvNetwork.Steer.take(s, c));
            check(CameraControl.operatorOf(level, c).isEmpty(), "control needs the camera to be on the screen");
            screen.assign(0, c.asLong());
            CameraControl.handle(first, CctvNetwork.Steer.take(s, c));
            CameraControl.handle(second, CctvNetwork.Steer.take(s, c));
            check(CameraControl.operatorOf(level, c).equals(first.getScoreboardName()), "the first to ask has control");
            CameraControl.handle(second, CctvNetwork.Steer.look(s, c, start.yaw() + 90, 0));
            CameraControl.handle(first, CctvNetwork.Steer.hold(s, c, 0, 1, 0));
            CameraControl.handle(first, CctvNetwork.Steer.zoom(s, c, 10));
        });
        helper.runAfterDelay(50, () -> {
            CameraDrive.Aim now = camera.aim();
            check(now.pitch() > start.pitch() + 5 && now.zoom() > 3, "it tilts down and zooms in, at " + now);
            check(now.yaw() == start.yaw(), "the second player cannot turn it");
            CameraRegistry.Entry entry = CameraRegistry.get(level).at(c);
            check(entry != null && entry.aim().equals(now), "feeds follow the camera");
            // Other tests place cameras too, so compare within one tick.
            CameraRegistry registry = CameraRegistry.get(level);
            long listed = registry.revision();
            registry.put(new CameraRegistry.Entry(c, entry.name(), entry.group(), entry.team(), start, entry.powered(), entry.optics(), entry.field()));
            check(registry.revision() == listed, "turning must not make every screen trace its cables again");
        });
        helper.runAfterDelay(85, () -> {
            check(CameraControl.operatorOf(level, c).isEmpty(), "a silent operator loses control");
            CameraControl.handle(first, CctvNetwork.Steer.hold(s, c, 1, 0, 0));
            check(CameraControl.operatorOf(level, c).isEmpty(), "a late message does not take it back");
            CameraControl.handle(second, CctvNetwork.Steer.take(s, c));
            check(CameraControl.operatorOf(level, c).equals(second.getScoreboardName()), "then it is free for the next");
            camera.applyEmpDisable(20);
        });
        helper.runAfterDelay(90, () -> {
            check(CameraControl.operatorOf(level, c).isEmpty(), "control goes with the picture");
            helper.succeed();
        });
    }

    /** The drone's thermal module also fits a camera, is switched from the screen, and is never lost. */
    public void cameraTakesAThermalModule(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cameraAt = new BlockPos(2, 2, 2);
        BlockPos screenAt = new BlockPos(5, 2, 2);
        ServerPlayer player = connectedPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        SecurityCameraBlockEntity camera = placeCamera(helper, cameraAt, player);
        CctvMonitorBlockEntity screen = placeScreen(helper, screenAt);
        connectData(helper, screenAt, cameraAt);
        BlockPos s = helper.absolutePos(screenAt);
        BlockPos c = camera.getBlockPos();
        player.snapTo(s.getX() + 0.5, s.getY() - 1, s.getZ() + 3.5, 180f, 0f);
        BlockHitResult hit = new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(c), Direction.UP, c, false);
        helper.runAfterDelay(30, () -> {
            screen.assign(0, c.asLong());
            ControlSessions.authorize(player, s, ControlSessions.ScreenKind.CCTV);
            CameraControl.handle(player, CctvNetwork.Steer.thermal(s, c));
            check(camera.optics() == CameraRegistry.Optics.DAYLIGHT, "no thermal without a module");
            ItemStack modules = new ItemStack(ModernWarfareRegistries.MOD_THERMAL_OPTICS, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, modules);
            for (int i = 0; i < 2; i++) {
                level.getBlockState(c).useItemOn(modules, level, player, InteractionHand.MAIN_HAND, hit);
            }
            check(camera.optics() == CameraRegistry.Optics.THERMAL_OFF && modules.getCount() == 1, "one module is fitted, once");
            CameraControl.handle(player, CctvNetwork.Steer.thermal(s, c));
            CameraRegistry.Entry entry = CameraRegistry.get(level).at(c);
            check(entry != null && entry.optics() == CameraRegistry.Optics.THERMAL_ON, "the screen switches it on");
            helper.setBlock(cameraAt, Blocks.AIR);
            check(CameraRegistry.get(level).at(c) == null, "a broken camera is forgotten");
            helper.assertItemEntityPresent(ModernWarfareRegistries.MOD_THERMAL_OPTICS, cameraAt, 3.0);
            helper.succeed();
        });
    }

    private static FieldCameraBlockEntity placeFieldCamera(GameTestHelper helper, BlockPos at, ServerPlayer placer, ItemStack from) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(at);
        helper.setBlock(at.below(), Blocks.OAK_FENCE);
        helper.setBlock(at, ModernWarfareRegistries.FIELD_CAMERA);
        ModernWarfareRegistries.FIELD_CAMERA.setPlacedBy(level, pos, level.getBlockState(pos), placer, from);
        return (FieldCameraBlockEntity) level.getBlockEntity(pos);
    }

    private static boolean lists(CctvMonitorBlockEntity screen, BlockPos camera) {
        return screen.cameras().stream().anyMatch(c -> c.id() == camera.asLong());
    }

    /** No cable and no setup: an antenna wired to the screen is enough, and only for the same team. */
    public void fieldCameraReachesBaseByRadio(GameTestHelper helper) {
        BlockPos antennaAt = new BlockPos(8, 2, 6);
        ServerPlayer owner = connectedPlayer(helper);
        FieldCameraBlockEntity ours = placeFieldCamera(helper, new BlockPos(2, 3, 2), owner, ItemStack.EMPTY);
        FieldCameraBlockEntity theirs = placeFieldCamera(helper, new BlockPos(4, 3, 2), owner, ItemStack.EMPTY);
        ours.setTeamId("field-test");
        theirs.setTeamId("somebody-else");
        theirs.rename("Theirs", "");
        CctvMonitorBlockEntity screen = placeScreen(helper, new BlockPos(6, 2, 6));
        screen.setTeamId("field-test");
        int[] step = {0};
        helper.runAfterDelay(30, () -> {
            check(!lists(screen, ours.getBlockPos()), "nothing is heard without an antenna");
            helper.setBlock(antennaAt, ModernEngineeringRegistries.SHORT_ANTENNA);
            connectData(helper, new BlockPos(6, 2, 6), antennaAt);
            step[0] = 1;
        });
        // Jammers in neighbouring tests can drown the signal for a while, so wait for it.
        helper.succeedWhen(() -> {
            check(step[0] > 0, "waiting");
            if (step[0] == 1) {
                check(lists(screen, ours.getBlockPos()) && !lists(screen, theirs.getBlockPos()), "our camera and only ours, got " + screen.cameras());
                screen.assign(0, ours.getBlockPos().asLong());
                check(screen.isLive(0), "its picture comes in");
                helper.setBlock(antennaAt, Blocks.AIR);
                step[0] = 2;
            }
            check(!screen.isLive(0) && screen.plan().cell(0) != null, "without the antenna the signal is lost");
        });
    }

    /** Camera and relay are both in land that is never loaded; what their batteries hold decides. */
    public void relayCarriesAPictureWhileUnloaded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CctvMonitorBlockEntity screen = placeScreen(helper, new BlockPos(6, 2, 6));
        BlockPos antennaAt = new BlockPos(8, 2, 6);
        helper.setBlock(antennaAt, ModernEngineeringRegistries.SHORT_ANTENNA);
        connectData(helper, new BlockPos(6, 2, 6), antennaAt);
        BlockPos relay = helper.absolutePos(antennaAt).offset(0, 60, 300);
        BlockPos far = relay.offset(0, 0, 300);
        FieldPower full = new FieldPower(FieldPower.CAPACITY, level.getGameTime(), 0, 1);
        FieldPower flat = new FieldPower(0, level.getGameTime(), 0, 1);
        CameraRegistry cameras = CameraRegistry.get(level);
        RadioRegistry radio = RadioRegistry.get(level);
        cameras.put(new CameraRegistry.Entry(far, "Far ridge", "", "", new CameraDrive.Aim(0, 10, 50), true,
                CameraRegistry.Optics.DAYLIGHT, Optional.of(new CameraRegistry.Field(full, 0))));
        int[] step = {0};
        helper.runAfterDelay(30, () -> {
            check(!lists(screen, far), "too far without a relay");
            radio.put(new RadioRegistry.Relay(relay, "", full, true, 0));
            step[0] = 1;
        });
        helper.succeedWhen(() -> {
            check(step[0] > 0, "waiting");
            if (step[0] == 1) {
                check(lists(screen, far), "the relay carries it");
                check(!level.isLoaded(relay) && !level.isLoaded(far), "without loading anything");
                screen.assign(0, far.asLong());
                check(screen.isLive(0), "and it is live");
                radio.put(new RadioRegistry.Relay(relay, "", flat, true, 0));
                step[0] = 2;
            }
            check(!lists(screen, far) && !screen.isLive(0), "a flat relay carries nothing");
            cameras.remove(far);
            radio.removeRelay(relay);
        });
    }

    /** It spends more while watched, charges from its panel, and keeps its charge and parts when taken down. */
    public void fieldCameraLivesOnItsBattery(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cameraAt = new BlockPos(2, 3, 2);
        ServerPlayer player = connectedPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack used = new ItemStack(ModernWarfareRegistries.FIELD_CAMERA_ITEM);
        used.set(ModernWarfareRegistries.FIELD_BATTERY_CHARGE, 9_000.0);
        FieldCameraBlockEntity camera = placeFieldCamera(helper, cameraAt, player, used);
        BlockPos c = camera.getBlockPos();
        double[] spent = new double[1];
        helper.runAfterDelay(20, () -> {
            spent[0] = 9_000.0 - camera.charge();
            check(spent[0] > 1 && spent[0] < 5, "it sips power while nobody watches, used " + spent[0]);
            CameraRegistry.Entry entry = CameraRegistry.get(level).at(c);
            check(entry != null && entry.field().isPresent(), "it is remembered with its battery");
            FeedSessions.watch(player, c, entry.view());
        });
        helper.runAfterDelay(40, () -> {
            double watched = 9_000.0 - camera.charge() - spent[0];
            check(watched > spent[0] * 3, "being watched costs more, used " + watched);
            camera.setCharge(0);
        });
        helper.runAfterDelay(44, () -> {
            check(!camera.isPowered(), "a flat battery stops it");
            ItemStack panel = new ItemStack(ModernEngineeringRegistries.SOLAR_PANEL_ITEM, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, panel);
            BlockHitResult hit = new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(c), Direction.UP, c, false);
            for (int i = 0; i < 2; i++) {
                level.getBlockState(c).useItemOn(panel, level, player, InteractionHand.MAIN_HAND, hit);
            }
            check(camera.hasSolar() && panel.getCount() == 1, "one panel is fitted, once");
            camera.setCharge(6_000);
        });
        helper.runAfterDelay(48, () -> {
            check(camera.isPowered(), "and it starts again once charged");
            level.destroyBlock(c, true);
            helper.assertItemEntityPresent(ModernEngineeringRegistries.SOLAR_PANEL_ITEM, cameraAt, 3.0);
            ItemStack dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(c).inflate(3)).stream().map(e -> e.getItem())
                    .filter(i -> i.is(ModernWarfareRegistries.FIELD_CAMERA_ITEM)).findFirst().orElse(ItemStack.EMPTY);
            Double kept = dropped.get(ModernWarfareRegistries.FIELD_BATTERY_CHARGE);
            check(kept != null && kept > 5_900 && kept <= 6_100, "the charge stays in the camera, got " + kept);
            helper.succeed();
        });
    }

    /** Runs in a batch of its own: a jammer reaches into neighbouring arenas. */
    public void jammerBlindsAFieldCamera(GameTestHelper helper) {
        BlockPos cameraAt = new BlockPos(2, 3, 2);
        BlockPos jammerAt = new BlockPos(4, 2, 2);
        BlockPos antennaAt = new BlockPos(8, 2, 6);
        FieldCameraBlockEntity camera = placeFieldCamera(helper, cameraAt, connectedPlayer(helper), ItemStack.EMPTY);
        camera.setTeamId("jam-test");
        ServerLevel level = helper.getLevel();
        BlockPos c = camera.getBlockPos();
        BlockPos far = c.offset(0, 0, 120);
        CameraRegistry.get(level).put(new CameraRegistry.Entry(far, "Far", "", "jam-test", new CameraDrive.Aim(0, 10, 50),
                true, CameraRegistry.Optics.DAYLIGHT, Optional.of(new CameraRegistry.Field(
                new FieldPower(FieldPower.CAPACITY, level.getGameTime(), 0, 0.15), 0))));
        CctvMonitorBlockEntity screen = placeScreen(helper, new BlockPos(6, 2, 6));
        screen.setTeamId("jam-test");
        helper.setBlock(antennaAt, ModernEngineeringRegistries.SHORT_ANTENNA);
        connectData(helper, new BlockPos(6, 2, 6), antennaAt);
        helper.runAfterDelay(40, () -> {
            screen.assign(0, camera.getBlockPos().asLong());
            check(screen.isLive(0) && screen.radioSignal(c) == 100, "the picture comes in clean");
            check(lists(screen, far) && screen.radioSignal(far) < 80, "and one from further off less so");
            helper.setBlock(jammerAt, ModernWarfareRegistries.JAMMER);
        });
        helper.runAfterDelay(80, () -> {
            check(screen.radioSignal(c) < 20, "a hostile jammer all but drowns the near one, got " + screen.radioSignal(c));
            check(!lists(screen, far), "and cuts off the far one");
            helper.setBlock(jammerAt, Blocks.AIR);
        });
        helper.runAfterDelay(120, () -> {
            check(screen.radioSignal(c) == 100 && lists(screen, far), "both return when the jamming stops");
            CameraRegistry.get(level).remove(far);
            helper.succeed();
        });
    }
}
