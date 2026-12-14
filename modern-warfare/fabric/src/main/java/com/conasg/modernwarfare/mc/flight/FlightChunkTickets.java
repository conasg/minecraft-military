package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

/** Shared self-expiring chunk-ticket policy for long-range flying entities and ballistic reentry. */
public final class FlightChunkTickets {

    private static final int LIVE_FLAGS =
            TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED;

    public static final TicketType MISSILE = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("missile"), new TicketType(40L, LIVE_FLAGS));
    public static final TicketType DRONE = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("drone"), new TicketType(40L, LIVE_FLAGS));
    public static final TicketType REENTRY = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("reentry"), new TicketType(40L, LIVE_FLAGS));

    private FlightChunkTickets() {
    }

    public static void register() {
        // Static initializers perform registration.
    }

    public static void keepMissileLoaded(Entity entity, int radius) {
        keepLoaded(entity, MISSILE, radius);
    }

    public static void keepDroneLoaded(Entity entity, int radius) {
        keepLoaded(entity, DRONE, radius);
    }

    public static void prewarmReentry(ServerLevel level, ChunkPos chunk, int radius) {
        level.getChunkSource().addTicketWithRadius(REENTRY, chunk, radius);
    }

    /**
     * Pre-loads and marks a remote launch chunk (and its surrounding simulation bubble) as
     * entity-ticking before spawning a missile there — otherwise an entity spawned outside every
     * player's simulation distance never receives its first {@code tick()} and sits frozen.
     */
    public static void prewarmMissileLaunch(ServerLevel level, ChunkPos chunk, int radius) {
        level.getChunkSource().addTicketWithRadius(MISSILE, chunk, radius);
        level.getChunk(chunk.x(), chunk.z());
    }

    private static void keepLoaded(Entity entity, TicketType ticket, int radius) {
        if (entity.level() instanceof ServerLevel server) {
            ChunkPos chunk = ChunkPos.containing(entity.blockPosition());
            server.getChunkSource().addTicketWithRadius(ticket, chunk, radius);
        }
    }
}
