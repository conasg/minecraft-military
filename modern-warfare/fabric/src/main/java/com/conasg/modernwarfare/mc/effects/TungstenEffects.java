package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.core.warhead.PelletStorm;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.vehicle.Shells;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Random;

/** What a {@link PelletStorm} strikes: people, creatures, vehicles and glass. Walls, earth and armour are cover. */
public final class TungstenEffects {

    private static final ResourceKey<DamageType> WOUND = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("tungsten"));
    private static final double SEEN_FROM = 400;
    /** Lying flat: how long and how high somebody is. The length counts half from any one side. */
    private static final double LYING_WIDE = 1.05;
    private static final double LYING_TALL = 0.35;
    /** The chance of each ball that gets in to strike each of the crew. */
    private static final double CREW = 0.0125;
    /** What the sides of a truck's cab leave of them. */
    private static final double THROUGH_TIN = 0.8;
    /** Nearer than this no window is missed. */
    private static final double GLASS_REACH = 26;
    /** Leaves, glass and the like on the way through which they go. */
    private static final int FLIMSY = 12;

    private TungstenEffects() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TungstenPayload.TYPE, TungstenPayload.CODEC);
    }

    public static void burst(ServerLevel level, Vec3 at, double kilograms) {
        Random random = new Random(level.getRandom().nextLong());
        // First the balls, as they are faster than the blast
        AABB reach = new AABB(at, at).inflate(PelletStorm.REACH);
        List<VehicleEntity> vehicles = level.getEntitiesOfClass(VehicleEntity.class, reach);
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, reach, LivingEntity::isAlive)) {
            if (!one.isSpectator()) {
                strike(level, at, one, vehicles, random);
            }
        }
        for (VehicleEntity vehicle : vehicles) {
            double open = open(level, at, vehicle.getBoundingBox(), vehicles, vehicle);
            if (open > 0 && random.nextDouble() < open) {
                vehicle.riddle(level, at, CREW, (who, balls) -> hurt(level, who, at, balls));
            }
        }
        BlastEffects.shatterWindows(level, at, GLASS_REACH);
        TungstenPayload news = new TungstenPayload(at);
        for (ServerPlayer player : level.players()) {
            if (player.position().closerThan(at, SEEN_FROM) && ServerPlayNetworking.canSend(player, TungstenPayload.TYPE)) {
                ServerPlayNetworking.send(player, news);
            }
        }
        OverpressureBridge.detonateTungsten(level, at.x, at.y, at.z, kilograms);
        BlastEffects.impactSound(level, at.x, at.y, at.z, ModernWarfareSounds.TUNGSTEN_HAIL, ModernWarfareSounds.TUNGSTEN_HAIL_VOLUME, 1f);
    }

    private static void strike(ServerLevel level, Vec3 at, LivingEntity one, List<VehicleEntity> vehicles, Random random) {
        VehicleEntity around = VehicleEntity.around(one);
        boolean shut = VehicleEntity.isShutIn(one, at);
        if (shut && around != null && around.spec().fittings().armour().isPresent()) {
            return; // what gets through its armour is worked out with the vehicle
        }
        AABB box = one.getBoundingBox();
        boolean flat = Lying.is(one) || Ragdolls.is(one);
        Vec3 to = box.getCenter().subtract(at);
        double expected = flat ? PelletStorm.onBody(Conv.core(to), LYING_WIDE, LYING_TALL)
                : PelletStorm.onBody(Conv.core(to), box.getXsize(), box.getYsize());
        if (expected > 0) {
            hurt(level, one, at, PelletStorm.roll(expected * open(level, at, box, vehicles, around) * (shut ? THROUGH_TIN : 1), random));
        }
    }

    private static void hurt(ServerLevel level, LivingEntity who, Vec3 at, int balls) {
        if (balls > 0) {
            who.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(WOUND), at),
                    (float) (balls * PelletStorm.WOUND));
        }
    }

    /** How much of something can be seen from the burst, from 0 to 1. Head, middle and feet each count for a third. */
    private static double open(ServerLevel level, Vec3 from, AABB box, List<VehicleEntity> vehicles, @Nullable VehicleEntity around) {
        int open = 0;
        for (double up : new double[]{0.1, 0.5, 0.92}) {
            Vec3 to = new Vec3(box.getCenter().x, box.minY + up * box.getYsize(), box.getCenter().z);
            if (stoppedAt(level, from, to) == null && vehicles.stream().noneMatch(v -> v != around && isBetween(v, from, to))) {
                open++;
            }
        }
        return open / 3.0;
    }

    /** Whether somebody crouches behind it. Only armour is cover. */
    private static boolean isBetween(VehicleEntity vehicle, Vec3 from, Vec3 to) {
        return vehicle.spec().fittings().armour().isPresent()
                && HullShape.sweep(vehicle.spec(), vehicle.state(), Conv.core(from), Conv.core(to.subtract(from)), 0.02, 0.04) != null;
    }

    /** The first block on the way that they do not go through, or null. */
    private static @Nullable BlockHitResult stoppedAt(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from).normalize();
        Vec3 at = from;
        for (int i = 0; i < FLIMSY; i++) {
            BlockHitResult hit = level.clip(new ClipContext(at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) {
                return null;
            }
            if (!Shells.breaksAtATouch(level.getBlockState(hit.getBlockPos()))) {
                return hit;
            }
            // On from behind it
            Vec3 on = new AABB(hit.getBlockPos()).inflate(0.001).clip(to, at).orElse(to);
            at = on.add(way.scale(0.002));
            if (at.subtract(to).dot(way) >= 0) {
                return null;
            }
        }
        return null;
    }
}
