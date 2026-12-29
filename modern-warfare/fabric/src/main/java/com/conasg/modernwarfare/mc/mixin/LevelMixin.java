package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.vehicle.LargeEntities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Predicate;

/** Lets both ends of a long vehicle be found, and not only its middle. See {@link LargeEntities}. */
@Mixin(Level.class)
public abstract class LevelMixin implements LargeEntities.Holder {

    @Unique
    private final LargeEntities modernWarfare$large = new LargeEntities();

    @Override
    public LargeEntities modernWarfare$largeEntities() {
        return modernWarfare$large;
    }

    @Inject(method = "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;", at = @At("RETURN"))
    private void modernWarfare$findLarge(@Nullable Entity except, AABB box, Predicate<? super Entity> willDo, CallbackInfoReturnable<List<Entity>> cir) {
        modernWarfare$large.addMissing(except, box, willDo, cir.getReturnValue());
    }

    @Inject(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V", at = @At("RETURN"))
    private <T extends Entity> void modernWarfare$findLargeOfKind(EntityTypeTest<Entity, T> wanted, AABB box, Predicate<? super T> willDo, List<? super T> found, int most, CallbackInfo ci) {
        modernWarfare$large.addMissing(wanted, box, willDo, found, most);
    }
}
