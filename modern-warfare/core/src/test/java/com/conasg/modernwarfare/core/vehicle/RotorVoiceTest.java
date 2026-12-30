package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RotorVoiceTest {

    private static VehicleState flying(Vec3 velocity) {
        return new VehicleState(new Vec3(0, 40, 0), VehicleState.facing(0), velocity, Vec3.ZERO, 0, 0.6);
    }

    @Test
    void slapsAheadAndAtWork() {
        Vec3 ahead = new Vec3(0, 0, 200);
        Vec3 behind = new Vec3(0, 0, -200);
        double cruise = RotorVoice.slap(flying(new Vec3(0, 0, 25)), ahead, 0.8);
        assertTrue(cruise > 0.8, "fast and coming: " + cruise);
        assertTrue(cruise > 1.7 * RotorVoice.slap(flying(new Vec3(0, 0, 25)), behind, 0.8), "behind it is quieter");
        assertTrue(RotorVoice.slap(flying(Vec3.ZERO), ahead, 0) < 0.2, "idling on the ground it hardly slaps");
        assertTrue(RotorVoice.slap(flying(new Vec3(0, -6, 5)), ahead, 0.4) > RotorVoice.slap(flying(new Vec3(0, 0, 5)), ahead, 0.4), "sinking into its own wash");
    }

    /** A real one was heard at 13.9 slaps a second coming and 10 going, which are 11.2 at its rotor. */
    @Test
    void risesComingAndFallsGoing() {
        Vec3 fast = new Vec3(0, 0, 60);
        double coming = RotorVoice.doppler(fast, Vec3.ZERO, new Vec3(0, 0, 500));
        double going = RotorVoice.doppler(fast, Vec3.ZERO, new Vec3(0, 0, -500));
        assertEquals(1.21, coming, 0.01);
        assertEquals(0.85, going, 0.01);
        assertEquals(1, RotorVoice.doppler(fast, Vec3.ZERO, Vec3.ZERO), 1e-9);
    }
}
