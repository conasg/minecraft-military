package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.intercept.AirShot;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a plane lets go of: bombs, cruise missiles and missiles against aircraft. */
class AirLaunchTest {

    private static final double DT = 1.0 / 80;
    private static final ArmsSpec ARMS = Vehicles.GRIPEN.arms().orElseThrow();

    /** Something that flies on, and may turn hard once a missile is near. */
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

        void fly(double turns) {
            velocity = velocity.rotateAroundAxis(Vec3.UP, turns * DT);
            position = position.add(velocity.scale(DT));
        }
    }

    /**
     * Share of missiles that hit, of those that the sight says would.
     *
     * @param g    how hard the target turns
     * @param when how near the missile is when it begins to
     */
    private static double hits(double range, double speed, double g, double when) {
        double turns = g * 18 / speed;
        int hit = 0;
        int fired = 0;
        MissileState from = new MissileState(new Vec3(0, 130, 0), new Vec3(0, -3, 62));
        for (int i = 0; i < 40; i++) {
            double bearing = (i % 9 - 4) * Math.toRadians(5);
            double heading = i * Math.PI * 2 / 40;
            Aircraft target = new Aircraft(new Vec3(Math.sin(bearing) * range, 120 + i % 5 * 12, Math.cos(bearing) * range),
                    new Vec3(Math.sin(heading) * speed, 0, Math.cos(heading) * speed));
            if (!AirShot.reaches(from, target.position, target.velocity)) {
                continue;
            }
            fired++;
            Flight missile = LaunchScenario.airToAir(from, target, (x, z) -> 0,
                    InterceptorProfiles.ANTI_AIR, new MarkerWarhead(), new InterceptorFuze(AirShot.ARMS_AFTER));
            while (!missile.status().isTerminal()) {
                missile.step(DT);
                target.fly(missile.state().position().distance(target.position()) < when ? turns : 0);
            }
            hit += missile.status() == FlightStatus.HIT ? 1 : 0;
        }
        assertTrue(fired >= 14, "only " + fired + " of 40 in reach at " + range);
        return hit / (double) fired;
    }

    @Test
    void theCarriedStoresMatchTheirPlaces() {
        assertEquals(List.of(ShellKind.SEEKER, ShellKind.HARM, ShellKind.CRUISE, ShellKind.BOMB, ShellKind.FIGHTER_GUN), ARMS.choices(0, false));
        for (ShellKind kind : ARMS.rails().keySet()) {
            assertEquals(ARMS.room(kind), ARMS.rails().get(kind).places().size(), kind + " needs a place for each");
        }
    }

    @Test
    void aBombLandsWhereTheSightSays() {
        for (Vec3 speed : List.of(new Vec3(0, 0, 65), new Vec3(20, -35, 40), new Vec3(-30, 25, 30))) {
            MissileState from = new MissileState(new Vec3(3, 140, -8), speed);
            BombFall.Landing said = BombFall.landing(from, (x, z) -> 60 + Math.floor(z / 40)).orElseThrow();
            BombFall bomb = new BombFall(from, (x, z) -> 60 + Math.floor(z / 40), new HighExplosiveWarhead());
            while (!bomb.status().isTerminal()) {
                bomb.step(DT);
            }
            assertTrue(bomb.impactPoint().distance(said.at()) < 0.01, bomb.impactPoint() + " was to be " + said.at());
            assertEquals(said.seconds(), bomb.totalTime(), 0.06);
            assertNotNull(bomb.impactReport());
        }
        // Level at full speed from sixty blocks up it goes about as far as the land can be seen
        double ahead = BombFall.landing(new MissileState(new Vec3(0, 60, 0), new Vec3(0, 0, 65)), (x, z) -> 0).orElseThrow().at().z();
        assertTrue(ahead > 120 && ahead < 175, "it lands " + ahead + " ahead");
    }

    @Test
    void aBombLetGoTooLowIsADud() {
        MissileState low = new MissileState(new Vec3(0, 6, 0), new Vec3(0, 0, 50));
        assertFalse(BombFall.landing(low, (x, z) -> 0).orElseThrow().isArmed());
        BombFall bomb = new BombFall(low, (x, z) -> 0, new HighExplosiveWarhead());
        for (int i = 0; i < 400; i++) {
            bomb.step(DT);
        }
        assertEquals(FlightStatus.CRASHED, bomb.status());
        assertNull(bomb.impactReport());
    }

    /** From any height a pilot would drop it, whichever way the target lies, it levels out and gets there. */
    @Test
    void aCruiseMissileFindsItsWayFromThePlane() {
        MissileConfig storm = MissileConfig.builder().maxThrustAccel(44.8).dragCoeff(0.007).aeroTurnCoeff(0.12).maxLateralG(15)
                .acquisitionExitSpeed(36).cruiseClearance(9).lookAhead(42).terminalRange(110).popUpHeight(24).commitRange(28)
                .hitRadius(2.2).build();
        for (double height : new double[] {25, 60, 200}) {
            for (int i = 0; i < 12; i++) {
                double bearing = i * Math.PI / 6;
                Vec3 target = new Vec3(Math.sin(bearing) * 700, 0, Math.cos(bearing) * 700);
                Flight missile = LaunchScenario.dropped(new MissileState(new Vec3(0, height, 0), new Vec3(0, -4, 55)), target,
                        (x, z) -> 0, storm, new MarkerWarhead());
                while (!missile.status().isTerminal()) {
                    missile.step(DT);
                }
                assertTrue(missile.impactPoint().distance(target) < 6, missile.status() + " from " + height + " towards " + Math.toDegrees(bearing)
                        + " ended at " + missile.impactPoint());
            }
        }
    }

    /** Running straight away from far off is the only way to stay ahead of it, and the pilot is told before firing. */
    @Test
    void flyingStraightDoesNotSaveAnAircraft() {
        for (double range = 120; range <= 400; range += 70) {
            assertTrue(hits(range, 50, 0, 0) > 0.95, "helicopter at " + range + ": " + hits(range, 50, 0, 0));
            assertTrue(hits(range, 20, 0, 0) > 0.95, "drone at " + range + ": " + hits(range, 20, 0, 0));
        }
    }

    @Test
    void thePilotKnowsWhatIsOutOfReach() {
        MissileState from = new MissileState(new Vec3(0, 130, 0), new Vec3(0, -3, 62));
        assertTrue(AirShot.reaches(from, new Vec3(0, 130, 200), new Vec3(0, 0, 50)));
        assertFalse(AirShot.reaches(from, new Vec3(0, 130, 380), new Vec3(0, 0, 50)));
        assertTrue(AirShot.reaches(from, new Vec3(0, 130, 380), new Vec3(0, 0, -50)));
    }

    @Test
    void aHardTurnAtTheRightMomentOftenDoes() {
        assertTrue(hits(120, 65, 4, 65) < 0.5, "fired from close by: " + hits(120, 65, 4, 65));
        assertTrue(hits(300, 65, 4, 200) < 0.4, "from far off: " + hits(300, 65, 4, 200));
        assertTrue(hits(300, 65, 4, 50) > 0.8, "but not at the last moment");
    }
}
