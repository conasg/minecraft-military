package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.*;

/** In-engine tests for camera feeds. */
public class CameraGameTests {

    /** Land far from the viewer loads, runs and is sent while a feed shows it, and only that long. */
    public void feedLoadsOnlyWhatIsWatched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer viewer = connectedPlayer(helper);
        BlockPos screen = helper.absolutePos(new BlockPos(2, 2, 2));
        viewer.setPos(screen.getX(), screen.getY(), screen.getZ());
        BlockPos far = screen.offset(3000, 40, 0);
        ChunkPos watched = ChunkPos.containing(far.offset(0, 0, 32));
        FeedSessions.show(viewer, screen,
                new CameraView(new Vec3(far.getX(), far.getY(), far.getZ()), 0, 10, 50, 1, 48));
        if (!FeedSessions.watches(viewer, watched.x(), watched.z())
                || FeedSessions.watches(viewer, watched.x(), watched.z() - 6)) {
            throw assertFail("the feed should cover land in front of the camera and none behind it");
        }
        boolean[] closed = {false};
        helper.succeedWhen(() -> {
            boolean running = level.isPositionEntityTicking(watched.getWorldPosition());
            if (!closed[0]) {
                if (!running || !FeedSessions.hasSent(viewer, watched.x(), watched.z())) {
                    throw assertFail("watched land is not running yet");
                }
                FeedSessions.close(viewer, screen);
                closed[0] = true;
            }
            if (FeedSessions.watches(viewer, watched.x(), watched.z()) || running) {
                throw assertFail("land is still running after the feed closed");
            }
        });
    }
}
