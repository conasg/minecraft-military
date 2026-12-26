package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Puts players who left the game aboard a vehicle back in their seat when they return. If the vehicle is gone by
 * then and they are up in the air, they get a parachute.
 */
public final class SeatKeeper {

    /** How long to wait for the vehicle's land to load, in ticks. */
    private static final int WAITS = 60;
    /** Falling that long, they get a parachute while they wait. */
    private static final int FALLS = 6;
    private static final double HIGH = 4;

    /** @param waited ticks since they came back */
    private record Seat(UUID vehicle, int seat, int waited) {
        private static final Codec<Seat> CODEC = RecordCodecBuilder.create(all -> all.group(
                UUIDUtil.CODEC.fieldOf("vehicle").forGetter(Seat::vehicle),
                Codec.INT.fieldOf("seat").forGetter(Seat::seat)).apply(all, (vehicle, seat) -> new Seat(vehicle, seat, 0)));
    }

    private static final AttachmentType<Seat> SEAT = AttachmentRegistry.create(ModernWarfare.id("vehicle_seat"), b -> b.persistent(Seat.CODEC));

    private SeatKeeper() {
    }

    static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leave(handler.player));
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(SeatKeeper::tick));
    }

    /** They leave the game. This is before the game saves them. */
    public static void leave(ServerPlayer player) {
        if (player.getVehicle() instanceof VehicleEntity vehicle) {
            player.setAttached(SEAT, new Seat(vehicle.getUUID(), vehicle.seatOf(player), 0));
        }
    }

    /** Every tick, for everybody in the game. */
    public static void tick(ServerPlayer player) {
        Seat kept = player.getAttached(SEAT);
        if (kept == null) {
            return;
        }
        player.resetFallDistance();
        boolean waits = player.isAlive() && !player.isSpectator() && !player.isPassenger() && kept.waited < WAITS;
        if (waits && !(player.level().getEntity(kept.vehicle) instanceof VehicleEntity)) {
            player.setAttached(SEAT, new Seat(kept.vehicle, kept.seat, kept.waited + 1));
            if (kept.waited == FALLS) {
                catchFalling(player);
            }
            return;
        }
        player.removeAttached(SEAT);
        if (waits && player.level().getEntity(kept.vehicle) instanceof VehicleEntity vehicle && vehicle.takeBack(player, kept.seat)) {
            return;
        }
        catchFalling(player);
    }

    private static void catchFalling(ServerPlayer player) {
        double drop = player.getY() - player.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ());
        if (drop > HIGH && Parachutes.canOpen(player)) {
            Parachutes.fill(player);
        }
    }
}
