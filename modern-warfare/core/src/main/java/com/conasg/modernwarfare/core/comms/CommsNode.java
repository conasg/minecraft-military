package com.conasg.modernwarfare.core.comms;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Set;

/**
 * A relay/infrastructure node participating in a team's unified {@link CommsMesh}.
 */
public record CommsNode(
        String id,
        String teamId,
        Vec3 pos,
        NodeKind kind,
        double range,
        double jamResistance,
        boolean operational,
        double overburden,
        double localJamming,
        Set<String> wiredPeerIds
) {
    public enum NodeKind {
        FIELD_RELAY(480.0, 0.0),
        SHORT_ANTENNA(180.0, 0.0),
        LONG_ANTENNA(850.0, 0.0),
        SATCOM(Double.POSITIVE_INFINITY, 0.70);

        private final double defaultRange;
        private final double defaultJamResistance;

        NodeKind(double defaultRange, double defaultJamResistance) {
            this.defaultRange = defaultRange;
            this.defaultJamResistance = defaultJamResistance;
        }

        public double defaultRange() {
            return defaultRange;
        }

        public double defaultJamResistance() {
            return defaultJamResistance;
        }
    }

    public CommsNode {
        wiredPeerIds = wiredPeerIds == null ? Set.of() : Set.copyOf(wiredPeerIds);
    }
}
