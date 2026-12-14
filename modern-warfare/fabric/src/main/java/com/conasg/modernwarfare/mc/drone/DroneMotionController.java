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

    /** Move with engine collision; shedding more speed than the airframe tolerates breaks it. */
    public void apply(DroneState wanted) {
        drone.move(MoverType.SELF, Conv.mc(wanted.velocity()).scale(TICK_SECONDS));

        Vec3 velocity = wanted.velocity();
        // The strike fuze is in the nose: a fast, front-on block impact detonates. Side scrapes
        // and vertical impacts remain ordinary mechanical crashes.
        if (combat.detonatesOnBlockImpact(
                velocity, flight.yawRad(), drone.horizontalCollision)) {
            combat.detonate();
            return;
        }

        DroneCollision.Result collision = DroneCollision.resolve(
                velocity, drone.horizontalCollision, drone.verticalCollision);
        if (collision.shedSpeed() > flight.config().crashSpeed()) {
            combat.breakUp();
            return;
        }

        velocity = collision.velocity();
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
