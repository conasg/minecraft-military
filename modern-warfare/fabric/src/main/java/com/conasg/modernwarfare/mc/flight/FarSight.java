package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.radar.KnownLandSight;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Whether a player could see something far away: with their own eyes, or through a camera or drone they are watching. Nothing
 * behind a hill, as far as the land there is loaded, or a changed game would be a radar. Looking takes a while, so the answer is
 * kept for some time.
 */
final class FarSight {

    /** Somebody walking up to a ridge must not wait for what appears over it. */
    private static final double OVER_THE_EDGE = 8;

    /** So close, the game shows the real thing on any server, and a camera does so up to 96 blocks away or more. */
    static final double ALWAYS_NEAR = 48;

    /** From one place to another. Both are numbers that whoever asks makes up. */
    private record Line(UUID player, long from, long to) {
    }

    private record Look(long time, boolean clear) {
    }

    private final Map<Line, Look> looks = new HashMap<>();
    private final int lasts;

    /** @param lasts how many ticks a look counts */
    FarSight(int lasts) {
        this.lasts = lasts;
    }

    void clear() {
        looks.clear();
    }

    void forgetOld(long now) {
        looks.values().removeIf(look -> now - look.time > 2L * lasts || now < look.time);
    }

    /**
     * @param number stays the same for the same thing
     * @param near   anything nearer than this does not count, as {@code reach} for farther
     */
    boolean sees(ServerPlayer player, net.minecraft.world.phys.Vec3 at, long number, double near, double reach, KnownLandSight sight, long now) {
        List<net.minecraft.world.phys.Vec3> eyes = RemoteViews.eyes(player);
        for (int i = 0; i < eyes.size(); i++) {
            net.minecraft.world.phys.Vec3 eye = eyes.get(i);
            double distance = eye.distanceTo(at);
            if (distance > (i == 0 ? near : Math.min(near, ALWAYS_NEAR)) && distance < reach && isClear(player, i == 0 ? 0 : eye.hashCode() | 1L << 40, eye, at, number, sight, now)) {
                return true;
            }
        }
        return false;
    }

    private boolean isClear(ServerPlayer player, long from, net.minecraft.world.phys.Vec3 eye, net.minecraft.world.phys.Vec3 at, long number, KnownLandSight sight, long now) {
        Line line = new Line(player.getUUID(), from, number);
        Look last = looks.get(line);
        // Not all of them at the same moment
        if (last == null || now - last.time >= lasts + Math.floorMod(number, 5) * 4L || now < last.time) {
            last = new Look(now, sight.isClear(new Vec3(eye.x, eye.y + OVER_THE_EDGE, eye.z), new Vec3(at.x, at.y + OVER_THE_EDGE, at.z)));
            looks.put(line, last);
        }
        return last.clear;
    }
}
