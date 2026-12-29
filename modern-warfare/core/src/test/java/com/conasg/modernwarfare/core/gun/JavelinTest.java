package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.HunterFlight;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Whether it finds its target, comes down on the roof, and what is left of a tank then. */
class JavelinTest {

    private static final double TICK = 0.05;
    private static final double[] RANGES = {40, 60, 90, 150, 250, 380};

    private static Vec3 raised(double bearing, double up) {
        return LauncherSpec.direction(bearing, up);
    }

    /**
     * Fires at a vehicle that stands at the origin, or drives ahead.
     *
     * @return what is left of it, or null if the missile missed or was not armed
     */
    private static VehicleDamage strike(VehicleSpec at, double range, double bearing, double speed, boolean above) {
        Vec3 from = LauncherSpec.direction(bearing, 0).scale(range).add(0, 1.6, 0);
        HunterFlight missile = new HunterFlight(HunterFlight.Profile.SHOULDER, from, raised(bearing + 180, above ? 14 : 3), Vec3.ZERO);
        Vec3 stands = Vec3.ZERO;
        Vec3 moving = new Vec3(0, 0, speed);
        for (int i = 0; i < 260; i++) {
            Vec3 before = missile.position().sub(stands);
            missile.step(stands.add(at.balance()), moving, above);
            stands = stands.add(moving.scale(TICK));
            Vec3 step = missile.position().sub(stands).sub(before);
            for (Box hull : at.hull()) {
                if (hull.enteredAt(before, step) <= 1) {
                    if (!missile.isArmed()) {
                        return null;
                    }
                    VehicleDamage damage = new VehicleDamage(at);
                    damage.shell(before, step.normalize(), ShellKind.JAVELIN);
                    return damage;
                }
            }
            if (missile.position().y() < 0) {
                return null;
            }
        }
        return null;
    }

    @Test
    void oneFromAboveIsEnoughForAnyVehicle() {
        for (VehicleSpec at : List.of(Vehicles.LEOPARD, Vehicles.BRADLEY, Vehicles.PZH, Vehicles.GEPARD, Vehicles.UTILITY_TRUCK)) {
            for (double range : RANGES) {
                for (int bearing = 0; bearing < 360; bearing += 45) {
                    for (double speed : new double[] {0, 14}) {
                        VehicleDamage damage = strike(at, range, bearing, speed, true);
                        String what = at.id() + " at " + range + ", bearing " + bearing + ", speed " + speed;
                        assertTrue(damage != null, "missed " + what);
                        assertTrue(damage.isBurning() || damage.isWreck(), what + " has " + damage.health() + " left");
                    }
                }
            }
        }
    }

    @Test
    void fliedStraightItMeetsTheFrontOfATank() {
        VehicleDamage damage = strike(Vehicles.LEOPARD, 100, 0, 0, false);
        assertTrue(damage != null && !damage.isBurning() && damage.health() > 0.7);
    }

    @Test
    void itsMotorLightsWellInFrontOfWhoeverFired() {
        HunterFlight missile = new HunterFlight(HunterFlight.Profile.SHOULDER, new Vec3(0, 1.6, 0), raised(0, 3), Vec3.ZERO);
        while (!missile.isBurning()) {
            missile.step(new Vec3(0, 1, 100), Vec3.ZERO, false);
            assertTrue(missile.position().y() > 1);
        }
        assertTrue(missile.position().z() > 4, "only " + missile.position().z());
        assertFalse(missile.isArmed());
    }

    @Test
    void itNeedsAWhileToKnowATargetAndForgetsOneThatStaysHidden() {
        SeekerLock lock = new SeekerLock();
        for (int i = 0; i < SeekerLock.TAKES; i++) {
            assertFalse(lock.isLocked());
            lock.hold();
        }
        assertTrue(lock.isLocked());
        for (int i = 0; i < 6; i++) {
            assertFalse(lock.lose());
        }
        lock.hold();
        assertTrue(lock.isLocked(), "a short glance away does no harm");
        int ticks = 1;
        while (!lock.lose()) {
            ticks++;
        }
        assertTrue(ticks < 20);
        assertEquals(0, lock.held());
    }

    @Test
    void itCanBeFiredIndoorsButNotWithTheBackToAWall() {
        assertEquals(0, BackBlast.comesBackSoftly(1.5), 1e-9);
        assertTrue(BackBlast.comesBackSoftly(0) > 3 && BackBlast.comesBackSoftly(0) < 8);
        assertTrue(BackBlast.hurtsSoftly(1, 0) > 8, "right behind it is no place to stand");
        assertEquals(0, BackBlast.hurtsSoftly(5.5, 0), 1e-9);
    }
}
