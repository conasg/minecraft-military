package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.core.grenade.GrenadeKind;

import java.util.Locale;

/** What a bomber drone can carry under its belly, one at a time. Saves use the names, packets the order. */
public enum DronePayload {
    BOMBLET(null, null, 0.05),
    FRAG(GrenadeKind.FRAG, null, 0.05),
    SMOKE(GrenadeKind.SMOKE, null, 0.05),
    INCENDIARY(GrenadeKind.INCENDIARY, null, 0.05),
    FLASHBANG(GrenadeKind.FLASHBANG, null, 0.05),
    TEAR_GAS(GrenadeKind.TEAR_GAS, null, 0.05),
    ANTI_TANK_WARHEAD(null, null, 0.30),
    ANTI_TANK_MINE(null, ChargeKind.ANTI_TANK_MINE, 0.80),
    ANTI_PERSONNEL_MINE(null, ChargeKind.ANTI_PERSONNEL_MINE, 0.05);

    /** Ticks after the release before a knock sets anything off, so that nothing goes off right under the drone. */
    public static final int ARMS = 4;

    private final GrenadeKind grenade;
    private final ChargeKind mine;
    private final double burden;

    DronePayload(GrenadeKind grenade, ChargeKind mine, double burden) {
        this.grenade = grenade;
        this.mine = mine;
        this.burden = burden;
    }

    /** The grenade it is, or null. */
    public GrenadeKind grenade() {
        return grenade;
    }

    /** The mine it is, or null. */
    public ChargeKind mine() {
        return mine;
    }

    /** How much faster the battery runs down with it aboard. */
    public double drain() {
        return 1 + burden;
    }

    /** Whether it goes off where it lands. A mine lies there and waits. */
    public boolean goesOffOnLanding() {
        return mine == null;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** From its name in a save, or null. */
    public static DronePayload byId(String id) {
        for (DronePayload one : values()) {
            if (one.id().equals(id)) {
                return one;
            }
        }
        return null;
    }
}
