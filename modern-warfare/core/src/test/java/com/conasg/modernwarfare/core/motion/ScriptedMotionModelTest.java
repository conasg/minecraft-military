package com.conasg.modernwarfare.core.motion;

import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptedMotionModelTest {

    private final MotionModel motion = new ScriptedMotionModel();
    private final MissileConfig c = MissileConfig.defaults();
    private static final double DT = 1.0 / 80.0;

    @Test
    void fullThrottleAcceleratesTowardTerminalSpeed() {
        // Fly straight and level at full throttle; speed should climb toward terminalSpeed
        // and then hold near it (thrust balances drag).
        MissileState s = new MissileState(new Vec3(0, 100, 0), new Vec3(5, 0, 0));
        GuidanceCommand cmd = GuidanceCommand.full(new Vec3(1, 0, 0));
        // Cancel gravity's vertical drift by re-aiming level each step is unnecessary here;
        // we only inspect horizontal speed growth.
        for (int i = 0; i < 80 * 20; i++) {
            s = motion.integrate(s, cmd, c, DT);
        }
        double vt = c.terminalSpeed();
        assertEquals(vt, s.velocity().horizontalLength(), vt * 0.05,
                "should settle near terminal speed");
    }

    @Test
    void coastingBleedsOffSpeed() {
        MissileState s = new MissileState(new Vec3(0, 1000, 0), new Vec3(40, 0, 0));
        double startSpeed = s.horizontalSpeed();
        GuidanceCommand cmd = GuidanceCommand.coast(new Vec3(1, 0, 0));
        for (int i = 0; i < 80; i++) {
            s = motion.integrate(s, cmd, c, DT);
        }
        assertTrue(s.horizontalSpeed() < startSpeed, "coasting should decelerate horizontally");
    }

    @Test
    void gravityPullsDownWhenSlowAndUnpowered() {
        MissileState s = new MissileState(new Vec3(0, 1000, 0), new Vec3(2, 0, 0));
        GuidanceCommand cmd = GuidanceCommand.coast(new Vec3(1, 0, 0));
        s = motion.integrate(s, cmd, c, DT);
        assertTrue(s.velocity().y() < 0, "vertical velocity should be negative under gravity");
    }

    @Test
    void steeringIsLimitedByTurnRateAtModestSpeed() {
        // Command a hard 90° turn; at a modest speed only a small fraction of it is achievable
        // in one step (the g-limit). Verify the achieved turn matches the turn-rate limit.
        double speed = 30;
        MissileState s = new MissileState(new Vec3(0, 1000, 0), new Vec3(speed, 0, 0));
        GuidanceCommand cmd = GuidanceCommand.full(new Vec3(0, 0, 1)); // 90° to the side
        MissileState next = motion.integrate(s, cmd, c, DT);

        double maxTurn = com.conasg.modernwarfare.core.AeroLimits.maxTurnRate(speed, c) * DT;
        // Horizontal heading change should not exceed the turn-rate limit (allow a hair for
        // gravity nudging the 3D direction).
        Vec3 h0 = s.velocity().horizontalUnit();
        Vec3 h1 = next.velocity().horizontalUnit();
        double turned = Math.acos(Vec3.clamp(h0.dot(h1), -1, 1));
        assertTrue(turned <= maxTurn + 1e-3,
                "turned " + Math.toDegrees(turned) + "° but limit was " + Math.toDegrees(maxTurn) + "°");
        assertTrue(turned > 0, "should have turned at least a little");
    }
}
