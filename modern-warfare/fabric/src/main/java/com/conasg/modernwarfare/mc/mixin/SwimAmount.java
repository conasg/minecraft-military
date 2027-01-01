package com.conasg.modernwarfare.mc.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How far somebody has got to the ground, from 0 to 1. */
@Mixin(LivingEntity.class)
public interface SwimAmount {

    @Accessor("swimAmount")
    float modernWarfare$swimAmount();

    @Accessor("swimAmount")
    void modernWarfare$setSwimAmount(float amount);
}
