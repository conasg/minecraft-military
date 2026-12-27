package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which drones are in the air. Each keeps the land around it loaded, but nothing does so after the world has been closed,
 * and then a drone would hang where it was until somebody walked by. So this fetches it back.
 */
public final class SurveyFlights extends SavedData {

    /** Each of them makes the server load land, so there cannot be any number of them. */
    static final int MOST = 4;
    private static final int CHECKS = 10;
    private static final int FETCHES = 2;
    /** If a drone has not turned up after this many ticks it is gone. */
    private static final int GIVES_UP = 1200;
    private static final int MOVED = 24;

    private record Flight(UUID drone, BlockPos at) {
        private static final Codec<Flight> CODEC = RecordCodecBuilder.create(in -> in.group(
                UUIDUtil.CODEC.fieldOf("drone").forGetter(Flight::drone), BlockPos.CODEC.fieldOf("at").forGetter(Flight::at)).apply(in, Flight::new));
    }

    private static final Codec<SurveyFlights> CODEC = Flight.CODEC.listOf().xmap(SurveyFlights::new,
            all -> all.flights.entrySet().stream().map(e -> new Flight(e.getKey(), e.getValue())).toList());
    private static final SavedDataType<SurveyFlights> TYPE = new SavedDataType<>(
            ModernWarfare.id("survey_flights"), SurveyFlights::new, CODEC, DataFixTypes.LEVEL);

    private final Map<UUID, BlockPos> flights = new HashMap<>();
    private final Map<UUID, Integer> missing = new HashMap<>();

    private SurveyFlights() {
    }

    private SurveyFlights(List<Flight> saved) {
        saved.forEach(one -> flights.put(one.drone, one.at));
    }

    public static SurveyFlights get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % CHECKS == 0) {
                for (ServerLevel level : server.getAllLevels()) {
                    get(level).check(level);
                }
            }
        });
    }

    /** Those that have not turned up yet do not count: they may be long gone. */
    public boolean mayFly() {
        return flights.size() - missing.size() < MOST;
    }

    public void note(VehicleEntity drone) {
        BlockPos last = flights.get(drone.getUUID());
        BlockPos now = drone.blockPosition();
        if (last == null || last.distManhattan(now) > MOVED) {
            flights.put(drone.getUUID(), now);
            setDirty();
        }
    }

    public void forget(UUID drone) {
        missing.remove(drone);
        if (flights.remove(drone) != null) {
            setDirty();
        }
    }

    private void check(ServerLevel level) {
        for (Map.Entry<UUID, BlockPos> one : List.copyOf(flights.entrySet())) {
            UUID id = one.getKey();
            if (level.getEntity(id) instanceof VehicleEntity drone) {
                missing.remove(id);
                RemoteDrone flown = drone.remote();
                if (flown == null || !flown.isAway()) {
                    forget(id);
                }
                continue;
            }
            level.getChunkSource().addTicketWithRadius(FlightChunkTickets.DRONE, ChunkPos.containing(one.getValue()), FETCHES);
            if (missing.merge(id, CHECKS, Integer::sum) > GIVES_UP) {
                forget(id);
            }
        }
    }
}
