package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.sensing.FarShape;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.QuietFlights;
import com.conasg.modernwarfare.mc.radar.KnownLandSight;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tells players what flies too far away for the game to tell them itself: where it is, which way it points and how fast it
 * goes, a few times a second. No land is loaded for it. A player only hears of what they could see, or a changed game would
 * be a radar: nothing behind a hill, as far as the land there is loaded.
 */
public final class FarFlights {

    private static final int EVERY = 4;
    /** Looking whether a hill is in the way takes longest, so it is done less often, for a few at a time. */
    private static final int LOOKS_EVERY = 20;
    /** From this part of the way to where the game's own entities end. Both are there for a while, so that one can fade into the other. */
    private static final double OVERLAP = 0.6;

    private static final FarSight SIGHT = new FarSight(LOOKS_EVERY);
    /** Players who still see something. */
    private static final Set<UUID> TOLD = new HashSet<>();

    private FarFlights() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(FarFlightsPayload.TYPE, FarFlightsPayload.CODEC);
        ServerTickEvents.END_LEVEL_TICK.register(FarFlights::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SIGHT.clear();
            TOLD.clear();
        });
    }

    private static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % EVERY != 0 || level.players().isEmpty()) {
            return;
        }
        if (now % 200 == 0) {
            SIGHT.forgetOld(now);
        }
        List<FarFlightsPayload.Far> flying = flying(level);
        KnownLandSight sight = new KnownLandSight(level);
        for (ServerPlayer player : level.players()) {
            if (!ServerPlayNetworking.canSend(player, FarFlightsPayload.TYPE)) {
                continue;
            }
            List<FarFlightsPayload.Far> seen = seenBy(level, player, flying, sight);
            boolean before = seen.isEmpty() ? TOLD.remove(player.getUUID()) : TOLD.add(player.getUUID());
            if (before || !seen.isEmpty()) { // an empty list once, when there is nothing left
                ServerPlayNetworking.send(player, new FarFlightsPayload(seen));
            }
        }
    }

    /** What this player is told about when it is their turn. */
    public static List<FarFlightsPayload.Far> seenBy(ServerLevel level, ServerPlayer player) {
        return seenBy(level, player, flying(level), new KnownLandSight(level));
    }

    private static List<FarFlightsPayload.Far> seenBy(ServerLevel level, ServerPlayer player, List<FarFlightsPayload.Far> flying, KnownLandSight sight) {
        double near = Math.max(FarSight.ALWAYS_NEAR, level.getServer().getPlayerList().getViewDistance() * 16 * OVERLAP);
        List<FarFlightsPayload.Far> seen = new ArrayList<>();
        Entity own = player.getRootVehicle();
        for (FarFlightsPayload.Far one : flying) {
            if (one.id() != own.getId() && SIGHT.sees(player, one.at(), one.id(), near, one.shape().reach(one.burning(), one.falling()), sight, level.getGameTime())) {
                seen.add(one);
            }
        }
        if (seen.size() > FarFlightsPayload.MOST) {
            seen.sort(Comparator.comparingDouble(one -> RemoteViews.distanceSq(player, one.at().x, one.at().y, one.at().z)));
            return seen.subList(0, FarFlightsPayload.MOST);
        }
        return seen;
    }

    /** Everything in the air that can be seen from afar, in the world or only worked out. */
    private static List<FarFlightsPayload.Far> flying(ServerLevel level) {
        List<FarFlightsPayload.Far> all = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            FarFlightsPayload.Far one = entity instanceof VehicleEntity vehicle ? aircraft(vehicle)
                    : entity instanceof CruiseMissileEntity missile ? missile(missile) : null;
            if (one != null) {
                all.add(one);
            }
        }
        for (CruiseMissileEntity missile : QuietFlights.away(level)) {
            FarFlightsPayload.Far one = missile(missile);
            if (one != null) {
                all.add(one);
            }
        }
        return all;
    }

    private static FarFlightsPayload.@Nullable Far aircraft(VehicleEntity vehicle) {
        boolean falling = vehicle.isFalling();
        FarShape shape = FarShape.ofVehicle(vehicle.spec().id());
        if (vehicle.damage().isBurning() && !falling && !vehicle.isFlying()) {
            shape = FarShape.WRECK;
        } else if (shape == null || (!falling && !vehicle.isAway() && !vehicle.isFlying())) {
            return null;
        }
        Quat turn = vehicle.state().rotation();
        return new FarFlightsPayload.Far(vehicle.getId(), shape, shape == FarShape.WRECK ? VehiclePaint.FACTORY : vehicle.paint(), vehicle.burner() > 0, vehicle.isLit(), falling, vehicle.position(), Conv.mc(vehicle.state().velocity()),
                new Quaternionf((float) turn.x(), (float) turn.y(), (float) turn.z(), (float) turn.w()));
    }

    private static FarFlightsPayload.@Nullable Far missile(CruiseMissileEntity missile) {
        FarShape shape = shape(missile);
        if (shape == null || !missile.isLaunched()) {
            return null;
        }
        Quaternionf turn = missileTurn(missile.getYRot(), missile.getXRot());
        boolean rocket = shape.isRocket();
        return new FarFlightsPayload.Far(missile.getId(), shape, VehiclePaint.FACTORY, rocket && missile.isMotorBurning(), false, false, missile.position(), missile.getDeltaMovement().scale(20), turn);
    }

    /** As CruiseMissileRenderer turns it. In degrees. */
    public static Quaternionf missileTurn(float yaw, float pitch) {
        return new Quaternionf().rotateY((float) Math.toRadians(180 + yaw)).rotateX((float) Math.toRadians(pitch));
    }

    /** Shells and bombs are too small. */
    @Nullable
    private static FarShape shape(CruiseMissileEntity missile) {
        if (missile instanceof OwaDroneEntity) {
            return FarShape.ATTACK_DRONE;
        }
        if (missile instanceof GravityBombEntity) {
            return null;
        }
        if (missile instanceof BallisticMissileEntity ballistic) {
            if (ballistic.isClientShell()) {
                return null;
            }
            if (ballistic.isClientGuidedRocket()) {
                return FarShape.GUIDED_ROCKET;
            }
            if (ballistic.isClientTacticalMissile()) {
                return FarShape.TACTICAL_MISSILE;
            }
            return !ballistic.isClientHeavyBallistic() ? FarShape.ROCKET : ballistic.isClientReentry() ? FarShape.REENTRY : FarShape.BALLISTIC;
        }
        return missile.isInterceptor() ? missile.isAntiBallistic() ? FarShape.ABM : FarShape.SAM : FarShape.CRUISE;
    }
}
