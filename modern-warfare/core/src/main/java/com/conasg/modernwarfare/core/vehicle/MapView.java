package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * A square map with the vehicle in its middle and whatever lies ahead of it at the top.
 *
 * @param x     where the vehicle is
 * @param z     where the vehicle is
 * @param sin   how far its nose lies toward x, out of 1
 * @param cos   the same toward z
 * @param half  half as wide as the map, on the screen
 * @param scale how long a block is there
 */
public record MapView(double x, double z, double sin, double cos, double half, double scale) {

    /** For a vehicle whose nose lies toward (sin, cos) of this angle. */
    public static MapView of(double x, double z, double ahead, double half, double scale) {
        return new MapView(x, z, Math.sin(ahead), Math.cos(ahead), half, scale);
    }

    /** A place on the map, to the right of its middle and above it. */
    public record Spot(double right, double up) {
    }

    public Spot spot(double atX, double atZ) {
        return along(atX - x, atZ - z, scale);
    }

    private Spot along(double dx, double dz, double by) {
        return new Spot((dz * sin - dx * cos) * by, (dx * sin + dz * cos) * by);
    }

    /** Where north leaves the map, this far in from its edge. */
    public Spot north(double inset) {
        Spot way = along(0, -1, 1);
        double reach = (half - inset) / Math.max(Math.abs(way.right), Math.abs(way.up));
        return new Spot(way.right * reach, way.up * reach);
    }

    /** What can be seen of an upright square of land, corner by corner against the clock. Empty if it lies off the map. */
    public List<Spot> square(double west, double north, double side) {
        Spot middle = spot(west + side / 2, north + side / 2);
        if (Math.max(Math.abs(middle.right), Math.abs(middle.up)) > half + side * scale) {
            return List.of();
        }
        List<Spot> shape = List.of(spot(west, north), spot(west, north + side), spot(west + side, north + side), spot(west + side, north));
        if (shape.stream().allMatch(s -> Math.abs(s.right) <= half && Math.abs(s.up) <= half)) {
            return shape;
        }
        for (int edge = 0; edge < 4 && !shape.isEmpty(); edge++) {
            shape = cut(shape, edge);
        }
        return shape.size() < 3 ? List.of() : shape;
    }

    /** How far inside one of the four edges it is. */
    private double inside(Spot s, int edge) {
        return switch (edge) {
            case 0 -> half - s.right;
            case 1 -> half + s.right;
            case 2 -> half - s.up;
            default -> half + s.up;
        };
    }

    private List<Spot> cut(List<Spot> shape, int edge) {
        List<Spot> left = new ArrayList<>();
        for (int i = 0; i < shape.size(); i++) {
            Spot a = shape.get(i);
            Spot b = shape.get((i + 1) % shape.size());
            double in = inside(a, edge);
            double next = inside(b, edge);
            if (in >= 0) {
                left.add(a);
            }
            if ((in > 0 && next < 0) || (in < 0 && next > 0)) {
                double share = in / (in - next);
                left.add(new Spot(a.right + (b.right - a.right) * share, a.up + (b.up - a.up) * share));
            }
        }
        return left;
    }
}
