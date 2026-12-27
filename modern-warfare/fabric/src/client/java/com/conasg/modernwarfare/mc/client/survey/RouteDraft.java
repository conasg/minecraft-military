package com.conasg.modernwarfare.mc.client.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;

import java.util.ArrayList;
import java.util.List;

/** A route while somebody works on it. */
final class RouteDraft {

    private static final int REMEMBERS = 40;

    private final List<Vec3> points = new ArrayList<>();
    private final List<Route> before = new ArrayList<>();
    private Route.Shape shape = Route.Shape.LOOP;
    private int laps = 1;
    private Route.Height height = Route.Height.HIGH;

    Route route() {
        return new Route(points, shape, laps, height);
    }

    List<Vec3> points() {
        return points;
    }

    void load(Route route) {
        points.clear();
        points.addAll(route.points());
        shape = route.shape();
        laps = route.laps();
        height = route.height();
    }

    /** Call before changing anything, so that it can be undone. */
    void remember() {
        before.add(route());
        if (before.size() > REMEMBERS) {
            before.removeFirst();
        }
    }

    boolean canUndo() {
        return !before.isEmpty();
    }

    void undo() {
        if (canUndo()) {
            load(before.removeLast());
        }
    }

    void clear() {
        remember();
        points.clear();
    }

    void add(Vec3 at) {
        if (points.size() < Route.MOST_POINTS) {
            points.add(at);
        }
    }

    void insert(int index, Vec3 at) {
        if (points.size() < Route.MOST_POINTS) {
            points.add(index, at);
        }
    }

    void move(int index, Vec3 to) {
        points.set(index, to);
    }

    void remove(int index) {
        remember();
        points.remove(index);
    }

    void shape(Route.Shape to) {
        remember();
        shape = to;
    }

    void laps(int to) {
        remember();
        laps = Math.clamp(to, 1, Route.MOST_LAPS);
    }

    void height(Route.Height to) {
        remember();
        height = to;
    }

    /** Replaces it by a line drawn by hand. One that comes back to where it began is meant to be flown round. */
    void draw(List<Vec3> drawn, double tolerance) {
        remember();
        List<Vec3> thin = Route.simplify(drawn, tolerance);
        for (double t = tolerance * 1.4; thin.size() > Route.MOST_POINTS; t *= 1.4) {
            thin = Route.simplify(drawn, t);
        }
        double length = 0;
        for (int i = 1; i < thin.size(); i++) {
            length += thin.get(i).distance(thin.get(i - 1));
        }
        thin = new ArrayList<>(thin);
        if (thin.size() > 3 && thin.getFirst().distance(thin.getLast()) < length * 0.18) {
            thin.removeLast();
            shape = shape == Route.Shape.AREA ? shape : Route.Shape.LOOP;
        } else if (shape != Route.Shape.AREA) {
            shape = Route.Shape.PATH;
        }
        points.clear();
        points.addAll(thin);
    }
}
