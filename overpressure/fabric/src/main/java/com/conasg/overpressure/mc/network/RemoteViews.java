package com.conasg.overpressure.mc.network;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Places a player can see from besides their own eyes, such as a security camera on a screen in front of
 * them. Mods register where those are, and explosions near one are sent to the player watching.
 */
public final class RemoteViews {

    private static final List<Function<ServerPlayer, List<Vec3>>> SOURCES = new CopyOnWriteArrayList<>();

    private RemoteViews() {
    }

    /** @param source positions in the player's own level that they are watching from right now */
    public static void register(Function<ServerPlayer, List<Vec3>> source) {
        SOURCES.add(source);
    }

    /** Squared distance to a point from the nearest place the player is watching from. */
    public static double distanceSq(ServerPlayer player, double x, double y, double z) {
        double best = Double.MAX_VALUE;
        for (Vec3 eye : eyes(player)) {
            best = Math.min(best, eye.distanceToSqr(x, y, z));
        }
        return best;
    }

    /** Everywhere the player is watching from. Their own eyes come first. */
    public static List<Vec3> eyes(ServerPlayer player) {
        List<Vec3> all = new ArrayList<>();
        all.add(player.getEyePosition());
        for (Function<ServerPlayer, List<Vec3>> source : SOURCES) {
            all.addAll(source.apply(player));
        }
        return all;
    }
}
