package com.conasg.modernwarfare.core.vehicle;

/** How much diesel a vehicle has, and how fast it goes. */
public final class FuelTank {

    /** A vehicle fresh from the bay has this much of a tank: enough to reach the pump. */
    public static final double NEW = 0.25;
    /** Below this share the driver is warned. */
    public static final double LOW = 0.15;

    private final VehicleSpec spec;
    private double litres;

    public FuelTank(VehicleSpec spec) {
        this.spec = spec;
        this.litres = spec.fuel().litres() * NEW;
    }

    public double litres() {
        return litres;
    }

    public void set(double amount) {
        litres = Double.isFinite(amount) ? Math.clamp(amount, 0, spec.fuel().litres()) : 0;
    }

    /** From 0, dry, to 1. */
    public double share() {
        return litres / spec.fuel().litres();
    }

    public boolean isEmpty() {
        return litres <= 0;
    }

    /** Whole litres that would still fit. */
    public int space() {
        return (int) Math.ceil(spec.fuel().litres() - litres - 1e-6);
    }

    public void fill(int amount) {
        set(litres + amount);
    }

    /** Draws off whole litres, and says how many there were. */
    public int draw(int amount) {
        int given = Math.clamp(amount, 0, (int) litres);
        litres -= given;
        return given;
    }

    /** One tick of the engine running. Idling costs little, and high revs under load cost most. */
    public void burn(double speed, double throttle) {
        // A helicopter, or anything hanging on a fan, works hardest to lift, and that is what its throttle says
        double work = spec.wing().isPresent() ? WingSpec.burns(throttle)
                : Math.min(1, Math.abs(throttle)) * (spec.rotor().isPresent() || spec.fan().isPresent() ? 1 : EngineNote.revs(spec.engine(), speed, throttle));
        VehicleSpec.Fuel f = spec.fuel();
        set(litres - (f.idle() + (f.flatOut() - f.idle()) * work) * 0.05);
    }

    /** One tick with a hole in it. */
    public void leak() {
        set(litres - spec.fuel().leak() * 0.05);
    }
}
