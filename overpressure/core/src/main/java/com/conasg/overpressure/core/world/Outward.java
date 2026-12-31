package com.conasg.overpressure.core.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The squares round a middle one, nearest first: the order in which land round an explosion starts to run. */
public final class Outward {

    /** A square, counted from the middle one. */
    public record Step(int x, int z) {
        private int distanceSquared() {
            return x * x + z * z;
        }
    }

    private Outward() {
    }

    /** Every square no more than {@code radius} away in x and in z. */
    public static List<Step> within(int radius) {
        List<Step> steps = new ArrayList<>((2 * radius + 1) * (2 * radius + 1));
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                steps.add(new Step(x, z));
            }
        }
        steps.sort(Comparator.comparingInt(Step::distanceSquared));
        return List.copyOf(steps);
    }
}
