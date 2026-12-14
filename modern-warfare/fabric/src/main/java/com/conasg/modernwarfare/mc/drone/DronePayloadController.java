package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Owns the bomber pylon's synced state, release physics, effects, and persistence. */
public final class DronePayloadController {

    private static final double DROP_LEAD_FACTOR = 0.3;

    private final DroneEntity drone;
    private final EntityDataAccessor<Boolean> payloadData;

    public DronePayloadController(DroneEntity drone, EntityDataAccessor<Boolean> payloadData) {
        this.drone = drone;
        this.payloadData = payloadData;
    }

    public boolean hasPayload() {
        return drone.getEntityData().get(payloadData);
    }

    public void reset() {
        drone.getEntityData().set(payloadData, false);
    }

    public boolean load() {
        if (drone.droneType() != DroneType.BOMBER || hasPayload()) {
            return false;
        }
        drone.getEntityData().set(payloadData, true);
        return true;
    }

    public boolean drop() {
        if (!(drone.level() instanceof ServerLevel server)
                || drone.droneType() != DroneType.BOMBER || !hasPayload()) {
            return false;
        }
        reset();
        BombletEntity.dropImpactFuzed(server, drone.position().subtract(0, 0.4, 0), dropVelocity());
        server.playSound(null, drone.blockPosition(), SoundEvents.DISPENSER_LAUNCH,
                SoundSource.NEUTRAL, 0.7f, 0.8f);
        return true;
    }

    public net.minecraft.world.phys.Vec3 dropVelocity() {
        net.minecraft.world.phys.Vec3 velocity = drone.velocityPerTick();
        return new net.minecraft.world.phys.Vec3(
                velocity.x * DROP_LEAD_FACTOR, velocity.y, velocity.z * DROP_LEAD_FACTOR);
    }

    public void load(ValueInput in) {
        drone.getEntityData().set(payloadData, in.getBooleanOr("Payload", false));
    }

    public void save(ValueOutput out) {
        out.putBoolean("Payload", hasPayload());
    }
}
