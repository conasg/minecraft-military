package com.conasg.modernwarfare.core.ragdoll;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import java.util.Arrays;
import java.util.List;

/**
 * Where each part of a body is, in the world.
 *
 * @param at   the middle of each {@link BodyPart}, in their order
 * @param turn how each is turned
 */
public record BodyPose(List<Vec3> at, List<Quat> turn) {

    private static final Vec3 X = new Vec3(1, 0, 0);
    private static final List<BodyPart> WORST_FIRST = List.of(BodyPart.HEAD, BodyPart.TORSO, BodyPart.RIGHT_ARM, BodyPart.LEFT_ARM,
            BodyPart.RIGHT_LEG, BodyPart.LEFT_LEG);
    /** How far a bullet goes on through a body, in blocks. */
    private static final double THROUGH = 0.6;
    private static final Vec3 NEAR = new Vec3(0.1, 0.02, 0.32);

    public BodyPose {
        at = List.copyOf(at);
        turn = List.copyOf(turn);
    }

    public Vec3 at(BodyPart part) {
        return at.get(part.ordinal());
    }

    public Quat turn(BodyPart part) {
        return turn.get(part.ordinal());
    }

    /** A place in a part's own space. */
    public Vec3 place(BodyPart part, Vec3 local) {
        return at(part).add(turn(part).rotate(local));
    }

    /** Where the eyes are. */
    public Vec3 eyes() {
        return place(BodyPart.HEAD, new Vec3(0, 0, BodyPart.HEAD.half().z()));
    }

    /** Somebody put together at their joints. */
    public static BodyPose joined(Vec3 torso, Quat turn, Quat... relative) {
        Vec3[] at = new Vec3[BodyPart.values().length];
        Quat[] turns = new Quat[at.length];
        at[0] = torso;
        turns[0] = turn;
        for (int i = 1; i < at.length; i++) {
            BodyPart part = BodyPart.values()[i];
            turns[i] = turn.times(relative[i - 1]).normalize();
            at[i] = torso.add(turn.rotate(part.socket())).sub(turns[i].rotate(part.joint()));
        }
        return new BodyPose(Arrays.asList(at), Arrays.asList(turns));
    }

    /** @param yaw where they face, in radians round the vertical, 0 to the south and a quarter to the east */
    public static BodyPose standing(Vec3 feet, double yaw) {
        Quat none = Quat.IDENTITY;
        return joined(feet.add(0, 18 * BodyPart.DOT, 0), heading(yaw), none, none, none, none, none);
    }

    /** On their belly, with the arms ahead. */
    public static BodyPose lying(Vec3 middle, double yaw) {
        Quat flat = heading(yaw).times(Quat.aroundAxis(X, Math.PI / 2));
        Quat arms = Quat.aroundAxis(X, -Math.PI * 0.9);
        return joined(middle.add(0, 2.2 * BodyPart.DOT, 0), flat, Quat.aroundAxis(X, -1), arms, arms, Quat.IDENTITY, Quat.IDENTITY);
    }

    public static Quat heading(double yaw) {
        return Quat.aroundAxis(Vec3.UP, yaw);
    }

    /** Part of the way to another pose. Limbs swing about their joints on the way, so nobody comes apart. */
    public BodyPose lerp(BodyPose o, double t) {
        Vec3[] places = new Vec3[at.size()];
        Quat[] turns = new Quat[places.length];
        places[0] = at.getFirst().lerp(o.at.getFirst(), t);
        turns[0] = turn.getFirst().lerp(o.turn.getFirst(), t);
        for (int i = 1; i < places.length; i++) {
            BodyPart part = BodyPart.values()[i];
            turns[i] = turn.get(i).lerp(o.turn.get(i), t);
            Vec3 joint = socket(part).lerp(o.socket(part), t);
            places[i] = places[0].add(turns[0].rotate(joint)).sub(turns[i].rotate(part.joint()));
        }
        return new BodyPose(Arrays.asList(places), Arrays.asList(turns));
    }

    /** Where a part's joint is on the torso. A bent limb has slid into it. */
    private Vec3 socket(BodyPart part) {
        return turn.getFirst().inverse().rotate(place(part, part.joint()).sub(at.getFirst()));
    }

    /** The part met first on the way from one point to another, or null. */
    public BodyPart met(Vec3 from, Vec3 to) {
        BodyPart first = null;
        double nearest = 1;
        for (BodyPart part : BodyPart.values()) {
            double share = struck(part, from, to);
            if (share <= nearest) {
                nearest = share;
                first = part;
            }
        }
        return first;
    }

    /**
     * Where a bullet does its worst on the way from one point to another. It goes through an arm into the chest behind it. If it
     * passes close by, it counts as a hit on what it passed in front of or behind, as the game's own box is deeper than a body.
     */
    public BodyPart worst(Vec3 from, Vec3 to) {
        for (Vec3 wider : new Vec3[] {Vec3.ZERO, NEAR}) {
            double depth = THROUGH / from.distance(to);
            double first = Double.POSITIVE_INFINITY;
            for (BodyPart part : BodyPart.values()) {
                first = Math.min(first, struck(part, wider, from, to));
            }
            if (first <= 1) {
                for (BodyPart part : WORST_FIRST) {
                    if (struck(part, wider, from, to) <= Math.min(1, first + depth)) {
                        return part;
                    }
                }
            }
        }
        return BodyPart.TORSO;
    }

    /** What share of the way from one point to another meets the body, or infinity. */
    public double struck(Vec3 from, Vec3 to) {
        double nearest = Double.POSITIVE_INFINITY;
        for (BodyPart part : BodyPart.values()) {
            nearest = Math.min(nearest, struck(part, from, to));
        }
        return nearest <= 1 ? nearest : Double.POSITIVE_INFINITY;
    }

    private double struck(BodyPart part, Vec3 from, Vec3 to) {
        return struck(part, Vec3.ZERO, from, to);
    }

    private double struck(BodyPart part, Vec3 wider, Vec3 from, Vec3 to) {
        Quat back = turn(part).inverse();
        Vec3 h = part.half().add(wider);
        return new com.conasg.modernwarfare.core.vehicle.Box(-h.x(), -h.y(), -h.z(), h.x(), h.y(), h.z())
                .enteredAt(back.rotate(from.sub(at(part))), back.rotate(to.sub(from)));
    }
}
