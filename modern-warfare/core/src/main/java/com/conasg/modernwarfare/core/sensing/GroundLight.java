package com.conasg.modernwarfare.core.sensing;

/** Lamps on the ground that show from far away at night. New ones go at the end: saves and packets use their order. */
public enum GroundLight {
    RUNWAY_WHITE(0xFFF2D0, 6000, 0.7, true),
    RUNWAY_GREEN(0x3CFF78, 6000, 0.7, true),
    RUNWAY_RED(0xFF3A28, 6000, 0.7, true),
    RUNWAY_BLUE(0x4C80FF, 6000, 0.7, true),
    PANEL(0xFFF1DC, 3500, 0.7, false),
    BULB(0xFFD08A, 3500, 0.6, false),
    EMERGENCY(0xFF3A28, 1500, 0.45, false);

    /** Where the glow of a runway light nearby ends and the one far away begins. */
    private static final double RUNWAY_FROM = 300;
    private static final double RUNWAY_TO = 390;
    /** Other lamps have no glow of their own nearby. The block itself is bright enough. */
    private static final double OTHER_FROM = 100;
    private static final double OTHER_TO = 280;
    /** Glow keeps its size on the screen up to here. Beyond, it shrinks and dims, or a whole runway would melt into one white spot. */
    private static final double SHRINKS_FROM = 390;

    private final int colour;
    private final double reach;
    private final double strength;
    private final boolean runway;

    GroundLight(int colour, double reach, double strength, boolean runway) {
        this.colour = colour;
        this.reach = reach;
        this.strength = strength;
        this.runway = runway;
    }

    /** Red, green and blue, a byte each. */
    public int colour() {
        return colour;
    }

    /** From so many blocks away it can still be seen at night. */
    public double reach() {
        return reach;
    }

    public boolean isRunway() {
        return runway;
    }

    /** How far its glow spreads, in blocks. */
    public double size(double distance) {
        return 0.3 + 0.0075 * (Math.min(distance, SHRINKS_FROM) + 0.2 * Math.max(0, distance - SHRINKS_FROM));
    }

    /**
     * How strongly the glow for afar shines.
     *
     * @param near how much of the glow for nearby is there, 0 to 1; see {@link #near}
     */
    public double strength(double distance, double near) {
        double edge = 1 - ramp(distance, reach * 0.8, reach);
        double dim = Math.sqrt(Math.min(1, SHRINKS_FROM / Math.max(1, distance)));
        return strength * edge * dim * (runway ? 1 - near : ramp(distance, OTHER_FROM, OTHER_TO));
    }

    /** How strongly the glow for nearby shines, where the game knows the block. */
    public static double near(double distance) {
        return 1 - ramp(distance, RUNWAY_FROM, RUNWAY_TO);
    }

    private static double ramp(double x, double from, double to) {
        double t = Math.clamp((x - from) / (to - from), 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }
}
