package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** ProNav homing: an interceptor leads and catches a moving target — or fails honestly when it can't. */
class ProNavTest {

    private static final double DT = 1.0 / 80.0;

    /** A point target with a settable position, advanced in lock-step with the sim. */
    private static final class MovingPointTarget implements TargetSource {
        private Vec3 pos;
        private final Vec3 vel;

        MovingPointTarget(Vec3 pos, Vec3 vel) {
            this.pos = pos;
            this.vel = vel;
        }

        @Override
        public Vec3 position() {
            return pos;
        }

        @Override
        public Vec3 velocity() {
            return vel;
        }

        void advance(double dt) {
            pos = pos.add(vel.scale(dt));
        }
    }

    private static MissileConfig interceptorConfig() {
        return MissileConfig.builder()
                .gravity(20).maxThrustAccel(50).dragCoeff(0.012)  // terminal speed ~65 blocks/s
                .aeroTurnCoeff(0.3).maxLateralG(12)               // very agile
                .hitRadius(3.0).maxFlightTime(20).minWorldY(-64)
                .build();
    }

    private static FlightStatus fly(MovingPointTarget target, Vec3 launchPos, Vec3 launchVel, MissileConfig cfg) {
        FlightController fc = LaunchScenario.interceptor(
                launchPos, launchVel, target, new FlatTerrain(0), cfg, new MarkerWarhead());
        int maxSteps = (int) Math.ceil(cfg.maxFlightTime() / DT) + 16;
        int steps = 0;
        while (!fc.status().isTerminal() && steps++ < maxSteps) {
            fc.step(DT);
            target.advance(DT);
        }
        return fc.status();
    }

    @Test
    void interceptorLeadsAndCatchesACrossingTarget() {
        // A target crossing high and to the side, like an inbound cruise missile passing the battery.
        MovingPointTarget target = new MovingPointTarget(new Vec3(130, 85, 0), new Vec3(-30, 0, 10));
        FlightStatus status = fly(target, new Vec3(0, 64, 0), new Vec3(0, 55, 0), interceptorConfig());
        assertEquals(FlightStatus.HIT, status, "interceptor should catch the crossing target");
    }

    @Test
    void aTargetOutrunningTheInterceptorEscapes() {
        // Moving away at 90 blocks/s — faster than the interceptor's ~65 terminal speed.
        MovingPointTarget runner = new MovingPointTarget(new Vec3(60, 85, 0), new Vec3(90, 0, 0));
        FlightStatus status = fly(runner, new Vec3(0, 64, 0), new Vec3(55, 25, 0), interceptorConfig());
        assertNotEquals(FlightStatus.HIT, status, "a faster fleeing target should not be caught");
    }
}
