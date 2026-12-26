package com.conasg.modernwarfare.mc;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** A bomb on its way down from a plane. It carries the same warheads as a cruise missile, but no motor and no fuel. */
public final class GravityBombEntity extends CruiseMissileEntity {

    /** Small and smooth, but a gun or laser that sees it in time can still shoot it. */
    public static final double SIGNATURE = 0.5;

    public GravityBombEntity(EntityType<? extends GravityBombEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected boolean isGuided() {
        return false;
    }
}
