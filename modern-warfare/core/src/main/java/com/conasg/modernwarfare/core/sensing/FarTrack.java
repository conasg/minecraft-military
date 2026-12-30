package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/** Turns a few reports a second about something far away into smooth flight. Times are in seconds. */
public final class FarTrack {

    /** How quickly the difference to a new report is made up. */
    private static final double CATCHES_UP = 0.25;
    /** Farther off than this it is not the same flight any more. */
    private static final double JUMP = 200;

    private Vec3 at;
    private Vec3 velocity;
    private Quat turn;
    private Quat turnedFrom;
    private Vec3 off = new Vec3(0, 0, 0);
    private double heard;

    public FarTrack(Vec3 at, Vec3 velocity, Quat turn, double now) {
        this.at = at;
        this.velocity = velocity;
        this.turn = turn;
        this.turnedFrom = turn;
        this.heard = now;
    }

    /** @param velocity in blocks a second */
    public void report(Vec3 at, Vec3 velocity, Quat turn, double now) {
        Vec3 shown = at(now);
        Quat faced = turn(now);
        this.at = at;
        this.velocity = velocity;
        this.turn = turn;
        turnedFrom = faced;
        off = shown.sub(at);
        if (off.length() > JUMP) {
            off = new Vec3(0, 0, 0);
            turnedFrom = turn;
        }
        heard = now;
    }

    public Vec3 at(double now) {
        double since = Math.max(0, now - heard);
        return at.add(velocity.scale(since)).add(off.scale(Math.exp(-since / CATCHES_UP)));
    }

    public Quat turn(double now) {
        double since = Math.max(0, now - heard);
        return turnedFrom.lerp(turn, 1 - Math.exp(-since / CATCHES_UP));
    }

    /** Seconds since the last report. */
    public double silence(double now) {
        return now - heard;
    }
}
