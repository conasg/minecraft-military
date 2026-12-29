package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.vehicle.SeatTip.Extras;
import com.conasg.modernwarfare.core.vehicle.SeatTip.Kind;
import com.conasg.modernwarfare.core.vehicle.SeatTip.Launcher;
import com.conasg.modernwarfare.core.vehicle.SeatTip.Now;
import com.conasg.modernwarfare.core.vehicle.SeatTip.Sight;
import com.conasg.modernwarfare.core.vehicle.SeatTip.Weapons;
import org.junit.jupiter.api.Test;

import java.util.List;

class CoachTest {

    private static final Extras PLAIN = new Extras(false, false, false, false, false, false, false);
    private static final Weapons ARMED = new Weapons(true, Sight.NONE, Launcher.NONE, false, false);

    private static List<SeatTip> plane(boolean flying, boolean rolls, boolean arrived, double speed, double height, double throttle, boolean wheels) {
        return SeatTip.of(new Now(Kind.PLANE, true, true, flying, rolls, arrived, speed, height, throttle, wheels, false, false, ARMED, PLAIN));
    }

    private static List<Coach.Line> run(Coach coach, List<SeatTip> useful, int ticks) {
        List<Coach.Line> last = List.of();
        for (int i = 0; i < ticks; i++) {
            last = coach.tick(useful, false);
        }
        return last;
    }

    @Test
    void aFlightIsExplainedStepByStep() {
        assertEquals(List.of(SeatTip.THROTTLE), plane(false, false, false, 0, 0, 0, true));
        assertEquals(List.of(), plane(false, false, true, 12, 0, 1, true), "nothing to do but wait");
        assertEquals(List.of(SeatTip.LOOK), plane(false, true, true, 30, 0, 1, true));
        assertEquals(List.of(SeatTip.WHEELS_UP), plane(true, true, true, 60, 80, 1, true));
        assertTrue(plane(true, true, true, 60, 80, 1, false).containsAll(List.of(SeatTip.FIRE, SeatTip.LOOK_AROUND, SeatTip.EJECT)));
        assertEquals(List.of(), plane(true, true, true, 34, 12, 0.2, true), "no reading during a landing");
        assertEquals(List.of(SeatTip.BRAKES), plane(false, false, true, 20, 0, 0, true));
        assertEquals(List.of(SeatTip.GET_OUT), plane(false, false, true, 0, 0, 0, true));
    }

    @Test
    void aGunnerIsToldHowToOpenTheSightAndThenHowToFire() {
        Weapons shut = new Weapons(false, Sight.CLOSED, Launcher.NONE, false, false);
        Weapons open = new Weapons(false, Sight.OPEN, Launcher.NONE, false, false);
        assertEquals(List.of(SeatTip.SIGHT), SeatTip.of(new Now(Kind.GROUND, false, true, false, false, false, 10, 0, 0, false, false, false, shut, PLAIN)));
        var firing = SeatTip.of(new Now(Kind.GROUND, false, true, false, false, false, 10, 0, 0, false, false, false, open, PLAIN));
        assertEquals(SeatTip.FIRE, firing.getFirst());
        assertFalse(firing.contains(SeatTip.SIGHT));
    }

    @Test
    void neverMoreThanAFewAtOnce() {
        assertEquals(Coach.AT_ONCE, run(new Coach(), List.of(SeatTip.values()), 1).size());
    }

    @Test
    void whatIsKnownIsNotSaidAgain() {
        Coach coach = new Coach();
        List<SeatTip> useful = List.of(SeatTip.WHEELS_UP);
        for (int flight = 0; flight < Coach.KNOWS; flight++) {
            assertEquals(1, run(coach, useful, 20).size(), "flight " + flight);
            coach.used(SeatTip.WHEELS_UP);
            assertTrue(run(coach, List.of(), 1).getFirst().done(), "it nods");
            assertEquals(0, run(coach, List.of(), 400).size());
        }
        assertTrue(coach.isKnown(SeatTip.WHEELS_UP));
        assertEquals(0, run(coach, useful, 1).size());

        Coach later = new Coach();
        later.recall(SeatTip.WHEELS_UP, coach.remember(SeatTip.WHEELS_UP));
        assertEquals(0, run(later, useful, 1).size(), "nor after the game was closed");
        later.forget();
        assertEquals(1, run(later, useful, 1).size());
    }

    @Test
    void aHeldKeyCountsOnce() {
        Coach coach = new Coach();
        for (int i = 0; i < 300; i++) {
            coach.used(SeatTip.DRIVE);
            coach.tick(List.of(SeatTip.DRIVE), false);
        }
        assertFalse(coach.isKnown(SeatTip.DRIVE));
    }

    @Test
    void itGoesAwayByItselfAndGivesUpInTheEnd() {
        Coach coach = new Coach();
        List<SeatTip> useful = List.of(SeatTip.WINDOW);
        for (int i = 0; i < Coach.PATIENCE; i++) {
            assertEquals(1, run(coach, useful, Coach.STAYS).size(), "showing " + i);
            assertEquals(0, run(coach, useful, 500).size(), "it does not stay for ever");
            run(coach, List.of(), 300);
        }
        assertEquals(0, run(coach, useful, 1).size());
    }

    @Test
    void itKeepsQuietWhenAskedTo() {
        Coach coach = new Coach();
        assertEquals(0, coach.tick(List.of(SeatTip.LIGHTS), true).size());
        assertEquals(1, coach.tick(List.of(SeatTip.LIGHTS), false).size(), "and says it afterwards");
    }

    @Test
    void aSpoiltFileDoesNoHarm() {
        Coach coach = new Coach();
        coach.recall(SeatTip.LIGHTS, "many, times");
        coach.recall(SeatTip.LIGHTS, "");
        assertFalse(coach.isKnown(SeatTip.LIGHTS));
    }
}
