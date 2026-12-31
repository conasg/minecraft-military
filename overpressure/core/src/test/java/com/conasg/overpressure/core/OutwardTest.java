package com.conasg.overpressure.core;

import com.conasg.overpressure.core.world.Outward;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class OutwardTest {

    @Test
    void goesOverEverySquareOnceFromTheMiddleOut() {
        List<Outward.Step> steps = Outward.within(12);
        assertEquals(625, steps.size());
        assertEquals(625, new HashSet<>(steps).size());
        assertEquals(new Outward.Step(0, 0), steps.getFirst());
        double last = 0;
        for (Outward.Step step : steps) {
            double far = Math.hypot(step.x(), step.z());
            assertTrue(far >= last, "went back in at " + step);
            last = far;
        }
    }

    @Test
    void aRadiusOfNoneIsTheMiddleAlone() {
        assertEquals(List.of(new Outward.Step(0, 0)), Outward.within(0));
    }
}
