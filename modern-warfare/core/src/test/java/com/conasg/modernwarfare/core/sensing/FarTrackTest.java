package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarTrackTest {

    private static final double SPEED = 60;
    /** Turns once round in 40 seconds, which is hard for a jet. */
    private static final double TURNS = Math.PI * 2 / 40;

    private static Vec3 place(double t) {
        double r = SPEED / TURNS;
        return new Vec3(r * Math.cos(TURNS * t), 100, r * Math.sin(TURNS * t));
    }

    private static Vec3 velocity(double t) {
        return new Vec3(-SPEED * Math.sin(TURNS * t), 0, SPEED * Math.cos(TURNS * t));
    }

    @Test
    void fliesSmoothlyThroughAHardTurn() {
        FarTrack track = new FarTrack(place(0), velocity(0), Quat.IDENTITY, 0);
        Vec3 before = track.at(0);
        double frame = 1 / 100.0;
        for (int i = 1; i < 2000; i++) {
            double now = i * frame;
            if (i % 20 == 0) {
                track.report(place(now), velocity(now), Quat.IDENTITY, now);
            }
            Vec3 shown = track.at(now);
            assertTrue(shown.sub(place(now)).length() < 1.0, "off by " + shown.sub(place(now)).length() + " at " + now);
            double step = shown.sub(before).length() / frame;
            assertTrue(step > SPEED * 0.9 && step < SPEED * 1.1, "speed " + step + " at " + now);
            before = shown;
        }
    }

    @Test
    void aLateReportDoesNotMakeItJump() {
        FarTrack track = new FarTrack(new Vec3(0, 0, 0), new Vec3(SPEED, 0, 0), Quat.IDENTITY, 0);
        Vec3 before = track.at(1.0);
        track.report(new Vec3(SPEED - 10, 0, 5), new Vec3(SPEED, 0, 0), Quat.IDENTITY, 1.0);
        assertEquals(0, track.at(1.0).sub(before).length(), 1e-9);
        assertTrue(track.at(3.0).sub(new Vec3(3 * SPEED - 10, 0, 5)).length() < 0.1);
    }
}
