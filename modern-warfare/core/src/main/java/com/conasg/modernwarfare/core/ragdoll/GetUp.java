package com.conasg.modernwarfare.core.ragdoll;

import static com.conasg.modernwarfare.core.ragdoll.BodyPart.DOT;

import com.conasg.modernwarfare.core.gun.Track;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Getting back up, from however somebody came to lie. On their back or side they first roll over onto their front: the head
 * turns, an arm and a leg swing across, and the body follows. Then they put their hands beside their shoulders, push themselves
 * up, bring one foot forward under them, lean on that knee and stand.
 *
 * <p>Hands and feet that carry weight stay exactly where they were put down while the body moves over them. As nobody here has
 * elbows or knees, a bent limb is drawn by letting it slide into the body at the shoulder or the hip, so that it looks shorter.
 */
public final class GetUp {

    /** When each thing happens, in seconds after they lie on their front. */
    private static final double GATHERS = 0.55;
    private static final double ROLLS = 1.15;
    private static final double RISES = 2.75;
    /** How long it takes to move over from how they fell. */
    private static final double BLENDS = 0.55;
    /** How far a limb can slide into the body. */
    private static final double ARM_BENDS = 5.5 * DOT;
    private static final double LEG_BENDS = 6.5 * DOT;
    /** Radians a limb turns in a tick at most. */
    private static final double FASTEST = 0.5;
    private static final double HIPS = 6 * DOT;
    private static final double SHOULDERS = 4 * DOT;
    private static final double STANDS = 12 * DOT;
    private static final double STEPS_AHEAD = 0.55;
    private static final Vec3 X = new Vec3(1, 0, 0);

    /** Lean of the back (0 flat on their front, a quarter turn upright), height of the hips and how far ahead those have moved. */
    private static final Track BODY = new Track(
            new double[] {0, 0.0, 0.117, 0},
            new double[] {0.10, 0.02, 0.117, 0},
            new double[] {0.48, 0.42, 0.15, 0.01},
            new double[] {0.82, 0.50, 0.35, 0.10},
            new double[] {1.20, 0.68, 0.50, 0.28},
            new double[] {1.55, 0.98, 0.55, 0.43},
            new double[] {1.90, 1.12, 0.57, 0.50},
            new double[] {2.35, 1.38, 0.675, 0.56},
            new double[] {2.75, Math.PI / 2, STANDS, STEPS_AHEAD});
    /** The foot that goes first: how far ahead of where the hips lay, how far out, how high. */
    private static final Track FIRST_FOOT = new Track(
            new double[] {0, -0.703, 0.13, 0.03},
            new double[] {0.50, -0.69, 0.15, 0.03},
            new double[] {0.82, -0.30, 0.34, 0.06},
            new double[] {1.10, 0.25, 0.36, 0.12},
            new double[] {1.35, 0.66, 0.20, 0.0},
            new double[] {2.00, 0.66, 0.18, 0.0},
            new double[] {2.28, 0.63, 0.15, 0.03},
            new double[] {2.55, STEPS_AHEAD, 1.9 * DOT, 0.0});
    private static final Track LAST_FOOT = new Track(
            new double[] {0, -0.703, 0.12, 0.03},
            new double[] {0.55, -0.67, 0.13, 0.03},
            new double[] {1.10, -0.28, 0.14, 0.02},
            new double[] {1.55, -0.05, 0.13, 0.02},
            new double[] {1.90, 0.02, 0.12, 0.02},
            new double[] {2.20, 0.25, 0.13, 0.09},
            new double[] {2.48, STEPS_AHEAD, 1.9 * DOT, 0.0});
    /** How much of each hand's weight is on the ground, on the knee, and how much the arm just hangs. */
    private static final Track FIRST_HAND = new Track(
            new double[] {0, 1, 0}, new double[] {1.05, 1, 0}, new double[] {1.45, 0, 1}, new double[] {2.0, 0, 1}, new double[] {2.45, 0, 0});
    private static final Track LAST_HAND = new Track(
            new double[] {0, 1, 0}, new double[] {1.25, 1, 0}, new double[] {1.75, 0, 0}, new double[] {2.0, 0, 0});
    /** How far the head is tipped back from the line of the spine. */
    private static final Track GAZE = new Track(
            new double[] {0, 0.95}, new double[] {0.55, 0.95}, new double[] {1.20, 0.75}, new double[] {1.90, 0.28}, new double[] {2.75, 0});
    /** How far over they are while they roll: 1 on their back, 0 on their front. They hang on their side and then drop. */
    private static final Track ROLL = new Track(
            new double[] {0, 1}, new double[] {0.28, 0.94}, new double[] {0.62, 0.52}, new double[] {0.80, 0.40}, new double[] {1.02, 0.03}, new double[] {ROLLS, 0});

    private final BodyPose start;
    private final Obstacles around;
    private final double yaw;
    private final double over;
    private final int side;
    private final int first;
    private final double onFront;
    private final Vec3 hips;
    private final double floor;
    private double turned;
    private double time;
    private BodyPose now;

    /** @param first -1 to bring the right foot forward first, 1 for the left */
    public GetUp(BodyPose start, Obstacles around, int first) {
        this.start = start;
        this.now = start;
        this.around = around;
        this.first = first;
        Quat torso = start.turn(BodyPart.TORSO);
        Vec3 spine = torso.rotate(Vec3.UP);
        Vec3 chest = torso.rotate(new Vec3(0, 0, 1));
        // Somebody left sitting up falls to the front first. One who stands on their head comes down the way the chest looks
        Vec3 ahead = spine.add(chest.scale(Math.max(0, Math.abs(spine.y()) - 0.5) * (spine.y() > 0 ? 2 : -2)));
        yaw = Math.atan2(ahead.x(), ahead.z());
        Vec3 left = new Vec3(Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 flatUp = Vec3.UP.sub(spine.scale(spine.y()));
        double rolled = Math.abs(spine.y()) > 0.85 ? 0 : Math.atan2(chest.dot(left), -chest.dot(flatUp));
        side = Math.abs(rolled) > 2.9 ? first : rolled > 0 ? 1 : -1;
        over = Math.abs(rolled) > 2.9 ? Math.PI : Math.abs(rolled);
        onFront = over < 0.7 ? GATHERS * 0.7 : GATHERS * 0.5 + ROLLS * (1 - skipped());
        Vec3 middle = start.at(BodyPart.TORSO);
        floor = or(around.floor(middle.x(), middle.z(), middle.y()), middle.y() - 2 * DOT);
        hips = new Vec3(middle.x(), floor, middle.z()).sub(new Vec3(Math.sin(yaw), 0, Math.cos(yaw)).scale(HIPS * spine.horizontalLength()));
    }

    private static double or(double value, double other) {
        return Double.isNaN(value) ? other : value;
    }

    /** Somebody on their side has part of the roll behind them already. */
    private double skipped() {
        int percent = 0;
        while (percent < 100 && ROLL.at(ROLLS * percent / 100)[0] * Math.PI > over) {
            percent++;
        }
        return percent / 100.0;
    }

    public double length() {
        return onFront + RISES;
    }

    public boolean isDone() {
        return time >= length();
    }

    /** Whether they are far enough up that they have to go on, or still flat on the ground. */
    public boolean isRising() {
        return time > onFront + 0.3;
    }

    public BodyPose pose() {
        return now;
    }

    /** Where their feet end up. */
    public Vec3 feet() {
        Vec3 at = ahead(STEPS_AHEAD, rollsTo());
        return at.withY(or(around.floor(at.x(), at.z(), floor), floor));
    }

    /** Where they face at the end, in radians. */
    public double yaw() {
        return yaw + turned;
    }

    /** @param look where they would like to face once they stand, in radians */
    public BodyPose tick(double look) {
        time += Ragdoll.TICK;
        double t = time - onFront;
        // They turn toward what they look at once their hands are off the ground
        double free = Vec3.clamp((t - 1.4) / 0.9, 0, 1);
        double want = Math.IEEEremainder(look - yaw, 2 * Math.PI) * free * free * (3 - 2 * free);
        turned += Vec3.clamp(want - turned, -0.25, 0.25);
        BodyPose goal = t > 0 ? rising(t) : rolling(time);
        double w = Vec3.clamp(time / BLENDS, 0, 1);
        w = w * w * (3 - 2 * w);
        now = settle(unhurried(w < 1 ? start.lerp(goal, w) : goal));
        return now;
    }

    /** No limb whips round, whichever way it was twisted when they fell. It catches up over the next few ticks. */
    private BodyPose unhurried(BodyPose goal) {
        BodyPose out = goal;
        for (BodyPart part : BodyPart.values()) {
            Quat was = now.turn(part);
            Quat d = goal.turn(part).times(was.inverse());
            double angle = 2 * Math.acos(Math.min(1, Math.abs(d.w())));
            if (part != BodyPart.TORSO && angle > FASTEST) {
                Vec3 axis = new Vec3(d.x(), d.y(), d.z()).scale(d.w() < 0 ? -1 : 1).normalize();
                Quat turn = Quat.aroundAxis(axis, FASTEST).times(was).normalize();
                out = with(out, part, goal.place(part, part.joint()).sub(turn.rotate(part.joint())), turn);
            }
        }
        return out;
    }

    /** A place on the ground, so far ahead of where the hips lay and so far to the left. */
    private Vec3 ahead(double ahead, double left) {
        return hips.add(Math.sin(yaw) * ahead + Math.cos(yaw) * left, 0, Math.cos(yaw) * ahead - Math.sin(yaw) * left);
    }

    private double ground(Vec3 at) {
        return or(around.floor(at.x(), at.z(), floor), floor) - floor;
    }

    private double rollsTo() {
        return -side * (over < 0.7 ? 0 : over * 0.14);
    }

    // --- Rolling over --------------------------------------------------------------------------

    private BodyPose rolling(double at) {
        boolean flat = over < 0.7;
        double t = flat ? 0 : Math.max(0, at - GATHERS * 0.5) + ROLLS * skipped();
        double rest = flat ? over * (1 - smooth(at / onFront)) : Math.min(over, ROLL.at(t)[0] * Math.PI);
        double tip = flat ? 0 : Math.sin(Math.PI * Vec3.clamp(t / ROLLS, 0, 1));
        // Shoulders go first, so the body is a little askew while it turns
        Quat torso = BodyPose.heading(yaw + side * 0.28 * tip).times(Quat.aroundAxis(X, Math.PI / 2 - 0.10 * tip)).times(Quat.aroundAxis(Vec3.UP, side * rest));
        double done = over < 1e-6 ? 1 : 1 - rest / over;
        Vec3 middle = ahead(HIPS, rollsTo() * done).add(0, rests(torso, BodyPart.TORSO), 0);
        middle = middle.add(0, ground(middle), 0);

        // The arm that comes up off the ground swings across, the other one goes up beside the head, out of the way
        double swing = flat ? 0 : bell(t, 0.10, 0.55, 1.05);
        double lands = flat ? smooth(at / onFront) : smooth((t - 0.62) / 0.5);
        Quat[] limbs = new Quat[5];
        BodyPart far = side > 0 ? BodyPart.LEFT_ARM : BodyPart.RIGHT_ARM;
        BodyPart near = side > 0 ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM;
        Vec3 across = new Vec3(-side * 0.75, 0.25, 0.75).normalize();
        Vec3 beside = new Vec3(side * 0.2, -0.95, 0.2).normalize();
        limbs[far.ordinal() - 1] = Ragdoll.reaching(beside).lerp(Ragdoll.reaching(across), swing);
        limbs[near.ordinal() - 1] = Ragdoll.reaching(new Vec3(-side * 0.4, -0.75, 0.5).normalize()).lerp(Ragdoll.reaching(new Vec3(-side * 0.55, 0.82, 0.2).normalize()), flat ? 0 : smooth(t / 0.5));
        BodyPart farLeg = side > 0 ? BodyPart.LEFT_LEG : BodyPart.RIGHT_LEG;
        BodyPart nearLeg = side > 0 ? BodyPart.RIGHT_LEG : BodyPart.LEFT_LEG;
        double kick = flat ? 0 : bell(t, 0.02, 0.48, 0.98);
        limbs[farLeg.ordinal() - 1] = Ragdoll.reaching(new Vec3(side * 0.12 - side * 0.62 * kick, -0.9, 0.62 * kick).normalize());
        limbs[nearLeg.ordinal() - 1] = Ragdoll.reaching(new Vec3(-side * 0.14, -0.98, 0.12 * kick).normalize());
        // The head looks where they are going, and comes up off the ground
        double turn = flat ? 0 : -side * 0.75 * bell(t, -0.15, 0.3, 0.95);
        double back = -0.30 * (1 - lands) * (flat ? 0 : 1) + GAZE.at(0)[0] * lands;
        limbs[0] = Quat.aroundAxis(Vec3.UP, turn).times(Quat.aroundAxis(X, -back));
        BodyPose pose = BodyPose.joined(middle, torso, limbs);
        return lands > 0 ? arms(pose, lands) : pose;
    }

    /** Takes both hands to where they will push. */
    private BodyPose arms(BodyPose pose, double much) {
        BodyPose there = plant(pose, BodyPart.RIGHT_ARM, hand(BodyPart.RIGHT_ARM), 1);
        there = plant(there, BodyPart.LEFT_ARM, hand(BodyPart.LEFT_ARM), 1);
        return pose.lerp(there, much);
    }

    private static double smooth(double t) {
        double c = Vec3.clamp(t, 0, 1);
        return c * c * (3 - 2 * c);
    }

    private static double bell(double t, double from, double top, double to) {
        return t < top ? smooth((t - from) / (top - from)) : 1 - smooth((t - top) / (to - top));
    }

    // --- Rising --------------------------------------------------------------------------------

    /** Where a hand is put down: beside the head, a little wider than the shoulders. */
    private Vec3 hand(BodyPart arm) {
        Vec3 at = ahead(HIPS + SHOULDERS + 0.40, rollsTo() + arm.side() * 0.40);
        return at.add(0, ground(at) + 2 * DOT, 0);
    }

    private BodyPose rising(double t) {
        double[] body = BODY.at(t);
        double rollAway = rollsTo();
        // They lean over the foot that carries them
        double sway = first * 0.07 * bell(t, 0.75, 1.45, 2.3) - first * 0.05 * bell(t, 0.5, 0.9, 1.3);
        double facing = yaw + turned;
        Quat torso = BodyPose.heading(facing).times(Quat.aroundAxis(X, Math.PI / 2 - body[0])).times(Quat.aroundAxis(new Vec3(0, 0, 1), -sway * 1.6))
                .times(Quat.aroundAxis(Vec3.UP, first * 0.22 * bell(t, 0.6, 1.15, 1.9)));
        Vec3 hip = ahead(body[2], rollAway + sway);
        Vec3 standing = feet();
        double lift = lerp(ground(hip), standing.y() - floor, smooth((t - 1) / 1.2));
        Vec3 middle = hip.add(0, body[1] + lift, 0).add(torso.rotate(new Vec3(0, HIPS, 0)));

        Quat hang = Quat.IDENTITY;
        double gaze = GAZE.at(t)[0];
        BodyPose pose = BodyPose.joined(middle, torso, Quat.aroundAxis(X, -gaze), hang, hang, hang, hang);
        BodyPart leader = first > 0 ? BodyPart.LEFT_LEG : BodyPart.RIGHT_LEG;
        BodyPart follower = first > 0 ? BodyPart.RIGHT_LEG : BodyPart.LEFT_LEG;
        pose = plant(pose, leader, foot(FIRST_FOOT.at(t), leader, t), 1);
        pose = plant(pose, follower, foot(LAST_FOOT.at(t), follower, t), 1);
        pose = arm(pose, first > 0 ? BodyPart.LEFT_ARM : BodyPart.RIGHT_ARM, leader, FIRST_HAND.at(t), t);
        return arm(pose, first > 0 ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM, leader, LAST_HAND.at(t), t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** They turn about the spot where they will stand, and the feet with them. */
    private Vec3 foot(double[] at, BodyPart leg, double t) {
        Vec3 place = ahead(at[0], rollsTo() + leg.side() * at[1]);
        Vec3 middle = ahead(STEPS_AHEAD, rollsTo());
        double with = smooth((t - 1.9) / 0.65);
        Vec3 swung = middle.add(BodyPose.heading(turned * with).rotate(place.sub(middle)));
        return swung.add(0, ground(swung) + at[2], 0);
    }

    private BodyPose arm(BodyPose pose, BodyPart arm, BodyPart leader, double[] on, double t) {
        // Hanging, it swings a little from getting up
        double swing = 0.5 * bell(t, 1.5, 2.1, 2.75);
        Quat hangs = pose.turn(BodyPart.TORSO).times(Quat.aroundAxis(X, arm.side() == first ? -0.25 * swing : -swing)).times(Quat.aroundAxis(new Vec3(0, 0, 1), arm.side() * 0.3 * swing));
        BodyPose loose = with(pose, arm, hangs, 0);
        BodyPose ground = plant(pose, arm, hand(arm), 1);
        Vec3 knee = pose.place(leader, new Vec3(arm.side() * 0.02, 1.0 * DOT, 3.2 * DOT));
        BodyPose onKnee = plant(pose, arm, knee, 1);
        double down = Vec3.clamp(on[0], 0, 1);
        double leans = Vec3.clamp(on[1], 0, 1);
        BodyPose some = loose.lerp(onKnee, leans / Math.max(1e-6, Math.max(leans, 1 - down)));
        return some.lerp(ground, down);
    }

    // --- Limbs ---------------------------------------------------------------------------------

    /** Puts the end of a limb in one place, sliding it into the body where it is too long. */
    private static BodyPose plant(BodyPose pose, BodyPart limb, Vec3 end, double much) {
        Quat torso = pose.turn(BodyPart.TORSO);
        Vec3 joint = pose.place(BodyPart.TORSO, limb.socket());
        Vec3 way = end.sub(joint);
        double length = limb.isArm() ? BodyPart.ARM : BodyPart.LEG;
        double bends = Vec3.clamp(length - way.length(), -0.12, limb.isArm() ? ARM_BENDS : LEG_BENDS);
        Quat turn = torso.times(Ragdoll.reaching(torso.inverse().rotate(way.normalize())));
        BodyPose bent = with(pose, limb, pose.turn(limb).lerp(turn, much), bends * much);
        // A bent knee comes forward. Otherwise the leg would stick out of their back
        return limb.isArm() || bends <= 0 ? bent : with(bent, limb, bent.at(limb).add(torso.rotate(new Vec3(0, 0, bends * 0.8))), bent.turn(limb));
    }

    private static BodyPose with(BodyPose pose, BodyPart limb, Quat turn, double bends) {
        Vec3 joint = pose.place(BodyPart.TORSO, limb.socket());
        return with(pose, limb, joint.sub(turn.rotate(limb.joint())).add(turn.rotate(new Vec3(0, bends, 0))), turn);
    }

    private static BodyPose with(BodyPose pose, BodyPart part, Vec3 at, Quat turn) {
        var places = new java.util.ArrayList<>(pose.at());
        var turns = new java.util.ArrayList<>(pose.turn());
        places.set(part.ordinal(), at);
        turns.set(part.ordinal(), turn);
        return new BodyPose(places, turns);
    }

    /** How high above the ground the middle of a part is that lies on it. */
    private static double rests(Quat turn, BodyPart part) {
        Vec3 down = turn.inverse().rotate(Vec3.UP);
        Vec3 h = part.half();
        return Math.abs(down.x()) * h.x() + Math.abs(down.y()) * h.y() + Math.abs(down.z()) * h.z();
    }

    /** Nothing goes into the ground: whatever would is lifted out of it. */
    private BodyPose settle(BodyPose pose) {
        BodyPose out = pose;
        for (BodyPart part : BodyPart.values()) {
            Vec3 at = out.at(part);
            // A little of an edge may sink in, as the weight of a real arm would flatten it
            double low = floor + ground(at) + rests(out.turn(part), part) * (part == BodyPart.TORSO ? 1 : 0.94);
            if (at.y() < low) {
                out = with(out, part, at.withY(low), out.turn(part));
            }
        }
        return out;
    }
}
