package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.FuelTank;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole flights of the surveillance drone, from standing on its tail to standing there again. */
class SurveyPilotTest {

    /** One drone over a made-up land. */
    private static final class Flight {
        final SurveyPilot pilot = new SurveyPilot(Vehicles.VBAT);
        final VehicleBody body = new VehicleBody(Vehicles.VBAT, VehicleState.parked(new Vec3(0, 0, 0), VehicleState.facing(0)));
        final FuelTank fuel = new FuelTank(Vehicles.VBAT);
        final SurveyPilot.Land land;
        double lowest = Double.POSITIVE_INFINITY;
        double highest;
        double tilted;
        double seconds;

        Flight(SurveyPilot.Land land) {
            this.land = land;
            fuel.set(Vehicles.VBAT.fuel().litres());
        }

        Ground ground() {
            List<Box> boxes = new ArrayList<>();
            Vec3 p = body.state().position();
            for (int x = (int) Math.floor(p.x()) - 4; x <= p.x() + 4; x++) {
                for (int z = (int) Math.floor(p.z()) - 4; z <= p.z() + 4; z++) {
                    double h = land.height(x + 0.5, z + 0.5);
                    if (p.y() < h + 6) {
                        boxes.add(new Box(x, h - 3, z, x + 1, h, z + 1));
                    }
                }
            }
            return Ground.of(boxes);
        }

        void tick(SurveyPilot.Hands hands) {
            VehicleState now = body.state();
            boolean runs = !fuel.isEmpty() && pilot.isAway();
            body.handle(fuel.isEmpty() ? 0 : 1, 0);
            body.turnRotor(runs);
            body.tick(pilot.fly(now, land, hands, fuel.litres()), ground());
            if (runs) {
                fuel.burn(0, body.state().throttle());
            }
            seconds += 0.05;
            double above = now.position().y() - land.height(now.position().x(), now.position().z());
            if (pilot.phase() == SurveyPilot.Phase.ROUTE || pilot.phase() == SurveyPilot.Phase.CIRCLING) {
                lowest = Math.min(lowest, above);
            }
            highest = Math.max(highest, above);
            tilted = Math.max(tilted, Math.toDegrees(Math.acos(Vec3.clamp(now.up().y(), -1, 1))));
        }

        boolean until(Predicate<Flight> done, double most) {
            double start = seconds;
            while (seconds - start < most) {
                tick(null);
                if (done.test(this)) {
                    return true;
                }
            }
            return false;
        }

    }

    private static final SurveyPilot.Land FLAT = (x, z) -> 0;
    private static final SurveyPilot.Land HILLS = (x, z) -> Math.floor(30 + 28 * Math.sin(x / 55) * Math.cos(z / 70) - 30 * Math.exp(-(x * x + z * z) / 900));

    private static Route route(Route.Shape shape, int laps, double... xz) {
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i < xz.length; i += 2) {
            points.add(new Vec3(xz[i], 0, xz[i + 1]));
        }
        return new Route(points, shape, laps, Route.Height.HIGH);
    }

    @Test
    void takesOffFliesItsRouteAndLandsWhereItStood() {
        Flight f = new Flight(FLAT);
        Route route = route(Route.Shape.PATH, 1, 300, 100, 400, 500, -100, 400);
        assertTrue(f.pilot.send(route, f.body.state(), f.fuel.litres()));
        double full = f.fuel.litres();
        f.until(x -> false, 24);
        assertTrue(f.tilted > 75, "it flies on its wings, not at " + f.tilted);
        double[] off = new double[1];
        assertTrue(f.until(x -> {
            if (x.pilot.phase() == SurveyPilot.Phase.ROUTE && x.pilot.along() > 60) {
                off[0] = Math.max(off[0], x.pilot.plan().at(x.pilot.along()).horizontalDistance(x.body.state().position()));
            }
            return x.pilot.phase() == SurveyPilot.Phase.LANDING;
        }, 200), "it should come home");
        assertTrue(off[0] < 9, "it should fly the line on the map, not " + off[0] + " blocks beside it");
        f.until(x -> !x.pilot.isAway(), 30);
        f.until(x -> false, 3);
        assertFalse(f.pilot.isAway(), "it should have landed");
        assertTrue(f.body.state().position().horizontalLength() < 1.5 && Math.abs(f.body.state().position().y()) < 0.1, "where it stood, not " + f.body.state().position());
        assertTrue(f.body.state().up().y() > 0.99, "upright");
        double burnt = full - f.fuel.litres();
        double planned = f.pilot.plan().litres();
        assertTrue(burnt < planned && burnt > planned * 0.6, "the map should tell the truth about fuel: " + burnt + " of " + planned);
    }

    @Test
    void watchesFromHighUpAndComesDownInCircles() {
        for (SurveyPilot.Land land : List.of(FLAT, HILLS)) {
            Flight f = new Flight(land);
            double y = land.height(0, 0);
            f.body.set(VehicleState.parked(new Vec3(0, y, 0), VehicleState.facing(0)));
            Vec3 spot = new Vec3(150, 0, 60);
            assertTrue(f.pilot.send(new Route(List.of(spot), Route.Shape.WATCH, 3, Route.Height.TOP), f.body.state(), f.fuel.litres()));
            f.until(x -> false, 90);
            double above = f.body.state().position().y() - land.height(f.body.state().position().x(), f.body.state().position().z());
            assertTrue(above > 180, "out of reach, not at " + above);
            double off = f.body.state().position().horizontalDistance(spot);
            assertTrue(off > 95 && off < 145, "round the spot, not " + off + " from it");
            assertTrue(f.until(x -> !x.pilot.isAway(), 300), "it should land again");
            assertTrue(f.body.state().position().distance(new Vec3(0, y, 0)) < 1.6, "where it stood, not " + f.body.state().position());
            double burnt = Vehicles.VBAT.fuel().litres() - f.fuel.litres();
            double planned = f.pilot.plan().litres();
            double spare = land == FLAT ? 0 : Vehicles.VBAT.fuel().litres() * RoutePlan.RESERVE / 2;
            assertTrue(burnt < planned + spare && burnt > planned * 0.6, "the map should tell the truth about fuel: " + burnt + " of " + planned);
        }
    }

    /** From every height, and called back in the middle of anything, it stops high above its pad and comes straight down. */
    @Test
    void neverSlidesInAlongTheGround() {
        for (Route.Height height : Route.Height.values()) {
            for (int calledBack = 0; calledBack <= 3; calledBack++) {
                Flight f = new Flight(FLAT);
                assertTrue(f.pilot.send(new Route(List.of(new Vec3(0, 0, 300)), Route.Shape.PATH, 1, height), f.body.state(), f.fuel.litres()));
                if (calledBack > 0) {
                    f.until(x -> false, 12 * calledBack);
                    for (int i = 0; i < 100 && calledBack == 3; i++) {
                        f.tick(new SurveyPilot.Hands(0.4, -1, false)); // diving at the time
                    }
                    f.pilot.recall();
                }
                double[] beside = {0};
                assertTrue(f.until(x -> {
                    Vec3 at = x.body.state().position();
                    if (x.pilot.phase() == SurveyPilot.Phase.LANDING && at.y() < 10) {
                        beside[0] = Math.max(beside[0], at.horizontalLength());
                    }
                    return !x.pilot.isAway();
                }, 400), "it should land from " + height);
                assertTrue(beside[0] < 1, "straight down, not " + beside[0] + " beside its pad from " + height + ", called back " + calledBack);
            }
        }
    }

    /** Blown aside or put down short, it goes up and over and never along the ground. */
    @Test
    void goesUpFirstWhenItIsLowAndNotOverItsPad() {
        Flight f = new Flight(FLAT);
        f.body.set(VehicleState.parked(new Vec3(30, 2, 0), VehicleState.facing(0)));
        f.body.setRotorSpeed(1);
        f.pilot.restore(SurveyPilot.Phase.LANDING, null, Vec3.ZERO, 0, true);
        assertTrue(f.until(x -> x.body.state().position().horizontalLength() < 27, 30));
        assertTrue(f.body.state().position().y() > 8, "up first, not at " + f.body.state().position().y());
        assertTrue(f.until(x -> !x.pilot.isAway(), 60) && f.body.state().position().horizontalLength() < 1, "and then down onto it");
    }

    @Test
    void turnsAboutOnTheLevel() {
        Flight f = new Flight(FLAT);
        assertTrue(f.pilot.send(new Route(route(Route.Shape.PATH, 1, 0, -140).points(), Route.Shape.PATH, 1, Route.Height.LOW), f.body.state(), f.fuel.litres()));
        f.until(x -> x.body.state().position().y() > 35, 40);
        double[] lowest = {1000};
        assertTrue(f.until(x -> {
            lowest[0] = Math.min(lowest[0], x.body.state().position().y());
            return x.pilot.phase() == SurveyPilot.Phase.HOMING;
        }, 60), "there and back");
        assertTrue(lowest[0] > 32, "it should not dive to turn round, but was at " + lowest[0]);
        // And told to go straight back the way it came
        Flight g = new Flight(FLAT);
        g.pilot.send(route(Route.Shape.PATH, 1, 600, 0), g.body.state(), g.fuel.litres());
        g.until(x -> x.pilot.along() > 300, 60);
        g.pilot.recall();
        lowest[0] = 1000;
        assertTrue(g.until(x -> {
            lowest[0] = Math.min(lowest[0], x.body.state().position().y());
            return x.pilot.phase() == SurveyPilot.Phase.LANDING;
        }, 60), "straight home");
        assertTrue(lowest[0] > 40, "nor then, but was at " + lowest[0]);
    }

    @Test
    void keepsClearOfHills() {
        Flight f = new Flight(HILLS);
        assertTrue(f.pilot.send(new Route(route(Route.Shape.LOOP, 1, 200, 0, 300, 300, -200, 300).points(), Route.Shape.LOOP, 1, Route.Height.LOW), f.body.state(), f.fuel.litres()));
        assertTrue(f.until(x -> !x.pilot.isAway(), 300), "it should land again");
        assertTrue(f.lowest > 10, "not " + f.lowest + " above the land");
    }

    @Test
    void comesHomeWhileTheFuelLasts() {
        Flight f = new Flight(FLAT);
        assertTrue(f.pilot.send(route(Route.Shape.PATH, 1, 1500, 0, 1500, 600), f.body.state(), f.fuel.litres()));
        assertTrue(f.until(x -> x.body.state().position().x() > 900, 120));
        f.fuel.set(f.pilot.homeward(f.body.state()));
        f.tick(null);
        assertEquals(SurveyPilot.Phase.HOMING, f.pilot.phase());
        assertTrue(f.until(x -> !x.pilot.isAway(), 200) && !f.fuel.isEmpty(), "it should get there");
    }

    @Test
    void letsSomebodySteerAndGoesOnWithoutThem() {
        Flight f = new Flight(FLAT);
        f.pilot.send(route(Route.Shape.LOOP, 3, 300, 0, 300, 300, 0, 300), f.body.state(), f.fuel.litres());
        f.until(x -> x.pilot.along() > 250, 60);
        for (int i = 0; i < 100; i++) {
            f.tick(new SurveyPilot.Hands(1, 0, false));
        }
        assertEquals(SurveyPilot.Phase.STEERED, f.pilot.phase());
        for (int i = 0; i < 200; i++) {
            f.tick(new SurveyPilot.Hands(0, 0, true));
        }
        assertTrue(f.body.state().velocity().length() < 0.5 && f.body.state().up().y() > 0.97, "told to stop, it hangs still");
        f.tick(null);
        assertEquals(SurveyPilot.Phase.CIRCLING, f.pilot.phase());
        assertTrue(f.until(x -> x.pilot.phase() == SurveyPilot.Phase.ROUTE, 25), "nobody came back");
        assertTrue(f.until(x -> !x.pilot.isAway(), 400), "and home at the end");
    }

    @Test
    void aSavedFlightGoesOn() {
        Flight f = new Flight(FLAT);
        f.pilot.send(route(Route.Shape.PATH, 1, 300, 0, 300, 300), f.body.state(), f.fuel.litres());
        f.until(x -> x.pilot.along() > 200, 60);
        Flight g = new Flight(FLAT);
        g.body.set(f.body.state());
        g.body.setRotorSpeed(1);
        g.pilot.restore(f.pilot.phase(), f.pilot.route(), f.pilot.home(), f.pilot.along(), f.pilot.isFinished());
        double lowest = 1000;
        for (int i = 0; i < 100; i++) {
            g.tick(null);
            lowest = Math.min(lowest, g.body.state().position().y());
        }
        assertTrue(lowest > 70, "it should not drop, but was at " + lowest);
        assertTrue(g.until(x -> !x.pilot.isAway(), 200));
    }

    @Test
    void withoutFuelItComesDown() {
        Flight f = new Flight(FLAT);
        f.pilot.send(route(Route.Shape.PATH, 1, 600, 0), f.body.state(), f.fuel.litres());
        f.until(x -> x.pilot.along() > 300, 60);
        f.fuel.set(0);
        assertTrue(f.until(x -> x.body.state().position().y() < 3, 60), "it cannot stay up");
    }
}
