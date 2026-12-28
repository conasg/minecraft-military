package com.conasg.modernwarfare.core.vehicle;

/**
 * What a block is worth against shells.
 *
 * @param toughness how much wear brings it down. 0 breaks at a touch
 * @param thickness how much punch a shell loses going through it
 */
public record Wall(double toughness, double thickness) {

    private static final Wall NOTHING = new Wall(0, 0);
    /** Earth is easily dug up but swallows a shell better than bricks do. */
    private static final Wall SOIL = new Wall(2, 3);
    private static final Wall WOOD = new Wall(1, 1);
    /** A hair more than two of wood, so that what goes through two planks still stops here. */
    private static final Wall STONE = new Wall(4, 2.01);
    private static final double UNBREAKABLE = 1_000_000;

    /**
     * @param resistance how hard it is for a blast to dig out: 0.6 for earth, 2 for planks, 6 for stone, 65 for
     *                   reinforced concrete
     * @param fragile    whether a shock wave alone shatters it
     */
    public static Wall of(double resistance, boolean fragile) {
        if (resistance < 1) {
            return fragile ? NOTHING : SOIL;
        } else if (resistance < 3) {
            return WOOD;
        } else if (resistance < 12) {
            return STONE;
        }
        return new Wall(resistance >= UNBREAKABLE ? Double.POSITIVE_INFINITY : resistance / 4, Double.POSITIVE_INFINITY);
    }
}
