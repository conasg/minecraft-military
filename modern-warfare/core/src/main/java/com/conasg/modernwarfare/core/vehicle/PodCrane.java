package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/** The moving parts of a {@link CraneSpec}. It works in step with the launcher that carries it. */
public final class PodCrane {

    private enum Phase { REST, TURN, OUT, DOWN, HOLD, UP, IN }

    /** What has just happened that the world must know about. */
    public enum Event { NONE, GRAB, LET_GO }

    /** Blocks a tick. */
    private static final double SLIDING = 0.055;
    private static final double WINDING = 0.032;
    private static final int HOLD_TICKS = 24;
    private static final double THERE = 0.004;

    private Phase phase = Phase.REST;
    private CraneSpec.Reach job = new CraneSpec.Reach(0, 0, 1, 0, 0);
    private boolean fetching;
    private double out;
    private double cable;
    private double speed;
    private int held;

    /** Goes to fetch a pod, or puts down the one that is aboard. */
    void start(CraneSpec.Reach reach, boolean fetch) {
        job = reach;
        fetching = fetch;
        phase = Phase.TURN;
        speed = 0;
    }

    /** Gives up and draws everything back in. */
    void stop() {
        phase = Phase.REST;
        speed = 0;
    }

    public boolean isBusy() {
        return phase != Phase.REST || out > 0 || cable > 0;
    }

    /** How far the beams are out, and how far down the hook hangs. */
    public double out() {
        return out;
    }

    public double cable() {
        return cable;
    }

    /** How far the hook has come towards the place where a pod lies: 0 drawn up, 1 there. */
    public double lowered() {
        return Math.min(1, cable / job.depth());
    }

    public double slack() {
        return job.slack();
    }

    public double swing() {
        return job.swing();
    }

    /** Whether the launcher may turn: only with everything drawn in. */
    boolean holdsLauncher() {
        return out > 0 || cable > 0;
    }

    double wantedTurn() {
        return job.turn();
    }

    boolean isTurning() {
        return phase == Phase.TURN;
    }

    /** @param pointed whether the launcher is level and points the right way */
    Event tick(boolean pointed) {
        switch (phase) {
            case TURN -> phase = pointed ? Phase.OUT : phase;
            case OUT -> phase = slideTo(job.out()) ? Phase.DOWN : phase;
            case DOWN -> {
                if (windTo(job.depth())) {
                    phase = Phase.HOLD;
                    held = 0;
                }
            }
            case HOLD -> {
                held++;
                if (held == HOLD_TICKS / 2) {
                    return fetching ? Event.GRAB : Event.LET_GO;
                } else if (held >= HOLD_TICKS) {
                    phase = Phase.UP;
                }
            }
            case UP -> phase = windTo(0) ? Phase.IN : phase;
            case IN, REST -> {
                if (cable > 0) {
                    windTo(0);
                } else if (out > 0) {
                    slideTo(0);
                } else {
                    phase = Phase.REST;
                }
            }
        }
        return Event.NONE;
    }

    private boolean slideTo(double wanted) {
        out = move(out, wanted, SLIDING);
        return arrived(out == wanted);
    }

    private boolean windTo(double wanted) {
        cable = move(cable, wanted, WINDING);
        return arrived(cable == wanted);
    }

    private boolean arrived(boolean there) {
        if (there) {
            speed = 0;
        }
        return there;
    }

    /** Eases off at the start and slows down in time to stop. */
    private double move(double from, double to, double fastest) {
        double left = to - from;
        if (Math.abs(left) < THERE) {
            return to;
        }
        speed = Math.min(speed + fastest / 12, Math.min(fastest, Math.abs(left) * 0.15 + fastest * 0.04));
        return Math.abs(left) <= speed ? to : from + Math.copySign(speed, left);
    }

    // --- Saving and sending --------------------------------------------------------------------

    static final int PACKED = 5;

    List<Integer> packed() {
        List<Integer> all = new ArrayList<>();
        for (double v : new double[] {out, cable, job.depth(), job.slack(), job.swing() / 10}) {
            all.add((int) Math.round(v * 1000));
        }
        return all;
    }

    /** Afterwards it only draws in what is out: whatever it was doing is forgotten. */
    void unpack(List<Integer> in) {
        phase = Phase.REST;
        out = Math.max(0, in.get(0) / 1000.0);
        cable = Math.max(0, in.get(1) / 1000.0);
        job = new CraneSpec.Reach(0, out, Math.max(0.1, in.get(2) / 1000.0), in.get(3) / 1000.0, in.get(4) / 100.0);
    }
}
