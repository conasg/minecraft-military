package com.conasg.modernengineering.core;

/**
 * Pure-Java dimension signal policy determining which dimensions suffer fatal RF, guidance,
 * telemetry, and display interference (the Nether, The End, and any dimension with a solid
 * ceiling/roof).
 */
public final class DimensionSignalPolicy {

    public static final String OVERWORLD_ID = "minecraft:overworld";
    public static final String NETHER_ID = "minecraft:the_nether";
    public static final String END_ID = "minecraft:the_end";

    private DimensionSignalPolicy() {
    }

    /** Returns {@code true} if the dimension identifier itself is inherently scrambled (Nether / End). */
    public static boolean isScrambledDimensionId(String dimensionId) {
        if (dimensionId == null || dimensionId.isBlank()) {
            return false;
        }
        return NETHER_ID.equals(dimensionId) || END_ID.equals(dimensionId);
    }

    /**
     * Returns {@code true} if electronics, radios, tracking, and guided munitions are scrambled
     * in this dimension — either because it is the Nether or The End, or because the dimension has
     * a bedrock/solid roof ({@code hasCeiling == true}).
     */
    public static boolean isScrambled(String dimensionId, boolean hasCeiling) {
        return hasCeiling || isScrambledDimensionId(dimensionId);
    }

    /** Short uppercase interference label suitable for CRT headers and warning banners. */
    public static String detailLabel(String dimensionId, boolean hasCeiling) {
        if (NETHER_ID.equals(dimensionId)) {
            return "NETHER INTERFERENCE";
        }
        if (END_ID.equals(dimensionId)) {
            return "END VOID INTERFERENCE";
        }
        if (hasCeiling) {
            return "ROOF / CEILING INTERFERENCE";
        }
        return "DIMENSIONAL INTERFERENCE";
    }
}
