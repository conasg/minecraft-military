package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.flight.Flight;

/** Advances missile simulations at the fixed rate shared by entity and virtual flight. */
public final class FlightTickRunner {

    public static final double TICK_SECONDS = 1.0 / 20.0;
    private static final int SUBSTEPS_PER_TICK = 4;
    private static final double SUBSTEP_SECONDS = TICK_SECONDS / SUBSTEPS_PER_TICK;

    private FlightTickRunner() {
    }

    /** Advances one Minecraft tick, stopping immediately if the flight becomes terminal. */
    public static void advance(Flight flight) {
        for (int i = 0; i < SUBSTEPS_PER_TICK && !flight.status().isTerminal(); i++) {
            flight.step(SUBSTEP_SECONDS);
        }
    }
}
