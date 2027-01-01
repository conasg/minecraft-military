package com.conasg.modernwarfare.mc.flare;

import com.conasg.modernwarfare.core.flare.Flare;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The flares in the sky. The server only knows when and where each was let out, and tells everybody who could see it. It says so
 * again now and then, for whoever has come near or joined since.
 */
public final class Flares {

    private static final int AGAIN = 40;
    /** Seen as a point of light from far beyond the land it lights. */
    private static final double SEEN_FROM = 2000;

    private record Burning(int id, Flare flare, long since) {
    }

    private static final Map<ServerLevel, List<Burning>> BURNING = new HashMap<>();
    private static int next;

    private Flares() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(FlarePayload.TYPE, FlarePayload.CODEC);
        ServerTickEvents.END_LEVEL_TICK.register(Flares::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> BURNING.clear());
    }

    public static void light(ServerLevel level, Flare.Kind kind, Vec3 at) {
        Burning one = new Burning(next++, new Flare(kind, Conv.core(at), level.getRandom().nextLong()), level.getGameTime());
        BURNING.computeIfAbsent(level, any -> new ArrayList<>()).add(one);
        tell(level, one);
    }

    /** Those burning in this world now. */
    public static List<Flare> in(ServerLevel level) {
        return BURNING.getOrDefault(level, List.of()).stream().map(Burning::flare).toList();
    }

    private static void tick(ServerLevel level) {
        List<Burning> all = BURNING.get(level);
        if (all == null) {
            return;
        }
        long now = level.getGameTime();
        all.removeIf(one -> now - one.since > one.flare.kind().burns() * 20);
        for (Burning one : all) {
            if ((now - one.since) % AGAIN == 0) {
                tell(level, one);
            }
        }
        if (all.isEmpty()) {
            BURNING.remove(level);
        }
    }

    private static void tell(ServerLevel level, Burning one) {
        int age = (int) (level.getGameTime() - one.since);
        FlarePayload news = new FlarePayload(one.id, one.flare.kind(), Conv.mc(one.flare.from()), one.flare.seed(), age);
        for (ServerPlayer player : level.players()) {
            if (player.position().closerThan(news.from(), SEEN_FROM) && ServerPlayNetworking.canSend(player, FlarePayload.TYPE)) {
                ServerPlayNetworking.send(player, news);
            }
        }
    }
}
