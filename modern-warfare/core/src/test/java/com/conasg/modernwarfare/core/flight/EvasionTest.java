package com.conasg.modernwarfare.core.flight;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.intercept.ColdLaunch;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;

/** An anti-aircraft rocket must be deadly to anything flying straight and beatable by a good pilot. */
class EvasionTest {

    private static final double DT = 1.0 / 80.0;
    private static final Vec3 TUBE = new Vec3(0, 2, 0);
    private static final MissileConfig ROCKET = InterceptorProfiles.ANTI_AIR;
    private static final int SHOTS = 60;

    private static final class Aircraft implements TargetSource {
        private Vec3 position;
        private Vec3 velocity;

        Aircraft(Vec3 position, Vec3 velocity) {
            this.position = position;
            this.velocity = velocity;
        }

        @Override
        public Vec3 position() {
            return position;
        }

        @Override
        public Vec3 velocity() {
            return velocity;
        }

        @Override
        public boolean isValid() {
            return true;
        }

        void fly(double turnRate) {
            double a = turnRate * DT;
            velocity = new Vec3(velocity.x() * Math.cos(a) - velocity.z() * Math.sin(a), velocity.y(),
                    velocity.x() * Math.sin(a) + velocity.z() * Math.cos(a));
            position = position.add(velocity.scale(DT));
        }
    }

    /** Share of rockets that hit an aircraft which breaks hard sideways as the rocket closes in. */
    private static double hits(double range, double speed, double turnG) {
        int fired = 0;
        int hit = 0;
        for (int i = 0; i < SHOTS; i++) {
            double bearing = i * 2.0 * Math.PI / SHOTS;
            double heading = bearing + Math.PI + (i % 7 - 3) * 0.2;
            Aircraft target = new Aircraft(
                    new Vec3(Math.cos(bearing) * range, 60 + i % 5 * 15, Math.sin(bearing) * range),
                    new Vec3(Math.cos(heading) * speed, 0, Math.sin(heading) * speed));
            if (ColdLaunch.solve(TUBE, ROCKET, 60, target.position, target.velocity, Vec3.ZERO).isEmpty()) {
                continue;
            }
            fired++;
            FlightController rocket = LaunchScenario.coldInterceptor(TUBE, target, (x, z) -> 0, ROCKET,
                    new MarkerWarhead(), new InterceptorFuze(36));
            double turn = (i % 2 == 0 ? 1 : -1) * turnG * ROCKET.gravity() / speed;
            while (!rocket.status().isTerminal()) {
                boolean close = rocket.state().position().distance(target.position) < 130;
                rocket.step(DT);
                target.fly(close ? turn : 0);
            }
            hit += rocket.status() == FlightStatus.HIT ? 1 : 0;
        }
        assertTrue(fired > SHOTS / 2, "only " + fired + " shots at " + range);
        return hit / (double) fired;
    }

    @Test
    void flyingStraightIsFatal() {
        for (double range = 150; range <= 650; range += 100) {
            assertTrue(hits(range, 80, 0) > 0.95, "cruise missile at " + range);
            assertTrue(hits(range, 20, 0) > 0.95 || range > 600, "slow drone at " + range);
        }
    }

    @Test
    void aHardTurnAtTheRightMomentOftenWorks() {
        for (double range = 150; range <= 450; range += 100) {
            double share = hits(range, 60, 4);
            assertTrue(share < 0.75, "at " + range + " hit " + share);
        }
        assertTrue(hits(250, 60, 4) > 0.2, "but it is no sure escape");
    }

    @Test
    void aGentleTurnDoesNotHelpUpClose() {
        assertTrue(hits(250, 45, 2) > 0.85);
    }

    @Test
    void theFurtherItHasComeTheEasierItIsToShake() {
        double near = hits(250, 45, 3);
        double far = hits(600, 45, 3);
        assertTrue(near > far + 0.4, near + " near, " + far + " far");
    }

    @Test
    void theBatteryDoesNotFireOutOfReach() {
        Vec3 still = Vec3.ZERO;
        assertTrue(ColdLaunch.solve(TUBE, ROCKET, 60, new Vec3(600, 60, 0), still, still).isPresent());
        assertTrue(ColdLaunch.solve(TUBE, ROCKET, 60, new Vec3(800, 60, 0), still, still).isEmpty());
        Vec3 outrunning = new Vec3(90, 0, 0);
        assertTrue(ColdLaunch.solve(TUBE, ROCKET, 60, new Vec3(300, 60, 0), outrunning, still).isEmpty());
    }
}
