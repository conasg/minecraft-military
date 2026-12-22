package com.conasg.modernwarfare.core.cctv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.cctv.CameraView.Chunk;
import com.conasg.modernwarfare.core.math.Vec3;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CameraViewTest {

    private static CameraView view(double yaw, double pitch) {
        return new CameraView(new Vec3(8, 70, 8), yaw, pitch, 50, 16.0 / 9.0, 96);
    }

    @Test
    void facesTheMinecraftWay() {
        assertTrue(view(0, 0).seesPoint(new Vec3(8, 70, 40)), "yaw 0 looks south");
        assertTrue(view(90, 0).seesPoint(new Vec3(-40, 70, 8)), "yaw 90 looks west");
        assertTrue(view(180, 0).seesPoint(new Vec3(8, 70, -40)), "yaw 180 looks north");
        assertTrue(view(0, 90).seesPoint(new Vec3(8, 20, 8)), "pitch 90 looks down");
        assertFalse(view(0, 0).seesPoint(new Vec3(8, 70, -40)), "not behind");
        assertFalse(view(0, 0).seesPoint(new Vec3(8, 70, 200)), "not beyond range");
    }

    @Test
    void axesAreSquareAndRightHanded() {
        for (double yaw = 0; yaw < 360; yaw += 37) {
            for (double pitch = -90; pitch <= 90; pitch += 30) {
                CameraView v = view(yaw, pitch);
                assertEquals(0, v.forward().dot(v.right()), 1e-9);
                assertEquals(0, v.forward().dot(v.up()), 1e-9);
                assertEquals(1, v.up().length(), 1e-9);
                assertTrue(v.up().y() >= -1e-9, "picture is never upside down");
            }
        }
    }

    /** The promise that matters: land in the picture is always in the list of chunks to load. */
    @Test
    void everyVisiblePointIsInAListedChunk() {
        Random rnd = new Random(7);
        for (int i = 0; i < 60; i++) {
            CameraView v = view(rnd.nextDouble() * 360, rnd.nextDouble() * 180 - 90);
            Set<Chunk> chunks = new HashSet<>(v.chunks(-64, 320));
            for (int k = 0; k < 2000; k++) {
                Vec3 p = new Vec3(8 + rnd.nextDouble() * 200 - 100, rnd.nextDouble() * 384 - 64,
                        8 + rnd.nextDouble() * 200 - 100);
                if (v.seesPoint(p)) {
                    assertTrue(chunks.contains(new Chunk(
                            (int) Math.floor(p.x() / 16), (int) Math.floor(p.z() / 16))));
                }
            }
        }
    }

    @Test
    void loadsAWedgeNotTheWholeCircle() {
        int level = view(0, 5).chunks(-64, 320).size();
        assertTrue(level > 15 && level < 60, "chunks for a level camera: " + level);
    }

    @Test
    void nearestChunksComeFirst() {
        List<Chunk> chunks = view(45, 10).chunks(-64, 320);
        assertEquals(new Chunk(0, 0), chunks.getFirst());
    }
}
