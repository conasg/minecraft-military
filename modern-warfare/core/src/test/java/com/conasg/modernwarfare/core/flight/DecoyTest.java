package com.conasg.modernwarfare.core.flight;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.intercept.ColdLaunch;
import com.conasg.modernwarfare.core.intercept.DecoyCloud;
import com.conasg.modernwarfare.core.intercept.DecoySalvo;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Decoys must be worth a helicopter pilot's while if thrown at the right moment, and no charm against every rocket. */
class DecoyTest {

    private static final double DT = 1.0 / 80.0;
    private static final Vec3 TUBE = new Vec3(0, 2, 0);
    private static final MissileConfig ROCKET = InterceptorProfiles.ANTI_AIR;
    private static final int SHOTS = 240;

    private static final class Helicopter implements TargetSource {
        private Vec3 position;
        private final Vec3 velocity;

        Helicopter(Vec3 position, Vec3 velocity) {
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
    }

    /**
     * Share of rockets that hit.
     *
     * @param early   seconds before the rocket would arrive at which decoys go, or 0 for none
     * @param heading of the helicopter, in degrees: 0 is straight at the battery
     */
    private static double hits(double range, double speed, double heading, double early) {
        Random random = new Random(5);
        int fired = 0;
        int hit = 0;
        for (int i = 0; i < SHOTS; i++) {
            double bearing = i * 2.0 * Math.PI / SHOTS;
            double way = bearing + Math.PI + Math.toRadians(heading);
            Helicopter target = new Helicopter(new Vec3(Math.cos(bearing) * range, 30 + i % 5 * 10, Math.sin(bearing) * range),
                    new Vec3(Math.cos(way) * speed, 0, Math.sin(way) * speed));
            if (ColdLaunch.solve(TUBE, ROCKET, 60, target.position, target.velocity, Vec3.ZERO).isEmpty()) {
                continue;
            }
            fired++;
            FlightController rocket = LaunchScenario.coldInterceptor(TUBE, target, (x, z) -> 0, ROCKET,
                    new MarkerWarhead(), new InterceptorFuze(36));
            DecoySalvo salvo = new DecoySalvo();
            boolean thrown = early == 0;
            List<DecoyCloud> clouds = new ArrayList<>();
            Set<DecoyCloud> met = new HashSet<>();
            boolean fooled = false;
            for (int step = 0; !rocket.status().isTerminal() && !fooled; step++) {
                rocket.step(DT);
                target.position = target.position.add(target.velocity.scale(DT));
                if (step % 4 != 0) {
                    continue;
                }
                Vec3 to = target.position.sub(rocket.state().position());
                double closing = rocket.state().velocity().sub(target.velocity).dot(to.normalize());
                if (!thrown && closing > 30 && to.length() / closing < early) {
                    thrown = true;
                    salvo.start();
                }
                if (salvo.tick()) {
                    clouds.add(new DecoyCloud(target.position, DecoySalvo.velocity(Quat.IDENTITY, target.velocity, salvo.side())));
                }
                clouds.forEach(DecoyCloud::tick);
                clouds.removeIf(cloud -> cloud.ticksLeft() <= 0);
                for (DecoyCloud cloud : clouds) {
                    fooled |= cloud.reaches(rocket.state().position()) && met.add(cloud) && random.nextDouble() < DecoyCloud.CHANCE;
                }
            }
            if (!fooled && rocket.status() == FlightStatus.HIT) {
                boolean covered = clouds.stream().anyMatch(cloud -> cloud.reaches(target.position));
                hit += covered && random.nextDouble() < DecoyCloud.CHANCE ? 0 : 1;
            }
        }
        assertTrue(fired > SHOTS / 2, "only " + fired + " shots at " + range);
        return hit / (double) fired;
    }

    @Test
    void withoutThemItHits() {
        assertTrue(hits(250, 0, 0, 0) > 0.95);
        assertTrue(hits(250, 40, 90, 0) > 0.95);
    }

    @Test
    void inTimeTheyUsuallyWork() {
        for (double early : new double[] {0.6, 1.0, 1.4}) {
            for (double heading : new double[] {0, 90}) {
                double share = hits(250, 40, heading, early);
                assertTrue(share < 0.36, "thrown " + early + " s before, heading " + heading + ", hit " + share);
                assertTrue(share > 0.1, "but it is no sure escape");
            }
        }
    }

    @Test
    void thrownTooEarlyAtSpeedTheyAreLeftBehind() {
        assertTrue(hits(250, 40, 0, 4) > 0.65);
        assertTrue(hits(250, 40, 90, 4) > 0.9);
    }

    @Test
    void inAHoverThereIsMoreTime() {
        assertTrue(hits(250, 0, 0, 3.5) < 0.3);
    }
}
