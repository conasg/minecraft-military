package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Smoke that hangs in the air behind something, or rises from it, as seen from far away: a line of places that each drift with
 * the wind, widen and thin out. Times are in seconds.
 */
public final class FarTrail {

    /** What makes the smoke, and with that how it looks. */
    public enum Kind {
        /** Behind a burning motor. */
        ROCKET(26, 0.7, 5.5, 0.80, 0.93, 0),
        /** Water from the engines of a plane that freezes high up. */
        CONTRAIL(75, 0.7, 7, 0.55, 1.0, 0),
        /** Behind an aircraft on its way down. */
        FALLING(45, 2.0, 8.5, 0.80, 0.11, 0),
        /** Over a burning wreck. */
        WRECK(75, 2.0, 13, 0.62, 0.12, 4.2),
        /** Over the place where something large went off. */
        SMOULDER(95, 2.8, 16, 0.40, 0.30, 2.8);

        private final double life;
        private final double narrow;
        private final double wide;
        private final double thick;
        private final double shade;
        private final double rise;

        Kind(double life, double narrow, double wide, double thick, double shade, double rise) {
            this.life = life;
            this.narrow = narrow;
            this.wide = wide;
            this.thick = thick;
            this.shade = shade;
            this.rise = rise;
        }

        /** How long one place of it lasts. */
        public double life() {
            return life;
        }

        /** 0 is black, 1 white. */
        public double shade() {
            return shade;
        }

        /** Whether it is thick enough to billow, instead of being drawn out into a line. */
        public boolean billows() {
            return isColumn() || this == FALLING;
        }

        /** Whether it goes up from one place, instead of being left along a way. */
        public boolean isColumn() {
            return rise > 0;
        }
    }

    /** As the smoke near the player drifts, in blocks a second. */
    private static final double WIND_X = 0.75;
    private static final double WIND_Z = 0.40;
    private static final double RISE = 0.35;
    /** The wind bends a trail out of shape as it gets old. */
    private static final double STIRS = 0.32;
    /** Warm smoke slows as it cools, after so many seconds. */
    private static final double COOLS = 11;
    /** More places than this do not make a trail look any better. */
    private static final int MOST = 180;

    /**
     * @param along   how many blocks of trail came before it
     * @param opacity 0 is a gap in the trail
     */
    private record Puff(Vec3 at, double born, double along, double opacity) {
    }

    /**
     * One place of the trail now.
     *
     * @param radius  half of how wide it is, in blocks
     * @param opacity 0 to 1
     * @param age     in seconds
     * @param along   how far along the trail it is, in times how wide that gets
     */
    public record Place(Vec3 at, double radius, double opacity, double age, double along) {
    }

    private final Kind kind;
    private final double size;
    /** Differs from trail to trail, so that no two bend alike. */
    private final double phase;
    private final List<Puff> puffs = new ArrayList<>();
    private double fresh = Double.NEGATIVE_INFINITY;

    /** @param size 1 for the usual, more for a larger source */
    public FarTrail(Kind kind, double size, double phase) {
        this.kind = kind;
        this.size = size;
        this.phase = phase;
    }

    public Kind kind() {
        return kind;
    }

    /**
     * The source is here now and smoking.
     *
     * @param apart how many blocks may lie between two places; from far away that can be more
     */
    public void leave(Vec3 at, double opacity, double apart, double now) {
        fresh = now;
        double along = 0;
        if (!puffs.isEmpty()) {
            Puff last = puffs.getLast();
            boolean far = kind.isColumn() ? now - last.born >= apart / kind.rise : last.at.distance(at) >= apart;
            if (!far) {
                return;
            }
            along = last.along + (kind.isColumn() ? (now - last.born) * kind.rise : last.at.distance(at));
        }
        puffs.add(new Puff(at, now, along, opacity));
        if (puffs.size() > MOST) {
            thin();
        }
    }

    /** The source is here now but does not smoke. What comes later does not belong to what was before. */
    public void pause(double now) {
        if (!puffs.isEmpty() && puffs.getLast().opacity > 0) {
            Puff last = puffs.getLast();
            puffs.add(new Puff(last.at, now, last.along, 0));
        }
    }

    /** Leaves out every other place in the older half, where the bends are soft. */
    private void thin() {
        int half = puffs.size() / 2;
        for (int i = half | 1; i > 0; i -= 2) {
            if (puffs.get(i).opacity > 0) {
                puffs.remove(i);
            }
        }
    }

    /** Whether nothing is left of it. */
    public boolean isOver(double now) {
        return puffs.isEmpty() || now - Math.max(fresh, puffs.getLast().born) > kind.life;
    }

    /** All of it now, the oldest first. A place with no opacity is a gap. */
    public List<Place> places(double now) {
        puffs.removeIf(puff -> now - puff.born > kind.life || now < puff.born - 1);
        List<Place> places = new ArrayList<>(puffs.size());
        for (Puff puff : puffs) {
            places.add(place(puff, now));
        }
        return places;
    }

    private Place place(Puff puff, double now) {
        double age = Math.max(0, now - puff.born);
        double old = Math.min(1, age / kind.life);
        double caught = age * age / (age + 1.5); // the wind takes hold bit by bit
        double up = kind.rise > 0 ? kind.rise * Math.sqrt(size) * COOLS * (1 - Math.exp(-age / COOLS)) + RISE * age : RISE * caught;
        double height = kind.rise > 0 ? 1 + up * 0.02 : 1; // more wind higher up
        double along = puff.at.x() * 0.021 + puff.at.y() * 0.033 + puff.at.z() * 0.027 + (kind.rise > 0 ? puff.born * 0.35 : 0) + phase;
        double bend = STIRS * Math.pow(caught, 0.8);
        Vec3 at = puff.at.add(new Vec3(
                WIND_X * caught * height + bend * Math.sin(along * 2.3 + age * 0.05),
                up + bend * (kind.rise > 0 ? 0.12 : 0.6) * Math.sin(along * 3.1 + 1.7),
                WIND_Z * caught * height + bend * Math.cos(along * 1.9 + age * 0.04)));
        double radius = size * (kind.narrow + (kind.wide - kind.narrow) * Math.sqrt(old));
        double left = 1 - old;
        double opacity = puff.opacity * kind.thick * left * (0.4 + 0.6 * left);
        return new Place(at, radius, opacity, age, puff.along / (size * kind.wide));
    }

    /** How clearly a plane leaves a trail of ice at this height, 0 to 1. */
    public static double contrail(double height) {
        return Math.clamp((height - ICE_FROM) / (ICE_FULLY - ICE_FROM), 0.0, 1.0);
    }

    /** From here on, a plane's engines leave a white trail. */
    public static final double ICE_FROM = 300;
    private static final double ICE_FULLY = 340;
}
