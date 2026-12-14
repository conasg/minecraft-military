package com.conasg.acoustics.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RetardedSourceTrackerTest {

    @Test
    void retardedPositionLagsBehindLivePositionAndComputesDopplerShift() {
        RetardedSourceTracker tracker = new RetardedSourceTracker();
        // Missile flying East (+X) at 100 blocks/s (5 blocks/tick) from x = -400 toward listener at x = +100
        double vx = 100.0;
        for (int tick = 0; tick <= 40; tick++) {
            double x = -400.0 + tick * (vx / 20.0);
            tracker.recordSample(tick, x, 90.0, 0.0, vx, 0.0, 0.0);
        }

        // At tick 40, live position is x = -200, distance = 300 blocks -> acoustic lag ~ 0.87s (~17.5 ticks)
        RetardedSourceTracker.RetardedState approaching = tracker.solve(40, 100.0, 90.0, 0.0);
        assertTrue(approaching.valid());
        assertFalse(approaching.drained());
        assertTrue(approaching.x() < -200.0,
                "Retarded apparent position must trail behind live position; got x=" + approaching.x());
        assertTrue(approaching.delaySeconds() > 0.8,
                "Propagation lag at >300 blocks should exceed 0.8s; got " + approaching.delaySeconds());
        // Approaching at 100 m/s -> Doppler pitch = 343 / (343 - 100) ≈ 1.4115
        assertEquals(343.0 / (343.0 - 100.0), approaching.dopplerPitch(), 0.02f);

        // Now place listener behind the missile at x = -600 (receding at 100 m/s)
        RetardedSourceTracker.RetardedState receding = tracker.solve(40, -600.0, 90.0, 0.0);
        assertEquals(343.0 / (343.0 + 100.0), receding.dopplerPitch(), 0.02f);
        assertTrue(approaching.dopplerPitch() > 1.0f && receding.dopplerPitch() < 1.0f);
    }

    @Test
    void postDeathBufferDrainsUntilWavefrontArrivesOrBlastHandoffTriggers() {
        RetardedSourceTracker tracker = new RetardedSourceTracker();
        // Missile flies toward impact at x = 0, y = 64, z = 0 at tick 20
        for (int tick = 0; tick <= 20; tick++) {
            double x = -100.0 + tick * 5.0;
            tracker.recordSample(tick, x, 64.0, 0.0, 100.0, 0.0, 0.0);
        }
        tracker.markSourceStopped(20);
        assertTrue(tracker.isStopped());

        // Listener is 343 blocks away (exact 1.0s = 20 ticks acoustic delay)
        // At tick 30 (0.5s after impact), sound of impact hasn't arrived yet -> NOT drained!
        RetardedSourceTracker.RetardedState midDrain = tracker.solve(30, 343.0, 64.0, 0.0);
        assertTrue(midDrain.valid());
        assertFalse(midDrain.drained(), "Engine sound must keep draining until impact wavefront arrives");

        // At tick 42 (1.1s after impact), impact wavefront has passed -> drained!
        RetardedSourceTracker.RetardedState done = tracker.solve(42, 343.0, 64.0, 0.0);
        assertTrue(done.drained(), "Buffer should report drained once final tick wavefront arrives");

        // Verify immediate blast handoff on a second tracker
        RetardedSourceTracker handoff = new RetardedSourceTracker();
        handoff.recordSample(10, 0.0, 64.0, 0.0, 80.0, 0.0, 0.0);
        handoff.markSourceStopped(10);
        assertFalse(handoff.notifyBlastArrival(500.0, 64.0, 0.0, 22.0), "Unrelated distant blast must not trigger handoff");
        assertTrue(handoff.notifyBlastArrival(3.0, 64.0, -2.0, 22.0), "Nearby impact blast must trigger handoff");
        assertTrue(handoff.solve(12, 343.0, 64.0, 0.0).drained());
    }
}
