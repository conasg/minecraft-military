package com.conasg.modernwarfare.core.map;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A line on the map from one place to another past any number of corners, each rounded off so that something with wings can
 * follow it.
 *
 * @param points close together
 * @param length in blocks
 * @param start  how far along it the first bend begins
 * @param end    and where the last one is done
 */
public record SmoothLine(List<Vec3> points, double length, double start, double end) {

    /** How far apart the points usually are. */
    private static final double STEP = 6;
    /** The cosine of the angle beyond which a corner becomes a half circle. */
    private static final double SHARP = -0.7;

    public SmoothLine {
        points = List.copyOf(points);
    }

    /** @param corners where it begins, everywhere it goes and where it ends */
    public static SmoothLine through(List<Vec3> corners, double radius) {
        return through(corners, radius, STEP);
    }

    /** @param step how far apart its points should be */
    public static SmoothLine through(List<Vec3> corners, double radius, double step) {
        return smooth(turnAbout(corners, radius), radius, step);
    }

    /** Where it all but doubles back on itself, whoever flies it needs room to turn round. */
    private static List<Vec3> turnAbout(List<Vec3> corners, double radius) {
        List<Vec3> all = new ArrayList<>();
        all.add(corners.getFirst());
        for (int i = 1; i < corners.size() - 1; i++) {
            Vec3 at = corners.get(i);
            Vec3 in = at.sub(corners.get(i - 1));
            Vec3 out = corners.get(i + 1).sub(at);
            Vec3 a = in.normalize();
            Vec3 b = out.normalize();
            if (a.dot(b) > SHARP || Math.min(in.length(), out.length()) < radius * 1.5) {
                all.add(at);
                continue;
            }
            Vec3 across = a.add(b).length() < 0.02 ? new Vec3(a.z(), 0, -a.x()) : a.add(b).normalize();
            all.add(at.sub(across.scale(radius)));
            all.add(at.add(across.scale(radius)));
        }
        all.add(corners.getLast());
        return all;
    }

    /** Rounds off every corner with a bend, and measures the result. */
    private static SmoothLine smooth(List<Vec3> corners, double radius, double step) {
        List<Vec3> line = new ArrayList<>();
        line.add(corners.getFirst());
        double length = 0;
        double start = 0;
        double end = 0;
        for (int i = 1; i < corners.size() - 1; i++) {
            Vec3 at = corners.get(i);
            Vec3 in = at.sub(corners.get(i - 1));
            Vec3 out = corners.get(i + 1).sub(at);
            Vec3 a = in.normalize();
            Vec3 b = out.normalize();
            double turn = Math.acos(Vec3.clamp(a.dot(b), -1, 1));
            // Never more than half of a side, as the corner at its other end needs room too
            double room = Math.min(in.length(), out.length()) / 2;
            double cut = Math.min(room, radius * Math.tan(Math.min(turn, Math.toRadians(150)) / 2));
            Vec3 from = at.sub(a.scale(cut));
            Vec3 to = at.add(b.scale(cut));
            length += straight(line, from, step);
            if (i == 1) {
                start = length;
            }
            int pieces = Math.max(1, (int) Math.ceil(cut * 2 / step));
            for (int k = 1; k <= pieces && cut > 0.5; k++) {
                double t = (double) k / pieces;
                Vec3 p = from.lerp(at, t).lerp(at.lerp(to, t), t);
                length += p.distance(line.getLast());
                line.add(p);
            }
            if (i == corners.size() - 2) {
                end = length;
            }
        }
        length += straight(line, corners.getLast(), step);
        return new SmoothLine(line, length, start, end);
    }

    private static double straight(List<Vec3> line, Vec3 to, double step) {
        Vec3 from = line.getLast();
        double far = from.distance(to);
        int pieces = (int) Math.ceil(far / step);
        for (int i = 1; i <= pieces; i++) {
            line.add(from.lerp(to, (double) i / pieces));
        }
        return far;
    }
}
