package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.FanSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutePlanTest {

    private static final Vec3 HOME = new Vec3(10, 70, -20);
    private static final FanSpec FAN = Vehicles.VBAT.fan().orElseThrow();
    private static final double FULL = Vehicles.VBAT.fuel().litres();
    private static final List<Vec3> SQUARE = List.of(new Vec3(200, 0, 200), new Vec3(700, 0, 200), new Vec3(700, 0, 700), new Vec3(200, 0, 700));

    private static RoutePlan plan(Route route) {
        return RoutePlan.of(route, HOME, Vehicles.VBAT);
    }

    @Test
    void startsAndEndsAtHomeWithBendsItCanFly() {
        RoutePlan plan = plan(new Route(SQUARE, Route.Shape.LOOP, 1, Route.Height.HIGH));
        assertEquals(HOME.withY(0), plan.line().getFirst());
        assertEquals(0, plan.line().getLast().horizontalDistance(HOME), 0.01);
        double sharpest = 0;
        for (int i = 2; i < plan.line().size() - 2; i++) {
            Vec3 a = plan.line().get(i).sub(plan.line().get(i - 1));
            Vec3 b = plan.line().get(i + 1).sub(plan.line().get(i));
            sharpest = Math.max(sharpest, Math.acos(Vec3.clamp(a.normalize().dot(b.normalize()), -1, 1)));
        }
        assertTrue(Math.toDegrees(sharpest) < 25, "no kinks of " + Math.toDegrees(sharpest) + " degrees");
        for (Vec3 corner : SQUARE) {
            double near = plan.line().stream().mapToDouble(corner::horizontalDistance).min().orElseThrow();
            assertTrue(near < FAN.tightest(), "it passes close to every point, not " + near);
        }
    }

    @Test
    void lanesSeeEverythingInside() {
        for (Route.Height high : Route.Height.values()) {
            Route route = new Route(SQUARE, Route.Shape.AREA, 1, high);
            RoutePlan plan = plan(route);
            for (int x = 205; x < 700; x += 15) {
                for (int z = 205; z < 700; z += 15) {
                    Vec3 at = new Vec3(x, 0, z);
                    double near = plan.line().stream().mapToDouble(at::horizontalDistance).min().orElseThrow();
                    assertTrue(near <= route.height().sees() + 6, "nobody saw " + at + ", " + near + " away");
                }
            }
        }
    }

    @Test
    void moreLapsTakeMoreFuelUntilThereIsTooLittle() {
        RoutePlan one = plan(new Route(SQUARE, Route.Shape.LOOP, 1, Route.Height.HIGH));
        RoutePlan three = plan(new Route(SQUARE, Route.Shape.LOOP, 3, Route.Height.HIGH));
        assertTrue(three.length() > one.length() + 3500);
        assertEquals(RoutePlan.Fuel.ENOUGH, one.fuel(FULL, FULL));
        Route greedy = new Route(SQUARE, Route.Shape.LOOP, Route.MOST_LAPS, Route.Height.HIGH);
        assertEquals(RoutePlan.Fuel.TOO_FAR, plan(greedy).fuel(FULL, FULL));
        Route shorter = RoutePlan.trimmed(greedy, HOME, Vehicles.VBAT, FULL);
        assertTrue(shorter.laps() > 1 && plan(shorter).fuel(FULL, FULL) == RoutePlan.Fuel.ENOUGH, "as many laps as fit, not " + shorter.laps());
        double range = (FULL - RoutePlan.litres(Vehicles.VBAT, 0)) / (RoutePlan.litres(Vehicles.VBAT, 1000) - RoutePlan.litres(Vehicles.VBAT, 0)) * 1000;
        assertTrue(range > 9000 && range < 20000, "range " + range);
    }

    @Test
    void trimsWhatIsTooFar() {
        Vec3 far = new Vec3(30_000, 0, 0);
        Route route = new Route(List.of(new Vec3(500, 0, 0), new Vec3(900, 0, 300), far), Route.Shape.PATH, 1, Route.Height.HIGH);
        assertEquals(2, RoutePlan.trimmed(route, HOME, Vehicles.VBAT, FULL).points().size());
        Route huge = new Route(List.of(new Vec3(100, 0, 0), new Vec3(6000, 0, 0), new Vec3(6000, 0, 6000), new Vec3(100, 0, 6000)), Route.Shape.AREA, 1, Route.Height.HIGH);
        Route smaller = RoutePlan.trimmed(huge, HOME, Vehicles.VBAT, FULL);
        assertTrue(smaller.isFinished() && plan(smaller).fuel(FULL, FULL) == RoutePlan.Fuel.ENOUGH);
    }

    @Test
    void aWatchCirclesItsSpot() {
        Vec3 spot = new Vec3(400, 0, 0);
        RoutePlan plan = plan(new Route(List.of(spot), Route.Shape.WATCH, 3, Route.Height.HIGH));
        assertTrue(Math.abs((plan.end() - plan.start()) / FAN.cruise() / 60 - 3) < 0.6, "three minutes, not " + (plan.end() - plan.start()) / FAN.cruise() / 60);
    }

    @Test
    void aLineDrawnByHandIsThinnedOut() {
        List<Vec3> drawn = new ArrayList<>();
        for (int i = 0; i <= 200; i++) {
            drawn.add(new Vec3(i * 3, 0, i < 100 ? Math.sin(i * 0.7) : (i - 100) * 3));
        }
        List<Vec3> kept = Route.simplify(drawn, 8);
        assertTrue(kept.size() >= 3 && kept.size() < 8, "not " + kept.size());
        assertFalse(plan(new Route(List.of(), Route.Shape.PATH, 1, Route.Height.HIGH)).length() > 0);
    }
}
