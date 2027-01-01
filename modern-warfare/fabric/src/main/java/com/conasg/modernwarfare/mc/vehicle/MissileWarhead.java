package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.drone.DroppedPayloadEntity;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** What a guided missile, or a warhead dropped by a drone, does when it meets something: an anti-tank one sends a jet through armour, inside an explosion. */
public final class MissileWarhead {

    /** It goes off this far short, so that the thing it struck does not swallow the blast. */
    private static final double SHORT = 0.35;

    private MissileWarhead() {
    }

    /**
     * Looks along the way a missile has come in a tick, and sets it off if there is anything there.
     *
     * @param armed whether it goes off, or only breaks up
     * @return whether that was the end of it
     */
    public static boolean meets(ServerLevel level, Entity missile, @Nullable VehicleEntity from, Entity gunner, boolean armed, Vec3 start, Vec3 end) {
        BlockHitResult block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, missile));
        double nearest = block.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                : block.getLocation().distanceTo(start) / end.distanceTo(start);
        Entity struck = null;
        for (Entity other : level.getEntities(missile, new AABB(start, end).inflate(1), e -> Shells.canHit(from, gunner, e)
                && !(missile instanceof DroppedPayloadEntity drop && drop.cameFrom(e)))) {
            double along = Shells.strikes(other, start, end);
            if (along <= 1 && along < nearest) {
                nearest = along;
                struck = other;
            }
        }
        if (nearest > 1) {
            return false;
        }
        Vec3 where = start.lerp(end, nearest);
        Vec3 way = end.subtract(start).normalize();
        if (armed) {
            explode(level, missile, from, gunner, where, way);
            return true;
        }
        missile.discard();
        Direction side = block.getDirection();
        ShellPayloads.tell(level, where, new ShellPayloads.Burst(missile.getId(), ShellKind.MISSILE, where,
                struck == null ? Vec3.atLowerCornerOf(side.getUnitVec3i()) : way.scale(-1),
                struck == null ? Block.getId(level.getBlockState(block.getBlockPos())) : 0, false, true, false));
        return true;
    }

    public static void explode(ServerLevel level, Entity missile, @Nullable VehicleEntity from, Entity gunner, Vec3 where, Vec3 way) {
        missile.discard();
        Vec3 burst = where.subtract(way.scale(SHORT));
        if (missile instanceof HunterMissileEntity hunter && hunter.huntsRadars()) {
            OverpressureBridge.detonateShaped(level, burst.x, burst.y, burst.z, ShellKind.HARM.megajoules());
            return;
        }
        ShellKind kind = missile instanceof HunterMissileEntity hunter && hunter.isJavelin() ? ShellKind.JAVELIN
                : missile instanceof DroppedPayloadEntity || missile instanceof DroneEntity ? ShellKind.ANTI_TANK_ROCKET : ShellKind.MISSILE;
        Shells.jet(level, from, gunner, kind, burst, way);
        if (missile instanceof GuidedBombEntity) {
            OverpressureBridge.detonateShaped(level, burst.x, burst.y, burst.z, ShellKind.GUIDED_BOMB.megajoules());
            return;
        }
        OverpressureBridge.detonateShaped(level, burst.x, burst.y, burst.z, kind.megajoules());
    }
}
