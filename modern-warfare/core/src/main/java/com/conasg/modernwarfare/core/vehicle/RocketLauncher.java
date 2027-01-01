package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The moving parts of a {@link LauncherSpec}: motors, jacks, what is in each tube, and when the next one goes. One with
 * a crane has no tubes of its own, only those of the pod in it.
 */
public final class RocketLauncher {

    /**
     * Why it will not fire, in the order they are looked at. The last three are only for guided rockets, which must
     * know where to go.
     */
    public enum Snag { NONE, BROKEN, EMPTY, JACKS_UP, MOVING, HITS_TRUCK, CRANE, DRIVING, NO_TARGET, OFF_AIM, UNMANNED, LOADING, AT_SIGHT }

    /** Ticks between rockets. The real one empties 36 tubes in 18 seconds. */
    public static final int RIPPLE = 10;
    /** Ticks for the jacks to go all the way. */
    private static final int JACK_TICKS = 50;
    /** Ticks for a motor to reach full speed. */
    private static final double SPIN_UP = 12;
    /** How far off, in degrees, still counts as laid. */
    public static final double LAID = 0.05;
    /** Room a rocket needs around it. */
    private static final double ROOM = 0.2;

    private final LauncherSpec spec;
    private final List<Box> hull;
    private final boolean[] loaded;
    /** What is in the rocket in each tube, where there is one. */
    private final Filling[] fillings;
    /** Which of them go when it fires. */
    private Filling chosen = Filling.EXPLOSIVE;
    /** Null without a crane. */
    private final PodCrane crane;
    /** The pod aboard, or null. */
    private PodKind pod;
    private double turn;
    private double raise;
    private double turnSpeed;
    private double raiseSpeed;
    private double jacks;
    private boolean jacksWanted;
    private boolean laying;
    private double wantTurn;
    private double wantRaise;
    private int toFire;
    private int wait;

    public RocketLauncher(LauncherSpec spec, List<Box> hull) {
        this.spec = spec;
        this.hull = hull;
        this.loaded = new boolean[spec.tubes().size()];
        this.fillings = new Filling[loaded.length];
        java.util.Arrays.fill(fillings, Filling.EXPLOSIVE);
        this.raise = spec.lowest();
        this.crane = spec.crane().isPresent() ? new PodCrane() : null;
    }

    public LauncherSpec spec() {
        return spec;
    }

    /** Degrees to the left of straight ahead, from -180 to 180. */
    public double turn() {
        return turn;
    }

    /** Degrees above the vehicle's own deck. */
    public double raise() {
        return raise;
    }

    /** From 0, up, to 1, on the ground. */
    public double jacks() {
        return jacks;
    }

    public boolean jacksWanted() {
        return jacksWanted;
    }

    /** Whether the jacks or the crane hold the vehicle where it is. */
    public boolean isBraced() {
        return jacks > 0 || isCraneBusy();
    }

    public void setJacks(boolean down) {
        if (spec.jacks().isEmpty()) {
            return;
        }
        jacksWanted = down;
        if (!down) {
            toFire = 0;
        }
    }

    // --- Pods ----------------------------------------------------------------------------------

    /** Its crane, or null if it is loaded by hand. */
    public PodCrane crane() {
        return crane;
    }

    public boolean isCraneBusy() {
        return crane != null && crane.isBusy();
    }

    /** The pod aboard, or null. */
    public PodKind pod() {
        return pod;
    }

    /**
     * Puts a pod in, or takes it out with null.
     *
     * @param full which tubes have something in them, one bit for each
     */
    public void setPod(PodKind kind, int full) {
        pod = kind;
        for (int i = 0; i < loaded.length; i++) {
            loaded[i] = kind != null && i < kind.tubes().size() && (full & 1 << i) != 0;
        }
    }

    /** Which tubes are full, one bit for each. */
    public int fullTubes() {
        int full = 0;
        for (int i = 0; i < Math.min(loaded.length, BITS); i++) {
            full |= loaded[i] ? 1 << i : 0;
        }
        return full;
    }

    /** Sets the crane to fetch a pod, or to put down the one aboard. */
    public void work(CraneSpec.Reach reach, boolean fetch) {
        if (crane != null && !crane.isBusy()) {
            toFire = 0;
            crane.start(reach, fetch);
            laying = true;
            wantTurn = wrap(reach.turn());
            wantRaise = spec.lowest();
        }
    }

    public void stopCrane() {
        if (crane != null) {
            crane.stop();
        }
    }

    // --- Rockets -------------------------------------------------------------------------------

    /** How many it can hold as it is. */
    public int tubes() {
        return crane == null ? loaded.length : pod == null ? 0 : pod.tubes().size();
    }

    /** The mouth of a tube, in the vehicle's space, wherever the launcher points. */
    public Vec3 mouth(int tube, double toTurn, double toRaise) {
        return pod == null ? spec.mouth(tube, toTurn, toRaise)
                : spec.tipped(spec.crane().orElseThrow().seat().add(pod.tubes().get(tube)), toTurn, toRaise);
    }

    public boolean isLoaded(int tube) {
        return loaded[tube];
    }

    public int rockets() {
        int n = 0;
        for (boolean full : loaded) {
            n += full ? 1 : 0;
        }
        return n;
    }

    /** How many of this kind are loaded. */
    public int rockets(Filling kind) {
        int n = 0;
        for (int i = 0; i < loaded.length; i++) {
            n += loaded[i] && fillings[i] == kind ? 1 : 0;
        }
        return n;
    }

    /** What is in this tube's rocket. Only means anything if there is one. */
    public Filling filling(int tube) {
        return fillings[tube];
    }

    public Filling chosen() {
        return chosen;
    }

    /** Goes on to the next kind. */
    public void change() {
        toFire = 0;
        chosen = chosen.next();
    }

    /** Puts a rocket in a tube. If none of the chosen kind are left, this is the chosen kind from now on. */
    public void load(int tube, Filling kind) {
        if (rockets(chosen) == 0) {
            chosen = kind;
        }
        loaded[tube] = true;
        fillings[tube] = kind;
    }

    /**
     * Puts an explosive rocket in a tube, or takes out whatever is in it.
     *
     * @return whether anything changed
     */
    public boolean setLoaded(int tube, boolean full) {
        boolean changes = loaded[tube] != full;
        if (changes && full) {
            load(tube, Filling.EXPLOSIVE);
        }
        loaded[tube] = full;
        return changes;
    }

    /** The tube nearest to where someone is looking that is empty, or full, as asked; or -1. */
    public int tubeLookedAt(Vec3 from, Vec3 toward, boolean full) {
        Vec3 way = toward.normalize();
        Vec3 along = LauncherSpec.direction(turn, raise);
        int best = -1;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < loaded.length; i++) {
            if (loaded[i] != full) {
                continue;
            }
            // Whichever end of the tube they are standing at
            Vec3 mouth = mouth(i, turn, raise);
            Vec3 back = mouth.sub(along.scale(spec.tubeLength()));
            double off = Math.min(awayFrom(mouth, from, way), awayFrom(back, from, way));
            if (off < nearest) {
                nearest = off;
                best = i;
            }
        }
        return best;
    }

    private static double awayFrom(Vec3 at, Vec3 from, Vec3 way) {
        Vec3 to = at.sub(from);
        return to.sub(way.scale(Math.max(0, to.dot(way)))).length();
    }

    /** The next of the chosen kind to go, or -1. */
    public int nextTube() {
        for (int i = 0; i < loaded.length; i++) {
            if (loaded[i] && fillings[i] == chosen) {
                return i;
            }
        }
        return -1;
    }

    // --- Pointing ------------------------------------------------------------------------------

    /** Drives the motors to an aim by themselves. */
    public void layOn(double toTurn, double toRaise) {
        if (isCraneBusy()) {
            return;
        }
        laying = true;
        wantTurn = wrap(toTurn);
        wantRaise = Vec3.clamp(toRaise, spec.lowest(), spec.highest());
    }

    public void stopLaying() {
        laying = false;
    }

    public boolean isLaying() {
        return laying;
    }

    public boolean canReach(double toRaise) {
        return toRaise >= spec.lowest() - LAID && toRaise <= spec.highest() + LAID;
    }

    /** How far there is still to turn to a heading, the short way round. Positive is left. */
    public double turnLeftTo(double toTurn) {
        return wrap(toTurn - turn);
    }

    /** How far it has turned since it stood there, the short way round. */
    public double turnFrom(double from) {
        return wrap(turn - from);
    }

    // --- Firing --------------------------------------------------------------------------------

    /** Fires this many, one after another. 0 stops. */
    public void fire(int count) {
        toFire = count;
    }

    public boolean isFiring() {
        return toFire > 0;
    }

    public Snag snag(boolean broken) {
        int tube = nextTube();
        if (broken) {
            return Snag.BROKEN;
        } else if (isCraneBusy()) {
            return Snag.CRANE;
        } else if (tube < 0) {
            return Snag.EMPTY;
        } else if (jacks < 1 && !spec.jacks().isEmpty()) {
            return Snag.JACKS_UP;
        } else if (laying || Math.abs(turnSpeed) + Math.abs(raiseSpeed) > 0.02) {
            return Snag.MOVING;
        }
        return isClear(tube, turn, raise) ? Snag.NONE : Snag.HITS_TRUCK;
    }

    /** Whether every tube would miss the vehicle's own bodywork when pointed there. */
    public boolean wouldClear(double toTurn, double toRaise) {
        for (int i = 0; i < tubes(); i++) {
            if (!isClear(i, toTurn, toRaise)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a rocket from this tube would miss the vehicle's own bodywork. */
    private boolean isClear(int tube, double toTurn, double toRaise) {
        Vec3 mouth = mouth(tube, toTurn, toRaise);
        Vec3 way = LauncherSpec.direction(toTurn, toRaise);
        for (Box box : hull) {
            if (box.grow(ROOM).enteredAt(mouth, way) < Double.MAX_VALUE) {
                return false;
            }
        }
        return true;
    }

    /**
     * One game tick.
     *
     * @param turning the gunner's hand on the controls, from -1 right to 1 left
     * @param raising from -1 down to 1 up
     * @return the tube that fires now, already emptied, or -1
     */
    public int tick(double turning, double raising, boolean broken) {
        double jackStep = 1.0 / JACK_TICKS;
        jacks = Vec3.clamp(jacks + (jacksWanted ? jackStep : -jackStep), 0, 1);
        wait = Math.max(0, wait - 1);

        boolean craning = isCraneBusy();
        if ((turning != 0 || raising != 0) && !craning) {
            laying = false;
        }
        double fastTurn = spec.turning() / 20;
        double fastRaise = spec.raising() / 20;
        double goTurn = craning ? 0 : Vec3.clamp(turning, -1, 1) * fastTurn;
        double goRaise = craning ? 0 : Vec3.clamp(raising, -1, 1) * fastRaise;
        if (laying) {
            goTurn = toward(turnLeftTo(wantTurn), fastTurn);
            goRaise = toward(wantRaise - raise, fastRaise);
        }
        if (broken || isFiring() || (craning && !crane.isTurning())) {
            goTurn = 0;
            goRaise = 0;
        }
        turnSpeed = ease(turnSpeed, goTurn, fastTurn);
        raiseSpeed = ease(raiseSpeed, goRaise, fastRaise);
        turn = wrap(turn + turnSpeed);
        raise = Vec3.clamp(raise + raiseSpeed, spec.lowest(), spec.highest());
        if ((raise <= spec.lowest() && raiseSpeed < 0) || (raise >= spec.highest() && raiseSpeed > 0)) {
            raiseSpeed = 0;
        }
        if (laying && Math.abs(turnLeftTo(wantTurn)) < LAID && Math.abs(wantRaise - raise) < LAID) {
            laying = false;
            turn = wantTurn;
            raise = wantRaise;
            turnSpeed = 0;
            raiseSpeed = 0;
        }

        if (toFire <= 0 || wait > 0) {
            return -1;
        }
        if (snag(broken) != Snag.NONE) {
            toFire = 0;
            return -1;
        }
        int tube = nextTube();
        loaded[tube] = false;
        toFire--;
        wait = pod == null ? RIPPLE : pod.apart();
        return tube;
    }

    /** Moves the crane on by a tick. Call it after {@link #tick}. */
    public PodCrane.Event tickCrane(boolean broken) {
        if (crane == null || broken) {
            return PodCrane.Event.NONE;
        }
        boolean pointed = !laying && turnSpeed == 0 && raiseSpeed == 0
                && Math.abs(turnLeftTo(crane.wantedTurn())) < 1 && raise < spec.lowest() + 1;
        return crane.tick(pointed);
    }

    /** Whether anything is happening that others need to see. */
    public boolean isBusy() {
        return laying || turnSpeed != 0 || raiseSpeed != 0 || toFire > 0 || jacks != (jacksWanted ? 1 : 0)
                || isCraneBusy();
    }

    /** Full speed far away, slowing in time to stop there. */
    private static double toward(double left, double fastest) {
        return Vec3.clamp(left * 0.15, -fastest, fastest);
    }

    private static double ease(double speed, double wanted, double fastest) {
        double step = fastest / SPIN_UP;
        double next = speed + Vec3.clamp(wanted - speed, -step, step);
        return Math.abs(next) < 1e-4 && wanted == 0 ? 0 : next;
    }

    private static double wrap(double degrees) {
        double d = degrees % 360;
        return d > 180 ? d - 360 : d <= -180 ? d + 360 : d;
    }

    // --- Saving and sending --------------------------------------------------------------------

    private static final int BITS = 30;
    /** Tubes whose kind of rocket goes into one number. */
    private static final int KINDS = BITS / 2;

    /** Where everything is, in hundredths of a degree, and which tubes are full. */
    public List<Integer> packed() {
        Integer[] out = new Integer[5 + (loaded.length + BITS - 1) / BITS];
        java.util.Arrays.fill(out, 0);
        out[0] = (int) Math.round((turn + 180) * 100);
        out[1] = (int) Math.round(raise * 100);
        out[2] = (int) Math.round(jacks * 100);
        out[3] = jacksWanted ? 1 : 0;
        out[4] = loaded.length;
        for (int i = 0; i < loaded.length; i++) {
            out[5 + i / BITS] |= loaded[i] ? 1 << (i % BITS) : 0;
        }
        List<Integer> all = new ArrayList<>(List.of(out));
        if (crane != null) {
            all.add(pod == null ? 0 : pod.ordinal() + 1);
            all.addAll(crane.packed());
            return List.copyOf(all);
        }
        all.add(chosen.ordinal());
        for (int i = 0; i < loaded.length; i += KINDS) {
            int kinds = 0;
            for (int j = 0; j < Math.min(KINDS, loaded.length - i); j++) {
                kinds |= (loaded[i + j] ? fillings[i + j].ordinal() : 0) << (2 * j);
            }
            all.add(kinds);
        }
        return List.copyOf(all);
    }

    public void unpack(List<Integer> in) {
        if (in.size() < 5 + (loaded.length + BITS - 1) / BITS || in.get(4) != loaded.length) {
            return;
        }
        turn = wrap(in.get(0) / 100.0 - 180);
        raise = Vec3.clamp(in.get(1) / 100.0, spec.lowest(), spec.highest());
        jacks = Vec3.clamp(in.get(2) / 100.0, 0, 1);
        jacksWanted = in.get(3) != 0;
        for (int i = 0; i < loaded.length; i++) {
            loaded[i] = (in.get(5 + i / BITS) & 1 << (i % BITS)) != 0;
        }
        int next = 5 + (loaded.length + BITS - 1) / BITS;
        if (crane != null && in.size() >= next + 1 + PodCrane.PACKED) {
            int kind = in.get(next);
            pod = kind > 0 && kind <= PodKind.values().length ? PodKind.values()[kind - 1] : null;
            crane.unpack(in.subList(next + 1, in.size()));
        } else if (crane == null && in.size() >= next + 1 + (loaded.length + KINDS - 1) / KINDS) { // older worlds have only explosive ones
            chosen = Filling.of(in.get(next));
            for (int i = 0; i < loaded.length; i++) {
                fillings[i] = Filling.of((in.get(next + 1 + i / KINDS) >> (2 * (i % KINDS))) & 3);
            }
        }
    }
}
