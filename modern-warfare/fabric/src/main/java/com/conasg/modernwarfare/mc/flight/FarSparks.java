package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.sensing.FarSpark;
import com.conasg.modernwarfare.mc.radar.KnownLandSight;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells players of gunfire, flares and hits in the air beyond the distance at which the game tells them itself. All of a few
 * ticks go together, and only to those who could see them.
 */
public final class FarSparks {

    private static final int EVERY = 4;
    /** Enough for every gun of a large battle. */
    private static final int MOST_WAITING = 512;
    private static final int LOOKS_LAST = 40;

    /** @param nearBy players this close hear of it in another way */
    private record Waiting(FarSpark kind, Vec3 at, Vec3 velocity, double nearBy, long time) {
    }

    private static final Map<ServerLevel, List<Waiting>> WAITING = new HashMap<>();
    private static final FarSight SIGHT = new FarSight(LOOKS_LAST);

    private FarSparks() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(FarSparksPayload.TYPE, FarSparksPayload.CODEC);
        ServerTickEvents.END_LEVEL_TICK.register(FarSparks::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            WAITING.clear();
            SIGHT.clear();
        });
    }

    /** @param velocity in blocks a second */
    public static void add(ServerLevel level, FarSpark kind, Vec3 at, Vec3 velocity, double nearBy) {
        List<Waiting> all = WAITING.computeIfAbsent(level, one -> new ArrayList<>());
        if (all.size() < MOST_WAITING) {
            all.add(new Waiting(kind, at, velocity, nearBy, level.getGameTime()));
        }
    }

    private static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % EVERY != 0) {
            return;
        }
        if (now % 200 == 0) {
            SIGHT.forgetOld(now);
        }
        List<Waiting> all = WAITING.remove(level);
        if (all == null) {
            return;
        }
        KnownLandSight sight = new KnownLandSight(level);
        for (ServerPlayer player : level.players()) {
            if (!ServerPlayNetworking.canSend(player, FarSparksPayload.TYPE)) {
                continue;
            }
            List<FarSparksPayload.Spark> seen = new ArrayList<>();
            for (Waiting one : all) {
                long part = BlockPos.containing(one.at.scale(1.0 / 16)).asLong();
                if (SIGHT.sees(player, one.at, part, one.nearBy, one.kind.reach(), sight, now)) {
                    seen.add(new FarSparksPayload.Spark(one.kind, one.at, one.velocity, Math.clamp(now - one.time, 0, 255)));
                }
            }
            for (int from = 0; from < seen.size(); from += FarSparksPayload.MOST) {
                ServerPlayNetworking.send(player, new FarSparksPayload(List.copyOf(seen.subList(from, Math.min(seen.size(), from + FarSparksPayload.MOST)))));
            }
        }
    }
}
