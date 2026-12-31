package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.mc.airfield.GroundLights;
import com.conasg.modernwarfare.mc.radar.KnownLandSight;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Tells players which lamps on the ground they can see: a runway first of all, and the lights of a base. No land is loaded for it. */
public final class FarLights {

    private static final int EVERY = 20;

    private record Told(ServerLevel level, List<FarLightsPayload.Light> lights) {
    }

    private static final Map<UUID, Told> TOLD = new HashMap<>();
    /** Lamps close together are looked for together. */
    private static final FarSight SIGHT = new FarSight(60);

    private FarLights() {
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(FarLightsPayload.TYPE, FarLightsPayload.CODEC);
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((lamp, level) -> GroundLights.get(level).add(lamp.getBlockPos(), lamp.getBlockState()));
        ServerTickEvents.END_LEVEL_TICK.register(FarLights::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TOLD.remove(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TOLD.clear();
            SIGHT.clear();
        });
    }

    private static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % EVERY != 0) {
            return;
        }
        SIGHT.forgetOld(now);
        GroundLights.get(level).refresh(level);
        for (ServerPlayer player : level.players()) {
            if (!ServerPlayNetworking.canSend(player, FarLightsPayload.TYPE)) {
                continue;
            }
            List<FarLightsPayload.Light> seen = seenBy(level, player);
            Told before = TOLD.get(player.getUUID());
            // Their game forgets all of them when it changes to another world
            if (before == null || before.level != level) {
                before = new Told(level, List.of());
                TOLD.put(player.getUUID(), before);
            }
            if (!before.lights.equals(seen)) {
                ServerPlayNetworking.send(player, new FarLightsPayload(seen));
                TOLD.put(player.getUUID(), new Told(level, seen));
            }
        }
    }

    /** What this player is told about when it is their turn. */
    public static List<FarLightsPayload.Light> seenBy(ServerLevel level, ServerPlayer player) {
        KnownLandSight sight = new KnownLandSight(level);
        long now = level.getGameTime();
        List<FarLightsPayload.Light> seen = new ArrayList<>();
        GroundLights.get(level).forEachShining((pos, kind) -> {
            if (SIGHT.sees(player, Vec3.atCenterOf(pos), SectionPos.asLong(pos), 0, kind.reach(), sight, now)) {
                seen.add(new FarLightsPayload.Light(pos, kind));
            }
        });
        // Always in the same order, or it would look like a change
        seen.sort(Comparator.comparingLong(light -> light.pos().asLong()));
        if (seen.size() > FarLightsPayload.MOST) {
            seen.sort(Comparator.comparingDouble(light -> distanceSq(player, light.pos())));
            return List.copyOf(seen.subList(0, FarLightsPayload.MOST));
        }
        return List.copyOf(seen);
    }

    private static double distanceSq(ServerPlayer player, BlockPos pos) {
        return RemoteViews.distanceSq(player, pos.getX(), pos.getY(), pos.getZ());
    }
}
