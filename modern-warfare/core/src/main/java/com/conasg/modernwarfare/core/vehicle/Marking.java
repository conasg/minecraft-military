package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.util.Map.entry;

/**
 * A place on a vehicle for its team's emblem or flag. It belongs to one mesh and is given in the space of that, so it turns
 * with a turret or launcher and goes when a wing does.
 *
 * @param mesh what is painted: the vehicle's id, then what the mesh is called, as in the names of the files
 * @param at   the middle of the picture, on the surface or near it
 * @param out  which way it faces, one block long
 * @param up   which way the top of the picture is, one block long
 * @param wide in blocks
 */
public record Marking(String mesh, EmblemKind kind, Vec3 at, Vec3 out, Vec3 up, double wide) {

    /** Paint reaches surfaces up to this far before and behind the middle, for a hull that bends away. */
    private static final double DEEP = 0.4;
    /** And only those that face it well enough. */
    private static final double FACES = 0.35;

    private static final Vec3 LEFT = new Vec3(1, 0, 0);
    private static final Vec3 RIGHT = new Vec3(-1, 0, 0);
    private static final Vec3 AHEAD = new Vec3(0, 0, 1);

    /** Where armies and air forces have them. What is not here has none. */
    private static final Map<String, List<Marking>> PLACES = Map.ofEntries(
            entry("lars", sides("_packs", "lars", 1.28, 0.02, 0.92, 0.42)),
            // On the doors below the window, where the cab leans in toward the sill
            entry("himars", List.of(onDoor(1), onDoor(-1))),
            entry("leopard", sides("_turret", "leopard", 1.34, 0.45, 0.30, 0.42)),
            entry("pzh", sides("_turret", "pzh", 1.57, 0.60, -0.45, 0.56)),
            // Its guns hang outside the turret and hide the sides of that
            entry("gepard", sides("_mount", "gepard", 1.50, 0.02, 0.10, 0.32)),
            entry("apache", and(sides("", "apache", 0.32, 1.72, -6.15, 0.40), flags("apache", 0.07, 2.72, -9.32, 0.62))),
            entry("chinook", and(sides("", "chinook", 1.35, 1.95, 3.25, 0.60), sides("", "chinook", 0.45, 4.05, -6.10, 0.85))),
            entry("a400m", and(sides("", "a400m", 2.21, 3.75, -10.0, 1.30), flags("a400m", 0.15, 8.60, -17.05, 1.35))),
            entry("gripen", and(onWings("gripen", 2.03, 2.25, -2.05, 0.95), flags("gripen", 0.06, 3.35, -5.25, 0.62))),
            entry("tb2", onWings("tb2", 1.46, 3.30, -0.18, 0.50)),
            // It stands on its tail, so its back is what flies on top
            entry("vbat", List.of(new Marking("vbat", EmblemKind.SYMBOL, new Vec3(0.85, 1.28, -0.03), new Vec3(0, 0, -1), Vec3.UP, 0.27),
                    new Marking("vbat", EmblemKind.SYMBOL, new Vec3(-0.85, 1.28, -0.03), new Vec3(0, 0, -1), Vec3.UP, 0.27))));

    public static List<Marking> of(String vehicle) {
        return PLACES.getOrDefault(vehicle, List.of());
    }

    private static List<Marking> sides(String part, String vehicle, double x, double y, double z, double wide) {
        return List.of(new Marking(vehicle + part, EmblemKind.SYMBOL, new Vec3(x, y, z), LEFT, Vec3.UP, wide),
                new Marking(vehicle + part, EmblemKind.SYMBOL, new Vec3(-x, y, z), RIGHT, Vec3.UP, wide));
    }

    private static Marking onDoor(int side) {
        return new Marking("himars", EmblemKind.SYMBOL, new Vec3(side * 1.15, 1.72, 2.34), new Vec3(side * 0.949, -0.316, 0),
                new Vec3(side * 0.316, 0.949, 0), 0.44);
    }

    private static List<Marking> flags(String vehicle, double x, double y, double z, double wide) {
        return List.of(new Marking(vehicle, EmblemKind.FLAG, new Vec3(x, y, z), LEFT, Vec3.UP, wide),
                new Marking(vehicle, EmblemKind.FLAG, new Vec3(-x, y, z), RIGHT, Vec3.UP, wide));
    }

    private static List<Marking> onWings(String vehicle, double y, double x, double z, double wide) {
        return List.of(new Marking(vehicle + "_wing_left", EmblemKind.SYMBOL, new Vec3(x, y, z), Vec3.UP, AHEAD, wide),
                new Marking(vehicle + "_wing_right", EmblemKind.SYMBOL, new Vec3(-x, y, z), Vec3.UP, AHEAD, wide));
    }

    private static List<Marking> and(List<Marking> one, List<Marking> other) {
        List<Marking> all = new ArrayList<>(one);
        all.addAll(other);
        return List.copyOf(all);
    }

    public double tall() {
        return wide * kind.height() / kind.width();
    }

    /** A corner of the painted surface, and where in the picture it lies: 0, 0 is the top left. */
    public record Corner(Vec3 at, double u, double v) {
    }

    /**
     * What of a triangle the picture covers, or nothing.
     *
     * @return the corners of a flat, convex piece
     */
    public List<Corner> cover(Vec3 a, Vec3 b, Vec3 c) {
        Vec3 normal = b.sub(a).cross(c.sub(a));
        if (normal.length() < 1e-9 || normal.normalize().dot(out) < FACES) {
            return List.of();
        }
        List<Corner> piece = List.of(corner(a), corner(b), corner(c));
        for (int side = 0; side < 6 && !piece.isEmpty(); side++) {
            piece = cut(piece, side);
        }
        return piece.size() < 3 ? List.of() : piece;
    }

    private Corner corner(Vec3 p) {
        Vec3 from = p.sub(at);
        return new Corner(p, 0.5 + from.dot(up.cross(out)) / wide, 0.5 - from.dot(up) / tall());
    }

    /** How far inside one of the six sides of the painted space a corner is. */
    private double inside(Corner p, int side) {
        double deep = p.at.sub(at).dot(out);
        return switch (side) {
            case 0 -> p.u;
            case 1 -> 1 - p.u;
            case 2 -> p.v;
            case 3 -> 1 - p.v;
            case 4 -> DEEP + deep;
            default -> DEEP - deep;
        };
    }

    private List<Corner> cut(List<Corner> piece, int side) {
        List<Corner> kept = new ArrayList<>();
        for (int i = 0; i < piece.size(); i++) {
            Corner here = piece.get(i);
            Corner next = piece.get((i + 1) % piece.size());
            double in = inside(here, side);
            double then = inside(next, side);
            if (in >= 0) {
                kept.add(here);
            }
            if (in >= 0 != then >= 0) {
                double share = in / (in - then);
                kept.add(new Corner(here.at.add(next.at.sub(here.at).scale(share)), here.u + (next.u - here.u) * share, here.v + (next.v - here.v) * share));
            }
        }
        return kept;
    }
}
