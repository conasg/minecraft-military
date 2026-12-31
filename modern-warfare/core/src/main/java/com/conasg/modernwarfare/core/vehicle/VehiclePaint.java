package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.emblem.Picture;

import java.util.Locale;

/** What a vehicle is painted with. {@code finishes} in {@code vehicle_kit.py} makes a picture of every vehicle for each. */
public enum VehiclePaint {
    /** One plain coat, as it comes out of the Vehicle Bay. */
    FACTORY,
    WOODLAND,
    DESERT,
    ARCTIC;

    private static final VehiclePaint[] ALL = values();
    /** How much of its own colour an emblem keeps on camouflage. */
    private static final double KEEPS_COLOUR = 0.22;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The name of the picture of a vehicle painted like this. */
    public String texture(String vehicle) {
        return this == FACTORY ? vehicle : vehicle + "_" + id();
    }

    /** The factory's for anything unknown. */
    public static VehiclePaint byId(String id) {
        for (VehiclePaint paint : ALL) {
            if (paint.id().equals(id)) {
                return paint;
            }
        }
        return FACTORY;
    }

    /**
     * How an emblem looks on it: as it is on the factory's finish, and in the dull colours of the camouflage on the others,
     * or it would give the vehicle away.
     */
    public Picture dull(Picture picture) {
        if (this == FACTORY) {
            return picture;
        }
        int dark = this == WOODLAND ? 0x1D2119 : this == DESERT ? 0x54432B : 0x596166;
        int pale = this == WOODLAND ? 0x9A9F7C : this == DESERT ? 0xDCCBA2 : 0xEDF1F1;
        int[] dots = picture.dots().clone();
        for (int i = 0; i < dots.length; i++) {
            int dot = dots[i];
            double bright = (0.30 * (dot >> 16 & 0xFF) + 0.59 * (dot >> 8 & 0xFF) + 0.11 * (dot & 0xFF)) / 255;
            int out = dot >>> 24;
            for (int shift = 16; shift >= 0; shift -= 8) {
                double plain = (dark >> shift & 0xFF) + ((pale >> shift & 0xFF) - (dark >> shift & 0xFF)) * bright;
                out = out << 8 | (int) Math.round(plain + ((dot >> shift & 0xFF) - plain) * KEEPS_COLOUR);
            }
            dots[i] = out;
        }
        return new Picture(picture.width(), picture.height(), dots);
    }

    public static VehiclePaint of(int ordinal) {
        return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : FACTORY;
    }
}
