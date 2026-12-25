package com.conasg.modernwarfare.core.vehicle;

/** An engine as it is heard: it works through its gears, and its revs and power follow the pedal and the road. */
public final class EngineRunner {

    private static final double IDLE = 0.18;
    private static final double TICK = 0.05;
    /** It changes up this close to the top speed of a gear. */
    private static final double CHANGE_UP = 0.92;

    private final EngineVoice voice;
    private final VehicleSpec.Engine engine;
    private int gear = 1;
    private double shifting;
    private double revs;
    private double power;
    private double running;

    public EngineRunner(VehicleSpec spec) {
        this.voice = spec.voice();
        this.engine = spec.engine();
    }

    /**
     * One tick.
     *
     * @param speed    along the way it faces, blocks per second
     * @param throttle from -1 to 1
     */
    public void tick(boolean on, double speed, double throttle) {
        double fast = Math.abs(speed);
        boolean braking = throttle * speed < -0.5;
        double top;
        if (speed < -0.1) {
            gear = 1;
            top = engine.reverse();
        } else {
            changeGear(fast);
            top = topOf(gear);
        }
        shifting = Math.max(0, shifting - TICK);
        double pedal = braking || shifting > 0 ? 0 : Math.min(1, Math.abs(throttle));
        power += (pedal - power) * voice.pedalEase();
        double target = Math.clamp(Math.max(IDLE + voice.pullAway() * pedal, fast / top), IDLE, 1);
        running += ((on ? 1 : 0) - running) * (on ? 0.12 : 0.2);
        revs += (target - revs) * voice.flywheel();
    }

    private void changeGear(double fast) {
        int was = gear;
        while (shifting <= 0 && gear < voice.gears() && fast > topOf(gear) * CHANGE_UP) {
            gear++;
        }
        while (shifting <= 0 && gear > 1 && fast <= topOf(gear - 1) * CHANGE_UP * (1 - voice.shiftGap())) {
            gear--;
        }
        if (gear != was) {
            shifting = voice.shiftTime();
        }
    }

    private double topOf(int which) {
        return engine.topSpeed() * Math.pow(voice.shiftDrop(), voice.gears() - which);
    }

    public int gear() {
        return gear;
    }

    /** How fast it turns, from 0 to 1. */
    public double revs() {
        return revs;
    }

    /** From 0, off the pedal, to 1. */
    public double power() {
        return power;
    }

    /** Bangs per second. */
    public double firing() {
        double share = (Math.max(IDLE, revs) - IDLE) / (1 - IDLE);
        return (voice.idleSpeed() + (voice.topSpeed() - voice.idleSpeed()) * share) * (0.5 + 0.5 * running);
    }

    /** From 0 to 1. */
    public double loudness() {
        return running < 0.01 ? 0
                : running * (1 - voice.revVolume() - voice.pedalVolume() + voice.revVolume() * revs + voice.pedalVolume() * power);
    }
}
