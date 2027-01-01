package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.core.drone.ImpactFuze;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Owns strike-fuze contact checks and the drone's destructive lifecycle. */
public final class DroneCombatController {

    /** How close the drone has to pass to touch someone. */
    private static final double REACH = 0.15;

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

    /** Whether its load has gone off. */
    public boolean hasExploded() {
        return detonating;
    }

    public void armScuttle() {
        scuttle = true;
    }

    /** Live, and not in the middle of setting itself down. */
    private boolean fuzeLive() {
        return drone.isArmed() && !drone.isLanding();
    }

    /** Whether hitting a block this hard sets off the charge. */
    public boolean detonatesOnHit(double impactSpeed) {
        return fuzeLive() && ImpactFuze.firesOnHit(impactSpeed);
    }

    /** Something hit it, or it hit something, this hard. It explodes, breaks or shrugs it off. */
    public void struck(double speed) {
        if (detonatesOnHit(speed)) {
            detonate();
        } else if (speed > drone.config().crashSpeed()) {
            breakUp();
        }
    }

    /** Neither drone survives a collision. If either charge is live, its blast sets off the other's as well. */
    private void collide(DroneEntity other) {
        boolean live = fuzeLive() || other.combat().fuzeLive();
        for (DroneCombatController each : new DroneCombatController[] {this, other.combat()}) {
            if (live && each.isExplosive()) {
                each.detonate();
            } else {
                each.breakUp();
            }
        }
    }

    /** Whether the coming tick's flight brings it into another drone. Both are lost if so. */
    private boolean hitsAnotherDrone(net.minecraft.world.phys.Vec3 velocity) {
        var path = drone.getBoundingBox().expandTowards(velocity.scale(1.0 / 20)).inflate(REACH);
        for (DroneEntity other : drone.level().getEntitiesOfClass(DroneEntity.class, path,
                e -> e != drone && !e.isRemoved())) {
            net.minecraft.world.phys.Vec3 closing = velocity.subtract(other.velocityPerTick().scale(20));
            // Their own flight brings them here too, so look along the way they approach each other
            var from = drone.getBoundingBox().getCenter();
            var target = other.getBoundingBox().inflate(drone.getBbWidth() / 2 + REACH, drone.getBbHeight() / 2 + REACH,
                    drone.getBbWidth() / 2 + REACH);
            boolean meets = target.contains(from) || target.clip(from, from.add(closing.scale(1.0 / 20))).isPresent();
            if (meets && closing.length() >= ImpactFuze.DRONE_HIT
                    && closing.dot(other.getBoundingBox().getCenter().subtract(from)) > 0) {
                collide(other);
                return true;
            }
        }
        return false;
    }

    /** Set off the charge if the coming tick's flight touches someone or something, from any direction. */
    public void checkContact(Vec3 velocity) {
        net.minecraft.world.phys.Vec3 v = Conv.mc(velocity);
        if (hitsAnotherDrone(v) || !fuzeLive()) {
            return;
        }
        var path = drone.getBoundingBox().expandTowards(v.scale(1.0 / 20)).inflate(REACH);
        for (Entity hit : drone.level().getEntities(drone, path, e -> e.isAlive() && e.isPickable()
                && !(e instanceof VehicleEntity) && !(e instanceof DroneEntity))) {
            net.minecraft.world.phys.Vec3 toTarget =
                    hit.getBoundingBox().getCenter().subtract(drone.getBoundingBox().getCenter());
            double closing = v.dot(toTarget.normalize());
            if (ImpactFuze.firesOnContact(closing, hit instanceof LivingEntity)) {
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
            DronePayload carried = drone.payload();
            if (drone.droneType() == DroneType.STRIKE) {
                OverpressureBridge.detonateStrikeDrone(server, drone.getX(), drone.getY(), drone.getZ());
            } else if (carried != null) {
                DroneDrops.cookOff(server, carried, drone);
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
}
