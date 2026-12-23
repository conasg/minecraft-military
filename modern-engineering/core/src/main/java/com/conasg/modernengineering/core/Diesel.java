package com.conasg.modernengineering.core;

/**
 * The numbers that hold the diesel economy together. A litre of diesel makes the same power as the coal it came from
 * would have made by itself, so refining costs a little and gains speed and something to pour into an engine.
 */
public final class Diesel {

    public static final int JERRYCAN_LITRES = 20;

    /** A lump of coal, or charcoal. */
    public static final int LITRES_PER_COAL = 2;
    /** Crops hold much less oil: this many make one litre. */
    public static final int CROPS_PER_LITRE = 4;
    /** To refine one lump of coal, or one litre's worth of crops. */
    public static final int BATCH_TICKS = 100;
    public static final int REFINERY_POWER = 40;
    public static final int REFINERY_LITRES = 100;

    public static final int COAL_GENERATOR_POWER = 40;
    public static final int GENERATOR_POWER = 160;
    public static final int GENERATOR_LITRES = 200;
    /** How long one litre keeps the generator going. */
    public static final int TICKS_PER_LITRE = 200;

    private Diesel() {
    }
}
