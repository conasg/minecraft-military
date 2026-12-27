package com.conasg.modernwarfare.core.vehicle;

import java.util.List;

/**
 * The solid blocks around a vehicle.
 *
 * @param boxes every solid shape near enough to touch
 * @param open  for each box, whether its top is clear, so that a wheel can stand on it
 * @param grip  how well tyres hold, 1 on firm ground
 * @param water height of the water surface here, or negative infinity
 * @param surface the water in more detail, for something that floats on it
 */
public record Ground(List<Box> boxes, boolean[] open, double grip, double water, Water surface) {

    public Ground(List<Box> boxes, boolean[] open, double grip, double water) {
        this(boxes, open, grip, water, (x, z) -> water);
    }

    /** The same ground with other water. */
    public Ground with(Water other) {
        return new Ground(boxes, open, grip, water, other);
    }

    private static final double NO_WATER = Double.NEGATIVE_INFINITY;

    public static Ground of(List<Box> boxes) {
        boolean[] open = new boolean[boxes.size()];
        for (int i = 0; i < open.length; i++) {
            open[i] = !coveredByAnother(boxes, boxes.get(i));
        }
        return new Ground(boxes, open, 1.0, NO_WATER);
    }

    private static boolean coveredByAnother(List<Box> boxes, Box box) {
        double x = (box.minX() + box.maxX()) / 2;
        double z = (box.minZ() + box.maxZ()) / 2;
        for (Box o : boxes) {
            if (o != box && x > o.minX() && x < o.maxX() && z > o.minZ() && z < o.maxZ()
                    && o.minY() <= box.maxY() + 0.01 && o.maxY() > box.maxY() + 0.01) {
                return true;
            }
        }
        return false;
    }
}
