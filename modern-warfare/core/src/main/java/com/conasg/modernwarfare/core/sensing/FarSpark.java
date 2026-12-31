package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.vehicle.ShellKind;

import java.util.Optional;

/** Light too short to be on the list of what flies: gunfire, flares and hits in the air, as seen from far away. */
public enum FarSpark {
    /** A glowing bullet or small shell. */
    TRACER(1.6, 1.1, 2500),
    /** One of the stream from a close-in gun. */
    STREAM(0.9, 0.9, 2500),
    /** A cannon's shell, with the flash of the gun. */
    SHELL(2.0, 2.4, 3500),
    /** Only the flash, of a gun whose shell is lobbed far away. */
    MUZZLE(0.14, 6.0, 4000),
    /** Burns brightly on its way down. */
    FLARE(4.2, 1.5, 4000),
    /** Something was hit in the air. */
    HIT(0.35, 5.0, 4000);

    private final double seconds;
    private final double glare;
    private final double reach;

    FarSpark(double seconds, double glare, double reach) {
        this.seconds = seconds;
        this.glare = glare;
        this.reach = reach;
    }

    /**
     * What is seen of a shell when it is fired.
     *
     * @param number its running number, as only some of the bullets glow
     */
    public static Optional<FarSpark> of(ShellKind kind, int number) {
        if (kind.isMissile()) {
            return Optional.empty();
        }
        if (kind.isBullet()) {
            return number % 5 == 0 ? Optional.of(TRACER) : Optional.empty();
        }
        return Optional.of(kind.isHowitzer() ? MUZZLE : kind.recoil() > 0 ? SHELL : TRACER);
    }

    /** How long it shines, at most. */
    public double seconds() {
        return seconds;
    }

    /** How large its light looks, in blocks. */
    public double glare() {
        return glare;
    }

    /** How far off it can be seen at night, in blocks. */
    public double reach() {
        return reach;
    }

    /** Whether it is a streak along its way instead of a dot. */
    public boolean isStreak() {
        return this == TRACER || this == STREAM || this == SHELL;
    }
}
