package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.core.gun.SeekerLock;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.vehicle.HunterFlight;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.overpressure.mc.api.OverpressureQueries;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The server's half of a Javelin's seeker. Keeps one {@link SeekerLock} per player while they look through a loaded sight,
 * checks line of sight and smoke, warns locked vehicles, and sends the lock state to the player.
 */
public final class GunSeeker {

    private static final double FURTHEST = 400;
    private static final double AIR_FURTHEST = 420;
    private static final double PICKS = Math.cos(Math.toRadians(4.0));
    private static final double KEEPS = Math.cos(Math.toRadians(7.5));
    private static final double AIR_PICKS = Math.cos(Math.toRadians(5.5));
    private static final double AIR_KEEPS = Math.cos(Math.toRadians(9.5));

    private static final Map<UUID, Track> TRACKS = new HashMap<>();

    private GunSeeker() {
    }

    public enum Status {
        NONE, SEEKING, LOCKED, SMOKE, TOO_CLOSE
    }

    private enum View {
        CLEAR, SMOKE, TOO_CLOSE, BLOCKED
    }

    private static final class Track {
        final SeekerLock lock = new SeekerLock();
        @Nullable
        Entity target;
        Status status = Status.NONE;
        boolean told;
    }

    /** Server to the player looking through a seeker sight: what it sees, how far along the lock is, and why it cannot lock. */
    public record Lock(int targetId, int held, Status status) implements CustomPacketPayload {
        public static final Type<Lock> TYPE = new Type<>(ModernWarfare.id("gun_lock"));
        public static final Lock EMPTY = new Lock(-1, 0, Status.NONE);
        static final StreamCodec<RegistryFriendlyByteBuf, Lock> CODEC = StreamCodec.of((buf, lock) -> {
            buf.writeVarInt(lock.targetId);
            buf.writeVarInt(lock.held);
            buf.writeEnum(lock.status);
        }, buf -> new Lock(buf.readVarInt(), buf.readVarInt(), buf.readEnum(Status.class)));

        @Override
        public Type<Lock> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Lock.TYPE, Lock.CODEC);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TRACKS.remove(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> TRACKS.clear());
    }

    /** The locked target if ready to fire, or null. */
    @Nullable
    public static Entity lockedTarget(ServerPlayer player) {
        Track track = TRACKS.get(player.getUUID());
        if (track == null || !track.lock.isLocked() || track.target == null || track.target.isRemoved() || !track.target.isAlive()) {
            return null;
        }
        return track.target;
    }

    public static Status statusOf(ServerPlayer player) {
        Track track = TRACKS.get(player.getUUID());
        return track == null ? Status.NONE : track.status;
    }

    public static void clear(ServerPlayer player) {
        Track track = TRACKS.remove(player.getUUID());
        if (track != null && track.told) {
            send(player, Lock.EMPTY);
        }
    }

    static void tick(ServerPlayer player, boolean active, boolean airOnly) {
        if (!active) {
            clear(player);
            return;
        }
        Track track = TRACKS.computeIfAbsent(player.getUUID(), id -> new Track());
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        double furthest = airOnly ? AIR_FURTHEST : FURTHEST;
        double picks = airOnly ? AIR_PICKS : PICKS;
        double keeps = airOnly ? AIR_KEEPS : KEEPS;
        double minRange = airOnly ? InterceptorProfiles.MANPADS_ARMS_AFTER : HunterFlight.Profile.SHOULDER.armsAfter();

        Entity had = track.target;
        if (had != null && !isWorthAMissile(level, player, had, airOnly)) {
            track.lock.forget();
            track.target = null;
            had = null;
        }
        if (had != null) {
            View view = see(level, player, had, eye, look, keeps, furthest, minRange);
            if (view == View.CLEAR) {
                track.lock.hold();
                track.status = track.lock.isLocked() ? Status.LOCKED : Status.SEEKING;
                warnIfVehicle(had, player);
                report(player, track);
                return;
            }
            if (view == View.SMOKE || view == View.TOO_CLOSE) {
                track.lock.forget();
                track.target = null;
                track.status = view == View.SMOKE ? Status.SMOKE : Status.TOO_CLOSE;
                report(player, track);
                return;
            }
            if (!track.lock.lose()) {
                track.status = track.lock.isLocked() ? Status.LOCKED : Status.SEEKING;
                report(player, track);
                return;
            }
            track.target = null;
        }

        Entity best = null;
        double nearest = picks;
        boolean sawSmoke = false;
        boolean sawTooClose = false;
        AABB ahead = new AABB(eye, eye.add(look.scale(furthest))).inflate(24);
        for (Entity other : level.getEntities(player, ahead, e -> isWorthAMissile(level, player, e, airOnly))) {
            Vec3 to = HunterMissileEntity.middle(other).subtract(eye);
            double away = to.length();
            if (away > furthest || away < 1) {
                continue;
            }
            double near = to.dot(look) / away;
            if (near < picks) {
                continue;
            }
            View view = see(level, player, other, eye, look, picks, furthest, minRange);
            if (view == View.CLEAR) {
                double score = other instanceof VehicleEntity ? near + 1 : near;
                if (score > nearest) {
                    nearest = score;
                    best = other;
                }
            } else if (view == View.SMOKE) {
                sawSmoke = true;
            } else if (view == View.TOO_CLOSE) {
                sawTooClose = true;
            }
        }
        if (best != null) {
            track.target = best;
            track.lock.hold();
            track.status = track.lock.isLocked() ? Status.LOCKED : Status.SEEKING;
            warnIfVehicle(best, player);
        } else {
            track.lock.forget();
            track.status = sawSmoke ? Status.SMOKE : sawTooClose ? Status.TOO_CLOSE : Status.NONE;
        }
        report(player, track);
    }

    private static void warnIfVehicle(Entity target, ServerPlayer player) {
        if (target instanceof VehicleEntity vehicle) {
            vehicle.warn(Threat.Kind.LOCK, player, player.getKnownMovement().scale(20));
        }
    }

    private static void report(ServerPlayer player, Track track) {
        int id = track.target == null ? -1 : track.target.getId();
        Lock news = new Lock(id, track.lock.held(), track.status);
        if (id < 0 && track.status == Status.NONE && !track.told) {
            return;
        }
        track.told = id >= 0 || track.status != Status.NONE;
        send(player, news);
    }

    private static void send(ServerPlayer player, Lock lock) {
        if (ServerPlayNetworking.canSend(player, Lock.TYPE)) {
            ServerPlayNetworking.send(player, lock);
        }
    }

    private static boolean isWorthAMissile(ServerLevel level, ServerPlayer player, Entity other, boolean airOnly) {
        if (other == player || other.isRemoved() || !other.isAlive() || other.isSpectator() || other.getVehicle() instanceof VehicleEntity) {
            return false;
        }
        if (airOnly) {
            if (other instanceof VehicleEntity one) {
                return one.isWorthShootingDown() && one.getPassengers().stream()
                        .noneMatch(e -> e instanceof Player crew && TeamManager.sameTeam(level, crew.getUUID(), player.getUUID()));
            }
            if (other instanceof DroneEntity drone) {
                return !drone.isCrippled();
            }
            if (other instanceof OwaDroneEntity owa) {
                return !owa.isCrippled();
            }
            if (other instanceof CruiseMissileEntity missile) {
                return !missile.isInterceptor() && !missile.isCrippled() && !Iff.isFriendly(missile.iffCode(), player);
            }
            return false;
        }
        if (other instanceof VehicleEntity one) {
            return !one.damage().isWreck() && one.getPassengers().stream()
                    .noneMatch(e -> e instanceof Player crew && TeamManager.sameTeam(level, crew.getUUID(), player.getUUID()));
        }
        if (other instanceof Player someone) {
            return !someone.isCreative() && !TeamManager.sameTeam(level, someone.getUUID(), player.getUUID());
        }
        return other instanceof DroneEntity || (other instanceof Enemy && other instanceof LivingEntity);
    }

    private static View see(ServerLevel level, ServerPlayer player, Entity other, Vec3 eye, Vec3 look, double minCos,
                            double furthest, double minRange) {
        Vec3 center = HunterMissileEntity.middle(other);
        Vec3 to = center.subtract(eye);
        double away = to.length();
        if (away > furthest || away < 1) {
            return View.BLOCKED;
        }
        if (to.dot(look) / away < minCos) {
            return View.BLOCKED;
        }
        var seen = level.clip(new ClipContext(eye, center, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (seen.getType() != HitResult.Type.MISS && seen.getLocation().distanceTo(center) >= 2) {
            return View.BLOCKED;
        }
        if (OverpressureQueries.isSmokeOccluded(level, eye, center)) {
            return View.SMOKE;
        }
        if (away < minRange) {
            return View.TOO_CLOSE;
        }
        return View.CLEAR;
    }
}
