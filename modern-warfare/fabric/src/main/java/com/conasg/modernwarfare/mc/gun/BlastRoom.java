package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.core.gun.BackBlast;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.vehicle.Shells;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The room behind a launcher: whether there is enough of it, and what the back blast does to whatever is there. */
public final class BlastRoom {

    private static final ResourceKey<DamageType> BACK_BLAST = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("back_blast"));
    /** How far the end of the tube is behind the eye. */
    private static final double TAIL = 0.6;
    /** Somebody is indoors if there is something this near all around. */
    private static final double WALLS = 6;
    /** How far it blows out windows, and how close together it is looked at. */
    private static final double WINDOWS = 5;
    private static final double STEP = 0.5;
    private static final double PUSH = 0.05;

    private BlastRoom() {
    }

    /** How far behind the tube there is a wall. No more than the back blast reaches. */
    public static double gap(Player player, Vec3 look) {
        return reaches(player, player.getEyePosition(), look.scale(-1), BackBlast.REACH + TAIL) - TAIL;
    }

    /** How much of the surroundings is open, from 0 to 1. */
    public static double open(Player player) {
        Vec3 eye = player.getEyePosition();
        int free = 0;
        int all = 0;
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (x != 0 || y != 0 || z != 0) {
                        all++;
                        free += reaches(player, eye, new Vec3(x, y, z).normalize(), WALLS) >= WALLS ? 1 : 0;
                    }
                }
            }
        }
        return free / (double) all;
    }

    private static double reaches(Player player, Vec3 from, Vec3 way, double far) {
        BlockHitResult hit = player.level().clip(new ClipContext(from, from.add(way.scale(far)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? far : hit.getLocation().distanceTo(from);
    }

    /** Somebody has fired. */
    static void blow(ServerPlayer player, Vec3 look) {
        blow(player, look, false);
    }

    /** Somebody has fired. A soft-launch missile needs less room and hurts less behind the tube. */
    static void blow(ServerPlayer player, Vec3 look, boolean soft) {
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 back = look.scale(-1);
        double gap = gap(player, look);
        double hurts = soft ? BackBlast.comesBackSoftly(gap) : BackBlast.comesBack(gap, open(player)); // before any window gives way
        DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(BACK_BLAST), player);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye.add(back.scale(BackBlast.REACH))).inflate(3),
                e -> e != player && !e.isSpectator() && !(e.getVehicle() instanceof VehicleEntity))) {
            Vec3 body = other.getBoundingBox().getCenter();
            // The nearest part of them counts: the tube is at the height of a head
            Vec3 way = new Vec3(body.x, Math.clamp(eye.y, other.getY(), other.getY() + other.getBbHeight()), body.z).subtract(eye);
            double behind = way.dot(back);
            double aside = Math.max(0, way.subtract(back.scale(behind)).length() - other.getBbWidth() / 2);
            double harm = soft ? BackBlast.hurtsSoftly(behind - TAIL, aside) : BackBlast.hurts(behind - TAIL, aside);
            if (harm > 0 && level.clip(new ClipContext(eye, eye.add(way), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                other.hurtServer(level, source, (float) harm);
                other.push(back.x * harm * PUSH, 0.1, back.z * harm * PUSH);
            }
        }
        if (hurts > 0) {
            player.hurtServer(level, source, (float) hurts);
        }
        for (double far = TAIL; far < Math.min(WINDOWS, gap + TAIL + 1); far += STEP) {
            BlockPos pos = BlockPos.containing(eye.add(back.scale(far)));
            if (Shells.breaksAtATouch(level.getBlockState(pos)) && level.mayInteract(player, pos)) {
                level.destroyBlock(pos, false, player);
            }
        }
    }
}
