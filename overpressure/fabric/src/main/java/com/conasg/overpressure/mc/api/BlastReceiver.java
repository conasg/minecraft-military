package com.conasg.overpressure.mc.api;

import com.conasg.overpressure.core.spec.BlastSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** An entity that is not alive but still feels explosions, such as a vehicle. */
public interface BlastReceiver {

    /**
     * The shockwave has just arrived.
     *
     * @param openness how much of it gets here, from 0 behind solid cover to 1 in the open
     */
    void receiveBlast(ServerLevel level, BlastSpec spec, double openness);

    /** What share of a blast reaches someone riding this. */
    default double exposure(Entity rider) {
        return 1.0;
    }
}
