package com.conasg.modernwarfare.core.grenade;

import java.util.Locale;

/** What somebody can throw by hand. */
public enum GrenadeKind {
    FRAG(80, 0),
    SMOKE(30, 200),
    INCENDIARY(40, 500),
    FLASHBANG(30, 0),
    TEAR_GAS(30, 160);

    private final int fuse;
    private final int works;

    GrenadeKind(int fuse, int works) {
        this.fuse = fuse;
        this.works = works;
    }

    /** Ticks from the throw until it goes off. */
    public int fuse() {
        return fuse;
    }

    /** Ticks it goes on for after that, burning or giving off smoke. 0 if it is all over at once. */
    public int works() {
        return works;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The name of its item and its model. */
    public String item() {
        return id() + (this == FLASHBANG ? "" : "_grenade");
    }
}
