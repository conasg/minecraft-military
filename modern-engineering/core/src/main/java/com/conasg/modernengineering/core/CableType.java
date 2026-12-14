package com.conasg.modernengineering.core;

/**
 * The three physical flexible cable types:
 * <ul>
 *   <li>{@link #POWER}: heavy overhead/ground powerline carrying {@link CableDomain#POWER}.</li>
 *   <li>{@link #DATA}: slim signal-orange data cable carrying {@link CableDomain#DATA}.</li>
 *   <li>{@link #COMBINED}: rugged armored composite umbilical carrying BOTH {@link CableDomain#POWER}
 *       and {@link CableDomain#DATA} in one sheath.</li>
 * </ul>
 */
public enum CableType {
    POWER(new CableSpec(
            "power_cable",
            0.032,
            64.0,
            1.007,
            0.16,
            0.80,
            false,
            0x23272D,
            0xB87333
    )),
    COMBINED(new CableSpec(
            "cable",
            0.032,
            64.0,
            1.015,
            0.20,
            0.84,
            true,
            0x272D33,
            0xD4823A
    )),
    DATA(new CableSpec(
            "data_cable",
            0.022,
            64.0,
            1.016,
            0.15,
            0.86,
            true,
            0xD96B27,
            0xE6C35A
    )),
    /** Short-range concealed indoor power+data conduit (invisible unless holding a wiring/testing tool). */
    CONCEALED(new CableSpec(
            "concealed_wire",
            0.016,
            16.0,
            1.000,
            0.0,
            0.0,
            false,
            0x2CF0C8,
            0x7AFFDF
    ));

    private final CableSpec spec;

    CableType(CableSpec spec) {
        this.spec = spec;
    }

    public CableSpec spec() {
        return spec;
    }

    public String id() {
        return spec.id();
    }

    /** True for concealed short-range indoor links that stay hidden until a wiring tool is held. */
    public boolean isConcealed() {
        return this == CONCEALED;
    }

    /** Primary display domain (note: {@link #COMBINED} and {@link #CONCEALED} carry both domains). */
    public CableDomain domain() {
        return this == DATA ? CableDomain.DATA : CableDomain.POWER;
    }

    /** True if this cable physically conducts the given domain. */
    public boolean carries(CableDomain domain) {
        return switch (this) {
            case POWER -> domain == CableDomain.POWER;
            case DATA -> domain == CableDomain.DATA;
            case COMBINED, CONCEALED -> true;
        };
    }

    public static CableType byId(String id) {
        if ("field_cable".equals(id) || "combined_cable".equals(id) || "cable".equals(id)) {
            return COMBINED; // unified cable & backwards compatibility with earlier saves
        }
        if ("concealed_wire".equals(id) || "concealed".equals(id)) {
            return CONCEALED;
        }
        for (CableType type : values()) {
            if (type.spec.id().equals(id)) {
                return type;
            }
        }
        return COMBINED;
    }
}
