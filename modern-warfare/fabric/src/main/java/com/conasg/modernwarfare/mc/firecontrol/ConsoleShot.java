package com.conasg.modernwarfare.mc.firecontrol;

import com.conasg.modernwarfare.mc.ShotStatus;
import net.minecraft.core.BlockPos;

/** Read-only console view of one launched missile; lifecycle changes are owned by its tracker. */
public final class ConsoleShot {

    private final int missileId;
    private ShotStatus status;
    private final BlockPos target;
    private int sinceComplete;

    ConsoleShot(int missileId, ShotStatus status, BlockPos target) {
        this.missileId = missileId;
        this.status = status;
        this.target = target;
    }

    public int missileId() {
        return missileId;
    }

    public ShotStatus status() {
        return status;
    }

    public BlockPos target() {
        return target;
    }

    boolean complete(ShotStatus result) {
        if (status != ShotStatus.IN_FLIGHT) {
            return false;
        }
        status = result;
        return true;
    }

    void age() {
        sinceComplete++;
    }

    int sinceComplete() {
        return sinceComplete;
    }
}
