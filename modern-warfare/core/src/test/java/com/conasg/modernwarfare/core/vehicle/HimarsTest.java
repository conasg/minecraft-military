package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HimarsTest {

    private static final LauncherSpec SPEC = Vehicles.HIMARS.launcher().orElseThrow();
    private static final CraneSpec CRANE = SPEC.crane().orElseThrow();
    private static final VehicleState FLAT = VehicleState.parked(new Vec3(0, 64, 0), Quat.IDENTITY);

    private static RocketLauncher launcher(PodKind pod) {
        RocketLauncher l = new RocketLauncher(SPEC, Vehicles.HIMARS.hull());
        l.setPod(pod, pod == null ? 0 : pod.full());
        return l;
    }

    /** Runs both the launcher and the crane until the crane has done something, or has finished. */
    private static PodCrane.Event run(RocketLauncher l, int most) {
        for (int i = 0; i < most; i++) {
            l.tick(1, 1, false); // hands on the controls make no difference
            PodCrane.Event event = l.tickCrane(false);
            if (event != PodCrane.Event.NONE || !l.isCraneBusy()) {
                return event;
            }
        }
        throw new AssertionError("still at it after " + most / 20 + " s");
    }

    @Test
    void needsNoJacksAndHoldsOnePodAtATime() {
        RocketLauncher l = launcher(null);
        assertEquals(0, l.tubes());
        assertEquals(Snag.EMPTY, l.snag(false));
        l.setPod(PodKind.ROCKETS, PodKind.ROCKETS.full());
        assertEquals(6, l.rockets());
        l.layOn(0, 50);
        for (int i = 0; i < 400; i++) {
            l.tick(0, 0, false);
        }
        assertEquals(Snag.NONE, l.snag(false));
        assertFalse(l.isBraced());
        l.setPod(PodKind.MISSILE, PodKind.MISSILE.full());
        assertEquals(1, l.rockets());
        assertEquals(1, l.tubes());
        assertEquals(Snag.NONE, l.snag(false));
    }

    @Test
    void firesSixInHalfAMinute() {
        RocketLauncher l = launcher(PodKind.ROCKETS);
        l.layOn(40, 50);
        for (int i = 0; i < 400; i++) {
            l.tick(0, 0, false);
        }
        l.fire(6);
        int ticks = 0;
        int last = 0;
        int fired = 0;
        while (l.isFiring() && ticks < 2000) {
            if (l.tick(0, 0, false) >= 0) {
                fired++;
                last = ticks;
            }
            ticks++;
        }
        assertEquals(6, fired);
        assertTrue(last > 20 * 20 && last < 32 * 20, last / 20 + " s");
    }

    @Test
    void fetchesAPodAndPutsItDownAgain() {
        RocketLauncher l = launcher(null);
        Vec3 lying = new Vec3(4.6, PodKind.HALF_HEIGHT, -1.5);
        CraneSpec.Reach reach = CRANE.to(SPEC, lying, 0).orElseThrow();
        assertEquals(90, Math.abs(reach.swing()), 5, "it lies alongside, so it must swing round");
        l.work(reach, true);
        assertEquals(Snag.CRANE, l.snag(false));
        assertEquals(PodCrane.Event.GRAB, run(l, 20 * 40));
        Vec3 hook = hanging(l);
        assertTrue(hook.distance(lying) < 0.05, "the hook is at " + hook);
        l.setPod(PodKind.MISSILE, 1);
        assertEquals(PodCrane.Event.NONE, run(l, 20 * 30));
        assertFalse(l.isCraneBusy());
        assertEquals(0, l.crane().out());

        l.work(CRANE.to(SPEC, new Vec3(-4.2, 0.5, -2.5), 0).orElseThrow(), false);
        assertEquals(PodCrane.Event.LET_GO, run(l, 20 * 60));
        l.setPod(null, 0);
        run(l, 20 * 30);
        assertEquals(Snag.EMPTY, l.snag(false));
    }

    /** The middle of the pod on the hook, in the vehicle's space. */
    private static Vec3 hanging(RocketLauncher l) {
        PodCrane c = l.crane();
        return SPEC.tipped(CRANE.seat().add(0, -c.cable(), c.out() + c.slack() * c.lowered()), l.turn(), l.raise());
    }

    @Test
    void cannotReachOverTheCabOrFarAway() {
        assertTrue(CRANE.to(SPEC, new Vec3(0, 0.4, 5), 0).isEmpty(), "in front");
        assertTrue(CRANE.to(SPEC, new Vec3(9, 0.4, -1.7), 0).isEmpty(), "too far");
        assertTrue(CRANE.to(SPEC, new Vec3(4.5, -2, -1.7), 0).isEmpty(), "down a hole");
        assertTrue(CRANE.to(SPEC, new Vec3(-4.5, 0.4, -1.7), 30).isPresent(), "to the right");
        assertTrue(CRANE.to(SPEC, new Vec3(0, 0.4, -6.2), 0).isPresent(), "behind");
    }

    @Test
    void aHangingPodStaysClearOfTheTruck() {
        double half = PodKind.HALF_LENGTH;
        double wide = PodKind.HALF_WIDTH;
        for (int turn = (int) CRANE.aside(); turn <= 180; turn += 5) {
            for (double across = -wide; across <= wide; across += wide / 4) {
                for (double end = -half; end <= half; end += half / 4) {
                    Vec3 at = SPEC.onTurntable(new Vec3(across, 1, CRANE.middle(SPEC) + CRANE.shortest() + end), turn);
                    double clear = Vehicles.HIMARS.bounds().distance(at);
                    assertTrue(clear > 0.1, "turned " + turn + " it is " + clear + " from the truck");
                }
            }
        }
    }

    @Test
    void stopsWhereItIsAndDrawsItselfIn() {
        RocketLauncher l = launcher(null);
        l.work(CRANE.to(SPEC, new Vec3(4.6, 0.42, -1.75), 90).orElseThrow(), true);
        assertEquals(PodCrane.Event.GRAB, run(l, 800));
        RocketLauncher copy = launcher(null);
        l.setPod(PodKind.ROCKETS, 0b101);
        copy.unpack(l.packed());
        assertEquals(l.packed(), copy.packed());
        assertEquals(PodKind.ROCKETS, copy.pod());
        assertEquals(0b101, copy.fullTubes());
        assertTrue(copy.isCraneBusy());
        assertEquals(PodCrane.Event.NONE, run(copy, 800));
        assertEquals(0, copy.crane().cable());
        l.stopCrane();
        assertEquals(PodCrane.Event.NONE, run(l, 800));
        assertNull(launcher(null).pod());
    }

    @ParameterizedTest
    @EnumSource(PodKind.class)
    void landsOnTheTargetEvenIfItPointsAFewDegreesWrong(PodKind pod) {
        Random random = new Random(3);
        for (double range : new double[] {pod.nearest() + 10, 800, 1600, 2900}) {
            Vec3 target = new Vec3(range * 0.6, 70, range * 0.8);
            FireMission plan = FireMission.plan(FLAT, SPEC, target, pod).orElseThrow(() -> new AssertionError(pod + " " + range));
            assertTrue(SPEC.lowest() < plan.raise() && plan.raise() < SPEC.highest());
            for (double wrong : new double[] {0, 3, -3}) {
                Vec3 way = LauncherSpec.direction(plan.turn() + wrong, plan.raise() + wrong);
                Vec3 mouth = FLAT.toWorld(launcher(pod).mouth(0, plan.turn(), plan.raise()));
                FireMission.Shot shot = FireMission.shoot(mouth, way, target, pod, random);
                BallisticMissile rocket = new BallisticMissile(shot.rocket(), new InertWarhead(),
                        (x, z) -> Math.hypot(x, z) < 50 ? 64 : 70, shot.aim(),
                        shot.loft(), shot.bearing(), mouth);
                while (rocket.status() == FlightStatus.FLYING) {
                    rocket.step(1.0 / 80);
                }
                double off = rocket.impactPoint().horizontalDistance(target);
                assertTrue(off < pod.scatter() + 2.5, pod + " at " + range + ", " + wrong + " wrong: missed by " + off);
                double dive = Math.toDegrees(Math.asin(-rocket.state().velocity().normalize().y()));
                assertTrue(dive > 40, "came in at " + dive);
            }
        }
    }

    @Test
    void knowsHowFarItCanGo() {
        assertTrue(FireMission.plan(FLAT, SPEC, new Vec3(0, 64, 100), PodKind.ROCKETS).isEmpty());
        assertTrue(FireMission.plan(FLAT, SPEC, new Vec3(0, 64, 3900), PodKind.ROCKETS).isEmpty());
        assertTrue(FireMission.plan(FLAT, SPEC, new Vec3(0, 64, 3900), PodKind.MISSILE).isPresent());
    }
}
