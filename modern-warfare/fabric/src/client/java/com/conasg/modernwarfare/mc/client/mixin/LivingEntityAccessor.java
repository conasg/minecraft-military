package com.conasg.modernwarfare.mc.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How far somebody has got to the ground, now and a tick ago. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

    @Accessor("swimAmount")
    void modernWarfare$setFlat(float flat);

    @Accessor("swimAmountO")
    void modernWarfare$setFlatBefore(float flat);
}
