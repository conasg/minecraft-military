package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Stateful plan-position scope presentation: sweep, tracks, headings, trails, and engagement boxes. */
final class RadarScopeRenderer {

    static final float RADIUS = 120f;

    private static final int GREEN = 0x33FF55;
    private static final int AMBER = 0xFFB000;
    private static final int CYAN = 0x33DDFF;
    private static final int MAX_TRAIL = 18;

    private final Map<Long, Deque<ScopePoint>> trails = new HashMap<>();

    void update(List<ScopeBlip> blips) {
        Set<Long> present = new HashSet<>();
        for (ScopeBlip blip : blips) {
            if (blip.interceptor()) {
                continue;
            }
            present.add(blip.id());
            Deque<ScopePoint> history = trails.computeIfAbsent(blip.id(), ignored -> new ArrayDeque<>());
            ScopePoint last = history.peekLast();
            if (last == null || Math.hypot(blip.dx() - last.x(), blip.dz() - last.y()) > 0.5) {
                history.addLast(new ScopePoint(blip.dx(), blip.dz()));
                while (history.size() > MAX_TRAIL) {
                    history.removeFirst();
                }
            }
        }
        trails.keySet().retainAll(present);
    }

    void draw(GuiGraphicsExtractor graphics, List<ScopeBlip> blips, double scale, float sweepDegrees) {
        graphics.pose().pushMatrix();
        graphics.pose().rotate((float) Math.toRadians(sweepDegrees));
        graphics.fill(-1, -(int) RADIUS, 1, 0, 0x6033FF55);
        graphics.pose().popMatrix();

        for (Deque<ScopePoint> trail : trails.values()) {
            drawTrail(graphics, trail, scale);
        }
        for (ScopeBlip blip : blips) {
            double x = blip.dx() * scale;
            double y = blip.dz() * scale;
            if (Math.hypot(x, y) > RADIUS) {
                continue;
            }
            boolean coasting = !blip.interceptor() && blip.confidence() < 0.72f;
            if (blip.interceptor()) {
                square(graphics, x, y, 1.5, 0xFF000000 | CYAN);
                heading(graphics, x, y, blip.vx(), blip.vz(), scale, 0x9000DDFF);
            } else if (blip.friendly()) {
                int alpha = 90 + (int) (165 * clamp01(blip.confidence()));
                if (coasting) {
                    box(graphics, x, y, 3, (alpha << 24) | CYAN);
                    heading(graphics, x, y, blip.vx(), blip.vz(), scale, 0x4500DDFF);
                } else {
                    square(graphics, x, y, 2, (alpha << 24) | CYAN);
                    heading(graphics, x, y, blip.vx(), blip.vz(), scale, 0x9000DDFF);
                    box(graphics, x, y, 4, 0x9000DDFF);
                }
            } else {
                int alpha = 90 + (int) (165 * clamp01(blip.confidence()));
                if (coasting) {
                    box(graphics, x, y, 2, (alpha << 24) | GREEN);
                    heading(graphics, x, y, blip.vx(), blip.vz(), scale, 0x45FFFFFF);
                } else {
                    square(graphics, x, y, 2, (alpha << 24) | GREEN);
                    heading(graphics, x, y, blip.vx(), blip.vz(), scale, 0x80FFFFFF);
                    if (blip.engaged()) {
                        box(graphics, x, y, 6, 0xFF000000 | AMBER);
                    }
                }
            }
        }
    }

    private static void drawTrail(GuiGraphicsExtractor graphics, Deque<ScopePoint> history, double scale) {
        ScopePoint previous = null;
        int index = 0;
        int size = Math.max(1, history.size());
        for (ScopePoint point : history) {
            if (previous != null) {
                int alpha = 25 + (int) (110.0 * index / size);
                line(graphics, previous.x() * scale, previous.y() * scale,
                        point.x() * scale, point.y() * scale, (alpha << 24) | GREEN);
            }
            previous = point;
            index++;
        }
    }

    private static void heading(GuiGraphicsExtractor graphics, double x, double y,
                                double velocityX, double velocityZ, double scale, int argb) {
        double endX = x + velocityX * scale * 1.5;
        double endY = y + velocityZ * scale * 1.5;
        double length = Math.hypot(endX - x, endY - y);
        if (length > 28) {
            endX = x + (endX - x) * 28 / length;
            endY = y + (endY - y) * 28 / length;
        }
        line(graphics, x, y, endX, endY, argb);
    }

    private static void line(GuiGraphicsExtractor graphics, double x1, double y1,
                             double x2, double y2, int argb) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        int steps = (int) Math.max(1, Math.ceil(Math.max(Math.abs(dx), Math.abs(dy))));
        for (int step = 0; step <= steps; step++) {
            double progress = (double) step / steps;
            int x = (int) Math.round(x1 + dx * progress);
            int y = (int) Math.round(y1 + dy * progress);
            graphics.fill(x, y, x + 1, y + 1, argb);
        }
    }

    private static void square(GuiGraphicsExtractor graphics, double x, double y, double half, int argb) {
        graphics.fill((int) (x - half), (int) (y - half),
                (int) (x + half), (int) (y + half), argb);
    }

    private static void box(GuiGraphicsExtractor graphics, double x, double y, int half, int argb) {
        int x0 = (int) (x - half);
        int y0 = (int) (y - half);
        int x1 = (int) (x + half);
        int y1 = (int) (y + half);
        graphics.fill(x0, y0, x1, y0 + 1, argb);
        graphics.fill(x0, y1 - 1, x1, y1, argb);
        graphics.fill(x0, y0, x0 + 1, y1, argb);
        graphics.fill(x1 - 1, y0, x1, y1, argb);
    }

    private static float clamp01(float value) {
        return value < 0 ? 0 : Math.min(1, value);
    }

    private record ScopePoint(float x, float y) {
    }
}
