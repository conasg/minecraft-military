package com.conasg.modernwarfare.core.flag;

/**
 * The wind that moves flags. It only depends on the place and the time of the world, so every player sees the same, and it
 * turns so gradually from place to place that all flags of a base blow the same way.
 */
public record Wind(double heading, double strength) {
    /** Where the sky is out of sight: next to nothing. */
    private static final double INDOORS = 0.06;

    /** How much faster cloth waves than in fair weather. */
    public static double haste(double rain, double thunder) {
        return 1 + 0.35 * rain + 0.75 * thunder;
    }

    /**
     * @param seconds how old the world is
     * @param rain    0 for fair weather to 1 for pouring rain
     * @param thunder 0 to 1 for a thunderstorm, on top of the rain
     */
    public static Wind at(double x, double z, double seconds, double rain, double thunder, boolean underTheSky) {
        double heading = 0.6 + 0.9 * Math.sin(seconds / 610) + 0.4 * Math.sin(seconds / 173 + 1)
                + 0.35 * Math.sin(x / 700 + 2) + 0.35 * Math.sin(z / 640);
        double gust = Math.sin(seconds / 5.3 - x / 60 - z / 75) * (0.6 + 0.4 * Math.sin(seconds / 17));
        double strength = (0.45 + 0.06 * Math.sin(seconds / 71 + x / 400) + 0.07 * gust) * (1 + 0.2 * thunder) + 0.2 * rain + 0.25 * thunder;
        return new Wind(heading, underTheSky ? Math.clamp(strength, 0.2, 1) : INDOORS);
    }
}
