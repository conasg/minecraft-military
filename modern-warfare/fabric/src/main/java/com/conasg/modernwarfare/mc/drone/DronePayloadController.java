package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Owns the bomber pylon's synced state, release physics, effects, and persistence. */
public final class DronePayloadController {

    private static final double DROP_LEAD_FACTOR = 0.3;
    /** How far below the drone it is let go. */
    public static final double BELOW = 0.4;

    private final DroneEntity drone;
    /** 0 for nothing, else one more than its place in {@link DronePayload}. */
    private final EntityDataAccessor<Integer> payloadData;

    public DronePayloadController(DroneEntity drone, EntityDataAccessor<Integer> payloadData) {
        this.drone = drone;
        this.payloadData = payloadData;
    }

    /** What hangs there, or null. */
    @Nullable
    public DronePayload payload() {
        int at = drone.getEntityData().get(payloadData);
        return at < 1 || at > DronePayload.values().length ? null : DronePayload.values()[at - 1];
    }

    public boolean hasPayload() {
        return payload() != null;
    }

    public void reset() {
        set(null);
    }

    private void set(@Nullable DronePayload payload) {
        drone.getEntityData().set(payloadData, payload == null ? 0 : payload.ordinal() + 1);
    }

    /** Hangs something there instead of what it carried. */
    public boolean load(DronePayload payload) {
        if (drone.droneType() != DroneType.BOMBER || payload() == payload) {
            return false;
        }
        set(payload);
        return true;
    }

    public boolean drop() {
        DronePayload payload = payload();
        if (!(drone.level() instanceof ServerLevel server) || drone.droneType() != DroneType.BOMBER || payload == null) {
            return false;
        }
        reset();
        Vec3 below = drone.position().subtract(0, BELOW, 0);
        // On the ground there is no room below
        Vec3 from = server.clip(new ClipContext(drone.position().add(0, 0.1, 0), below, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, drone))
                .getType() == HitResult.Type.MISS ? below : drone.position().add(0, 0.05, 0);
        DroneDrops.release(server, payload, from, dropVelocity(), drone,
                drone.operator() == null ? null : server.getPlayerByUUID(drone.operator()));
        server.playSound(null, drone.blockPosition(), SoundEvents.DISPENSER_LAUNCH,
                SoundSource.NEUTRAL, 0.7f, 0.8f);
        return true;
    }

    public Vec3 dropVelocity() {
        Vec3 velocity = drone.velocityPerTick();
        return new Vec3(
                velocity.x * DROP_LEAD_FACTOR, velocity.y, velocity.z * DROP_LEAD_FACTOR);
    }

    public void load(ValueInput in) {
        // Older worlds only say whether there was a bomblet
        set(in.getBooleanOr("Payload", false) ? DronePayload.BOMBLET : DronePayload.byId(in.getStringOr("Load", "")));
    }

    public void save(ValueOutput out) {
        DronePayload payload = payload();
        if (payload != null) {
            out.putString("Load", payload.id());
        }
    }
}
