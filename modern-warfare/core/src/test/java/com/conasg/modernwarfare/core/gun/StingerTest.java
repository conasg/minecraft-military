package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.flight.Flight;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;

/** Whether the Stinger catches helicopters, drones, and crossing jets, and respects its properties. */
class StingerTest {

    private static final double STEP = 0.05;

    private static final class Moving implements TargetSource {
        private Vec3 pos;
        private final Vec3 vel;

        Moving(Vec3 pos, Vec3 vel) {
            this.pos = pos;
            this.vel = vel;
        }

        void step() {
            pos = pos.add(vel.scale(STEP));
        }

        @Override
        public Vec3 position() {
            return pos;
        }

        @Override
        public Vec3 velocity() {
            return vel;
        }

        @Override
        public boolean isValid() {
            return true;
        }
    }

    private static FlightStatus shoot(Vec3 targetStart, Vec3 targetVel) {
        Vec3 from = new Vec3(0, 1.6, 0);
        Vec3 aim = targetStart.sub(from).normalize().add(0, 0.14, 0).normalize();
        Moving target = new Moving(targetStart, targetVel);
        Flight missile = LaunchScenario.airToAir(
                new MissileState(from, aim.scale(InterceptorProfiles.MANPADS.ejectSpeed())),
                target,
                (x, z) -> 0.0,
                InterceptorProfiles.MANPADS,
                new MarkerWarhead(),
                new InterceptorFuze(InterceptorProfiles.MANPADS_ARMS_AFTER));
        for (int i = 0; i < 300 && !missile.status().isTerminal(); i++) {
            missile.step(STEP);
            target.step();
        }
        return missile.status();
    }

    @Test
    void catchesHelicoptersDronesAndCrossingJets() {
        assertEquals(FlightStatus.HIT, shoot(new Vec3(0, 35, 90), Vec3.ZERO), "hovering helicopter");
        assertEquals(FlightStatus.HIT, shoot(new Vec3(0, 45, 180), new Vec3(22, 0, 0)), "crossing helicopter");
        assertEquals(FlightStatus.HIT, shoot(new Vec3(0, 80, 260), new Vec3(50, 0, -10)), "crossing jet");
        assertEquals(FlightStatus.HIT, shoot(new Vec3(0, 22, 55), new Vec3(10, 2, -6)), "close drone");
    }

    @Test
    void gunKindPropertiesAreDistinctFromJavelin() {
        assertTrue(GunKind.STINGER.locksOn());
        assertTrue(GunKind.STINGER.huntsAir());
        assertTrue(GunKind.STINGER.isLauncher());
        assertFalse(GunKind.STINGER.isThrownAway());
        assertFalse(GunKind.STINGER.hasThermalCamera());
        assertFalse(GunSetup.of(GunKind.STINGER).fillsTheEye());
        assertFalse(GunKind.STINGER.hasChoice());
        assertFalse(GunKind.JAVELIN.huntsAir());
        assertTrue(GunKind.JAVELIN.hasThermalCamera());
    }
}
