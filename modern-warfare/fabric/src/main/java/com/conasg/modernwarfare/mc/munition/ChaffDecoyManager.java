package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.core.intercept.DecoyCloud;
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

    /** A flare stops burning with this many ticks left. */
    private static final int BURNT_OUT = 25;
    private static final double CHAFF_SIGNATURE = 1.35;

    private static final AtomicInteger NEXT_ID = new AtomicInteger(1_500_000);
    private static final Map<ResourceKey<Level>, List<ChaffCloud>> CLOUDS = new ConcurrentHashMap<>();

    private ChaffDecoyManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(ChaffDecoyManager::onServerTick);
    }

    /** Takes every cloud there out of the air, for tests that must not be drawn to those of the one before. */
    public static void clear(ServerLevel level) {
        CLOUDS.remove(level.dimension());
    }

    /** Deploy a dramatic shimmering metallic chaff & decoy burst trailing downward behind an evading missile. */
    public static void deployBurst(ServerLevel level, Vec3 origin, Vec3 missileVel) {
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
            bloom(level, pos, drift, false);
        }
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.9f, 1.65f);
    }

    /** One cloud of foil. A burst or a salvo is made of several. */
    private static void bloom(ServerLevel level, Vec3 pos, Vec3 velocity, boolean flare) {
        CLOUDS.computeIfAbsent(level.dimension(), k -> new ArrayList<>())
                .add(new ChaffCloud(NEXT_ID.incrementAndGet(), new DecoyCloud(Conv.core(pos), Conv.core(velocity)), flare));
        level.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 6, 0.55, 0.35, 0.55, 0.04);
        level.sendParticles(ParticleTypes.FIREWORK, pos.x, pos.y, pos.z, 12, 0.75, 0.55, 0.75, 0.10);
        level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 10, 0.85, 0.60, 0.85, 0.07);
        level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 3, 0.25, 0.20, 0.25, 0.04);
    }

    /** One cloud thrown from an aircraft, with a burning flare in it. */
    public static void throwFlare(ServerLevel level, Vec3 at, Vec3 velocity) {
        bloom(level, at, velocity, true);
        com.conasg.modernwarfare.mc.flight.FarSparks.add(level, com.conasg.modernwarfare.core.sensing.FarSpark.FLARE, at, velocity, 300);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 0.9f, 1.5f);
    }

    /** Returns radar contacts for all live chaff blooms inside {@code area}. */
    public static List<DetectableTarget> radarContacts(ServerLevel level, AABB area) {
        List<ChaffCloud> list = CLOUDS.get(level.dimension());
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        List<DetectableTarget> out = new ArrayList<>();
        for (ChaffCloud cloud : list) {
            if (area.contains(cloud.at())) {
                out.add(new DetectableTarget(cloud.id, cloud.cloud.position(), cloud.cloud.velocity(), CHAFF_SIGNATURE));
            }
        }
        return out;
    }

    /**
     * Checks whether any nearby active chaff cloud confuses an incoming SAM interceptor into
     * breaking lock and veering downward after the chaff. Each cloud is rolled at most once per
     * interceptor (tracked via {@code rolledCloudIds}).
     *
     * @param reach how near a cloud must be, in blocks
     */
    public static Optional<Vec3> rollInFlightDecoy(ServerLevel level, Vec3 interceptorPos, double reach, Set<Integer> rolledCloudIds) {
        List<ChaffCloud> list = CLOUDS.get(level.dimension());
        if (list == null || list.isEmpty()) {
            return Optional.empty();
        }
        for (ChaffCloud cloud : list) {
            if (cloud.cloud.reaches(Conv.core(interceptorPos), reach) && rolledCloudIds.add(cloud.id)) {
                if (level.getRandom().nextDouble() < DecoyCloud.CHANCE) {
                    return Optional.of(cloud.at());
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
            if (cloud.cloud.reaches(Conv.core(pos))) {
                return level.getRandom().nextDouble() < DecoyCloud.CHANCE;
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
            if (cloud.at().distanceToSqr(pos) <= r2) {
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
                c.cloud.tick();
                Vec3 at = c.at();
                int left = c.cloud.ticksLeft();
                if (c.flare && left > BURNT_OUT) {
                    level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 5, 0.10, 0.10, 0.10, 0.012);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 1, 0.08, 0.08, 0.08, 0.004);
                }
                if (left % 2 == 0) {
                    level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z,
                            2, 0.8, 0.55, 0.8, 0.015);
                }
                if (left % 5 == 0) {
                    level.sendParticles(ParticleTypes.FIREWORK, at.x, at.y, at.z,
                            2, 0.7, 0.45, 0.7, 0.02);
                }
                if (left <= 0) {
                    it.remove();
                }
            }
        }
    }

    private record ChaffCloud(int id, DecoyCloud cloud, boolean flare) {
        Vec3 at() {
            return Conv.mc(cloud.position());
        }
    }
}
