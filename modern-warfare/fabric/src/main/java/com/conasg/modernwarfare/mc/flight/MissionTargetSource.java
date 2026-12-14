package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.BallisticFlightManager;

/**
 * A {@link TargetSource} that tracks a ballistic MISSION — the engage-from-track seam. The target
 * may be a virtual midcourse arc (no entity anywhere) or a live boost/reentry entity; either way
 * the {@link BallisticFlightManager} answers with its true state, and a coasting arc reports
 * gravity through {@link #acceleration()} so the ABM's lead solve meets the curve, not the tangent.
 */
public final class MissionTargetSource implements TargetSource {

    private final BallisticFlightManager manager;
    private final int missionId;
    // Last-known state, so guidance keeps a sane aim point in the frame the mission dies.
    private Vec3 lastPos;
    private Vec3 lastVel = Vec3.ZERO;

    public MissionTargetSource(BallisticFlightManager manager, int missionId, Vec3 initialPos) {
        this.manager = manager;
        this.missionId = missionId;
        this.lastPos = initialPos;
    }

    @Override
    public Vec3 position() {
        Vec3 pos = manager.positionOf(missionId);
        if (pos != null) {
            lastPos = pos;
        }
        return lastPos;
    }

    @Override
    public Vec3 velocity() {
        Vec3 vel = manager.velocityOf(missionId);
        if (vel != null) {
            lastVel = vel;
        }
        return lastVel;
    }

    @Override
    public Vec3 acceleration() {
        return manager.accelerationOf(missionId);
    }

    @Override
    public boolean isValid() {
        return manager.isLive(missionId);
    }
}
