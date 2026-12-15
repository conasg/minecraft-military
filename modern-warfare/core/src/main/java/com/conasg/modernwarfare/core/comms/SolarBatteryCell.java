package com.conasg.modernwarfare.core.comms;

/**
 * Shared pure-Java field power unit (built-in rechargeable battery + mini solar panel) for
 * deployable tactical hardware such as the Field Relay Mast and the planned Field Long-Distance
 * Camera.
 *
 * <p>Default tuning gives ~25 real-time minutes ({@code 30,000} ticks) of dark runtime — easily
 * lasting a full ~10-minute Minecraft night plus storms with generous leeway — while recharging
 * at 3× draw when exposed to daylight outdoors, and slowly draining to 0 inside caves/bunkers.
 */
public final class SolarBatteryCell {

    /** 25 minutes of continuous operation in total darkness (30,000 ticks @ 20 tps). */
    public static final double DEFAULT_CAPACITY = 30_000.0;
    public static final double DEFAULT_DRAW_PER_TICK = 1.0;
    public static final double DEFAULT_SOLAR_CHARGE_PER_TICK = 3.0;

    private final double capacity;
    private final double drawPerTick;
    private final double solarChargePerTick;
    private double charge;

    public SolarBatteryCell() {
        this(DEFAULT_CAPACITY, DEFAULT_DRAW_PER_TICK, DEFAULT_SOLAR_CHARGE_PER_TICK, DEFAULT_CAPACITY);
    }

    public SolarBatteryCell(double capacity, double drawPerTick, double solarChargePerTick, double initialCharge) {
        this.capacity = Math.max(1.0, capacity);
        this.drawPerTick = Math.max(0.0, drawPerTick);
        this.solarChargePerTick = Math.max(0.0, solarChargePerTick);
        this.charge = clamp(initialCharge, 0.0, this.capacity);
    }

    /**
     * Advances the battery by {@code ticks} ticks.
     *
     * @param solarFactor daylight exposure in {@code [0, 1]} (0 in caves/night, 1 full sky daylight,
     *                    intermediate during rain/dusk)
     * @param active      whether the host device is consuming power
     */
    public void tick(double solarFactor, boolean active, int ticks) {
        if (ticks <= 0) {
            return;
        }
        double clampedSolar = clamp(solarFactor, 0.0, 1.0);
        double delta = (clampedSolar * solarChargePerTick - (active ? drawPerTick : 0.0)) * ticks;
        charge = clamp(charge + delta, 0.0, capacity);
    }

    public boolean isPowered() {
        return charge > 1e-6;
    }

    public double charge() {
        return charge;
    }

    public double capacity() {
        return capacity;
    }

    public double fraction() {
        return charge / capacity;
    }

    public int percent() {
        return (int) Math.round(fraction() * 100.0);
    }

    public void setCharge(double value) {
        this.charge = clamp(value, 0.0, capacity);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
