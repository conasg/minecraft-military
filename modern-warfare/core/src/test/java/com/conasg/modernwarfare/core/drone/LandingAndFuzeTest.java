package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LandingAndFuzeTest {

    private static final DroneConfig CFG = DroneConfig.defaults();
    private static final double DT = 0.05;

    private interface Pilot {
        DroneInputs at(DroneState s);
    }

    /** Flies until the ground at height 0, and returns the state it arrives in. */
    private static DroneState flyToGround(DroneState s, Pilot pilot) {
        for (int i = 0; i < 1200; i++) {
            s = Quadcopter.step(s, pilot.at(s), CFG, DT);
            if (s.position().y() <= 0) {
                return s;
            }
        }
        throw new AssertionError("never came down from " + s.position().y());
    }

    @Test
    void holdingDescendLandsGentlyFromAnyHeight() {
        DroneInputs fullDown = new DroneInputs(0, 0, -1, 0);
        for (double height : new double[] {1, 3, 8, 20, 60}) {
            DroneState end = flyToGround(new DroneState(new Vec3(0, height, 0), Vec3.ZERO, 0),
                    s -> LandingAssist.ease(fullDown, s.velocity(), s.position().y(), CFG));
            assertFalse(ImpactFuze.firesOnHit(-end.velocity().y()), "from " + height + ": " + end.velocity());
            assertTrue(-end.velocity().y() < 3.5, "from " + height + ": " + end.velocity());
        }
    }

    @Test
    void aDiveIsNeverSoftened() {
        DroneInputs dive = new DroneInputs(1, 0, -1, 0);
        DroneState end = flyToGround(new DroneState(new Vec3(0, 20, 0), new Vec3(0, 0, 15), 0),
                s -> LandingAssist.ease(dive, s.velocity(), s.position().y(), CFG));
        assertTrue(ImpactFuze.firesOnHit(-end.velocity().y()), "dive arrives at " + end.velocity());
    }

    @Test
    void autopilotStopsThenSetsDownOnTheSpot() {
        for (double yaw = 0; yaw < 6.2; yaw += 0.7) {
            DroneState end = flyToGround(new DroneState(new Vec3(0, 30, 0), new Vec3(16, 2, -12), yaw),
                    s -> LandingAssist.autopilot(s, s.position().y(), CFG));
            assertTrue(end.velocity().length() < 3, "arrives at " + end.velocity());
            assertTrue(Math.hypot(end.position().x(), end.position().z()) < 15, "drifted to " + end.position());
        }
    }

    @Test
    void comingDownOnSomeoneFiresButANudgeDoesNot() {
        assertTrue(ImpactFuze.firesOnContact(LandingAssist.descentRate(0), true));
        assertFalse(ImpactFuze.firesOnContact(1, true));
        assertFalse(ImpactFuze.firesOnContact(4, false));
        assertTrue(ImpactFuze.firesOnContact(8, false));
    }

    @Test
    void safeNearThePilot() {
        assertFalse(ImpactFuze.armsAt(6));
        assertTrue(ImpactFuze.armsAt(15));
    }

    @Test
    void waitingWithTheMotorsOffBarelyUsesTheBattery() {
        float hover = 1 - DroneEndurance.remainingAfterTick(1, DroneInputs.NEUTRAL, 180, 1, 0.6);
        float waiting = 1 - DroneEndurance.remainingAfterWaiting(1, 180, 1);
        assertEquals(hover / 20, waiting, 1e-5);
    }
}
