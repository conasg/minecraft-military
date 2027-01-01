package com.conasg.modernwarfare.mc.charge;

import com.conasg.modernwarfare.core.charge.BallFan;
import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** What a mine or a charge does when it goes off. */
final class ChargeEffects {

    /** How far a detonator reaches. */
    private static final double RADIO = 200;
    /** Lumps of C4 this close together make one explosion. */
    private static final double TOGETHER = 3;
    /** Kilograms of TNT. */
    private static final double TANK_MINE = 8;
    private static final double SMALL_TANK_MINE = 3;
    private static final double FOOT_MINE = 0.2;
    private static final double CLAYMORE = 0.4;
    private static final double LUMP = 2.5;
    private static final double ABOVE_GROUND = 0.1;
    private static final float UNDERFOOT = 26;
    private static final int BALLS_AT_A_VEHICLE = 14;
    private static final double BALL = 9;

    private ChargeEffects() {
    }

    /** @return how many have gone off */
    static int fireLinked(ServerLevel level, Player player) {
        List<ChargeEntity> linked = new ArrayList<>(level.getEntities(ModernWarfareRegistries.CHARGE,
                charge -> charge.isLinkedTo(player) && charge.distanceTo(player) < RADIO));
        int fired = linked.size();
        for (ChargeEntity charge : linked) {
            goOff(level, charge);
        }
        return fired;
    }

    static void stepOn(ServerLevel level, ChargeEntity mine, LivingEntity one) {
        goOff(level, mine);
        one.hurtServer(level, level.damageSources().explosion(null), UNDERFOOT);
    }

    static void goOff(ServerLevel level, ChargeEntity charge) {
        if (charge.isRemoved()) {
            return;
        }
        charge.discard();
        Vec3 at = charge.position().add(charge.vehicle() == null ? charge.out().scale(0.12) : Vec3.ZERO);
        switch (charge.kind()) {
            case ANTI_TANK_MINE -> OverpressureBridge.detonateCharge(level, at.x, at.y, at.z, TANK_MINE);
            case ANTI_PERSONNEL_MINE -> {
                setOffNeighbours(level, charge);
                OverpressureBridge.detonateCharge(level, at.x, at.y, at.z, FOOT_MINE);
            }
            case SCATTERED_MINE -> OverpressureBridge.detonateCharge(level, at.x, at.y, at.z, SMALL_TANK_MINE);
            case CLAYMORE -> {
                spray(level, charge);
                OverpressureBridge.detonateCharge(level, at.x, at.y + 0.2, at.z, CLAYMORE);
            }
            case C4 -> OverpressureBridge.detonateCharge(level, at.x, at.y, at.z, LUMP * gather(level, charge));
        }
    }

    /** Those right beside it follow a moment later, unless there is something solid in between. */
    private static void setOffNeighbours(ServerLevel level, ChargeEntity first) {
        Vec3 from = first.position().add(0, ABOVE_GROUND, 0);
        for (ChargeEntity other : level.getEntitiesOfClass(ChargeEntity.class, first.getBoundingBox().inflate(2),
                other -> !other.isRemoved() && first.kind().setsOff(other.distanceTo(first)))) {
            if (isOpen(level, first, from, other.position().add(0, ABOVE_GROUND, 0))) {
                other.goOffSoon();
            }
        }
    }

    /** The lumps next to this one go off with it. @return how many there are in all */
    private static int gather(ServerLevel level, ChargeEntity first) {
        breach(level, first);
        int lumps = 1;
        for (ChargeEntity other : level.getEntitiesOfClass(ChargeEntity.class, first.getBoundingBox().inflate(TOGETHER),
                other -> other.kind() == ChargeKind.C4 && !other.isRemoved())) {
            breach(level, other);
            other.discard();
            lumps++;
        }
        return lumps;
    }

    private static void breach(ServerLevel level, ChargeEntity charge) {
        VehicleEntity vehicle = charge.vehicle();
        if (vehicle != null) {
            vehicle.breached(level, Conv.core(charge.spot()));
        }
    }

    // --- The Claymore ---------------------------------------------------------------------------

    private static void spray(ServerLevel level, ChargeEntity claymore) {
        Vec3 from = claymore.position().add(0, ChargeEntity.WIRE_HEIGHT, 0);
        Vec3 ahead = claymore.facing();
        AABB reach = new AABB(from, from).inflate(BallFan.REACH, 7, BallFan.REACH);
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, reach, LivingEntity::isAlive)) {
            if (one.isSpectator() || VehicleEntity.isShutIn(one, from)) {
                continue;
            }
            Vec3 middle = one.getBoundingBox().getCenter();
            double damage = BallFan.damage(Conv.core(from), Conv.core(ahead), Conv.core(middle));
            if (damage > 0 && (isOpen(level, claymore, from, middle) || isOpen(level, claymore, from, one.getEyePosition()))) {
                one.hurtServer(level, level.damageSources().explosion(null), (float) damage);
            }
        }
        for (VehicleEntity vehicle : level.getEntitiesOfClass(VehicleEntity.class, reach)) {
            Vec3 middle = vehicle.getBoundingBox().getCenter();
            double damage = BallFan.damage(Conv.core(from), Conv.core(ahead), Conv.core(new Vec3(middle.x, from.y, middle.z)));
            if (damage > 0 && isOpen(level, claymore, from, middle)) {
                vehicle.pepper(level, from, (int) Math.ceil(BALLS_AT_A_VEHICLE * damage / 40), BALL);
            }
        }
        Vec3 side = new Vec3(-ahead.z, 0, ahead.x);
        for (int i = -6; i <= 6; i++) {
            Vec3 way = ahead.add(side.scale(Math.tan(Math.toRadians(30)) * i / 6.0)).normalize();
            for (int step = 1; step <= 3; step++) {
                Vec3 at = from.add(way.scale(step * 1.6));
                level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 0, way.x, 0.05, way.z, 0.9);
            }
        }
    }

    private static boolean isOpen(ServerLevel level, ChargeEntity charge, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, charge)).getType() == HitResult.Type.MISS;
    }
}
