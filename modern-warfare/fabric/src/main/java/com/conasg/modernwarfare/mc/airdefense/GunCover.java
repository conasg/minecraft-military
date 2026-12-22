package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernwarfare.core.intercept.WeaponPriority.Gun;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** The guns and lasers on a battery's own radar network that could take a threat off its hands. */
public final class GunCover {

    private final ServerLevel level;
    private final WeaponPriority priority;
    private final List<CiwsBlockEntity> guns = new ArrayList<>();
    private final List<LaserTurretBlockEntity> lasers = new ArrayList<>();
    private int given;

    GunCover(ServerLevel level, List<RadarBlockEntity> radars) {
        this.level = level;
        this.priority = radars.getFirst().weaponPriority();
        if (priority == WeaponPriority.ALL) {
            return;
        }
        for (CiwsBlockEntity gun : CiwsBlockEntity.activeCiws()) {
            if (gun.getLevel() == level && !gun.isEmpDisabled() && linked(radars, gun::isLinkedTo) && gun.allowsAutoFire(radars)) {
                guns.add(gun);
            }
        }
        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.activeLasers()) {
            if (laser.getLevel() == level && !laser.isEmpDisabled() && linked(radars, laser::isLinkedTo)
                    && laser.allowsAutoFire(radars)) {
                lasers.add(laser);
            }
        }
    }

    private static boolean linked(List<RadarBlockEntity> radars, Predicate<BlockPos> isLinkedTo) {
        return radars.stream().anyMatch(r -> isLinkedTo.test(r.getBlockPos()));
    }

    /** Drones and creatures: a short burst brings them down, so a missile is a waste. */
    public static boolean isSmall(Entity threat) {
        return threat instanceof DroneEntity || threat instanceof OwaDroneEntity || threat instanceof Enemy;
    }

    boolean isEmpty() {
        return guns.isEmpty() && lasers.isEmpty();
    }

    boolean prefersGuns(Entity threat) {
        return priority.prefersGuns(isSmall(threat));
    }

    /** Whether to leave this threat to the guns. Ask in the order the threats will arrive. */
    boolean takes(Entity threat) {
        List<Gun> all = new ArrayList<>();
        for (CiwsBlockEntity gun : guns) {
            all.add(new Gun(Conv.core(gun.muzzleWorldPos()), CiwsBlockEntity.RANGE, gun.canHit(level, threat)));
        }
        for (LaserTurretBlockEntity laser : lasers) {
            all.add(new Gun(Conv.core(laser.apertureWorldPos()), LaserTurretBlockEntity.RANGE, laser.canHit(level, threat)));
        }
        boolean takes = priority.leaveToGuns(isSmall(threat), Conv.core(threat.position()),
                Conv.core(threat.getDeltaMovement().scale(20.0)), all, given);
        if (takes) {
            given++;
        }
        return takes;
    }
}
