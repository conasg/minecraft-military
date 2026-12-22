package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DroneConfig;
import com.conasg.modernwarfare.core.drone.DroneInputs;
import com.conasg.modernwarfare.core.drone.DroneState;
import com.conasg.modernwarfare.core.drone.LandingAssist;
import com.conasg.modernwarfare.core.math.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Who or what is flying the drone. A pilot flies it while connected. With nobody connected, or once the
 * signal is lost, it lands itself where it is and switches off. Only a drone without power falls.
 */
public final class DroneFlightControls {

    private static final int INPUT_STALE_TICKS = 10;
    private static final double STICK_MOVED = 0.1;

    private final DroneConfig config;
    private Vec3 velocity = Vec3.ZERO;
    private double yawRad;
    @Nullable
    private UUID operator;
    private DroneInputs inputs = DroneInputs.NEUTRAL;
    private int lastInputTick = Integer.MIN_VALUE;
    private boolean lostLink;
    /** Dead battery, burnt-out electronics or the kill switch: nothing left to fly with. */
    private boolean powerCut;
    private boolean motorsOff;
    private boolean landing;
    /** The pilot has let go of the sticks since asking to land, so moving them again takes over. */
    private boolean sticksReleased;

    public DroneFlightControls(DroneConfig config) {
        this.config = config;
    }

    public DroneConfig config() {
        return config;
    }

    public void acceptInputs(DroneInputs inputs, double yawRad, int tick) {
        this.inputs = inputs;
        this.yawRad = yawRad;
        this.lastInputTick = tick;
        boolean moved = Math.max(Math.abs(inputs.climb()),
                Math.max(Math.abs(inputs.pitch()), Math.abs(inputs.roll()))) > STICK_MOVED;
        if (!moved) {
            sticksReleased = true;
        } else if (landing && sticksReleased && operator != null) {
            landing = false;
        }
        if (inputs.climb() > STICK_MOVED) {
            motorsOff = false;
        }
    }

    /** Connecting to a parked drone leaves its motors off until the pilot climbs, so it can lie in wait. */
    public void setOperator(@Nullable UUID operator, boolean airborne) {
        this.operator = operator;
        inputs = DroneInputs.NEUTRAL;
        if (operator == null) {
            land(airborne);
        } else {
            lostLink = false;
            landing = false;
            motorsOff = !airborne;
        }
    }

    /** The signal is gone. The drone looks after itself. */
    public void loseLink(boolean airborne) {
        lostLink = true;
        operator = null;
        inputs = DroneInputs.NEUTRAL;
        land(airborne);
    }

    public void cutPower() {
        powerCut = true;
        landing = false;
        operator = null;
        inputs = DroneInputs.NEUTRAL;
    }

    /** The land and motor button: comes down when flying, and starts or stops the motors on the ground. */
    public void landOrToggleMotors(boolean airborne) {
        if (airborne) {
            sticksReleased = false;
            land(true);
        } else {
            motorsOff = !motorsOff;
        }
    }

    private void land(boolean airborne) {
        landing = airborne && !motorsOff && !powerCut;
        if (!airborne) {
            motorsOff = true;
        }
    }

    /** Settled on the ground: switched off, and fit to fly again. */
    public void shutDown() {
        landing = false;
        motorsOff = true;
        lostLink = false;
        powerCut = false;
    }

    public boolean powered() {
        return !powerCut && !motorsOff && (operator != null || landing);
    }

    public boolean landing() {
        return landing;
    }

    /** Sitting still with the motors turning, waiting for the pilot to climb. */
    public boolean idlesOnGround(int tick) {
        return pilotInputs(tick).climb() <= STICK_MOVED;
    }

    /** The sticks to fly with this tick. {@code height} is the clear air below the drone. */
    public DroneInputs effectiveInputs(int tick, DroneState state, double height) {
        return landing ? LandingAssist.autopilot(state, height, config)
                : LandingAssist.ease(pilotInputs(tick), velocity, height, config);
    }

    private DroneInputs pilotInputs(int tick) {
        return operator != null && tick - lastInputTick <= INPUT_STALE_TICKS ? inputs : DroneInputs.NEUTRAL;
    }

    public DroneState state(double x, double y, double z) {
        return new DroneState(new Vec3(x, y, z), velocity, yawRad);
    }

    public Vec3 velocity() {
        return velocity;
    }

    public void setVelocity(Vec3 velocity) {
        this.velocity = velocity;
    }

    public double yawRad() {
        return yawRad;
    }

    public void setYawRad(double yawRad) {
        this.yawRad = yawRad;
    }

    @Nullable
    public UUID operator() {
        return operator;
    }

    /** Out of the pilot's hands, whether it is landing itself or falling. */
    public boolean outOfControl() {
        return lostLink || powerCut;
    }

    public void restore(double yawRad, boolean landing) {
        this.yawRad = yawRad;
        this.landing = landing;
    }
}
