package com.conasg.modernwarfare.core.warhead;

/**
 * Specialized nuclear detonation profile carried by {@link WarheadType#NUCLEAR} warheads.
 * Pure Java — translated by the Fabric integration layer into Overpressure's {@code BlastSpec}
 * geometry and {@code NuclearVariant}.
 */
public enum NuclearSubtype {
    NONE("none"),
    SURFACE("nuclear"),
    AIRBURST("nuclear_airburst"),
    EMP("nuclear_emp"),
    SALTED("nuclear_salted"),
    NEUTRON("nuclear_neutron");

    private final String id;

    NuclearSubtype(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
