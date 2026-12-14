package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Owns a battery's live interceptor channels, reload timer, and launch telemetry. */
public final class InterceptorFlights {

    private final List<CruiseMissileEntity> active = new ArrayList<>();
    private int cooldown;
    private int launchCount;

    public void tick() {
        active.removeIf(interceptor -> !interceptor.isAlive());
        if (cooldown > 0) {
            cooldown--;
        }
    }

    public boolean ready(int maxEngagements, boolean hasAmmo) {
        return cooldown == 0 && active.size() < maxEngagements && hasAmmo;
    }

    public boolean hasChannel(int maxEngagements, boolean hasAmmo) {
        return active.size() < maxEngagements && hasAmmo;
    }

    public void startCooldown(int ticks) {
        cooldown = ticks;
    }

    public void record(ServerLevel level, CruiseMissileEntity interceptor) {
        level.addFreshEntity(interceptor);
        active.add(interceptor);
        launchCount++;
    }

    public Set<Integer> engagedTargetIds() {
        Set<Integer> ids = new HashSet<>();
        for (CruiseMissileEntity interceptor : active) {
            if (!interceptor.isAlive()) {
                continue;
            }
            if (interceptor.interceptTargetId() >= 0) {
                ids.add(interceptor.interceptTargetId());
            }
            if (interceptor.interceptMissionId() != 0) {
                ids.add(interceptor.interceptMissionId());
            }
        }
        return ids;
    }

    public int launchCount() {
        return launchCount;
    }

    public void restoreLaunchCount(int launchCount) {
        this.launchCount = launchCount;
    }
}
