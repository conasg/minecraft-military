package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DroneConfig;
import com.conasg.modernwarfare.core.drone.DroneEndurance;
import com.conasg.modernwarfare.core.drone.DroneInputs;
import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.core.drone.MotorSpool;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Owns synced rotor-command, spool, and battery state for a deployed drone. */
public final class DronePowerController {

    private static final double DT = 1.0 / 20;
    private static final double MANOEUVRE_DRAIN_FACTOR = 0.6;

    private final DroneEntity drone;
    private final EntityDataAccessor<Boolean> flyingData;
    private final EntityDataAccessor<Float> spoolData;
    private final EntityDataAccessor<Float> batteryData;

    public DronePowerController(DroneEntity drone, EntityDataAccessor<Boolean> flyingData,
                                EntityDataAccessor<Float> spoolData,
                                EntityDataAccessor<Float> batteryData) {
        this.drone = drone;
        this.flyingData = flyingData;
        this.spoolData = spoolData;
        this.batteryData = batteryData;
    }

    /** Advance the motors one tick and return whether they have reached flight speed. */
    public boolean updateMotors(boolean powered, boolean airborne) {
        float nextSpool = powered && airborne
                ? 1.0f
                : (float) MotorSpool.advance(spool(), powered, DT,
                        ModernWarfareSounds.DRONE_SPOOL_UP_SECONDS, ModernWarfareSounds.DRONE_SPOOL_DOWN_SECONDS);
        drone.getEntityData().set(spoolData, nextSpool);
        drone.getEntityData().set(flyingData, powered);
        return MotorSpool.ready(nextSpool);
    }

    /** Consume one powered flight tick; false means the battery has just depleted. */
    public boolean drainBattery(DroneInputs inputs, DroneConfig config) {
        DronePayload carried = drone.payload();
        double burden = carried == null ? 1 : carried.drain();
        float charge = DroneEndurance.remainingAfterTick(
                batteryCharge(), inputs, config.batterySeconds(), DT * burden, MANOEUVRE_DRAIN_FACTOR);
        setBatteryCharge(charge);
        return charge > 0;
    }

    /** Consume one tick on the ground, with only the camera and radio running; false once it is empty. */
    public boolean drainWaiting(DroneConfig config) {
        setBatteryCharge(DroneEndurance.remainingAfterWaiting(batteryCharge(), config.batterySeconds(), DT));
        return batteryCharge() > 0;
    }

    public void stopMotors() {
        drone.getEntityData().set(flyingData, false);
    }

    public boolean isFlying() {
        return drone.getEntityData().get(flyingData);
    }

    public float spool() {
        return drone.getEntityData().get(spoolData);
    }

    public float batteryCharge() {
        return drone.getEntityData().get(batteryData);
    }

    public void setBatteryCharge(float charge) {
        drone.getEntityData().set(batteryData, Math.max(0, Math.min(1, charge)));
    }

    public void load(ValueInput in) {
        setBatteryCharge(in.getFloatOr("Battery", 1.0f));
    }

    public void save(ValueOutput out) {
        out.putFloat("Battery", batteryCharge());
    }
}
