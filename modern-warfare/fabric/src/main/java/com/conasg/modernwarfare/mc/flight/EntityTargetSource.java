package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.math.Vec3;
import net.minecraft.world.entity.Entity;

/**
 * A {@link TargetSource} that tracks a live Minecraft {@link Entity} — the moving thing an
 * interceptor homes on. The pure-Java guidance ({@code ProNav}/{@code InterceptSolver}) sees only
 * the core {@code Vec3} position/velocity; this adapter reads them off the threat entity each tick,
 * so the lead solve always uses the threat's <i>current</i> motion.
 *
 * <p>Velocity is the entity's per-tick delta scaled to blocks/second to match the core's units
 * (the missile entity stores {@code getDeltaMovement()} as blocks/tick).
 */
public final class EntityTargetSource implements TargetSource {

    private final Entity threat;

    public EntityTargetSource(Entity threat) {
        this.threat = threat;
    }

    @Override
    public Vec3 position() {
        return Conv.core(threat.position());
    }

    @Override
    public Vec3 velocity() {
        return Conv.core(threat.getDeltaMovement().scale(20.0));
    }

    @Override
    public boolean isValid() {
        return threat.isAlive();
    }
}
