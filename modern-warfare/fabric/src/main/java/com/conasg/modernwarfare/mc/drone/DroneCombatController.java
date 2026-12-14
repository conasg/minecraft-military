package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Owns strike-fuze contact checks and the drone's destructive lifecycle. */
public final class DroneCombatController {

    private static final float STRIKE_BLAST = 2.8f;
    private static final double ARM_SPEED = 6.0;
    private static final double FORWARD_CONTACT_DOT = 0.3;
    private static final double FRONTAL_SPEED_RATIO = 0.7;

    private final DroneEntity drone;
    private boolean detonating;
    private boolean scuttle;

    public DroneCombatController(DroneEntity drone) {
        this.drone = drone;
    }

    public boolean isExplosive() {
        return drone.droneType() == DroneType.STRIKE
                || (drone.droneType() == DroneType.BOMBER && drone.hasPayload());
    }

    public void armScuttle() {
        scuttle = true;
    }

    public boolean detonatesOnBlockImpact(Vec3 velocity, double yawRad, boolean horizontalCollision) {
        return horizontalCollision && drone.droneType() == DroneType.STRIKE
                && isFrontalImpact(velocity, yawRad);
    }

    /** Detonate when an armed strike drone touches a target in front of its nose. */
    public void checkEntityContact(Vec3 velocity, double yawRad) {
        if (drone.droneType() != DroneType.STRIKE || !isFrontalImpact(velocity, yawRad)) {
            return;
        }
        net.minecraft.world.phys.Vec3 forward = forward(yawRad);
        var contactBox = drone.getBoundingBox().expandTowards(forward.scale(0.5)).inflate(0.1);
        for (Entity hit : drone.level().getEntities(drone, contactBox,
                entity -> entity.isAlive() && entity.isPickable())) {
            net.minecraft.world.phys.Vec3 toTarget = hit.position().subtract(drone.position());
            if (toTarget.horizontalDistance() < 1.0e-3
                    || toTarget.normalize().dot(forward) > FORWARD_CONTACT_DOT) {
                detonate();
                return;
            }
        }
    }

    /** Cook off a strike charge or armed bomber payload, ending any FPV session. */
    public void detonate() {
        if (detonating || drone.isRemoved()) {
            return;
        }
        detonating = true;
        if (drone.level() instanceof ServerLevel server) {
            FpvSessions.onDroneDestroyed(drone);
            if (drone.droneType() == DroneType.STRIKE) {
                OverpressureBridge.detonateStrikeDrone(server, drone.getX(), drone.getY(), drone.getZ());
            } else {
                BombletEntity.scatter(server, drone.position(), net.minecraft.world.phys.Vec3.ZERO, 1);
            }
        }
        drone.discard();
    }

    /** Destroy the airframe as a mechanical dud, unless it was deliberately scuttled live. */
    public void breakUp() {
        if (scuttle && isExplosive()) {
            detonate();
            return;
        }
        if (drone.level() instanceof ServerLevel server) {
            FpvSessions.onDroneDestroyed(drone);
            server.sendParticles(ParticleTypes.LARGE_SMOKE,
                    drone.getX(), drone.getY(), drone.getZ(), 12, 0.2, 0.2, 0.2, 0.02);
            server.sendParticles(ParticleTypes.CRIT,
                    drone.getX(), drone.getY(), drone.getZ(), 8, 0.3, 0.2, 0.3, 0.1);
            server.playSound(null, drone.blockPosition(), SoundEvents.ITEM_BREAK.value(),
                    SoundSource.NEUTRAL, 0.8f, 0.7f);
        }
        drone.discard();
    }

    /** Resolve any positive server-side damage as an immediate shoot-down. */
    public void damage(float amount) {
        if (!drone.level().isClientSide() && amount > 0 && !detonating && !drone.isRemoved()) {
            if (isExplosive()) {
                detonate();
            } else {
                breakUp();
            }
        }
    }

    private static boolean isFrontalImpact(Vec3 velocity, double yawRad) {
        double forwardSpeed = velocity.x() * Math.sin(yawRad) + velocity.z() * Math.cos(yawRad);
        double horizontalSpeed = Math.hypot(velocity.x(), velocity.z());
        return forwardSpeed > ARM_SPEED && forwardSpeed > FRONTAL_SPEED_RATIO * horizontalSpeed;
    }

    private static net.minecraft.world.phys.Vec3 forward(double yawRad) {
        return new net.minecraft.world.phys.Vec3(Math.sin(yawRad), 0, Math.cos(yawRad));
    }
}
