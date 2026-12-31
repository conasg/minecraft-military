package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.overpressure.mc.world.LoadedLand;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The range finder in a vehicle's sight. */
public final class Sightline {

    /** How far it reaches. */
    public static final double FURTHEST = 400.0;
    private static final double STRETCH = 32.0;

    private Sightline() {
    }

    /** How far it is to the first block or creature along a line, leaving out the vehicle it looks out of. */
    public static double measure(Level level, VehicleEntity vehicle, Vec3 eye, Vec3 look) {
        Vec3 end = eye;
        for (int i = 0; i * STRETCH < FURTHEST; i++) {
            double at = i * STRETCH;
            Vec3 start = end;
            end = eye.add(look.scale(at + STRETCH));
            if (!LoadedLand.has(level, SectionPos.blockToSectionCoord(end.x), SectionPos.blockToSectionCoord(end.z))) { // it may end below the world
                return FURTHEST;
            }
            double nearest = Double.POSITIVE_INFINITY;
            var block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle));
            if (block.getType() != HitResult.Type.MISS) {
                nearest = block.getLocation().distanceTo(eye);
            }
            for (Entity other : level.getEntities(vehicle, new AABB(start, end).inflate(1), e -> Shells.canHit(vehicle, e))) {
                double entered = Shells.strikes(other, start, end);
                if (entered <= 1) {
                    nearest = Math.min(nearest, at + entered * STRETCH);
                }
            }
            if (nearest < Double.POSITIVE_INFINITY) {
                return nearest;
            }
        }
        return FURTHEST;
    }
}
