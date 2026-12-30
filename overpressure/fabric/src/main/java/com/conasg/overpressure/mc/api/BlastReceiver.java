package com.conasg.overpressure.mc.api;

import com.conasg.overpressure.core.spec.BlastSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** An entity that is not alive but still feels explosions, such as a vehicle. */
public interface BlastReceiver {

    /**
     * The shockwave has just arrived.
     *
     * @param openness how much of it gets here, from 0 behind solid cover to 1 in the open
     */
    void receiveBlast(ServerLevel level, BlastSpec spec, double openness);

    /** What share of a blast reaches someone who rides this, or whom it {@link #holds}. */
    default double exposure(Entity inside, BlastSpec spec) {
        return 1.0;
    }

    /** Something as hot as burning thermite lies on it or against it. Called twice a second for each piece. */
    default void receiveFire(ServerLevel level, Vec3 at) {
    }

    /** Whether someone who is not riding this is inside it all the same, such as walking about. */
    default boolean holds(Entity other) {
        return false;
    }
}
