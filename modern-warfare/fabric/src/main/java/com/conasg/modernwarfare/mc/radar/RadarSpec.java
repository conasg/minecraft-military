package com.conasg.modernwarfare.mc.radar;

/**
 * One radar variant's sensor characteristics. The block carries its spec; the block entity
 * builds its core {@code RadarSensor} from it. For a {@code directional} (staring phased-array)
 * radar, {@code beamHalfWidthRad} is the fixed sector's half-width and the sweep rate is 0 —
 * it sees far, but only out of its face.
 *
 * <p>The tiering is the classic air-defence layered picture: short-range search dishes around
 * the site, a medium surveillance radar for area coverage, and a long-range array staring down
 * the expected threat axis.
 */
public record RadarSpec(
        double range,
        double beamHalfWidthRad,
        double sweepRateRadPerSec,
        int upkeepFePerTick,
        boolean directional) {

    /** The original rotating search dish: 160 blocks, quick 4-second sweep. */
    public static final RadarSpec SHORT = new RadarSpec(160, Math.toRadians(8), Math.toRadians(90), 4, false);

    /** Surveillance radar: 384 blocks, a slower 6-second sweep, hungrier. */
    public static final RadarSpec MEDIUM = new RadarSpec(384, Math.toRadians(6), Math.toRadians(60), 10, false);

    /** Long-range staring array: 768 blocks but only a 120° sector out of its face. */
    public static final RadarSpec ARRAY = new RadarSpec(768, Math.toRadians(60), 0, 24, true);
}
