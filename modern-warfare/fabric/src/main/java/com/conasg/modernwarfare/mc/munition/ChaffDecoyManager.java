package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.core.sensing.DetectableTarget;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages temporary radar-reflecting chaff clouds deployed by Storm Shadow cruise missiles and
 * chaff-equipped munitions. Chaff blooms linger ~4.25s, shed shimmering metallic strips downward,
 * appear as false contacts on nearby radars, and can actively confuse incoming SAM interceptors
 * into breaking lock and veering downward after the falling chaff cloud. It protects anything flying near
 * it, so an aircraft only has to call {@link #deployBurst}.
 */
public final class ChaffDecoyManager {

    private static final int CHAFF_LIFETIME_TICKS = 85;
    private static final double CHAFF_SIGNATURE = 1.35;
    private static final double SPOOF_RADIUS = 28.0;
    /**
     * Rolled for each of a burst's three clouds as the rocket closes, and once more as it bursts, so about
     * one rocket in four gets through. A Storm Shadow is meant to be hard to stop: it takes several.
     */
    private static final double SPOOF_CHANCE = 0.30;

    private static final AtomicInteger NEXT_ID = new AtomicInteger(1_500_000);
    private static final Map<ResourceKey<Level>, List<ChaffCloud>> CLOUDS = new ConcurrentHashMap<>();

    private ChaffDecoyManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(ChaffDecoyManager::onServerTick);
    }

    /** Deploy a dramatic shimmering metallic chaff & decoy burst trailing downward behind an evading missile. */
    public static void deployBurst(ServerLevel level, Vec3 origin, Vec3 missileVel) {
        List<ChaffCloud> list = CLOUDS.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        Vec3 forward = missileVel.lengthSqr() > 1.0E-4 ? missileVel.normalize() : new Vec3(1, 0, 0);
        Vec3 side = new Vec3(-forward.z, 0.0, forward.x);
        if (side.lengthSqr() < 1.0E-4) {
            side = new Vec3(1, 0, 0);
        } else {
            side = side.normalize();
        }
        // Eject port, starboard, and ventral downward puffs behind the tail
        double[] sideOffsets = {-1.0, 1.0, 0.0};
        for (double dir : sideOffsets) {
            Vec3 pos = origin.add(side.scale(dir * 1.45)).subtract(forward.scale(1.6)).add(0.0, -0.35, 0.0);
            Vec3 drift = side.scale(dir * 3.8).subtract(forward.scale(2.5)).add(0.0, -3.2, 0.0);
            list.add(new ChaffCloud(NEXT_ID.incrementAndGet(), pos, drift, CHAFF_LIFETIME_TICKS));
            level.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 6, 0.55, 0.35, 0.55, 0.04);
            level.sendParticles(ParticleTypes.FIREWORK, pos.x, pos.y, pos.z, 12, 0.75, 0.55, 0.75, 0.10);
            level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 10, 0.85, 0.60, 0.85, 0.07);
            level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 3, 0.25, 0.20, 0.25, 0.04);
        }
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.9f, 1.65f);
    }

    /** Returns radar contacts for all live chaff blooms inside {@code area}. */
    public static List<DetectableTarget> radarContacts(ServerLevel level, AABB area) {
        List<ChaffCloud> list = CLOUDS.get(level.dimension());
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        List<DetectableTarget> out = new ArrayList<>();
        for (ChaffCloud cloud : list) {
            if (area.contains(cloud.pos)) {
                out.add(new DetectableTarget(cloud.id, Conv.core(cloud.pos), Conv.core(cloud.vel), CHAFF_SIGNATURE));
            }
        }
        return out;
    }

    /**
     * Checks whether any nearby active chaff cloud confuses an incoming SAM interceptor into
     * breaking lock and veering downward after the chaff. Each cloud is rolled at most once per
     * interceptor (tracked via {@code rolledCloudIds}).
     */
    public static Optional<Vec3> rollInFlightDecoy(ServerLevel level, Vec3 interceptorPos, Set<Integer> rolledCloudIds) {
        List<ChaffCloud> list = CLOUDS.get(level.dimension());
        if (list == null || list.isEmpty()) {
            return Optional.empty();
        }
        double r2 = SPOOF_RADIUS * SPOOF_RADIUS;
        for (ChaffCloud cloud : list) {
            if (cloud.pos.distanceToSqr(interceptorPos) <= r2 && rolledCloudIds.add(cloud.id)) {
                if (level.getRandom().nextDouble() < SPOOF_CHANCE) {
                    return Optional.of(cloud.pos);
                }
            }
        }
        return Optional.empty();
    }

    /** Returns true if an active chaff cloud near {@code pos} successfully spoofs an incoming SAM. */
    public static boolean rollDecoySpoof(ServerLevel level, Vec3 pos) {
        List<ChaffCloud> list = CLOUDS.get(level.dimension());
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (ChaffCloud cloud : list) {
            if (cloud.pos.distanceToSqr(pos) <= SPOOF_RADIUS * SPOOF_RADIUS) {
                return level.getRandom().nextDouble() < SPOOF_CHANCE;
            }
        }
        return false;
    }

    public static boolean hasActiveCloudNear(ServerLevel level, Vec3 pos, double radius) {
        List<ChaffCloud> list = CLOUDS.get(level.dimension());
        if (list == null || list.isEmpty()) {
            return false;
        }
        double r2 = radius * radius;
        for (ChaffCloud cloud : list) {
            if (cloud.pos.distanceToSqr(pos) <= r2) {
                return true;
            }
        }
        return false;
    }

    private static void onServerTick(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            List<ChaffCloud> list = CLOUDS.get(level.dimension());
            if (list == null || list.isEmpty()) {
                continue;
            }
            Iterator<ChaffCloud> it = list.iterator();
            while (it.hasNext()) {
                ChaffCloud c = it.next();
                c.remainingTicks--;
                c.pos = c.pos.add(c.vel.scale(0.05));
                c.vel = c.vel.scale(0.93).add(0.0, -0.09, 0.0);
                if (c.remainingTicks % 2 == 0) {
                    level.sendParticles(ParticleTypes.END_ROD, c.pos.x, c.pos.y, c.pos.z,
                            2, 0.8, 0.55, 0.8, 0.015);
                }
                if (c.remainingTicks % 5 == 0) {
                    level.sendParticles(ParticleTypes.FIREWORK, c.pos.x, c.pos.y, c.pos.z,
                            2, 0.7, 0.45, 0.7, 0.02);
                }
                if (c.remainingTicks <= 0) {
                    it.remove();
                }
            }
        }
    }

    private static final class ChaffCloud {
        final int id;
        Vec3 pos;
        Vec3 vel;
        int remainingTicks;

        ChaffCloud(int id, Vec3 pos, Vec3 vel, int remainingTicks) {
            this.id = id;
            this.pos = pos;
            this.vel = vel;
            this.remainingTicks = remainingTicks;
        }
    }
}
