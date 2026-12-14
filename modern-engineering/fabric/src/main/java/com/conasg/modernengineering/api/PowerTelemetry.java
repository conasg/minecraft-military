package com.conasg.modernengineering.api;

/**
 * Optional public telemetry interface implemented by power generators, storage banks, and
 * electrical consumers so the Modern Engineering Power Grid Monitor reports exact real
 * generation/consumption rates (E/t) and accurate status labels instead of buffer-level guesses.
 */
public interface PowerTelemetry {

    enum Role {
        SOURCE,
        BATTERY,
        CONSUMER
    }

    Role powerRole();

    /** Current actual generation rate in E/t (for {@link Role#SOURCE}). */
    default long generationPerTick() {
        return 0L;
    }

    /** Current actual power consumption rate in E/t (for {@link Role#CONSUMER}). */
    default long consumptionPerTick() {
        return 0L;
    }

    /** Current stored energy in E. */
    long powerStored();

    /** Maximum energy buffer capacity in E. */
    long powerCapacity();

    /** Short status label shown on the Power Grid Monitor's diagram node (e.g. {@code "+40 E/t"} or {@code "84%"}). */
    default String powerStatusDetail() {
        return "";
    }
}
