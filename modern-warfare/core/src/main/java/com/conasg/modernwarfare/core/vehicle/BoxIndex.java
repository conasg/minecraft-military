package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/**
 * Finds the boxes of a {@link Ground} at a place without going through all of them. Under a large plane there are
 * thousands, and thousands of points of its hull ask about them many times in each tick.
 */
final class BoxIndex {

    private final Box[] boxes;
    private final int minX;
    private final int minZ;
    private final int wide;
    private final int deep;
    /** Where the list of each column begins in {@link #members}. The next one's beginning is its end. */
    private final int[] starts;
    /** Numbers of boxes, for each column in the order in which the ground lists them. */
    private final int[] members;

    BoxIndex(List<Box> ground) {
        boxes = ground.toArray(Box[]::new);
        double x0 = Double.POSITIVE_INFINITY;
        double z0 = Double.POSITIVE_INFINITY;
        double x1 = Double.NEGATIVE_INFINITY;
        double z1 = Double.NEGATIVE_INFINITY;
        for (Box box : boxes) {
            x0 = Math.min(x0, box.minX());
            z0 = Math.min(z0, box.minZ());
            x1 = Math.max(x1, box.maxX());
            z1 = Math.max(z1, box.maxZ());
        }
        minX = boxes.length == 0 ? 0 : floor(x0);
        minZ = boxes.length == 0 ? 0 : floor(z0);
        wide = boxes.length == 0 ? 0 : floor(x1) - minX + 1;
        deep = boxes.length == 0 ? 0 : floor(z1) - minZ + 1;
        starts = new int[wide * deep + 1];
        for (Box box : boxes) {
            for (int z = floor(box.minZ()) - minZ; z <= floor(box.maxZ()) - minZ; z++) {
                for (int x = floor(box.minX()) - minX; x <= floor(box.maxX()) - minX; x++) {
                    starts[z * wide + x + 1]++;
                }
            }
        }
        for (int i = 1; i < starts.length; i++) {
            starts[i] += starts[i - 1];
        }
        members = new int[starts[starts.length - 1]];
        int[] next = starts.clone();
        for (int i = 0; i < boxes.length; i++) {
            Box box = boxes[i];
            for (int z = floor(box.minZ()) - minZ; z <= floor(box.maxZ()) - minZ; z++) {
                for (int x = floor(box.minX()) - minX; x <= floor(box.maxX()) - minX; x++) {
                    members[next[z * wide + x]++] = i;
                }
            }
        }
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    /** The first box around a place, of those that reach into {@code near}, or null. */
    Box at(Vec3 place, Box near) {
        int x = floor(place.x()) - minX;
        int z = floor(place.z()) - minZ;
        if (x < 0 || z < 0 || x >= wide || z >= deep) {
            return null;
        }
        int column = z * wide + x;
        for (int i = starts[column]; i < starts[column + 1]; i++) {
            Box box = boxes[members[i]];
            if (box.contains(place) && box.overlaps(near)) {
                return box;
            }
        }
        return null;
    }

    boolean isEmpty() {
        return boxes.length == 0;
    }
}
