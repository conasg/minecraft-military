package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DroneConfig;
import com.conasg.modernwarfare.core.drone.DroneInputs;
import com.conasg.modernwarfare.core.drone.DroneState;
import com.conasg.modernwarfare.core.math.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Owns transient pilot input, hover/lost-link state, and the core flight frame. */
public final class DroneFlightControls {

    private static final int INPUT_STALE_TICKS = 10;

    private final DroneConfig config;
    private Vec3 velocity = Vec3.ZERO;
    private double yawRad;
    @Nullable
    private UUID operator;
    private DroneInputs inputs = DroneInputs.NEUTRAL;
    private int lastInputTick = Integer.MIN_VALUE;
    private boolean lostLink;
    private boolean hoverHold;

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
    }

    public void setOperator(@Nullable UUID operator, boolean airborne) {
        this.operator = operator;
        if (operator == null) {
            inputs = DroneInputs.NEUTRAL;
            hoverHold = !lostLink && airborne;
        } else {
            hoverHold = false;
        }
    }

    public void loseLink() {
        lostLink = true;
        hoverHold = false;
        operator = null;
        inputs = DroneInputs.NEUTRAL;
    }

    /** Returns true when an airborne power-off should arm crash scuttling. */
    public boolean powerOff(boolean onGround) {
        if (onGround) {
            setOperator(null, false);
            hoverHold = false;
            return false;
        }
        loseLink();
        return true;
    }

    public boolean powered() {
        return !lostLink && (operator != null || hoverHold);
    }

    public DroneInputs effectiveInputs(int tick) {
        return operator != null && tick - lastInputTick <= INPUT_STALE_TICKS
                ? inputs : DroneInputs.NEUTRAL;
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

    public boolean lostLink() {
        return lostLink;
    }

    public boolean hoverHold() {
        return hoverHold;
    }

    public void restore(double yawRad, boolean hoverHold) {
        this.yawRad = yawRad;
        this.hoverHold = hoverHold;
    }
}
