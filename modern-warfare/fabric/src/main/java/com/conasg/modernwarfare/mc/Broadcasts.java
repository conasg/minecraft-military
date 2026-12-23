package com.conasg.modernwarfare.mc;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Proximity-scoped chat: battle messages go only to players near the event, not the whole
 * server. In PvP a global "Cruise missile: HIT at x,y,z" is free intelligence for the enemy —
 * you learn the strike location (and that your interceptors worked) by being there, or from
 * your own console's salvo board.
 */
public final class Broadcasts {

    /** How close a player must be to one of the event's points to receive the message. */
    private static final double RADIUS = 192.0;

    private Broadcasts() {
    }

    /** Send {@code message} to every player within {@link #RADIUS} of ANY of {@code points}. */
    public static void nearby(ServerLevel level, Component message, Vec3... points) {
        for (ServerPlayer player : level.players()) {
            for (Vec3 at : points) {
                if (player.position().closerThan(at, RADIUS)) {
                    player.sendSystemMessage(message);
                    break;
                }
            }
        }
    }
}
