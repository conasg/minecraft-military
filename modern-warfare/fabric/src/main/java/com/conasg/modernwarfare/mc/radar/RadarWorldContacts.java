package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.sensing.DetectableTarget;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/** Adapts live entities and virtual ballistic missions into core radar contacts. */
public final class RadarWorldContacts {

    private RadarWorldContacts() {
    }

    public static List<DetectableTarget> collect(ServerLevel level, BlockPos radarPos,
                                                  RadarSpec spec, int categoryMask) {
        return collect(level, net.minecraft.world.phys.Vec3.atCenterOf(radarPos), spec.range(), categoryMask);
    }

    public static List<DetectableTarget> collect(ServerLevel level, net.minecraft.world.phys.Vec3 from, double range, int categoryMask) {
        if (DimensionInterference.isScrambled(level)) {
            return List.of();
        }
        AABB area = new AABB(from, from).inflate(range * BallisticMissileEntity.BOOST_PLUME_SIGNATURE);
        List<DetectableTarget> targets = new ArrayList<>();
        for (Entity entity : level.getEntities((Entity) null, area,
                candidate -> TargetCategory.anyMatch(categoryMask, candidate))) {
            targets.add(contact(entity));
        }
        if ((categoryMask & TargetCategory.MISSILE.bit()) != 0) {
            targets.addAll(BallisticFlightManager.get(level).virtualContacts());
            targets.addAll(ChaffDecoyManager.radarContacts(level, area));
        }
        return targets;
    }

    private static DetectableTarget contact(Entity entity) {
        long id = entity instanceof BallisticMissileEntity missile && missile.missionId() != 0
                ? missile.missionId() : entity.getId();
        double signature;
        if (entity instanceof BallisticMissileEntity missile && missile.isBoosting()) {
            signature = BallisticMissileEntity.BOOST_PLUME_SIGNATURE;
        } else if (entity instanceof DroneEntity) {
            signature = DroneEntity.DRONE_SIGNATURE;
        } else if (entity instanceof OwaDroneEntity owa) {
            signature = OwaDroneEntity.SIGNATURE * owa.stealthSignatureMultiplier();
        } else if (entity instanceof GravityBombEntity) {
            signature = GravityBombEntity.SIGNATURE;
        } else if (entity instanceof CruiseMissileEntity cruise) {
            signature = cruise.stealthSignatureMultiplier();
        } else {
            signature = 1.0;
        }
        return new DetectableTarget(id, Conv.core(entity.position()),
                Conv.core(entity.getDeltaMovement().scale(20.0)), signature);
    }
}
