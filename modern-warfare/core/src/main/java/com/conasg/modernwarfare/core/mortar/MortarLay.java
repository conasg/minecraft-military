package com.conasg.modernwarfare.core.mortar;

import java.util.random.RandomGenerator;

/**
 * Where a mortar points. Two hand wheels move it, slowly at first and faster while they are held. It turns only so far on
 * its legs; beyond that it has to be picked up and set down again. Its first rounds shake it off its aim, until they have
 * driven the plate into the ground.
 */
public final class MortarLay {

    /** How far it turns to either side of the way it was set down, in radians. */
    public static final double TURNS = Math.toRadians(45);

    private static final double TURN_SLOW = Math.toRadians(0.05);
    private static final double TURN_FAST = Math.toRadians(0.40);
    private static final double REACH_SLOW = 0.25;
    private static final double REACH_FAST = 1.6;
    /** Ticks of holding a key until a wheel is at its fastest. */
    private static final double WIND_UP = 50;

    /** How hard each round shakes it, from the first one on. */
    private static final double[] SHAKES = {1.0, 0.6, 0.3};
    /** On stone the plate never digs in. */
    private static final double ON_STONE = 0.35;
    private static final double SHAKEN_TURN = Math.toRadians(1.6);
    private static final double SHAKEN_REACH = 0.04;

    private final double middle;
    private double turned;
    private double distance;
    private int rounds;
    private int turning;
    private int reaching;

    /** @param middle the way it was set down: {@code atan2(x, z)} */
    public MortarLay(double middle, double turned, double distance, int rounds) {
        this.middle = middle;
        this.turned = Math.clamp(turned, -TURNS, TURNS);
        this.distance = Math.clamp(distance, MortarArc.NEAREST, MortarArc.FURTHEST);
        this.rounds = rounds;
    }

    /** One tick at the wheels. Above 0 is to the left, and further. */
    public void crank(int left, int further) {
        turning = left == 0 ? 0 : turning + 1;
        reaching = further == 0 ? 0 : reaching + 1;
        turned = Math.clamp(turned + Integer.signum(left) * speed(TURN_SLOW, TURN_FAST, turning), -TURNS, TURNS);
        distance = Math.clamp(distance + Integer.signum(further) * speed(REACH_SLOW, REACH_FAST, reaching), MortarArc.NEAREST, MortarArc.FURTHEST);
    }

    private static double speed(double slow, double fast, int held) {
        double share = Math.min(1, held / WIND_UP);
        return slow + (fast - slow) * share * share;
    }

    /** A round has left and the plate has jumped. */
    public void shake(boolean soft, RandomGenerator random) {
        double hard = rounds < SHAKES.length ? SHAKES[rounds] : 0;
        hard = soft ? hard : Math.max(hard, ON_STONE);
        rounds++;
        if (hard > 0) {
            turned = Math.clamp(turned + hard * SHAKEN_TURN * jump(random), -TURNS, TURNS);
            distance = Math.clamp(distance * (1 + hard * SHAKEN_REACH * jump(random)), MortarArc.NEAREST, MortarArc.FURTHEST);
        }
    }

    /** Never close to nothing: to one side or the other. */
    private static double jump(RandomGenerator random) {
        double much = 0.4 + 0.6 * random.nextDouble();
        return random.nextBoolean() ? much : -much;
    }

    /** Whether the plate has dug in, so that it stays on its aim from now on. */
    public boolean isFirm(boolean soft) {
        return soft && rounds >= SHAKES.length;
    }

    public double heading() {
        return middle + turned;
    }

    public double middle() {
        return middle;
    }

    public double turned() {
        return turned;
    }

    public double distance() {
        return distance;
    }

    public int rounds() {
        return rounds;
    }

    /** How far to turn to face a bearing, above 0 to the left, the short way round. */
    public static double toTurn(double heading, double bearing) {
        return Math.IEEEremainder(bearing - heading, Math.TAU);
    }

    /** Whether it can face a bearing without being set down anew. */
    public static boolean reaches(double middle, double bearing) {
        return Math.abs(toTurn(middle, bearing)) <= TURNS;
    }
}
