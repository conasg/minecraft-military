package com.conasg.overpressure.mc.api;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;

/**
 * Public Fabric events published by Overpressure for clean inter-mod integration
 * (EMP electronics disruption, fallout hooks, etc.) with zero reverse dependencies.
 */
public final class OverpressureEvents {

    @FunctionalInterface
    public interface EmpPulseListener {
        void onEmpPulse(EmpPulse pulse);
    }

    /**
     * Fired on the server thread whenever a nuclear or EMP detonation emits an electromagnetic pulse.
     * High-altitude nuclear airbursts produce massive-radius EMP pulses with zero ground cratering.
     */
    public static final Event<EmpPulseListener> EMP_PULSE = EventFactory.createArrayBacked(
            EmpPulseListener.class,
            listeners -> pulse -> {
                for (EmpPulseListener listener : listeners) {
                    listener.onEmpPulse(pulse);
                }
            }
    );

    private OverpressureEvents() {}
}
