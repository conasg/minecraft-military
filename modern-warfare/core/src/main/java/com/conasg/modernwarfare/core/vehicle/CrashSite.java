package com.conasg.modernwarfare.core.vehicle;

/**
 * What an aircraft leaves where it comes down: a hole as deep as it was heavy and fast, and a fire as big as the fuel
 * it had left.
 *
 * @param kilograms  of TNT, for the hole and the shock
 * @param fuelMass   kilograms of fuel in the fireball
 * @param fireRadius how far the burning fuel splashes, blocks
 * @param fires      how many blocks of ground it sets alight
 * @param burns      how long they are kept burning, seconds
 */
public record CrashSite(double kilograms, double fuelMass, double fireRadius, int fires, int burns) {

    /** Aircraft here fly at about a third of their real speed. The ground should not notice. */
    private static final double SLOWED = 3;
    private static final double JOULES_PER_KILOGRAM = 4.184e6;
    private static final double KILOGRAMS_PER_LITRE = 0.8;
    /** Slower than this it only breaks up on the surface. Blocks per second. */
    private static final double DIGS = 9;
    private static final double MOST_KILOGRAMS = 700;

    /**
     * @param mass  of the aircraft, kilograms
     * @param speed at which it came at what it hit, blocks per second
     */
    public static CrashSite of(double mass, double speed, double litres) {
        double fast = speed < DIGS ? 0 : speed * SLOWED;
        double blow = mass * fast * fast / 2 / JOULES_PER_KILOGRAM;
        double radius = 1.35 * Math.cbrt(litres);
        return new CrashSite(Math.min(MOST_KILOGRAMS, blow) + 0.25 + Math.min(5, litres * 0.005),
                litres * KILOGRAMS_PER_LITRE, radius, (int) Math.round(radius * radius * 0.45),
                (int) Math.min(60, 10 + litres / 40));
    }

    public boolean digs() {
        return kilograms > 6;
    }
}
