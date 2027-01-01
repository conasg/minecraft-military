package com.conasg.modernwarfare.core.gun;

import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.vehicle.ShellKind;

/**
 * What a shot does to a player, by where it strikes. Plates and helmets stop ordinary bullets until they break. Nothing worn stops what
 * is made to go through armour, or anything larger than a bullet.
 *
 * @param hurts how much health it takes, of 20
 * @param wears what share of a whole helmet or plate it uses up
 */
public record Wound(double hurts, double wears) {

    /** What a plate or a helmet made for it stops. The rest is the blow. */
    public static final double PLATE = 0.85;
    /** What the best armour stops that was not made against bullets. */
    public static final double OTHER_ARMOUR = 0.6;
    private static final double HEAD = 3.0;
    private static final double CHEST = 1.7;
    private static final double LIMB = 0.7;
    /** How much of what bullets do in the open a plate and a helmet can take. */
    private static final double PLATE_LASTS = 56;
    private static final double HELMET_LASTS = 28;

    /** @param stops what share of a bullet that part's armour stops, 0 for none */
    public static Wound of(ShellKind kind, BodyPart part, double stops) {
        if (!kind.isBullet()) {
            return new Wound(kind.onBodies(), 0);
        }
        double share = part == BodyPart.HEAD ? HEAD : part == BodyPart.TORSO ? CHEST : LIMB;
        double lasts = part == BodyPart.HEAD ? HELMET_LASTS : PLATE_LASTS;
        return new Wound(kind.onBodies() * share * (kind.defeatsPlates() ? 1 : 1 - stops), stops > 0 ? kind.onBodies() / lasts : 0);
    }
}
