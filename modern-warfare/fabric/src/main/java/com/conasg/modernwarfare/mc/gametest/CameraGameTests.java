package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlock;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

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
}
