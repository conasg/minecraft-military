package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.flight.Flight;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;

/** A plane's missile against another aircraft: the same rocket as a battery's, but already high and fast. */
public final class AirShot {

    /** How far from the plane before it can burst. */
    public static final double ARMS_AFTER = 30;

    private static final double STEP = 0.05;
    /** The ground plays no part in whether it could get there. */
    private static final double NO_GROUND = -1.0e6;

    private AirShot() {
    }

    /** Something that goes on the way it is going. */
    private static final class Steady implements TargetSource {
        private final Vec3 velocity;
        private Vec3 position;

        Steady(Vec3 position, Vec3 velocity) {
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

    /** Whether a missile let go now would catch something that does not turn. Flies the whole way to find out. */
    public static boolean reaches(MissileState from, Vec3 target, Vec3 moving) {
        Steady prey = new Steady(target, moving);
        Flight missile = LaunchScenario.airToAir(from, prey, (x, z) -> NO_GROUND,
                InterceptorProfiles.ANTI_AIR.toBuilder().minWorldY(NO_GROUND).build(), new MarkerWarhead(), new InterceptorFuze(ARMS_AFTER));
        while (!missile.status().isTerminal()) {
            missile.step(STEP);
            prey.position = prey.position.add(moving.scale(STEP));
        }
        return missile.status() == FlightStatus.HIT;
    }
}
