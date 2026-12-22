package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DroneCollision;
import com.conasg.modernwarfare.core.drone.DroneState;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.MoverType;

/** Applies core flight state to Minecraft movement, collision, orientation, and telemetry. */
public final class DroneMotionController {

    private static final double TICK_SECONDS = 1.0 / 20;
    private static final double BLOCKED = 1.0e-5;

    private final DroneEntity drone;
    private final DroneFlightControls flight;
    private final DroneCombatController combat;
    private final EntityDataAccessor<Float> velocityXData;
    private final EntityDataAccessor<Float> velocityYData;
    private final EntityDataAccessor<Float> velocityZData;

    public DroneMotionController(DroneEntity drone, DroneFlightControls flight,
                                 DroneCombatController combat,
                                 EntityDataAccessor<Float> velocityXData,
                                 EntityDataAccessor<Float> velocityYData,
                                 EntityDataAccessor<Float> velocityZData) {
        this.drone = drone;
        this.flight = flight;
        this.combat = combat;
        this.velocityXData = velocityXData;
        this.velocityYData = velocityYData;
        this.velocityZData = velocityZData;
    }

    /** Current movement in blocks/tick, mirrored to clients for sound and CCIP prediction. */
    public net.minecraft.world.phys.Vec3 velocityPerTick() {
        return new net.minecraft.world.phys.Vec3(
                drone.getEntityData().get(velocityXData),
                drone.getEntityData().get(velocityYData),
                drone.getEntityData().get(velocityZData));
    }

    public void stop() {
        flight.setVelocity(Vec3.ZERO);
        setPerTickVelocity(net.minecraft.world.phys.Vec3.ZERO);
    }

    /** Move with engine collision. A hard hit sets off a live strike charge, and breaks any other drone. */
    public void apply(DroneState wanted) {
        net.minecraft.world.phys.Vec3 step = Conv.mc(wanted.velocity()).scale(TICK_SECONDS);
        net.minecraft.world.phys.Vec3 before = drone.position();
        drone.move(MoverType.SELF, step);
        net.minecraft.world.phys.Vec3 missed = step.subtract(drone.position().subtract(before));

        DroneCollision.Result collision = DroneCollision.resolve(wanted.velocity(),
                drone.horizontalCollision && Math.abs(missed.x) > BLOCKED,
                drone.verticalCollision && Math.abs(missed.y) > BLOCKED,
                drone.horizontalCollision && Math.abs(missed.z) > BLOCKED);
        if (combat.detonatesOnHit(collision.shedSpeed())) {
            combat.detonate();
            return;
        }
        if (collision.shedSpeed() > flight.config().crashSpeed()) {
            combat.breakUp();
            return;
        }

        Vec3 velocity = collision.velocity();
        flight.setVelocity(velocity);
        setPerTickVelocity(Conv.mc(velocity).scale(TICK_SECONDS));

        // Entity yRot is MC view convention (forward = (-sin, cos)); core yaw is (+sin, cos).
        float yawDegrees = (float) -Math.toDegrees(flight.yawRad());
        drone.yRotO = drone.getYRot();
        drone.setYRot(yawDegrees);
    }

    private void setPerTickVelocity(net.minecraft.world.phys.Vec3 velocity) {
        drone.setDeltaMovement(velocity);
        drone.getEntityData().set(velocityXData, (float) velocity.x);
        drone.getEntityData().set(velocityYData, (float) velocity.y);
        drone.getEntityData().set(velocityZData, (float) velocity.z);
    }
}
