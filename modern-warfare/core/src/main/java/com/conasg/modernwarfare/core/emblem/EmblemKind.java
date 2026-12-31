package com.conasg.modernwarfare.core.emblem;

import java.util.Locale;

/** What a team shows itself by, and how many dots each has. */
public enum EmblemKind {
    /** For flags, banners and the shoulders of a uniform. Always solid. */
    FLAG(96, 64),
    /** What players know as the emblem, for the sides of aircraft. May be see-through. */
    SYMBOL(64, 64);

    private final int width;
    private final int height;

    EmblemKind(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int dots() {
        return width * height;
    }

    /** How many bytes a picture of this kind takes, four for each dot. */
    public int bytes() {
        return dots() * 4;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
