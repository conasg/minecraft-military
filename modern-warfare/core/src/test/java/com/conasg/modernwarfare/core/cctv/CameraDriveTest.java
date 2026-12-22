package com.conasg.modernwarfare.core.cctv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.cctv.CameraDrive.Aim;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

class CameraDriveTest {

    private static final double DT = 0.05;

    private static Aim run(CameraDrive drive, Aim aim, double seconds) {
        for (double t = 0; t < seconds; t += DT) {
            aim = drive.step(aim, DT);
        }
        return aim;
    }

    @Test
    void turnsWhileHeldAndStopsWhenLetGo() {
        CameraDrive drive = new CameraDrive();
        Aim start = new Aim(0, 10, 50);
        assertEquals(start, drive.step(start, DT), "at rest it does not move");
        drive.hold(1, 0, 0);
        Aim turned = run(drive, start, 1.0);
        assertTrue(turned.yaw() > 45 && turned.yaw() < 75, "turned " + turned.yaw());
        assertEquals(10, turned.pitch(), 1e-9);
        drive.hold(0, 0, 0);
        Aim stopped = run(drive, turned, 2.0);
        assertTrue(stopped.yaw() - turned.yaw() < 12, "runs on only a little");
        assertEquals(stopped, drive.step(stopped, DT), "comes to a complete stop");
    }

    @Test
    void turnsSlowerWhenZoomedIn() {
        CameraDrive wide = new CameraDrive();
        CameraDrive tight = new CameraDrive();
        wide.hold(1, 0, 0);
        tight.hold(1, 0, 0);
        double wideTurn = run(wide, new Aim(0, 0, 50), 1).yaw();
        double tightTurn = run(tight, new Aim(0, 0, 5), 1).yaw();
        assertEquals(wideTurn / 10, tightTurn, wideTurn * 0.02);
    }

    @Test
    void staysWithinItsLimits() {
        CameraDrive drive = new CameraDrive();
        drive.hold(0, 1, 1);
        Aim low = run(drive, new Aim(0, 0, 50), 30);
        assertEquals(CameraDrive.LOWEST_PITCH, low.pitch(), 1e-9);
        assertEquals(CameraDrive.MAX_ZOOM, low.zoom(), 1e-9);
        drive.hold(0, -1, -1);
        Aim high = run(drive, low, 20);
        assertEquals(CameraDrive.HIGHEST_PITCH, high.pitch(), 1e-9);
        assertEquals(1, high.zoom(), 1e-9);
    }

    @Test
    void seeksTheShortWayRoundAndHoldsThere() {
        CameraDrive drive = new CameraDrive();
        drive.seek(-170, 30);
        Aim aim = drive.step(new Aim(170, 0, 50), DT);
        assertTrue(aim.yaw() > 170 || aim.yaw() < -170, "goes through south-north seam, at " + aim.yaw());
        aim = run(drive, aim, 3);
        assertEquals(-170, aim.yaw(), 1e-6);
        assertEquals(30, aim.pitch(), 1e-6);
        drive.seekFov(10);
        assertEquals(10, run(drive, aim, 2).fov(), 1e-6);
    }

    @Test
    void easesTheShortWayRound() {
        Aim from = new Aim(170, 0, 50);
        Aim to = new Aim(-170, 20, 50);
        assertEquals(from, from.easedTo(to, 0));
        assertTrue(Math.abs(from.easedTo(to, 0.5).yaw()) > 170);
        assertEquals(20, from.easedTo(to, 50).pitch(), 1e-6);
    }

    @Test
    void badInputIsHarmless() {
        CameraDrive drive = new CameraDrive();
        drive.hold(Double.NaN, 50, Double.POSITIVE_INFINITY);
        drive.seek(Double.NaN, 0);
        drive.seekFov(Double.NaN);
        Aim aim = run(drive, new Aim(0, 0, 50), 1);
        assertEquals(0, aim.yaw(), 1e-9);
        assertEquals(50, aim.fov(), 1e-9);
        assertTrue(aim.pitch() < 46, "no faster than full speed");
    }

    /** Clicking a spot in the picture and turning there puts that spot in the middle. */
    @Test
    void pointingAtAPartOfThePictureCentresIt() {
        CameraView view = new CameraView(new Vec3(0, 80, 0), 130, 25, 40, 16.0 / 9.0, 96);
        assertEquals(130, view.directionAt(0.5, 0.5)[0], 1e-6);
        assertEquals(25, view.directionAt(0.5, 0.5)[1], 1e-6);
        assertTrue(view.directionAt(0.5, 0.9)[1] > 25, "lower in the picture is further down");
        double[] corner = view.directionAt(1, 0);
        Vec3 dir = new CameraView(view.pos(), corner[0], corner[1], 40, 1, 96).forward();
        double ahead = dir.dot(view.forward());
        assertEquals(Math.tan(Math.toRadians(20)), dir.dot(view.up()) / ahead, 1e-6);
        assertEquals(Math.tan(Math.toRadians(20)) * 16 / 9, dir.dot(view.right()) / ahead, 1e-6);
    }

    @Test
    void zoomingSeesFurtherWithoutLoadingMoreLand() {
        int wide = land(50);
        assertEquals(96, CameraDrive.rangeAt(50), 1e-9);
        assertEquals(256, CameraDrive.rangeAt(5), 1e-9);
        for (double fov = 50; fov >= 5; fov -= 5) {
            assertTrue(land(fov) <= wide * 1.4, "at " + fov + " degrees: " + land(fov) + " against " + wide);
        }
    }

    private static int land(double fov) {
        int most = 0;
        for (double yaw = 0; yaw < 90; yaw += 15) {
            most = Math.max(most, new CameraView(new Vec3(8, 80, 8), yaw, 5, fov, ScreenGrid.PICTURE_ASPECT,
                    CameraDrive.rangeAt(fov)).chunks(-64, 320).size());
        }
        return most;
    }
}
